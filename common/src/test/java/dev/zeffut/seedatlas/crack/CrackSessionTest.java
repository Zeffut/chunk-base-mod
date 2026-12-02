package dev.zeffut.seedatlas.crack;

import dev.zeffut.seedatlas.seed.PlayedWorld;
import dev.zeffut.seedatlas.seed.SeedProfiles;
import dev.zeffut.seedatlas.world.VanillaWorldgen;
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

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Crack of a played world through its public interface: Observations recorded once and kept in the Seed
 * Profile, a new session (reconnect) resuming from them, pause / resume / reset, recovery from FAILED, and what the
 * player is told (milestones, hint). Observations are vanilla 26.3's own start chunks for a World Seed.
 */
class CrackSessionTest {

    private static final long SEED = -4530634556500121041L;
    private static final long OTHER_SEED = 8675309L;
    private static final PlayedWorld SERVER = PlayedWorld.server("play.example.net:25565");
    private static final Duration TIMEOUT = Duration.ofMinutes(2);

    @TempDir
    Path dir;

    private final List<List<Long>> proposed = new CopyOnWriteArrayList<>();
    private final List<CrackSession> sessions = new ArrayList<>();

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void closeSessions() {
        sessions.forEach(CrackSession::close);
    }

    /** A session as the game opens it at join, active (the World Seed is not confirmed), profile writes inline. */
    private CrackSession open() {
        CrackSession session = CrackSession.open(SERVER, new SeedProfiles(dir), proposed::add, Runnable::run);
        session.activate(true);
        sessions.add(session);
        return session;
    }

    private static List<StructureObservation> vanillaPlacements(long worldSeed, int perKind) {
        Map<StructureObservation.Kind, net.minecraft.resources.ResourceKey<net.minecraft.world.level.levelgen.structure.StructureSet>> sets = Map.of(
            StructureObservation.Kind.DESERT_PYRAMID, BuiltinStructureSets.DESERT_PYRAMIDS,
            StructureObservation.Kind.JUNGLE_PYRAMID, BuiltinStructureSets.JUNGLE_TEMPLES,
            StructureObservation.Kind.SWAMP_HUT, BuiltinStructureSets.SWAMP_HUTS,
            StructureObservation.Kind.IGLOO, BuiltinStructureSets.IGLOOS,
            StructureObservation.Kind.SHIPWRECK, BuiltinStructureSets.SHIPWRECKS);
        List<StructureObservation> observations = new ArrayList<>();
        for (StructureObservation.Kind kind : StructureObservation.Kind.values()) {
            var placement = (RandomSpreadStructurePlacement) VanillaWorldgen.registries()
                .lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(sets.get(kind)).value().placement();
            for (int region = 0; region < perKind; region++) {
                ChunkPos start = placement.getPotentialStructureChunk(worldSeed, (region * 7 - 9) * placement.spacing(),
                    (region * 5 + 3) * placement.spacing());
                observations.add(new StructureObservation(kind, start.x(), start.z()));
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

    @Test
    void anObservationIsRecordedOnceAndKeptInTheSeedProfile() {
        CrackSession session = open();
        StructureObservation pyramid = new StructureObservation(StructureObservation.Kind.DESERT_PYRAMID, 12, -40);

        assertTrue(session.observe(pyramid));
        assertFalse(session.observe(pyramid));

        assertEquals(1, session.status().progress().observations());
        assertEquals(Map.of(StructureObservation.Kind.DESERT_PYRAMID, 1), session.status().perKind());
        assertEquals(List.of(pyramid), new SeedProfiles(dir).crack(SERVER).observations());
    }

    @Test
    void aNewSessionOnTheSameWorldResumesTheCrackFromTheKeptObservations() throws InterruptedException {
        CrackSession first = open();
        vanillaPlacements(SEED, 3).forEach(first::observe);
        first.close();

        CrackSession second = open();
        assertEquals(15, second.status().progress().observations());
        second.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        await(second, () -> state(second) == CrackState.FOUND || state(second) == CrackState.FAILED);

        assertEquals(CrackState.FOUND, state(second));
        assertEquals(List.of(List.of(SEED)), proposed);
    }

    @Test
    void aPausedCrackComputesAndRecordsNothingAcrossSessionsUntilResumed() throws InterruptedException {
        CrackSession session = open();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        List<StructureObservation> structures = vanillaPlacements(SEED, 3);
        structures.subList(0, 3).forEach(session::observe);

        session.pause();
        assertTrue(session.status().paused());
        assertFalse(session.observe(structures.get(3)));
        session.close();

        CrackSession reconnected = open();
        reconnected.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        assertTrue(reconnected.status().paused(), "the pause is kept in the Seed Profile");
        assertFalse(reconnected.observe(structures.get(3)));
        assertEquals(3, reconnected.status().progress().observations());

        reconnected.resume();
        assertFalse(reconnected.status().paused());
        structures.forEach(reconnected::observe);
        await(reconnected, () -> state(reconnected) == CrackState.FOUND || state(reconnected) == CrackState.FAILED);
        assertEquals(CrackState.FOUND, state(reconnected));
        assertEquals(List.of(List.of(SEED)), proposed);
        assertFalse(new SeedProfiles(dir).crack(SERVER).paused());
    }

    @Test
    void pausingStopsALiftingInProgress() throws InterruptedException {
        CrackSession session = CrackSession.open(SERVER, new SeedProfiles(dir), proposed::add, Runnable::run, 1);
        sessions.add(session);
        session.activate(true);
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        vanillaPlacements(SEED, 3).forEach(session::observe);
        await(session, () -> state(session) == CrackState.RUNNING);

        session.pause();
        Thread.sleep(500);

        assertEquals(CrackState.CANCELLED, state(session));
        assertTrue(Thread.getAllStackTraces().keySet().stream()
            .noneMatch(t -> t.getName().startsWith("Seed Atlas Crack") && t.isAlive()), "Crack threads stopped");
        assertTrue(proposed.isEmpty());
    }
}
