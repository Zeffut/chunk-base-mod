package dev.zeffut.chunkbasemod.crack;

import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.SeedResolution;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import dev.zeffut.chunkbasemod.world.WorldModel;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Crack on servers that spoof or hide the Hashed Seed (ticket 19): the upper 16 bits of the World Seed come from
 * the biome Observations Seed Resolution holds, checked on the 2^16 World Seeds of each Structure Seed left. The
 * biomes observed here are those the World Model predicts for the true seed, itself checked against the server's
 * real generation (WorldModelKnownAnswerGameTest); CrackKnownAnswerGameTest does the same with biomes and structures
 * the server generates.
 */
class CrackBiomeCheckTest {

    private static final long SEED = -4530634556500121041L;
    private static final Duration TIMEOUT = Duration.ofMinutes(3);

    @TempDir
    Path configDir;

    private final List<List<Long>> proposed = new CopyOnWriteArrayList<>();
    private Crack crack;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void close() {
        if (crack != null) {
            crack.close();
        }
    }

    /** A Seed Resolution of a server, holding {@code count} biome Observations of {@code worldSeed}, as a player sees them. */
    private SeedResolution resolutionWithBiomesOf(long worldSeed, int count) {
        SeedResolution resolution = SeedResolution.start(PlayedWorld.server("play.example.net:25565"), new SeedProfiles(configDir), Runnable::run);
        observeBiomesOf(worldSeed, resolution, 0, count);
        return resolution;
    }

    /** Observations number {@code from} to {@code to} of a 160-block grid around the origin, one per chunk. */
    static void observeBiomesOf(long worldSeed, SeedResolution resolution, int from, int to) {
        WorldModel truth = WorldModel.create(worldSeed, Level.OVERWORLD);
        for (int i = from; i < to; i++) {
            int x = (i % 8) * 160 - 600 + 8, z = (i / 8) * 160 - 600 + 8, y = 64;
            resolution.observeBiome(x, y, z, truth.biomeAt(x, y, z));
        }
    }

    private void observeStructuresOf(long worldSeed) {
        for (StructureObservation.Kind kind : StructureObservation.Kind.values()) {
            if (kind.lifting()) {
                CrackTest.vanillaPlacements(worldSeed, kind, 2).forEach(crack::observe);
            }
        }
    }

    private void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("timed out at " + crack.progress());
            }
            Thread.sleep(20);
        }
    }

    private boolean ended() {
        CrackState state = crack.progress().state();
        return state == CrackState.FOUND || state == CrackState.FAILED;
    }

    @Test
    void aWrongHashedSeedFallsBackOnTheBiomesAndGivesExactlyTheWorldSeed() throws InterruptedException {
        SeedResolution resolution = resolutionWithBiomesOf(SEED, 32);
        crack = Crack.start(proposed::add, workers(), resolution.biomeCheck());

        observeStructuresOf(SEED);
        crack.hashedSeed(BiomeManager.obfuscateSeed(SEED) + 1);
        await(this::ended);

        assertEquals(CrackState.FOUND, crack.progress().state());
        assertEquals(List.of(List.of(SEED)), proposed);
    }

    @Test
    void withoutAnyHashedSeedTheBiomesGiveExactlyTheWorldSeed() throws InterruptedException {
        SeedResolution resolution = resolutionWithBiomesOf(SEED, 32);
        crack = Crack.start(proposed::add, workers(), resolution.biomeCheck());

        observeStructuresOf(SEED);
        await(this::ended);

        assertEquals(CrackState.FOUND, crack.progress().state());
        assertEquals(List.of(List.of(SEED)), proposed);
        assertEquals(crack.progress().biomeToCheck(), crack.progress().biomeChecked());
        assertEquals((1L << 16) * crack.progress().structureSeedCandidates(), crack.progress().biomeToCheck());
    }

    @Test
    void tooFewBiomesWaitForMoreThenTheCheckRuns() throws InterruptedException {
        SeedResolution resolution = resolutionWithBiomesOf(SEED, 8);
        crack = Crack.start(proposed::add, workers(), resolution.biomeCheck());

        observeStructuresOf(SEED);
        await(() -> crack.progress().state() == CrackState.NEED_MORE_DATA && crack.progress().structureSeedCandidates() > 0);
        Thread.sleep(300);
        assertEquals(CrackState.NEED_MORE_DATA, crack.progress().state());
        assertEquals(0, crack.progress().biomeToCheck());
        assertTrue(proposed.isEmpty());

        observeBiomesOf(SEED, resolution, 8, 32);
        crack.biomesChanged();
        await(this::ended);

        assertEquals(List.of(List.of(SEED)), proposed);
    }

    @Test
    void cancellingStopsTheBiomeCheckAtOnceAndProposesNothing() throws InterruptedException {
        SeedResolution resolution = resolutionWithBiomesOf(SEED, 32);
        // One worker: the 2^16 World Seeds of a Structure Seed then take several seconds.
        crack = Crack.start(proposed::add, 1, resolution.biomeCheck());
        observeStructuresOf(SEED);
        await(() -> crack.progress().biomeCheckRunning() && crack.progress().biomeChecked() > 1000);

        crack.cancel();

        assertEquals(CrackState.CANCELLED, crack.progress().state());
        Thread.sleep(500);
        assertTrue(CrackTest.runningCrackThreads().isEmpty(), "still computing: " + CrackTest.runningCrackThreads());
        assertTrue(proposed.isEmpty());
    }

    @Test
    void theCrackSeedFeedsSeedResolutionAsACandidateWithASpoofedHashedSeed() throws InterruptedException {
        SeedResolution resolution = resolutionWithBiomesOf(SEED, 32);
        resolution.hashedSeed(BiomeManager.obfuscateSeed(SEED) + 1);
        crack = Crack.start(seeds -> resolution.propose(SeedSource.CRACK, seeds), workers(), resolution.biomeCheck());

        observeStructuresOf(SEED);
        crack.hashedSeed(BiomeManager.obfuscateSeed(SEED) + 1);
        await(() -> resolution.status().worldSeed().isPresent());

        SeedStatus status = resolution.status();
        assertEquals(SeedState.CANDIDATE, status.state());
        assertEquals(OptionalLong.of(SEED), status.worldSeed());
        assertEquals(Optional.of(SeedSource.CRACK), status.source());
        assertEquals(Optional.of(SeedStatus.Reason.HASHED_SEED_SPOOFED), status.reason());
    }

    @Test
    void theCrackSeedIsConfirmedByTheBiomesWhenNoHashedSeedCame() throws InterruptedException {
        SeedResolution resolution = resolutionWithBiomesOf(SEED, 32);
        crack = Crack.start(seeds -> resolution.propose(SeedSource.CRACK, seeds), workers(), resolution.biomeCheck());

        observeStructuresOf(SEED);
        await(() -> resolution.status().worldSeed().isPresent());

        assertEquals(SeedState.CONFIRMED, resolution.status().state());
        assertEquals(OptionalLong.of(SEED), resolution.status().worldSeed());
        assertEquals(Optional.of(SeedSource.CRACK), resolution.status().source());
        // Confirmed, so remembered (ticket 20); written on the Crack's thread just after the status is published.
        await(() -> new SeedProfiles(configDir).seed(resolution.world()).isPresent());
        assertEquals(SeedState.CONFIRMED, new SeedProfiles(configDir).seed(resolution.world()).orElseThrow().state());
    }

    /**
     * The 2^16 World Seeds of one Structure Seed against 32 biome Observations, for a few Structure Seeds (the true one
     * and others): the median time is reported. On half the processors by default; on one worker too with
     * CHUNKBASEMOD_BENCHMARK=1.
     */
    @Test
    void theBiomeCheckOfOneStructureSeedTakesSeconds() {
        SeedResolution resolution = resolutionWithBiomesOf(SEED, 32);
        BiomeCheck.Snapshot biomes = resolution.biomeCheck().snapshot().orElseThrow();
        List<Integer> pools = "1".equals(System.getenv("CHUNKBASEMOD_BENCHMARK")) ? List.of(workers(), 1) : List.of(workers());
        for (int threads : pools) {
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            try {
                List<Double> seconds = new ArrayList<>();
                List<Long> found = new ArrayList<>();
                long structureSeed = SEED & ((1L << 48) - 1);
                for (int i = 0; i < 5; i++) {
                    long started = System.nanoTime();
                    found.addAll(UpperBits.fromBiomes(List.of(structureSeed + i * 7), biomes, pool, () -> false, new AtomicLong()));
                    seconds.add((System.nanoTime() - started) / 1e9);
                }
                List<Double> sorted = seconds.stream().sorted().toList();
                System.out.printf(Locale.ROOT, "[ChunkBaseModCrack] biome check, %d workers: median %.2f s per Structure Seed (%s)%n",
                    threads, sorted.get(sorted.size() / 2), seconds);
                assertEquals(List.of(SEED), found);
                assertTrue(sorted.get(sorted.size() / 2) < 120, "median " + sorted.get(sorted.size() / 2) + " s");
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    void aBiomeCheckInProgressStartsOverWithTheStructuresThatArriveMeanwhile() throws InterruptedException {
        // As in play: the check starts on the many Structure Seeds a few structures leave (minutes on one worker);
        // the structures seen meanwhile leave far fewer, and the check starts over on those.
        SeedResolution resolution = resolutionWithBiomesOf(SEED, 32);
        crack = Crack.start(proposed::add, 1, resolution.biomeCheck());
        // One structure of each lifting kind and a buried treasure leave 78 Structure Seeds.
        for (StructureObservation.Kind kind : StructureObservation.Kind.values()) {
            if (kind.lifting()) {
                CrackTest.vanillaPlacements(SEED, kind, 1).forEach(crack::observe);
            }
        }
        CrackTest.vanillaPlacements(SEED, StructureObservation.Kind.BURIED_TREASURE, 1).forEach(crack::observe);
        await(() -> crack.progress().biomeCheckRunning());
        int many = crack.progress().structureSeedCandidates();
        System.out.println("[ChunkBaseModCrack] biome check started on " + many + " Structure Seeds");
        assertTrue(many > 20, "Structure Seeds " + many);

        long started = System.nanoTime();
        observeStructuresOf(SEED);
        await(this::ended);

        assertEquals(List.of(List.of(SEED)), proposed);
        long seconds = (System.nanoTime() - started) / 1_000_000_000L;
        assertTrue(seconds < many * 7L / 2, "found in " + seconds + " s");
    }

    private static int workers() {
        return Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
    }
}
