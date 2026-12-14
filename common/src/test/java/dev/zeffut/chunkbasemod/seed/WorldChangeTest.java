package dev.zeffut.chunkbasemod.seed;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.crack.CrackState;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.map.ObservedFeatures;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.Pins;
import dev.zeffut.chunkbasemod.pin.WaypointExport;
import dev.zeffut.chunkbasemod.pin.WaypointExporter;
import dev.zeffut.chunkbasemod.world.VanillaDimensions;
import dev.zeffut.chunkbasemod.world.VanillaWorldgen;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A server whose world changed (ticket 39), through the public facades a session opens at join (Seed Resolution, the
 * Crack, the Observed Features, the Pins) and {@link WorldChange}: the former world set aside when the Hashed Seed
 * changed and the remembered seed is rejected for it, put back by Undo; nothing set aside on a spoofed or unstable
 * Hashed Seed; the Crack never mixing worlds, and "keep only this world's structures" after a failure; a profile from
 * before ticket 39 read and migrated. Observations are vanilla 26.3's own start chunks for a World Seed.
 */
class WorldChangeTest {

    private static final long OLD_SEED = -4530634556500121041L;
    private static final long NEW_SEED = 8675309L;
    private static final long OLD_HASH = BiomeManager.obfuscateSeed(OLD_SEED);
    private static final long NEW_HASH = BiomeManager.obfuscateSeed(NEW_SEED);
    private static final PlayedWorld SERVER = PlayedWorld.server("valya.example.net");
    private static final Duration TIMEOUT = Duration.ofMinutes(2);

    @TempDir
    Path dir;

    private final List<List<Long>> proposed = new CopyOnWriteArrayList<>();
    private final List<Session> sessions = new ArrayList<>();
    private final FakeMapMod mapMod = new FakeMapMod();

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void closeSessions() {
        sessions.forEach(session -> session.crack.close());
    }

    /** What the game opens at join on {@link #SERVER}, the server sending {@code hashedSeed}; writes inline. */
    private record Session(SeedProfiles profiles, SeedResolution resolution, CrackSession crack, ObservedFeatures observed, Pins pins,
                           WorldChange change) {
    }

    private Session join(long hashedSeed) {
        SeedProfiles profiles = new SeedProfiles(dir);
        SeedResolution resolution = SeedResolution.start(SERVER, profiles, Runnable::run);
        resolution.hashedSeed(hashedSeed);
        CrackSession crack = CrackSession.open(SERVER, profiles, proposed::add, Runnable::run,
            Math.max(1, Runtime.getRuntime().availableProcessors() / 2), resolution.biomeCheck());
        crack.hashedSeed(hashedSeed);
        crack.activate(true);
        WaypointExport export = new WaypointExport(() -> Settings.DEFAULTS);
        export.register(mapMod);
        Pins pins = Pins.open(SERVER, profiles, export);
        ObservedFeatures observed = ObservedFeatures.open(SERVER, profiles, Runnable::run);
        Session session = new Session(profiles, resolution, crack, observed, pins, WorldChange.open(profiles, resolution, crack, observed, pins));
        sessions.add(session);
        return session;
    }

    /** A first session in the old world: structures recorded and seen, a Pin, the seed confirmed and remembered. */
    private Session playTheOldWorld() {
        Session old = join(OLD_HASH);
        assertEquals(Optional.empty(), old.change.check());
        old.crack.start();
        for (StructureObservation observation : placements(OLD_SEED, 1)) {
            old.crack.observe(observation);
            old.observed.observe(observation, OptionalLong.of(OLD_HASH));
        }
        old.pins.create("Old village", VanillaDimensions.OVERWORLD, 100, 64, 200, Optional.empty());
        old.resolution.propose(SeedSource.CRACK, List.of(OLD_SEED));
        assertEquals(SeedState.CONFIRMED, old.resolution.status().state());
        old.crack.close();
        return old;
    }

    @Test
    void whenTheServersWorldChangedTheFormerWorldIsSetAsideAndTheCrackStartsClean() throws InterruptedException {
        playTheOldWorld();
        int oldStructures = new SeedProfiles(dir).crack(SERVER).observations().size();

        Session reset = join(NEW_HASH);
        assertEquals(SeedState.REJECTED, reset.resolution.status().state());
        assertEquals(Optional.of(SeedStatus.Reason.HASHED_SEED_MISMATCH), reset.resolution.status().reason());
        Optional<WorldChange.Outcome> outcome = reset.change.check();

        assertEquals(Optional.of(new WorldChange.Outcome(SeedProfiles.SetAsideWorld.Reason.WORLD_CHANGED, oldStructures, oldStructures, 1, true)),
            outcome);
        assertEquals(outcome, reset.change.notice());
        assertEquals(Optional.empty(), reset.change.check(), "decided once per session");
        assertEquals(List.of(), reset.crack.observations());
        assertEquals(List.of(), reset.profiles.crack(SERVER).observations());
        assertTrue(reset.crack.status().collecting(), "the collection goes on, in the new world");
        assertEquals(List.of(), reset.observed.all());
        assertEquals(List.of(), reset.profiles.observed(SERVER));
        assertEquals(List.of(), reset.pins.all());
        assertEquals(Map.of(), mapMod.waypoints, "the old world's Waypoints are not shown in the new one");
        assertEquals(Optional.empty(), reset.profiles.seed(SERVER));
        assertEquals(SeedState.UNKNOWN, reset.resolution.status().state());
        assertEquals(List.of(NEW_HASH), reset.profiles.fingerprint(SERVER).hashedSeeds());
        assertTrue(reset.profiles.fingerprint(SERVER).reliable());
        SeedProfiles.SetAsideWorld setAside = reset.profiles.setAside(SERVER).getFirst();
        assertEquals(OptionalLong.of(OLD_HASH), setAside.fingerprint());
        assertEquals(Optional.of(OLD_SEED), setAside.seed().map(SeedProfiles.StoredSeed::worldSeed));
        assertEquals(oldStructures, setAside.crack().observations().size(), "kept, not deleted");
        assertEquals("Old village", setAside.pins().getFirst().name());

        placements(NEW_SEED, 3).forEach(reset.crack::observe);
        reset.crack.compute();
        await(reset.crack, () -> state(reset.crack) == CrackState.FOUND || state(reset.crack) == CrackState.FAILED);
        assertEquals(CrackState.FOUND, state(reset.crack));
        assertEquals(List.of(List.of(NEW_SEED)), proposed);
    }

    @Test
    void undoPutsTheFormerWorldBackAndStopsTrustingTheHashedSeed() {
        Session old = playTheOldWorld();
        List<StructureObservation> oldStructures = old.profiles.crack(SERVER).observations();
        Session reset = join(NEW_HASH);
        reset.change.check();
        StructureObservation seenSince = placements(NEW_SEED, 1).getFirst();
        reset.crack.observe(seenSince);

        Optional<WorldChange.Outcome> undone = reset.change.undo();

        assertTrue(undone.isPresent());
        assertEquals(Optional.empty(), reset.change.notice());
        assertTrue(reset.crack.observations().containsAll(oldStructures) && reset.crack.observations().contains(seenSince),
            "the old structures back next to those seen since: " + reset.crack.observations());
        assertEquals(oldStructures.size() + 1, reset.profiles.crack(SERVER).observations().size());
        assertEquals(OptionalLong.of(OLD_HASH), reset.crack.fingerprint(oldStructures.getFirst()), "with their fingerprint");
        assertEquals(oldStructures.size(), reset.observed.all().size());
        assertEquals(List.of("Old village"), reset.pins.all().stream().map(Pin::name).toList());
        assertEquals(1, mapMod.waypoints.size(), "its Waypoint made again");
        assertEquals(Optional.of(OLD_SEED), reset.profiles.seed(SERVER).map(SeedProfiles.StoredSeed::worldSeed));
        assertEquals(OptionalLong.of(OLD_SEED), reset.resolution.status().worldSeed(), "the seed is the Seed Candidate again");
        assertFalse(reset.profiles.fingerprint(SERVER).reliable(), "the player says it is the same world");
        assertEquals(reset.crack.observations(), reset.crack.usedObservations(), "the Crack counts every world now");
        assertEquals(List.of(), reset.profiles.setAside(SERVER));
        assertEquals(Optional.empty(), reset.change.undo(), "nothing left to put back");

        Session next = join(OLD_HASH ^ 1);
        assertEquals(Optional.empty(), next.change.check(), "an unreliable Hashed Seed never sets anything aside");
    }

    @Test
    void aProfileFromBeforeTicket39IsReadAndItsObservationsOfAnUnknownWorldLeaveWithTheFormerWorld() throws IOException {
        // As the player's: format 5, a confirmed seed, Observations without fingerprint.
        JsonObject observations = new JsonObject();
        JsonArray list = new JsonArray();
        for (StructureObservation observation : placements(OLD_SEED, 1)) {
            JsonObject entry = new JsonObject();
            entry.addProperty("kind", observation.kind().name().toLowerCase(java.util.Locale.ROOT));
            entry.addProperty("chunkX", observation.chunkX());
            entry.addProperty("chunkZ", observation.chunkZ());
            list.add(entry);
        }
        observations.addProperty("collecting", true);
        observations.add("observations", list);
        JsonObject profile = JsonParser.parseString("""
            {"format": 5, "world": {"kind": "server", "id": "valya.example.net"},
             "seed": {"worldSeed": "%d", "source": "crack", "state": "confirmed"},
             "observed": [{"dimension": "minecraft:overworld", "kind": "desert_pyramid", "chunkX": 1, "chunkZ": 2}]}"""
            .formatted(OLD_SEED)).getAsJsonObject();
        profile.add("crack", observations);
        Path file = new SeedProfiles(dir).file(SERVER);
        Files.createDirectories(dir);
        Files.writeString(file, profile.toString());

        Session first = join(NEW_HASH);
        assertEquals(list.size(), first.crack.usedObservations().size(), "Observations of an unknown world count until a change is seen");
        assertEquals(OptionalLong.empty(), first.crack.fingerprint(first.crack.observations().getFirst()));
        Optional<WorldChange.Outcome> outcome = first.change.check();

        assertEquals(Optional.of(new WorldChange.Outcome(SeedProfiles.SetAsideWorld.Reason.WORLD_CHANGED, list.size(), 1, 0, true)), outcome);
        assertEquals(List.of(), first.crack.observations());
        assertEquals(OptionalLong.of(OLD_HASH), first.profiles.setAside(SERVER).getFirst().fingerprint(),
            "the former fingerprint is the remembered seed's Hashed Seed");
        JsonObject migrated = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals(SeedProfiles.FORMAT, migrated.get("format").getAsInt());
        assertEquals(List.of(NEW_HASH), first.profiles.fingerprint(SERVER).hashedSeeds());
    }

    @Test
    void aHashedSeedThatChangesAtEveryConnectionNeverSetsAnythingAsideAndStopsCountingAsAFingerprint() {
        List<StructureObservation> structures = placements(NEW_SEED, 1);
        for (int connection = 0; connection < 3; connection++) {
            Session session = join(0x5EED_0000L + connection);
            assertEquals(Optional.empty(), session.change.check(), "connection " + connection);
            session.crack.start();
            session.crack.observe(structures.get(connection));
            session.crack.close();
        }

        Session fourth = join(0x5EED_0003L);
        assertEquals(Optional.empty(), fourth.change.check());
        assertFalse(fourth.profiles.fingerprint(SERVER).reliable());
        assertEquals(List.of(), fourth.profiles.setAside(SERVER));
        assertEquals(fourth.crack.observations(), fourth.crack.usedObservations(), "every Observation counts on such a server");
        assertEquals(3, fourth.crack.usedObservations().size());
    }

    @Test
    void aHashedSeedKnownToBeSpoofedNeverSetsAnythingAsideEvenIfTheRememberedSeedIsRejected() {
        playTheOldWorld();
        SeedProfiles profiles = new SeedProfiles(dir);
        profiles.saveFingerprint(SERVER, new SeedProfiles.WorldFingerprint(List.of(OLD_HASH), true));

        Session spoofed = join(NEW_HASH);
        assertEquals(SeedState.REJECTED, spoofed.resolution.status().state());

        assertEquals(Optional.empty(), spoofed.change.check());
        assertEquals(List.of(), spoofed.profiles.setAside(SERVER));
        assertFalse(spoofed.crack.observations().isEmpty());
        assertEquals(1, spoofed.pins.all().size());
        assertTrue(spoofed.profiles.seed(SERVER).isPresent());
    }

    @Test
    void aNewHashedSeedWithoutARememberedSeedSetsNothingAsideButTheCrackNeverMixesTheWorlds() throws InterruptedException {
        Session before = join(OLD_HASH);
        before.change.check();
        before.crack.start();
        placements(OLD_SEED, 3).forEach(before.crack::observe);
        before.crack.close();

        Session after = join(NEW_HASH);
        assertEquals(Optional.empty(), after.change.check(), "no remembered seed to prove the world changed");
        assertEquals(List.of(OLD_HASH, NEW_HASH), after.profiles.fingerprint(SERVER).hashedSeeds());
        assertTrue(after.profiles.fingerprint(SERVER).reliable());
        assertEquals(List.of(), after.crack.usedObservations(), "the other world's structures are kept but not counted");
        assertFalse(after.crack.observations().isEmpty());

        List<StructureObservation> fresh = placements(NEW_SEED, 3);
        fresh.forEach(after.crack::observe);
        assertTrue(after.crack.spansWorlds());
        assertEquals(fresh, after.crack.usedObservations());
        after.crack.compute();
        await(after.crack, () -> state(after.crack) == CrackState.FOUND || state(after.crack) == CrackState.FAILED);
        assertEquals(CrackState.FOUND, state(after.crack));
        assertEquals(List.of(List.of(NEW_SEED)), proposed);
    }

    @Test
    void afterAFailedCrackMixingWorldsKeepingOnlyThisWorldsStructuresLetsItFindTheSeedAndUndoPutsThemBack() throws InterruptedException {
        // Structures of an unknown world (before ticket 39), then the current world's: the Crack counts both and fails.
        SeedProfiles profiles = new SeedProfiles(dir);
        List<StructureObservation> unknown = placements(OLD_SEED, 1);
        profiles.saveCrack(SERVER, new SeedProfiles.StoredCrack(unknown, true));
        Session session = join(NEW_HASH);
        session.change.check();
        List<StructureObservation> fresh = placements(NEW_SEED, 3);
        fresh.forEach(session.crack::observe);
        fresh.forEach(observation -> session.observed.observe(observation, OptionalLong.of(NEW_HASH)));
        session.observed.observe(unknown.getFirst());
        assertTrue(session.crack.spansWorlds());
        session.crack.compute();
        await(session.crack, () -> state(session.crack) == CrackState.FAILED || state(session.crack) == CrackState.FOUND);
        assertEquals(CrackState.FAILED, state(session.crack));

        Optional<WorldChange.Outcome> kept = session.change.keepOnlyThisWorld();

        assertEquals(Optional.of(new WorldChange.Outcome(SeedProfiles.SetAsideWorld.Reason.OTHER_WORLDS, unknown.size(), 1, 0, false)), kept);
        assertEquals(fresh, session.crack.observations());
        assertFalse(session.crack.spansWorlds());
        assertEquals(fresh.size(), session.observed.all().size());
        assertFalse(session.crack.status().computing(), "the failed computation ends; the player cracks again");
        session.crack.compute();
        await(session.crack, () -> state(session.crack) == CrackState.FOUND || state(session.crack) == CrackState.FAILED);
        assertEquals(CrackState.FOUND, state(session.crack));
        assertEquals(List.of(List.of(NEW_SEED)), proposed);

        assertTrue(session.change.undo().isPresent());
        assertEquals(unknown.size() + fresh.size(), session.crack.observations().size());
        assertTrue(session.profiles.fingerprint(SERVER).reliable(), "keeping this world's structures is not a world change");
    }

    @Test
    void keepingOnlyThisWorldsStructuresDoesNothingWhenThereAreNoOthers() {
        Session session = join(NEW_HASH);
        session.change.check();
        session.crack.start();
        placements(NEW_SEED, 1).forEach(session.crack::observe);

        assertEquals(Optional.empty(), session.change.keepOnlyThisWorld());
        assertEquals(List.of(), session.profiles.setAside(SERVER));
        assertFalse(session.change.canUndo());
    }

    private static List<StructureObservation> placements(long worldSeed, int perKind) {
        List<StructureObservation> observations = new ArrayList<>();
        for (StructureObservation.Kind kind : StructureObservation.Kind.values()) {
            if (kind.lifting()) {
                observations.addAll(vanillaPlacements(worldSeed, kind, perKind));
            }
        }
        return observations;
    }

    /** Vanilla's start chunks of {@code kind} in scattered regions, as the Crack's tests take them. */
    private static List<StructureObservation> vanillaPlacements(long worldSeed, StructureObservation.Kind kind, int regions) {
        var set = switch (kind) {
            case DESERT_PYRAMID -> BuiltinStructureSets.DESERT_PYRAMIDS;
            case JUNGLE_PYRAMID -> BuiltinStructureSets.JUNGLE_TEMPLES;
            case SWAMP_HUT -> BuiltinStructureSets.SWAMP_HUTS;
            case IGLOO -> BuiltinStructureSets.IGLOOS;
            case SHIPWRECK -> BuiltinStructureSets.SHIPWRECKS;
            default -> throw new IllegalArgumentException(kind.toString());
        };
        RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement) VanillaWorldgen.registries()
            .lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(set).value().placement();
        List<StructureObservation> observations = new ArrayList<>();
        java.util.Random random = new java.util.Random(worldSeed * 31 + kind.ordinal());
        while (observations.size() < regions) {
            ChunkPos chunk = placement.getPotentialStructureChunk(worldSeed, (random.nextInt(60) - 30) * placement.spacing(),
                (random.nextInt(60) - 30) * placement.spacing());
            if (placement.applyAdditionalChunkRestrictions(chunk.x(), chunk.z(), worldSeed)) {
                observations.add(new StructureObservation(kind, chunk.x(), chunk.z()));
            }
        }
        return observations;
    }

    private static void await(CrackSession session, BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("timed out at " + session.status());
            }
            Thread.sleep(20);
        }
    }

    private static CrackState state(CrackSession session) {
        return session.status().progress().state();
    }

    /** A Map Mod in memory: its Waypoints by handle. */
    private static final class FakeMapMod implements WaypointExporter {
        final Map<String, String> waypoints = new LinkedHashMap<>();
        int next;

        @Override
        public String id() {
            return "fake";
        }

        @Override
        public String displayName() {
            return "Fake";
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public String create(PlayedWorld world, Pin pin) {
            String handle = "fake-" + next++;
            waypoints.put(handle, pin.name());
            return handle;
        }

        @Override
        public String update(PlayedWorld world, Pin pin, String handle) {
            waypoints.put(handle, pin.name());
            return handle;
        }

        @Override
        public void delete(PlayedWorld world, Pin pin, String handle) {
            waypoints.remove(handle);
        }
    }
}
