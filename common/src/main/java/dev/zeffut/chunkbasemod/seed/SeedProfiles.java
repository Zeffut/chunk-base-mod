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
import java.util.OptionalLong;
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
 * {@code "completed"} and kept the same way; a profile of format 1 to 4 simply has none. Format 6 (ticket 39) added the
 * World Fingerprint: an optional {@code "fingerprint"} (the Hashed Seed, as a string) on each Crack Observation, on each
 * Observed Feature and next to the pillars ({@code "pillarsFingerprint"}), the world they were seen in; the top-level
 * {@code "fingerprint"} object, {@code {"hashedSeeds": ["-123", "456"], "unreliable": false}}, the Hashed Seeds this
 * server sent since its world last changed; and the {@code "setAside"} list, the Set-Aside Worlds, latest last:
 * {@code {"reason": "world_changed", "fingerprint": "-123", "seed": {...}, "observations": [...], "pillars": [...],
 * "pillarsFingerprint": "-123", "observed": [...], "pins": [...]}} (each part optional, entries of the same forms as
 * above). A profile of format 1 to 5 has none of these: its Observations are of an unknown world.
 * Fields this version does not know (Feature Kinds of later Cracks...) are
 * kept or skipped, never an error: they are kept as they are when the file is rewritten. Writes go to a temporary
 * file then replace the profile atomically.
 */
public final class SeedProfiles {

    public static final int FORMAT = 6;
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
        profile.add("seed", seedJson(seed));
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
            return readCrack(json, collecting);
        }).orElse(StoredCrack.NONE);
    }

    /** The Observations, their fingerprints and the pillars of a {@code "crack"} object or a Set-Aside World. */
    private static StoredCrack readCrack(JsonObject json, boolean collecting) {
        List<StructureObservation> observations = new ArrayList<>();
        Map<StructureObservation, Long> fingerprints = new HashMap<>();
        if (json.get("observations") instanceof JsonArray array) {
            for (JsonElement element : array) {
                observation(element).ifPresent(observation -> {
                    observations.add(observation);
                    fingerprint(element.getAsJsonObject().get("fingerprint")).ifPresent(f -> fingerprints.put(observation, f));
                });
            }
        }
        return new StoredCrack(observations, collecting, pillars(json.get("pillars")), fingerprints,
            fingerprint(json.get("pillarsFingerprint")));
    }

    /** Writes the Observations, their fingerprints and the pillars of {@code crack} into {@code json}. */
    private static void writeCrack(JsonObject json, StoredCrack crack) {
        JsonArray observations = new JsonArray();
        for (StructureObservation observation : crack.observations()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("kind", observation.kind().name().toLowerCase(Locale.ROOT));
            entry.addProperty("chunkX", observation.chunkX());
            entry.addProperty("chunkZ", observation.chunkZ());
            Long fingerprint = crack.fingerprints().get(observation);
            if (fingerprint != null) {
                entry.addProperty("fingerprint", Long.toString(fingerprint));
            }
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
        if (crack.pillars().isPresent() && crack.pillarsFingerprint().isPresent()) {
            json.addProperty("pillarsFingerprint", Long.toString(crack.pillarsFingerprint().getAsLong()));
        } else {
            json.remove("pillarsFingerprint");
        }
    }

    /** A fingerprint (a Hashed Seed written as a string), or none (absent, or unreadable). */
    private static OptionalLong fingerprint(JsonElement element) {
        try {
            return element != null && element.isJsonPrimitive() ? OptionalLong.of(Long.parseLong(element.getAsString())) : OptionalLong.empty();
        } catch (NumberFormatException e) {
            return OptionalLong.empty();
        }
    }

    /** Remembers the Crack of {@code world}, keeping the rest of its profile (unknown crack fields included). */
    public synchronized void saveCrack(PlayedWorld world, StoredCrack crack) {
        JsonObject profile = read(world).orElseGet(JsonObject::new);
        JsonObject json = profile.get("crack") instanceof JsonObject existing ? existing : new JsonObject();
        json.remove("paused");
        json.addProperty("collecting", crack.collecting());
        writeCrack(json, crack);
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
            array.add(pinJson(stored, previous.containsKey(stored.pin().id()) ? previous.get(stored.pin().id()).deepCopy() : new JsonObject()));
        }
        unreadable.forEach(array::add);
        profile.add("pins", array);
        write(world, profile);
    }

    /** {@code stored} written into {@code json} (a new object, or the Pin's previous entry, whose other fields stay). */
    private static JsonObject pinJson(StoredPin stored, JsonObject json) {
        Pin pin = stored.pin();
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
        return json;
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
        saveObserved(world, marks, Map.of());
    }

    /**
     * Remembers the Observed Features of {@code world} as {@link #saveObserved(PlayedWorld, List)}, each of
     * {@code fingerprints} with the World Fingerprint it was seen in (the others keep the one they had, if any).
     */
    public synchronized void saveObserved(PlayedWorld world, List<FeatureMark> marks, Map<FeatureMark, Long> fingerprints) {
        saveMarks(world, "observed", marks, fingerprints);
    }

    /** The World Fingerprint each Observed Feature of {@code world} was seen in, for those that have one. */
    public synchronized Map<FeatureMark, Long> observedFingerprints(PlayedWorld world) {
        return read(world).map(profile -> markFingerprints(profile.get("observed"))).orElse(Map.of());
    }

    private static Map<FeatureMark, Long> markFingerprints(JsonElement marks) {
        Map<FeatureMark, Long> fingerprints = new HashMap<>();
        if (marks instanceof JsonArray array) {
            for (JsonElement element : array) {
                featureMark(element).ifPresent(mark ->
                    fingerprint(element.getAsJsonObject().get("fingerprint")).ifPresent(f -> fingerprints.put(mark, f)));
            }
        }
        return Map.copyOf(fingerprints);
    }

    private static List<FeatureMark> readMarks(JsonElement marks) {
        List<FeatureMark> read = new ArrayList<>();
        if (marks instanceof JsonArray array) {
            for (JsonElement element : array) {
                featureMark(element).ifPresent(read::add);
            }
        }
        return List.copyOf(read);
    }

    private static JsonObject markJson(FeatureMark mark) {
        JsonObject json = new JsonObject();
        json.addProperty("dimension", mark.dimension().identifier().toString());
        json.addProperty("kind", mark.kind());
        json.addProperty("chunkX", mark.chunkX());
        json.addProperty("chunkZ", mark.chunkZ());
        return json;
    }

    private List<FeatureMark> marks(PlayedWorld world, String field) {
        return read(world).map(profile -> readMarks(profile.get(field))).orElse(List.of());
    }

    private void saveMarks(PlayedWorld world, String field, List<FeatureMark> marks) {
        saveMarks(world, field, marks, Map.of());
    }

    private void saveMarks(PlayedWorld world, String field, List<FeatureMark> marks, Map<FeatureMark, Long> fingerprints) {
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
            Long fingerprint = fingerprints.get(mark);
            if (fingerprint != null) {
                json.addProperty("fingerprint", Long.toString(fingerprint));
            }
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

    /** What {@code world}'s server told of its world: {@link WorldFingerprint#NONE} in a profile before ticket 39. */
    public synchronized WorldFingerprint fingerprint(PlayedWorld world) {
        return read(world).map(profile -> {
            if (!(profile.get("fingerprint") instanceof JsonObject json)) {
                return WorldFingerprint.NONE;
            }
            List<Long> hashedSeeds = new ArrayList<>();
            if (json.get("hashedSeeds") instanceof JsonArray array) {
                array.forEach(element -> fingerprint(element).ifPresent(hashedSeeds::add));
            }
            boolean unreliable = json.get("unreliable") instanceof JsonElement flag && flag.isJsonPrimitive() && flag.getAsBoolean();
            return new WorldFingerprint(hashedSeeds, unreliable);
        }).orElse(WorldFingerprint.NONE);
    }

    /** Remembers what {@code world}'s server told of its world, keeping the rest of its profile. */
    public synchronized void saveFingerprint(PlayedWorld world, WorldFingerprint fingerprint) {
        JsonObject profile = read(world).orElseGet(JsonObject::new);
        JsonObject json = profile.get("fingerprint") instanceof JsonObject existing ? existing : new JsonObject();
        JsonArray hashedSeeds = new JsonArray();
        fingerprint.hashedSeeds().forEach(hashedSeed -> hashedSeeds.add(Long.toString(hashedSeed)));
        json.add("hashedSeeds", hashedSeeds);
        json.addProperty("unreliable", fingerprint.unreliable());
        profile.add("fingerprint", json);
        write(world, profile);
    }

    /** The Set-Aside Worlds of {@code world}, the latest last (entries this version cannot read are skipped). */
    public synchronized List<SetAsideWorld> setAside(PlayedWorld world) {
        return read(world).map(profile -> {
            List<SetAsideWorld> worlds = new ArrayList<>();
            if (profile.get("setAside") instanceof JsonArray array) {
                array.forEach(element -> setAsideWorld(element).ifPresent(worlds::add));
            }
            return List.copyOf(worlds);
        }).orElse(List.of());
    }

    /** Keeps {@code setAside} as the latest Set-Aside World of {@code world}, keeping the rest of its profile. */
    public synchronized void addSetAside(PlayedWorld world, SetAsideWorld setAside) {
        JsonObject profile = read(world).orElseGet(JsonObject::new);
        JsonArray array = profile.get("setAside") instanceof JsonArray existing ? existing : new JsonArray();
        JsonObject json = new JsonObject();
        json.addProperty("reason", setAside.reason().name().toLowerCase(Locale.ROOT));
        setAside.fingerprint().ifPresent(fingerprint -> json.addProperty("fingerprint", Long.toString(fingerprint)));
        setAside.seed().ifPresent(seed -> json.add("seed", seedJson(seed)));
        writeCrack(json, setAside.crack());
        JsonArray observed = new JsonArray();
        for (FeatureMark mark : setAside.observed()) {
            JsonObject entry = markJson(mark);
            Long fingerprint = setAside.observedFingerprints().get(mark);
            if (fingerprint != null) {
                entry.addProperty("fingerprint", Long.toString(fingerprint));
            }
            observed.add(entry);
        }
        json.add("observed", observed);
        JsonArray pins = new JsonArray();
        setAside.pins().forEach(pin -> pins.add(pinJson(new StoredPin(pin, Map.of()), new JsonObject())));
        json.add("pins", pins);
        array.add(json);
        profile.add("setAside", array);
        write(world, profile);
    }

    /**
     * Takes the latest Set-Aside World of {@code world} out of its profile (to put it back) and returns it; none if
     * there is none this version can read (an unreadable latest entry stays).
     */
    public synchronized Optional<SetAsideWorld> takeLastSetAside(PlayedWorld world) {
        Optional<JsonObject> profile = read(world);
        if (profile.isEmpty() || !(profile.get().get("setAside") instanceof JsonArray array) || array.isEmpty()) {
            return Optional.empty();
        }
        Optional<SetAsideWorld> last = setAsideWorld(array.get(array.size() - 1));
        if (last.isPresent()) {
            array.remove(array.size() - 1);
            write(world, profile.get());
        }
        return last;
    }

    private static Optional<SetAsideWorld> setAsideWorld(JsonElement element) {
        try {
            JsonObject json = element.getAsJsonObject();
            SetAsideWorld.Reason reason = enumValue(SetAsideWorld.Reason.class, json.get("reason").getAsString());
            Optional<StoredSeed> seed = json.get("seed") instanceof JsonObject stored ? storedSeed(stored) : Optional.empty();
            List<Pin> pins = new ArrayList<>();
            if (json.get("pins") instanceof JsonArray array) {
                array.forEach(entry -> pin(entry).ifPresent(stored -> pins.add(stored.pin())));
            }
            return Optional.of(new SetAsideWorld(reason, fingerprint(json.get("fingerprint")), seed, readCrack(json, false),
                readMarks(json.get("observed")), markFingerprints(json.get("observed")), pins));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static Optional<StoredSeed> storedSeed(JsonObject seed) {
        try {
            return Optional.of(new StoredSeed(Long.parseLong(seed.get("worldSeed").getAsString()),
                enumValue(SeedSource.class, seed.get("source").getAsString()),
                enumValue(SeedState.class, seed.get("state").getAsString())));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static JsonObject seedJson(StoredSeed seed) {
        JsonObject json = new JsonObject();
        json.addProperty("worldSeed", Long.toString(seed.worldSeed()));
        json.addProperty("source", seed.source().name().toLowerCase(Locale.ROOT));
        json.addProperty("state", seed.state().name().toLowerCase(Locale.ROOT));
        return json;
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
    public record StoredCrack(List<StructureObservation> observations, boolean collecting, Optional<PillarObservation> pillars,
                              Map<StructureObservation, Long> fingerprints, OptionalLong pillarsFingerprint) {
        public static final StoredCrack NONE = new StoredCrack(List.of(), false);

        /**
         * @param fingerprints       the World Fingerprint each Observation was seen in, for those that have one (ticket
         *                           39); the others are of an unknown world
         * @param pillarsFingerprint the World Fingerprint the pillars were seen in, if known
         */
        public StoredCrack {
            observations = List.copyOf(observations);
            Map<StructureObservation, Long> kept = new HashMap<>(fingerprints);
            kept.keySet().retainAll(observations);
            fingerprints = Map.copyOf(kept);
            if (pillars.isEmpty()) {
                pillarsFingerprint = OptionalLong.empty();
            }
        }

        /** Without fingerprints. */
        public StoredCrack(List<StructureObservation> observations, boolean collecting, Optional<PillarObservation> pillars) {
            this(observations, collecting, pillars, Map.of(), OptionalLong.empty());
        }

        /** Without the End's pillars nor fingerprints. */
        public StoredCrack(List<StructureObservation> observations, boolean collecting) {
            this(observations, collecting, Optional.empty());
        }

        /** True if it holds neither Observations nor pillars. */
        public boolean isEmpty() {
            return observations.isEmpty() && pillars.isEmpty();
        }
    }

    /**
     * What a server told of its world (ticket 39): the Hashed Seeds it sent since its world last changed, in the order
     * they first came, the current one last, and whether the player or Seed Resolution found it unreliable (spoofed).
     * The Hashed Seed is the World Fingerprint while it is {@link #reliable()}: never marked unreliable, and fewer than
     * {@value #UNSTABLE_AFTER} different ones (a server that sends a new one at every connection is not telling worlds
     * apart).
     */
    public record WorldFingerprint(List<Long> hashedSeeds, boolean unreliable) {
        /** Different Hashed Seeds since the world last changed past which the Hashed Seed tells nothing. */
        public static final int UNSTABLE_AFTER = 3;
        public static final WorldFingerprint NONE = new WorldFingerprint(List.of(), false);

        public WorldFingerprint {
            hashedSeeds = List.copyOf(hashedSeeds);
        }

        /** Whether the Hashed Seed tells this server's worlds apart. */
        public boolean reliable() {
            return !unreliable && hashedSeeds.size() < UNSTABLE_AFTER;
        }
    }

    /**
     * A Set-Aside World (ticket 39): what a Seed Profile held of a world the server no longer plays, kept apart (never
     * deleted) so that it can be put back.
     *
     * @param reason      why it was set aside
     * @param fingerprint the World Fingerprint of the world set aside, if known
     * @param seed        its World Seed, if it was remembered
     * @param crack       its Crack Observations and pillars (not collecting)
     * @param observed    its Observed Features, and the fingerprint of those that have one
     * @param pins        its Pins (their Waypoints were deleted from the Map Mods)
     */
    public record SetAsideWorld(Reason reason, OptionalLong fingerprint, Optional<StoredSeed> seed, StoredCrack crack,
                                List<FeatureMark> observed, Map<FeatureMark, Long> observedFingerprints, List<Pin> pins) {

        public enum Reason {
            /** The server's world changed (a reset): everything of the former one. */
            WORLD_CHANGED,
            /** The player kept only the current world's structures: those of the others. */
            OTHER_WORLDS
        }

        public SetAsideWorld {
            observed = List.copyOf(observed);
            Map<FeatureMark, Long> kept = new HashMap<>(observedFingerprints);
            kept.keySet().retainAll(observed);
            observedFingerprints = Map.copyOf(kept);
            pins = List.copyOf(pins);
        }

        /** True if nothing was set aside. */
        public boolean isEmpty() {
            return seed.isEmpty() && crack.isEmpty() && observed.isEmpty() && pins.isEmpty();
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
