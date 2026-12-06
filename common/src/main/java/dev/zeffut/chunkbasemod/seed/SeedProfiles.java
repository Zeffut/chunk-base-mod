package dev.zeffut.chunkbasemod.seed;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.crack.PillarObservation;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.world.Feature;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The Seed Profiles of every played world: one JSON file per world in the given directory (the game's
 * {@code config/chunkbasemod/profiles}). Only local files, never the network.
 *
 * <p>Format (versioned by {@code "format"}): {@code {"format": 5, "world": {"kind": "server", "id": "host:port"},
 * "seed": {"worldSeed": "-123", "source": "manual", "state": "confirmed"},
 * "crack": {"collecting": false, "observations": [{"kind": "desert_pyramid", "chunkX": 12, "chunkZ": -40}],
 * "pillars": [85, 76, 103, 97, 79, 88, 100, 82, 91, 94]}}}. The World
 * Seed is a string so that tools reading the file with doubles do not round it. Format 2 added the optional
 * {@code "crack"} object (the Crack's structure Observations, so a Crack spans sessions); a format 1 file simply has
 * none. {@code "pillars"} (the End's pillar heights, spike by spike) is optional too, and skipped if this version cannot
 * read it. Format 3 added the optional {@code "pins"} list: {@code {"id": "<uuid>", "name": "Village", "colour": "#40a0f0",
 * "dimension": "minecraft:overworld", "x": -268, "y": 64, "z": 349, "feature": {"kind": "village", "x": -268, "z": 349},
 * "waypoints": {"journeymap": "<handle>"}, "group": {"id": "<uuid>", "name": "Ancient city ×12"}}} ({@code "feature"} and
 * {@code "group"}, the Pin Group of Pins made together by "Pin an area" since ticket 37, optional; {@code "waypoints"} maps a Waypoint exporter's
 * id to the handle of the Waypoint it made from the Pin). A Pin's fields this version does not know stay on it, and
 * entries it cannot read stay in the list, when the Pins are rewritten. Format 4 added the optional
 * {@code "completed"} list, the Features the player marked Completed: {@code {"dimension": "minecraft:overworld",
 * "kind": "village", "chunkX": -17, "chunkZ": 21}} (the start chunk, shared by the estimated and the checked
 * Feature), kept the same way as the Pins; a profile of format 1 to 3 simply has none. Format 5 added the optional
 * {@code "observed"} list, the Features the player saw in game (ticket 21), entries of the same form as
 * {@code "completed"} and kept the same way; a profile of format 1 to 4 simply has none.
 * Fields this version does not know (Feature Kinds of later Cracks...) are
 * kept or skipped, never an error: they are kept as they are when the file is rewritten. Writes go to a temporary
 * file then replace the profile atomically.
 */
public final class SeedProfiles {

    public static final int FORMAT = 5;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path directory;

    public SeedProfiles(Path directory) {
        this.directory = directory;
    }

    /** The World Seed remembered for {@code world}, if any (an unreadable profile counts as none, with a log line). */
    public synchronized Optional<StoredSeed> seed(PlayedWorld world) {
        return read(world).flatMap(profile -> {
            try {
                JsonObject seed = profile.getAsJsonObject("seed");
                if (seed == null) {
                    return Optional.empty();
                }
                return Optional.of(new StoredSeed(Long.parseLong(seed.get("worldSeed").getAsString()),
                    enumValue(SeedSource.class, seed.get("source").getAsString()),
                    enumValue(SeedState.class, seed.get("state").getAsString())));
            } catch (RuntimeException e) {
                Constants.LOG.warn("Ignoring the unreadable seed of Seed Profile {}", file(world), e);
                return Optional.empty();
            }
        });
    }

    /** Remembers {@code seed} for {@code world}, keeping the rest of its profile. */
    public synchronized void saveSeed(PlayedWorld world, StoredSeed seed) {
        JsonObject profile = read(world).orElseGet(JsonObject::new);
        JsonObject json = new JsonObject();
        json.addProperty("worldSeed", Long.toString(seed.worldSeed()));
        json.addProperty("source", seed.source().name().toLowerCase(Locale.ROOT));
        json.addProperty("state", seed.state().name().toLowerCase(Locale.ROOT));
        profile.add("seed", json);
        write(world, profile);
    }

    /** Forgets the World Seed of {@code world}, keeping the rest of its profile. */
    public synchronized void forgetSeed(PlayedWorld world) {
        Optional<JsonObject> profile = read(world);
        if (profile.isPresent() && profile.get().remove("seed") != null) {
            write(world, profile.get());
        }
    }

    /**
     * The Crack remembered for {@code world}: its structure Observations and whether the player has it collecting them.
     * A Crack saved before ticket 25 has a {@code "paused"} flag instead, ignored: it does not collect.
     */
    public synchronized StoredCrack crack(PlayedWorld world) {
        return read(world).map(profile -> {
            JsonElement crack = profile.get("crack");
            if (crack == null || !crack.isJsonObject()) {
                return StoredCrack.NONE;
            }
            JsonObject json = crack.getAsJsonObject();
            boolean collecting = json.has("collecting") && json.get("collecting").isJsonPrimitive() && json.get("collecting").getAsBoolean();
            List<StructureObservation> observations = new ArrayList<>();
            if (json.get("observations") instanceof JsonArray array) {
                for (JsonElement element : array) {
                    observation(element).ifPresent(observations::add);
                }
            }
            return new StoredCrack(List.copyOf(observations), collecting, pillars(json.get("pillars")));
        }).orElse(StoredCrack.NONE);
    }

    /** Remembers the Crack of {@code world}, keeping the rest of its profile (unknown crack fields included). */
    public synchronized void saveCrack(PlayedWorld world, StoredCrack crack) {
        JsonObject profile = read(world).orElseGet(JsonObject::new);
        JsonObject json = profile.get("crack") instanceof JsonObject existing ? existing : new JsonObject();
        json.remove("paused");
        json.addProperty("collecting", crack.collecting());
        JsonArray observations = new JsonArray();
        for (StructureObservation observation : crack.observations()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("kind", observation.kind().name().toLowerCase(Locale.ROOT));
            entry.addProperty("chunkX", observation.chunkX());
            entry.addProperty("chunkZ", observation.chunkZ());
            observations.add(entry);
        }
        json.add("observations", observations);
        crack.pillars().ifPresentOrElse(pillars -> {
            JsonArray heights = new JsonArray();
            pillars.heights().forEach(heights::add);
            json.add("pillars", heights);
        }, () -> {
            // Forgotten (a reset), unless written in a form of a later version, which is kept as it is.
            if (pillars(json.get("pillars")).isPresent()) {
                json.remove("pillars");
            }
        });
        profile.add("crack", json);
        write(world, profile);
    }

    /**
     * The Pins remembered for {@code world}, in the order they were made, each with the Waypoints exported from it
     * (exporter id to handle). Entries this version cannot read (damaged, or written by a later version in another
     * form) are skipped here and kept in the file by {@link #savePins}.
     */
    public synchronized List<StoredPin> pins(PlayedWorld world) {
        return read(world).map(profile -> {
            List<StoredPin> pins = new ArrayList<>();
            if (profile.get("pins") instanceof JsonArray array) {
                for (JsonElement element : array) {
                    pin(element).ifPresent(pins::add);
                }
            }
            return List.copyOf(pins);
        }).orElse(List.of());
    }

    /**
     * Remembers the Pins of {@code world}, keeping the rest of its profile: fields of a Pin this version does not know
     * stay on that Pin, and entries it cannot read stay in the list.
     */
    public synchronized void savePins(PlayedWorld world, List<StoredPin> pins) {
        JsonObject profile = read(world).orElseGet(JsonObject::new);
        Map<String, JsonObject> previous = new HashMap<>();
        List<JsonElement> unreadable = new ArrayList<>();
        if (profile.get("pins") instanceof JsonArray array) {
            for (JsonElement element : array) {
                if (pin(element).isPresent()) {
                    previous.put(element.getAsJsonObject().get("id").getAsString(), element.getAsJsonObject());
                } else {
                    unreadable.add(element);
                }
            }
        }
        JsonArray array = new JsonArray();
        for (StoredPin stored : pins) {
            Pin pin = stored.pin();
            JsonObject json = previous.containsKey(pin.id()) ? previous.get(pin.id()).deepCopy() : new JsonObject();
            json.addProperty("id", pin.id());
            json.addProperty("name", pin.name());
            json.addProperty("colour", String.format(Locale.ROOT, "#%06x", pin.colour()));
            json.addProperty("dimension", pin.dimension().identifier().toString());
            json.addProperty("x", pin.x());
            json.addProperty("y", pin.y());
            json.addProperty("z", pin.z());
            pin.feature().ifPresentOrElse(feature -> {
                JsonObject ref = new JsonObject();
                ref.addProperty("kind", feature.kind());
                ref.addProperty("x", feature.blockX());
                ref.addProperty("z", feature.blockZ());
                json.add("feature", ref);
            }, () -> json.remove("feature"));
            pin.group().ifPresentOrElse(group -> {
                JsonObject ref = new JsonObject();
                ref.addProperty("id", group.id());
                ref.addProperty("name", group.name());
                json.add("group", ref);
            }, () -> json.remove("group"));
            JsonObject waypoints = new JsonObject();
            stored.waypoints().forEach(waypoints::addProperty);
            json.add("waypoints", waypoints);
            array.add(json);
        }
        unreadable.forEach(array::add);
        profile.add("pins", array);
        write(world, profile);
    }

    /**
     * The Features marked Completed in {@code world}, in the order they were marked. Entries this version cannot read
     * (damaged, or in a form of a later version) are skipped here and kept in the file by {@link #saveCompleted}.
     */
    public synchronized List<FeatureMark> completed(PlayedWorld world) {
        return marks(world, "completed");
    }

    /**
     * Remembers the Completed Features of {@code world}, keeping the rest of its profile: fields of an entry this
     * version does not know stay on that entry, and entries it cannot read stay in the list.
     */
    public synchronized void saveCompleted(PlayedWorld world, List<FeatureMark> marks) {
        saveMarks(world, "completed", marks);
    }

    /**
     * The Features the player observed in {@code world} (seen in game), in the order they were seen. Entries this
     * version cannot read are skipped here and kept in the file by {@link #saveObserved}.
     */
    public synchronized List<FeatureMark> observed(PlayedWorld world) {
        return marks(world, "observed");
    }

    /** Remembers the Observed Features of {@code world}, keeping the rest of its profile, as {@link #saveCompleted}. */
    public synchronized void saveObserved(PlayedWorld world, List<FeatureMark> marks) {
        saveMarks(world, "observed", marks);
    }

    private List<FeatureMark> marks(PlayedWorld world, String field) {
        return read(world).map(profile -> {
            List<FeatureMark> marks = new ArrayList<>();
            if (profile.get(field) instanceof JsonArray array) {
                for (JsonElement element : array) {
                    featureMark(element).ifPresent(marks::add);
                }
            }
            return List.copyOf(marks);
        }).orElse(List.of());
    }

    private void saveMarks(PlayedWorld world, String field, List<FeatureMark> marks) {
        JsonObject profile = read(world).orElseGet(JsonObject::new);
        Map<FeatureMark, JsonObject> previous = new HashMap<>();
        List<JsonElement> unreadable = new ArrayList<>();
        if (profile.get(field) instanceof JsonArray array) {
            for (JsonElement element : array) {
                Optional<FeatureMark> mark = featureMark(element);
                if (mark.isPresent()) {
                    previous.put(mark.get(), element.getAsJsonObject());
                } else {
                    unreadable.add(element);
                }
            }
        }
        JsonArray array = new JsonArray();
        for (FeatureMark mark : marks) {
            JsonObject json = previous.containsKey(mark) ? previous.get(mark).deepCopy() : new JsonObject();
            json.addProperty("dimension", mark.dimension().identifier().toString());
            json.addProperty("kind", mark.kind());
            json.addProperty("chunkX", mark.chunkX());
            json.addProperty("chunkZ", mark.chunkZ());
            array.add(json);
        }
        unreadable.forEach(array::add);
        profile.add(field, array);
        write(world, profile);
    }

    /** A Feature mark of this version, or none (a damaged entry, or one in a form of a later version). */
    private static Optional<FeatureMark> featureMark(JsonElement element) {
        try {
            JsonObject json = element.getAsJsonObject();
            return Optional.of(new FeatureMark(ResourceKey.create(Registries.DIMENSION, Identifier.parse(json.get("dimension").getAsString())),
                json.get("kind").getAsString(), json.get("chunkX").getAsInt(), json.get("chunkZ").getAsInt()));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** A Pin of this version, or none (a damaged entry, or one in a form of a later version). */
    private static Optional<StoredPin> pin(JsonElement element) {
        try {
            JsonObject json = element.getAsJsonObject();
            Optional<Pin.FeatureRef> feature = Optional.empty();
            if (json.get("feature") instanceof JsonObject ref) {
                feature = Optional.of(new Pin.FeatureRef(ref.get("kind").getAsString(), ref.get("x").getAsInt(), ref.get("z").getAsInt()));
            }
            Optional<Pin.Group> group = Optional.empty();
            if (json.get("group") instanceof JsonObject ref) {
                group = Optional.of(new Pin.Group(ref.get("id").getAsString(), ref.get("name").getAsString()));
            }
            String colour = json.get("colour").getAsString();
            if (!colour.matches("#[0-9a-fA-F]{6}")) {
                return Optional.empty();
            }
            Pin pin = new Pin(json.get("id").getAsString(), json.get("name").getAsString(), Integer.parseInt(colour.substring(1), 16),
                ResourceKey.create(Registries.DIMENSION, Identifier.parse(json.get("dimension").getAsString())),
                json.get("x").getAsInt(), json.get("y").getAsInt(), json.get("z").getAsInt(), feature, group);
            Map<String, String> waypoints = new LinkedHashMap<>();
            if (json.get("waypoints") instanceof JsonObject exported) {
                exported.entrySet().forEach(entry -> {
                    if (entry.getValue().isJsonPrimitive()) {
                        waypoints.put(entry.getKey(), entry.getValue().getAsString());
                    }
                });
            }
            return Optional.of(new StoredPin(pin, waypoints));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** An Observation of this version, or none (a Feature Kind added later, a damaged entry). */
    private static Optional<StructureObservation> observation(JsonElement element) {
        try {
            JsonObject json = element.getAsJsonObject();
            return Optional.of(new StructureObservation(enumValue(StructureObservation.Kind.class, json.get("kind").getAsString()),
                json.get("chunkX").getAsInt(), json.get("chunkZ").getAsInt()));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** The End's pillars, or none (absent, or a form this version cannot read). */
    private static Optional<PillarObservation> pillars(JsonElement element) {
        if (!(element instanceof JsonArray array)) {
            return Optional.empty();
        }
        try {
            List<Integer> heights = new ArrayList<>();
            array.forEach(height -> heights.add(height.getAsInt()));
            return Optional.of(new PillarObservation(heights));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private Optional<JsonObject> read(PlayedWorld world) {
        Path file = file(world);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            JsonElement json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            return json.isJsonObject() ? Optional.of(json.getAsJsonObject()) : Optional.empty();
        } catch (IOException | JsonParseException e) {
            Constants.LOG.warn("Ignoring unreadable Seed Profile {}", file, e);
            return Optional.empty();
        }
    }

    private void write(PlayedWorld world, JsonObject profile) {
        Path file = file(world);
        // Keep a newer format number: this version only rewrites the fields it knows and keeps the others.
        int format = profile.has("format") && profile.get("format").isJsonPrimitive()
            ? Math.max(FORMAT, profile.get("format").getAsInt()) : FORMAT;
        JsonObject ordered = new JsonObject();
        ordered.addProperty("format", format);
        JsonObject key = new JsonObject();
        key.addProperty("kind", world.kind().name().toLowerCase(Locale.ROOT));
        key.addProperty("id", world.id());
        ordered.add("world", key);
        profile.entrySet().stream()
            .filter(entry -> !entry.getKey().equals("format") && !entry.getKey().equals("world"))
            .forEach(entry -> ordered.add(entry.getKey(), entry.getValue()));
        try {
            Files.createDirectories(directory);
            Path temporary = Files.createTempFile(directory, file.getFileName().toString(), ".tmp");
            try {
                Files.writeString(temporary, GSON.toJson(ordered), StandardCharsets.UTF_8);
                try {
                    Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            Constants.LOG.error("Could not save Seed Profile {}", file, e);
        }
    }

    /** A readable, collision-free file name: the sanitised key plus a short hash of the exact key. */
    Path file(PlayedWorld world) {
        String kind = world.kind().name().toLowerCase(Locale.ROOT);
        String readable = world.id().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_");
        if (readable.length() > 48) {
            readable = readable.substring(0, 48);
        }
        return directory.resolve(kind + "-" + readable + "-" + shortHash(kind + ":" + world.id()) + ".json");
    }

    private static String shortHash(String key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 4);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String name) {
        return Enum.valueOf(type, name.toUpperCase(Locale.ROOT));
    }

    /**
     * A Crack as remembered in a Seed Profile: its structure Observations, in the order they were made, and the End's
     * pillars if they were seen, and whether the player has it collecting (ticket 25: off until started).
     */
    public record StoredCrack(List<StructureObservation> observations, boolean collecting, Optional<PillarObservation> pillars) {
        public static final StoredCrack NONE = new StoredCrack(List.of(), false);

        public StoredCrack {
            observations = List.copyOf(observations);
        }

        /** Without the End's pillars. */
        public StoredCrack(List<StructureObservation> observations, boolean collecting) {
            this(observations, collecting, Optional.empty());
        }
    }

    /** A Pin as remembered in a Seed Profile, with the Waypoints exported from it: exporter id to the exporter's handle. */
    public record StoredPin(Pin pin, Map<String, String> waypoints) {
        public StoredPin {
            waypoints = Collections.unmodifiableMap(new LinkedHashMap<>(waypoints));
        }
    }

    /**
     * A Feature marked Completed or Observed, as remembered in a Seed Profile: its dimension, its Feature Kind's id
     * (text, so a kind of a later version survives) and its start chunk, which the estimated and the checked Feature
     * share.
     */
    public record FeatureMark(ResourceKey<Level> dimension, String kind, int chunkX, int chunkZ) {
        public FeatureMark {
            Objects.requireNonNull(dimension);
            Objects.requireNonNull(kind);
        }

        /** The mark of {@code feature}. */
        public static FeatureMark of(Feature feature) {
            return new FeatureMark(feature.kind().dimension(), feature.kind().id(), feature.chunkX(), feature.chunkZ());
        }
    }

    /** A World Seed as remembered in a Seed Profile. */
    public record StoredSeed(long worldSeed, SeedSource source, SeedState state) {
    }
}
