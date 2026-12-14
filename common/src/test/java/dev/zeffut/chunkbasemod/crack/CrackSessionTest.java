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
 * The Crack of a played world through its public interface: off until the player starts it (ticket 25), Observations
 * recorded once while it collects and kept in the Seed Profile, a new session (reconnect) going on from them, computing
 * only on the player's demand once the requirements of a path are met, start / stop / compute / cancel / reset, recovery
 * from FAILED, and what the player is told (requirements, progress, milestones, hint). Observations are vanilla 26.3's
 * own start chunks for a World Seed.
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

    /**
     * A session as the game opens it at join, active (the World Seed is not confirmed), profile writes inline. Off
     * until started.
     */
    private CrackSession open() {
        return open(Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
    }

    private CrackSession open(int workerThreads) {
        CrackSession session = CrackSession.open(SERVER, new SeedProfiles(dir), proposed::add, Runnable::run, workerThreads);
        session.activate(true);
        sessions.add(session);
        return session;
    }

    /** A session the player started: it collects. */
    private CrackSession collecting() {
        CrackSession session = open();
        session.start();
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
    void theCrackIsOffUntilThePlayerStartsIt() {
        CrackSession session = open();
        StructureObservation pyramid = new StructureObservation(StructureObservation.Kind.DESERT_PYRAMID, 12, -40);

        assertFalse(session.status().collecting());
        assertFalse(session.status().computing());
        assertFalse(session.observe(pyramid), "nothing is recorded before the player starts the Crack");
        assertFalse(session.observe(PillarObservationTest.vanillaPillars(SEED)));
        assertEquals(0, session.status().progress().observations());
        assertEquals(CrackStatus.Hint.NOT_STARTED, session.status().hint());
        assertEquals(List.of(), new SeedProfiles(dir).crack(SERVER).observations());
    }

    @Test
    void anObservationIsRecordedOnceWhileCollectingAndKeptInTheSeedProfile() {
        CrackSession session = collecting();
        StructureObservation pyramid = new StructureObservation(StructureObservation.Kind.DESERT_PYRAMID, 12, -40);

        assertTrue(session.observe(pyramid));
        assertFalse(session.observe(pyramid));

        assertEquals(1, session.status().progress().observations());
        assertEquals(Map.of(StructureObservation.Kind.DESERT_PYRAMID, 1), session.status().perKind());
        assertEquals(List.of(pyramid), new SeedProfiles(dir).crack(SERVER).observations());
    }

    @Test
    void startingIsKeptForTheServerAndStoppingKeepsTheObservations() {
        CrackSession session = collecting();
        List<StructureObservation> structures = vanillaPlacements(SEED, 1);
        session.observe(structures.get(0));
        session.close();

        CrackSession reconnected = open();
        assertTrue(reconnected.status().collecting(), "the player's start is kept in the Seed Profile");
        assertTrue(reconnected.observe(structures.get(1)));

        reconnected.stop();
        assertFalse(reconnected.status().collecting());
        assertFalse(reconnected.observe(structures.get(2)));
        assertEquals(2, reconnected.status().progress().observations(), "stopping keeps what was recorded");
        reconnected.close();

        CrackSession later = open();
        assertFalse(later.status().collecting());
        assertEquals(2, later.status().progress().observations());
        assertEquals(CrackStatus.Hint.NOT_STARTED, later.status().hint());
    }

    @Test
    void collectingNeverComputesByItself() throws InterruptedException {
        CrackSession session = collecting();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        vanillaPlacements(SEED, 3).forEach(session::observe);
        Thread.sleep(300);

        CrackStatus status = session.status();
        assertEquals(CrackState.NEED_MORE_DATA, status.progress().state());
        assertTrue(status.requirements().met(), status.requirements().toString());
        assertFalse(status.computing());
        assertEquals(CrackStatus.Hint.READY, status.hint());
        assertTrue(proposed.isEmpty());
    }

    @Test
    void computingIsRefusedWithTheMissingRequirementsUntilAPathHasThem() throws InterruptedException {
        CrackSession session = collecting();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        List<StructureObservation> structures = vanillaPlacements(SEED, 3);
        // One desert pyramid and one shipwreck: about 17.8 of the 40 lifting bits.
        session.observe(CrackTest.vanillaPlacements(SEED, StructureObservation.Kind.DESERT_PYRAMID, 1).getFirst());
        session.observe(CrackTest.vanillaPlacements(SEED, StructureObservation.Kind.SHIPWRECK, 1).getFirst());

        assertEquals(CrackSession.Compute.NEED_MORE_DATA, session.compute());
        CrackRequirements requirements = session.status().requirements();
        assertFalse(requirements.met());
        assertFalse(requirements.liftingReady());
        assertEquals(2, requirements.liftingStructures());
        assertEquals(3, requirements.liftingStructuresToGo(), requirements.toString());
        assertTrue(requirements.hashedSeed());
        assertFalse(session.status().computing());

        structures.forEach(session::observe);
        assertEquals(CrackSession.Compute.STARTED, session.compute());
        assertEquals(CrackSession.Compute.ALREADY_COMPUTING, session.compute());
        assertTrue(session.status().computing());
        await(session, () -> state(session) == CrackState.FOUND || state(session) == CrackState.FAILED);
        assertEquals(CrackState.FOUND, state(session));
        assertEquals(List.of(List.of(SEED)), proposed);
    }

    @Test
    void theRequirementsCountFiltersApartAndTellWhetherTheHashedSeedCame() {
        CrackSession session = collecting();
        CrackTest.vanillaPlacements(SEED, StructureObservation.Kind.BURIED_TREASURE, 2).forEach(session::observe);
        session.observe(CrackTest.vanillaPlacements(SEED, StructureObservation.Kind.IGLOO, 1).getFirst());

        CrackRequirements requirements = session.status().requirements();
        assertEquals(1, requirements.liftingStructures());
        assertEquals(2, requirements.filterStructures());
        assertEquals(StructureObservation.Kind.IGLOO.bits(), requirements.liftingBits(), 1e-9);
        assertEquals(2 * StructureObservation.Kind.BURIED_TREASURE.bits(), requirements.filterBits(), 1e-9);
        assertFalse(requirements.hashedSeed());
        assertFalse(requirements.pillarsSeen());
        assertFalse(requirements.pillarsReady());

        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        assertTrue(session.status().requirements().hashedSeed());
    }

    @Test
    void aComputationIsRefusedOnceTheSeedIsConfirmed() {
        CrackSession session = collecting();
        vanillaPlacements(SEED, 3).forEach(session::observe);
        session.activate(false);

        assertEquals(CrackSession.Compute.SEED_KNOWN, session.compute());
        assertFalse(session.status().computing());
    }

    @Test
    void savedObservationsAreEnoughToComputeWithoutCollecting() throws InterruptedException {
        CrackSession first = collecting();
        vanillaPlacements(SEED, 3).forEach(first::observe);
        first.stop();
        first.close();

        CrackSession second = open();
        assertFalse(second.status().collecting());
        assertEquals(15, second.status().progress().observations());
        assertEquals(CrackStatus.Hint.READY, second.status().hint());
        second.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        assertEquals(CrackSession.Compute.STARTED, second.compute());
        await(second, () -> state(second) == CrackState.FOUND || state(second) == CrackState.FAILED);

        assertEquals(CrackState.FOUND, state(second));
        assertEquals(List.of(List.of(SEED)), proposed);
    }

    @Test
    void cancellingStopsTheComputationInProgressButNotTheCollection() throws InterruptedException {
        CrackSession session = open(1);
        session.start();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        vanillaPlacements(SEED, 3).forEach(session::observe);
        session.compute();
        await(session, () -> state(session) == CrackState.RUNNING);

        session.cancel();
        Thread.sleep(500);

        assertEquals(CrackState.CANCELLED, state(session));
        assertFalse(session.status().computing());
        assertTrue(session.status().collecting());
        assertEquals(CrackStatus.Hint.READY, session.status().hint());
        assertTrue(Thread.getAllStackTraces().keySet().stream()
            .noneMatch(t -> t.getName().startsWith("Chunk Base Mod Crack") && t.isAlive()), "Crack threads stopped");
        assertTrue(proposed.isEmpty());
    }

    @Test
    void stoppingEndsTheCollectionAndTheComputation() throws InterruptedException {
        CrackSession session = open(1);
        session.start();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        vanillaPlacements(SEED, 3).forEach(session::observe);
        session.compute();
        await(session, () -> state(session) == CrackState.RUNNING);

        session.stop();

        assertFalse(session.status().collecting());
        assertFalse(session.status().computing());
        assertEquals(15, new SeedProfiles(dir).crack(SERVER).observations().size());
        assertFalse(new SeedProfiles(dir).crack(SERVER).collecting());
    }

    @Test
    void theComputationShowsHowMuchOfItsSearchIsDone() throws InterruptedException {
        CrackSession session = open(1);
        session.start();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        vanillaPlacements(SEED, 3).forEach(session::observe);
        session.compute();
        await(session, () -> session.status().progress().search().done() > 0);

        CrackProgress.Search search = session.status().progress().search();
        assertTrue(search.total() > search.done(), search.toString());
        assertTrue(search.fraction() > 0 && search.fraction() < 1, search.toString());
        assertTrue(search.eta().isPresent(), search.toString());
        assertTrue(search.elapsed().compareTo(Duration.ZERO) > 0, search.toString());
        session.cancel();
    }

    @Test
    void automaticCollectionCollectsWithoutAStartUntilThePlayerStopsIt() {
        CrackSession session = open();
        session.autoCollect(true);
        StructureObservation pyramid = new StructureObservation(StructureObservation.Kind.DESERT_PYRAMID, 12, -40);

        assertTrue(session.status().collecting());
        assertTrue(session.observe(pyramid));
        session.stop();
        assertFalse(session.status().collecting(), "the player's stop wins over the setting for this session");
        assertFalse(session.observe(new StructureObservation(StructureObservation.Kind.IGLOO, 3, 4)));
        session.autoCollect(false);
        session.autoCollect(true);
        assertFalse(session.status().collecting());
        session.start();
        assertTrue(session.status().collecting());
    }

    @Test
    void resetForgetsTheObservationsAndRecoversFromAFailedCrack() throws InterruptedException {
        CrackSession session = collecting();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        // A wrong Observation (another world's pyramid) poisons the lifting: no Structure Seed explains them all.
        session.observe(vanillaPlacements(OTHER_SEED, 1).getFirst());
        vanillaPlacements(SEED, 3).forEach(session::observe);
        session.compute();
        await(session, () -> state(session) == CrackState.FAILED || state(session) == CrackState.FOUND);
        assertEquals(CrackState.FAILED, state(session));

        session.reset();

        assertEquals(0, session.status().progress().observations());
        assertEquals(CrackState.NEED_MORE_DATA, state(session));
        assertFalse(session.status().computing(), "a reset ends the computation");
        assertTrue(session.status().collecting(), "and keeps collecting");
        assertEquals(List.of(), new SeedProfiles(dir).crack(SERVER).observations());
        vanillaPlacements(SEED, 3).forEach(session::observe);
        session.compute();
        await(session, () -> state(session) == CrackState.FOUND || state(session) == CrackState.FAILED);
        assertEquals(CrackState.FOUND, state(session));
        assertEquals(List.of(List.of(SEED)), proposed);
    }

    @Test
    void thePlayerIsToldOfTheKeyStepsOnceEach() throws InterruptedException {
        CrackSession session = collecting();
        List<StructureObservation> structures = vanillaPlacements(SEED, 3);
        assertEquals(List.of(), session.takeMilestones());

        session.observe(structures.get(0));
        session.observe(structures.get(1));
        assertEquals(List.of(CrackSession.Milestone.FIRST_STRUCTURE), session.takeMilestones());
        structures.forEach(session::observe);
        assertEquals(List.of(CrackSession.Milestone.ENOUGH_BITS), session.takeMilestones());
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        session.compute();
        await(session, () -> state(session) == CrackState.FOUND || state(session) == CrackState.FAILED);
        assertEquals(List.of(CrackSession.Milestone.SEED_FOUND), session.takeMilestones());
        assertEquals(List.of(), session.takeMilestones());
        session.close();

        CrackSession reconnected = open();
        assertEquals(List.of(), reconnected.takeMilestones(), "kept Observations are not announced again");
    }

    @Test
    void filterStructuresAreRecordedAndCountedButNeverMakeEnoughBitsAlone() {
        CrackSession session = collecting();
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
        assertFalse(status.requirements().met());
        assertEquals(CrackStatus.Hint.FIND_STRUCTURES, status.hint());
        assertEquals(CrackSession.Compute.NEED_MORE_DATA, session.compute());
        assertEquals(8, new SeedProfiles(dir).crack(SERVER).observations().size());
    }

    @Test
    void aFailedCrackIsAnnouncedAndTheHintSaysToReset() throws InterruptedException {
        CrackSession session = collecting();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        session.observe(vanillaPlacements(OTHER_SEED, 1).getFirst());
        vanillaPlacements(SEED, 3).forEach(session::observe);
        session.compute();
        await(session, () -> state(session) == CrackState.FAILED || state(session) == CrackState.FOUND);

        assertTrue(session.takeMilestones().contains(CrackSession.Milestone.FAILED));
        assertEquals(CrackStatus.Hint.RESET, session.status().hint());
    }

    @Test
    void theHintSaysWhatToDoNext() throws InterruptedException {
        CrackSession session = collecting();
        assertEquals(CrackStatus.Hint.FIND_STRUCTURES, session.status().hint());

        // One structure of each kind: past the 40 bits, but thousands of Structure Seeds are left.
        vanillaPlacements(SEED, 1).forEach(session::observe);
        assertEquals(CrackStatus.Hint.READY, session.status().hint());
        session.compute();
        await(session, () -> session.status().progress().structureSeedCandidates() > 0);
        assertTrue(session.status().progress().structureSeedCandidates() > 1000, "lifted " + session.status());
        assertEquals(CrackStatus.Hint.KEEP_COLLECTING, session.status().hint());

        // Structures recorded while computing narrow the Structure Seeds down at once.
        vanillaPlacements(SEED, 3).forEach(session::observe);
        await(session, () -> session.status().progress().structureSeedCandidates() <= 1000);
        assertEquals(CrackStatus.Hint.WAIT_HASHED_SEED, session.status().hint());

        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        await(session, () -> state(session) == CrackState.FOUND);
        assertEquals(CrackStatus.Hint.DONE, session.status().hint());
    }

    @Test
    void withASpoofedHashedSeedTheHintAsksForBiomesThenFollowsTheBiomeCheck() throws InterruptedException {
        SeedResolution resolution = SeedResolution.start(SERVER, new SeedProfiles(dir.resolve("resolution")), Runnable::run);
        CrackSession session = CrackSession.open(SERVER, new SeedProfiles(dir), proposed::add, Runnable::run, 1, resolution.biomeCheck());
        session.activate(true);
        session.start();
        sessions.add(session);
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED) + 1);

        vanillaPlacements(SEED, 2).forEach(session::observe);
        session.compute();
        await(session, () -> session.status().hint() == CrackStatus.Hint.FIND_BIOMES);
        assertEquals(CrackState.NEED_MORE_DATA, state(session));

        CrackBiomeCheckTest.observeBiomesOf(SEED, resolution, 0, 32);
        session.biomesChanged();
        await(session, () -> session.status().hint() == CrackStatus.Hint.BIOME_CHECK);
        assertTrue(session.status().progress().biomeChecked() < session.status().progress().biomeToCheck());
        assertTrue(session.status().progress().search().total() > 0, "the biome check shows in the progress bar");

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
        CrackSession first = collecting();
        assertTrue(first.observe(pillars));
        assertFalse(first.observe(pillars));
        assertFalse(first.observe(PillarObservationTest.vanillaPillars(OTHER_SEED)), "a world has one set of pillars");
        assertEquals(List.of(CrackSession.Milestone.PILLARS), first.takeMilestones());
        assertTrue(first.status().progress().pillarsSeen());
        assertTrue(first.status().requirements().pillarsSeen());
        assertEquals(CrackStatus.Hint.FIND_ANY_STRUCTURES, first.status().hint());
        assertEquals(java.util.Optional.of(pillars), new SeedProfiles(dir).crack(SERVER).pillars());
        first.close();

        CrackSession second = open();
        assertTrue(second.status().progress().pillarsSeen(), "the pillars are read back from the Seed Profile");
        fewStructuresOf(SEED).forEach(second::observe);
        assertEquals(List.of(CrackSession.Milestone.FIRST_STRUCTURE, CrackSession.Milestone.ENOUGH_BITS), second.takeMilestones());
        CrackRequirements requirements = second.status().requirements();
        assertTrue(requirements.pillarsReady() && !requirements.liftingReady(), requirements.toString());
        assertEquals(0, requirements.pillarStructuresToGo());
        second.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        assertEquals(CrackSession.Compute.STARTED, second.compute());
        await(second, () -> state(second) == CrackState.FOUND || state(second) == CrackState.FAILED);

        assertEquals(CrackState.FOUND, state(second));
        assertEquals(List.of(List.of(SEED)), proposed);
    }

    @Test
    void withoutThePillarsTheHintAlsoPointsToTheEnd() {
        CrackSession session = collecting();
        fewStructuresOf(SEED).forEach(session::observe);

        assertFalse(session.status().progress().pillarsSeen());
        assertEquals(CrackStatus.Hint.FIND_STRUCTURES, session.status().hint());
        assertEquals(List.of(CrackSession.Milestone.FIRST_STRUCTURE), session.takeMilestones());
    }

    @Test
    void resetAndStopApplyToThePillarsToo() {
        CrackSession session = collecting();
        session.observe(PillarObservationTest.vanillaPillars(SEED));

        session.reset();
        assertFalse(session.status().progress().pillarsSeen());
        assertEquals(java.util.Optional.empty(), new SeedProfiles(dir).crack(SERVER).pillars());

        session.stop();
        assertFalse(session.observe(PillarObservationTest.vanillaPillars(SEED)));
        assertFalse(session.status().progress().pillarsSeen());
    }

    @Test
    void nothingIsComputedBeforeTheSeedIsKnownToBeUnconfirmedNorAfterItIsConfirmed() throws InterruptedException {
        CrackSession session = CrackSession.open(SERVER, new SeedProfiles(dir), proposed::add, Runnable::run);
        sessions.add(session);
        session.start();
        session.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        vanillaPlacements(SEED, 3).forEach(session::observe);
        assertEquals(CrackSession.Compute.SEED_KNOWN, session.compute(), "a remembered seed is still being checked");
        assertEquals(15, session.status().progress().observations());

        session.activate(true);
        assertEquals(CrackSession.Compute.STARTED, session.compute());
        await(session, () -> state(session) == CrackState.FOUND);
        session.activate(false);

        assertEquals(CrackState.FOUND, state(session), "the result stays shown once the seed is confirmed");
        assertEquals(List.of(List.of(SEED)), proposed);
    }

    @Test
    void eachObservationKeepsTheWorldFingerprintItWasMadeInAndTheCrackOnlyCountsTheCurrentWorlds() {
        CrackSession session = collecting();
        StructureObservation unknown = new StructureObservation(StructureObservation.Kind.DESERT_PYRAMID, 12, -40);
        StructureObservation first = new StructureObservation(StructureObservation.Kind.IGLOO, 3, 4);
        StructureObservation second = new StructureObservation(StructureObservation.Kind.SHIPWRECK, 5, 6);
        session.observe(unknown);
        session.hashedSeed(111L);
        session.observe(first);
        session.hashedSeed(222L);
        session.observe(second);

        assertEquals(java.util.OptionalLong.empty(), session.fingerprint(unknown));
        assertEquals(java.util.OptionalLong.of(111L), session.fingerprint(first));
        assertEquals(Map.of(first, 111L, second, 222L), new SeedProfiles(dir).crack(SERVER).fingerprints());
        assertEquals(List.of(unknown, second), session.usedObservations(), "the current world's and an unknown world's");
        assertEquals(2, session.status().progress().observations());
        assertTrue(session.spansWorlds());

        session.fingerprintsReliable(false);
        assertEquals(List.of(unknown, first, second), session.usedObservations(), "an unreliable Hashed Seed tells no world apart");

        SeedProfiles.StoredCrack setAside = session.setAside(java.util.OptionalLong.of(222L));
        assertEquals(List.of(unknown, first), setAside.observations());
        assertEquals(List.of(second), session.observations());
        assertFalse(session.spansWorlds());
        session.restore(setAside);
        assertEquals(java.util.Set.of(unknown, first, second), java.util.Set.copyOf(new SeedProfiles(dir).crack(SERVER).observations()));
        assertEquals(java.util.OptionalLong.of(111L), session.fingerprint(first));
    }
}
