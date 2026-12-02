package dev.zeffut.seedatlas.seed;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.zeffut.seedatlas.Constants;
import dev.zeffut.seedatlas.crack.PillarObservation;
import dev.zeffut.seedatlas.crack.StructureObservation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The Seed Profiles of every played world: one JSON file per world in the given directory (the game's
 * {@code config/seedatlas/profiles}). Only local files, never the network.
 *
 * <p>Format (versioned by {@code "format"}): {@code {"format": 2, "world": {"kind": "server", "id": "host:port"},
 * "seed": {"worldSeed": "-123", "source": "manual", "state": "confirmed"},
 * "crack": {"paused": false, "observations": [{"kind": "desert_pyramid", "chunkX": 12, "chunkZ": -40}],
 * "pillars": [85, 76, 103, 97, 79, 88, 100, 82, 91, 94]}}}. The World
 * Seed is a string so that tools reading the file with doubles do not round it. Format 2 added the optional
 * {@code "crack"} object (the Crack's structure Observations, so a Crack spans sessions); a format 1 file simply has
 * none. {@code "pillars"} (the End's pillar heights, spike by spike) is optional too, and skipped if this version cannot
 * read it. Fields this version does not know (Pins and Completed Features later, Feature Kinds of later Cracks) are
 * kept or skipped, never an error: they are kept as they are when the file is rewritten. Writes go to a temporary
 * file then replace the profile atomically.
 */
public final class SeedProfiles {

    public static final int FORMAT = 2;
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

    /** The Crack remembered for {@code world}: its structure Observations and whether the player paused it. */
    public synchronized StoredCrack crack(PlayedWorld world) {
        return read(world).map(profile -> {
            JsonElement crack = profile.get("crack");
            if (crack == null || !crack.isJsonObject()) {
                return StoredCrack.NONE;
            }
            JsonObject json = crack.getAsJsonObject();
            boolean paused = json.has("paused") && json.get("paused").isJsonPrimitive() && json.get("paused").getAsBoolean();
            List<StructureObservation> observations = new ArrayList<>();
            if (json.get("observations") instanceof JsonArray array) {
                for (JsonElement element : array) {
                    observation(element).ifPresent(observations::add);
                }
            }
            return new StoredCrack(List.copyOf(observations), paused, pillars(json.get("pillars")));
        }).orElse(StoredCrack.NONE);
    }

    /** Remembers the Crack of {@code world}, keeping the rest of its profile (unknown crack fields included). */
    public synchronized void saveCrack(PlayedWorld world, StoredCrack crack) {
        JsonObject profile = read(world).orElseGet(JsonObject::new);
        JsonObject json = profile.get("crack") instanceof JsonObject existing ? existing : new JsonObject();
        json.addProperty("paused", crack.paused());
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
     * pillars if they were seen.
     */
    public record StoredCrack(List<StructureObservation> observations, boolean paused, Optional<PillarObservation> pillars) {
        public static final StoredCrack NONE = new StoredCrack(List.of(), false);

        public StoredCrack {
            observations = List.copyOf(observations);
        }

        /** Without the End's pillars. */
        public StoredCrack(List<StructureObservation> observations, boolean paused) {
            this(observations, paused, Optional.empty());
        }
    }

    /** A World Seed as remembered in a Seed Profile. */
    public record StoredSeed(long worldSeed, SeedSource source, SeedState state) {
    }
}
