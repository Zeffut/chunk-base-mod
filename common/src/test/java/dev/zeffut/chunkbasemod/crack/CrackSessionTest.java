package dev.zeffut.chunkbasemod.crack;

import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.SeedResolution;
import dev.zeffut.chunkbasemod.world.VanillaWorldgen;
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

    /** {@code perKind} structures of each lifting Feature Kind, as vanilla places them for {@code worldSeed}. */
    private static List<StructureObservation> vanillaPlacements(long worldSeed, int perKind) {
        List<StructureObservation> observations = new ArrayList<>();
        for (StructureObservation.Kind kind : StructureObservation.Kind.values()) {
            if (kind.lifting()) {
                observations.addAll(CrackTest.vanillaPlacements(worldSeed, kind, perKind));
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
            .noneMatch(t -> t.getName().startsWith("Chunk Base Mod Crack") && t.isAlive()), "Crack threads stopped");
        assertTrue(proposed.isEmpty());
    }

    @Test
    void resetForgetsTheObservationsAndRecoversFromAFailedCrack() throws InterruptedException {
        CrackSession session = open();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        // A wrong Observation (another world's pyramid) poisons the lifting: no Structure Seed explains them all.
        session.observe(vanillaPlacements(OTHER_SEED, 1).getFirst());
        vanillaPlacements(SEED, 3).forEach(session::observe);
        await(session, () -> state(session) == CrackState.FAILED || state(session) == CrackState.FOUND);
        assertEquals(CrackState.FAILED, state(session));

        session.reset();

        assertEquals(0, session.status().progress().observations());
        assertEquals(CrackState.NEED_MORE_DATA, state(session));
        assertEquals(List.of(), new SeedProfiles(dir).crack(SERVER).observations());
        vanillaPlacements(SEED, 3).forEach(session::observe);
        await(session, () -> state(session) == CrackState.FOUND || state(session) == CrackState.FAILED);
        assertEquals(CrackState.FOUND, state(session));
        assertEquals(List.of(List.of(SEED)), proposed);
    }

    @Test
    void thePlayerIsToldOfTheKeyStepsOnceEach() throws InterruptedException {
        CrackSession session = open();
        List<StructureObservation> structures = vanillaPlacements(SEED, 3);
        assertEquals(List.of(), session.takeMilestones());

        session.observe(structures.get(0));
        session.observe(structures.get(1));
        assertEquals(List.of(CrackSession.Milestone.FIRST_STRUCTURE), session.takeMilestones());
        structures.forEach(session::observe);
        assertEquals(List.of(CrackSession.Milestone.ENOUGH_BITS), session.takeMilestones());
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        await(session, () -> state(session) == CrackState.FOUND || state(session) == CrackState.FAILED);
        assertEquals(List.of(CrackSession.Milestone.SEED_FOUND), session.takeMilestones());
        assertEquals(List.of(), session.takeMilestones());
        session.close();

        CrackSession reconnected = open();
        assertEquals(List.of(), reconnected.takeMilestones(), "kept Observations are not announced again");
    }

    @Test
    void filterStructuresAreRecordedAndCountedButNeverMakeEnoughBitsAlone() {
        CrackSession session = open();
        for (StructureObservation.Kind kind : StructureObservation.Kind.values()) {
            if (!kind.lifting()) {
                CrackTest.vanillaPlacements(SEED, kind, 2).forEach(session::observe);
            }
        }

        CrackStatus status = session.status();
        assertEquals(List.of(CrackSession.Milestone.FIRST_STRUCTURE), session.takeMilestones());
        assertEquals(Map.of(StructureObservation.Kind.BURIED_TREASURE, 2, StructureObservation.Kind.OCEAN_MONUMENT, 2,
            StructureObservation.Kind.TRIAL_CHAMBERS, 2, StructureObservation.Kind.END_CITY, 2), status.perKind());
        assertEquals(0, status.progress().liftingBits());
        assertTrue(status.progress().filterBits() > CrackProgress.LIFTING_BITS_NEEDED, "filter bits " + status.progress().filterBits());
        assertEquals(CrackStatus.Hint.FIND_STRUCTURES, status.hint());
        assertEquals(8, new SeedProfiles(dir).crack(SERVER).observations().size());
    }

    @Test
    void aFailedCrackIsAnnouncedAndTheHintSaysToReset() throws InterruptedException {
        CrackSession session = open();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        session.observe(vanillaPlacements(OTHER_SEED, 1).getFirst());
        vanillaPlacements(SEED, 3).forEach(session::observe);
        await(session, () -> state(session) == CrackState.FAILED || state(session) == CrackState.FOUND);

        assertTrue(session.takeMilestones().contains(CrackSession.Milestone.FAILED));
        assertEquals(CrackStatus.Hint.RESET, session.status().hint());
    }

    @Test
    void theHintSaysWhatToDoNext() throws InterruptedException {
        CrackSession session = open();
        assertEquals(CrackStatus.Hint.FIND_STRUCTURES, session.status().hint());

        // One structure of each kind: past the 40 bits, but thousands of Structure Seeds are left.
        vanillaPlacements(SEED, 1).forEach(session::observe);
        await(session, () -> session.status().progress().structureSeedCandidates() > 0);
        assertTrue(session.status().progress().structureSeedCandidates() > 1000, "lifted " + session.status());
        assertEquals(CrackStatus.Hint.KEEP_COLLECTING, session.status().hint());

        vanillaPlacements(SEED, 3).forEach(session::observe);
        await(session, () -> session.status().progress().structureSeedCandidates() <= 1000);
        assertEquals(CrackStatus.Hint.WAIT_HASHED_SEED, session.status().hint());

        session.pause();
        assertEquals(CrackStatus.Hint.PAUSED, session.status().hint());
        session.resume();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        await(session, () -> state(session) == CrackState.FOUND);
        assertEquals(CrackStatus.Hint.DONE, session.status().hint());
    }

    @Test
    void withASpoofedHashedSeedTheHintAsksForBiomesThenFollowsTheBiomeCheck() throws InterruptedException {
        SeedResolution resolution = SeedResolution.start(SERVER, new SeedProfiles(dir.resolve("resolution")), Runnable::run);
        CrackSession session = CrackSession.open(SERVER, new SeedProfiles(dir), proposed::add, Runnable::run, 1, resolution.biomeCheck());
        session.activate(true);
        sessions.add(session);
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED) + 1);

        vanillaPlacements(SEED, 2).forEach(session::observe);
        await(session, () -> session.status().hint() == CrackStatus.Hint.FIND_BIOMES);
        assertEquals(CrackState.NEED_MORE_DATA, state(session));

        CrackBiomeCheckTest.observeBiomesOf(SEED, resolution, 0, 32);
        session.biomesChanged();
        await(session, () -> session.status().hint() == CrackStatus.Hint.BIOME_CHECK);
        assertTrue(session.status().progress().biomeChecked() < session.status().progress().biomeToCheck());

        await(session, () -> state(session) == CrackState.FOUND);
        assertEquals(CrackStatus.Hint.DONE, session.status().hint());
        assertEquals(List.of(List.of(SEED)), proposed);
    }

    /** Two desert pyramids and two shipwrecks: 35.6 bits, enough with the pillars (32), not for the lifting (40). */
    private static List<StructureObservation> fewStructuresOf(long worldSeed) {
        List<StructureObservation> few = new ArrayList<>(CrackTest.vanillaPlacements(worldSeed, StructureObservation.Kind.DESERT_PYRAMID, 2));
        few.addAll(CrackTest.vanillaPlacements(worldSeed, StructureObservation.Kind.SHIPWRECK, 2));
        return few;
    }

    @Test
    void theEndPillarsAreRecordedOnceKeptInTheSeedProfileAndCrackWithFewStructures() throws InterruptedException {
        PillarObservation pillars = PillarObservationTest.vanillaPillars(SEED);
        CrackSession first = open();
        assertTrue(first.observe(pillars));
        assertFalse(first.observe(pillars));
        assertFalse(first.observe(PillarObservationTest.vanillaPillars(OTHER_SEED)), "a world has one set of pillars");
        assertEquals(List.of(CrackSession.Milestone.PILLARS), first.takeMilestones());
        assertTrue(first.status().progress().pillarsSeen());
        assertEquals(CrackStatus.Hint.FIND_ANY_STRUCTURES, first.status().hint());
        assertEquals(java.util.Optional.of(pillars), new SeedProfiles(dir).crack(SERVER).pillars());
        first.close();

        CrackSession second = open();
        assertTrue(second.status().progress().pillarsSeen(), "the pillars are read back from the Seed Profile");
        fewStructuresOf(SEED).forEach(second::observe);
        assertEquals(List.of(CrackSession.Milestone.FIRST_STRUCTURE, CrackSession.Milestone.ENOUGH_BITS), second.takeMilestones());
        second.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        await(second, () -> state(second) == CrackState.FOUND || state(second) == CrackState.FAILED);

        assertEquals(CrackState.FOUND, state(second));
        assertEquals(List.of(List.of(SEED)), proposed);
    }

    @Test
    void withoutThePillarsTheHintAlsoPointsToTheEnd() {
        CrackSession session = open();
        fewStructuresOf(SEED).forEach(session::observe);

        assertFalse(session.status().progress().pillarsSeen());
        assertEquals(CrackStatus.Hint.FIND_STRUCTURES, session.status().hint());
        assertEquals(List.of(CrackSession.Milestone.FIRST_STRUCTURE), session.takeMilestones());
    }

    @Test
    void resetAndPauseApplyToThePillarsToo() {
        CrackSession session = open();
        session.observe(PillarObservationTest.vanillaPillars(SEED));

        session.reset();
        assertFalse(session.status().progress().pillarsSeen());
        assertEquals(java.util.Optional.empty(), new SeedProfiles(dir).crack(SERVER).pillars());

        session.pause();
        assertFalse(session.observe(PillarObservationTest.vanillaPillars(SEED)));
        assertFalse(session.status().progress().pillarsSeen());
    }

    @Test
    void nothingIsComputedUntilTheCrackIsWantedNorAfterTheSeedIsConfirmed() throws InterruptedException {
        CrackSession session = CrackSession.open(SERVER, new SeedProfiles(dir), proposed::add, Runnable::run);
        sessions.add(session);
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        vanillaPlacements(SEED, 3).forEach(session::observe);
        Thread.sleep(300);
        assertEquals(CrackState.NEED_MORE_DATA, state(session));
        assertEquals(15, session.status().progress().observations());
        assertTrue(proposed.isEmpty());

        session.activate(true);
        await(session, () -> state(session) == CrackState.FOUND);
        session.activate(false);

        assertEquals(CrackState.FOUND, state(session), "the result stays shown once the seed is confirmed");
        assertEquals(List.of(List.of(SEED)), proposed);
    }
}
