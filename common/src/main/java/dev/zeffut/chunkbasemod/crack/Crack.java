package dev.zeffut.chunkbasemod.crack;

import dev.zeffut.chunkbasemod.Constants;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The built-in Crack (ADR-0003, ADR-0006): finds the World Seed of a played world from Observations, with the
 * lifting path of SeedcrackerX. Structure Observations (desert pyramids, jungle pyramids, swamp huts, igloos,
 * shipwrecks) give the 48-bit Structure Seed once they carry {@value CrackProgress#LIFTING_BITS_NEEDED} bits; the
 * filters (buried treasures, monuments, trial chambers, end cities) narrow those Structure Seeds down; the Hashed Seed
 * then gives the upper 16 bits. The End's pillars open a faster path (ticket 18): their heights give 16 bits of the
 * Structure Seed, and the 2^32 others are searched once the structures, of any kind, carry
 * {@value CrackProgress#PILLAR_BITS_NEEDED} bits. When both paths can run, they race on the same pool and the first
 * to finish wins. When the Hashed Seed matches none of the few Structure Seeds left (the server spoofs it) or never
 * came, and a {@link BiomeCheck} is given, the upper 16 bits come from the biome Observations instead (ticket 19):
 * the 2^16 World Seeds of each Structure Seed are checked against them, and a single one that fits is the Seed
 * Candidate. The Seed Candidates found go to the listener, which is meant to be the Seed Sources' port of Seed
 * Resolution:
 *
 * <pre>{@code Crack crack = Crack.start(seeds -> resolution.propose(SeedSource.CRACK, seeds));}</pre>
 *
 * <p>Inputs are accepted from any thread and return at once. The computation runs on the Crack's own daemon
 * threads, at normal priority: one coordinator and a bounded pool of workers. Each new input reruns what it affects: the lifting runs
 * once, later structures only reduce the Structure Seeds found (a lifting still in progress starts over with them,
 * which is cheaper). Never computes before enough bits are observed.
 */
public final class Crack implements AutoCloseable {

    /** Above this many Structure Seeds, SeedcrackerX asks for more structures rather than trying the Hashed Seed. */
    static final int MAX_STRUCTURE_SEEDS_FOR_HASH = 1000;

    private static final AtomicInteger CRACKS = new AtomicInteger();

    private final Consumer<List<Long>> seedCandidates;
    private final ExecutorService coordinator;
    /** Runs the pillars path while the coordinator runs the lifting, when they race. */
    private final ExecutorService racer;
    private final ExecutorService workers;
    /** The biome Observations, for the upper bits when the Hashed Seed gives none; null without. */
    private final BiomeCheck biomeCheck;

    // Inputs, guarded by this.
    private final Set<StructureObservation> observations = new LinkedHashSet<>();
    private OptionalLong hashedSeed = OptionalLong.empty();
    /** The End's pillars, the first seen (they never change), and the pillar seeds their heights allow. */
    private PillarObservation pillars;
    private volatile List<Integer> pillarSeeds;
    private boolean scheduled;
    /**
     * Lifting structures in {@code observations}, read by a lifting in progress to start over with more of them (a
     * filter does not change the lower bits to lift: it is applied once the lifting is done).
     */
    private volatile int liftingCount;
    /** Structure Observations in {@code observations}, read by a biome check in progress to start over with more. */
    private volatile int observationCount;

    // Results, written by the coordinator only.
    private volatile CrackState state = CrackState.NEED_MORE_DATA;
    private volatile int structureSeedCount;
    private volatile int worldSeedCount;
    private volatile CrackProgress.Path path = CrackProgress.Path.NONE;
    private Set<Long> structureSeeds;
    private Set<StructureObservation> liftedFrom = Set.of();
    /** Whether {@code structureSeeds} were checked against the pillar seeds. */
    private boolean pillarsApplied;
    private List<Long> worldSeeds = List.of();
    private List<Long> proposed = List.of();
    /** The World Seeds the Hashed Seed {@code hashTried} gave for the Structure Seeds {@code hashTriedOn}. */
    private long hashTried;
    private Set<Long> hashTriedOn;
    private List<Long> hashResult = List.of();
    /** What the last biome check over all the World Seeds of {@code biomeSearched} left (null before one ran). */
    private List<Long> biomeSurvivors;
    private Set<Long> biomeSearched = Set.of();
    private final AtomicLong biomeChecked = new AtomicLong();
    private volatile long biomeToCheck;
    /** The searches running now (two while the lifting and the pillars race), for the progress bar. */
    private volatile List<SearchMeter> meters = List.of();

    /** Runs are numbered; a run whose number is at most {@code cancelledUpTo} stops. */
    private volatile long run;
    private volatile long cancelledUpTo;

    private Crack(Consumer<List<Long>> seedCandidates, int workerThreads, BiomeCheck biomeCheck) {
        this.seedCandidates = seedCandidates;
        this.biomeCheck = biomeCheck;
        int id = CRACKS.incrementAndGet();
        this.coordinator = Executors.newSingleThreadExecutor(threads("Chunk Base Mod Crack " + id));
        this.racer = Executors.newSingleThreadExecutor(threads("Chunk Base Mod Crack " + id + " pillars"));
        this.workers = Executors.newFixedThreadPool(workerThreads, threads("Chunk Base Mod Crack " + id + " worker"));
    }

    /**
     * A Crack on half the processors (at least one), leaving the rest to the game: its threads run at normal priority,
     * so this bound, not the priority, is what spares the game.
     */
    public static Crack start(Consumer<List<Long>> seedCandidates) {
        return start(seedCandidates, Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
    }

    /** A Crack computing on {@code workerThreads} background threads. */
    public static Crack start(Consumer<List<Long>> seedCandidates, int workerThreads) {
        return new Crack(seedCandidates, workerThreads, null);
    }

    /**
     * A Crack computing on {@code workerThreads} background threads, which falls back on {@code biomeCheck} for the
     * upper 16 bits when the Hashed Seed is spoofed or missing.
     */
    public static Crack start(Consumer<List<Long>> seedCandidates, int workerThreads, BiomeCheck biomeCheck) {
        return new Crack(seedCandidates, workerThreads, biomeCheck);
    }

    /**
     * The biome Observations changed: a biome check waiting for enough of them, or left with several World Seeds,
     * tries again. Cheap otherwise.
     */
    public synchronized void biomesChanged() {
        if (biomeCheck != null) {
            changed();
        }
    }

    /** A structure seen in the world. Repeated Observations are ignored. */
    public synchronized void observe(StructureObservation observation) {
        if (observations.add(observation)) {
            observationCount = observations.size();
            if (observation.kind().lifting()) {
                liftingCount++;
            }
            changed();
        }
    }

    /**
     * The End's pillars seen in the world: their pillar seeds are found at once (2^16 tries), and the pillars path
     * starts once the structures carry {@value CrackProgress#PILLAR_BITS_NEEDED} bits. Only the first is kept: every
     * End of a world has the same pillars.
     */
    public synchronized void observe(PillarObservation pillars) {
        if (this.pillars == null) {
            this.pillars = pillars;
            this.pillarSeeds = List.copyOf(pillars.pillarSeeds());
            changed();
        }
    }

    /** The Hashed Seed sent by the server. */
    public synchronized void hashedSeed(long hashedSeed) {
        if (!this.hashedSeed.equals(OptionalLong.of(hashedSeed))) {
            this.hashedSeed = OptionalLong.of(hashedSeed);
            changed();
        }
    }

    /** Where the Crack stands (never blocks on the computation). */
    public synchronized CrackProgress progress() {
        List<Integer> seeds = pillarSeeds;
        return new CrackProgress(state, CrackProgress.liftingBits(observations), CrackProgress.filterBits(observations),
            observations.size(), structureSeedCount, worldSeedCount, seeds != null, seeds != null ? seeds : List.of(),
            Math.min(biomeChecked.get(), biomeToCheck), biomeToCheck, path, search());
    }

    /** The search further along among those running, or none. */
    private CrackProgress.Search search() {
        CrackProgress.Search best = CrackProgress.Search.NONE;
        for (SearchMeter meter : meters) {
            CrackProgress.Search search = meter.snapshot();
            if (!best.known() || search.known() && search.fraction() > best.fraction()) {
                best = search;
            }
        }
        return best;
    }

    /**
     * Stops the computation within a few milliseconds and reports {@link CrackState#CANCELLED}; the next input starts
     * it again (a cancelled lifting starts over).
     */
    public synchronized void cancel() {
        cancelledUpTo = run;
        state = CrackState.CANCELLED;
    }

    /** Stops the computation and its threads for good. */
    @Override
    public void close() {
        cancel();
        coordinator.shutdownNow();
        racer.shutdownNow();
        workers.shutdownNow();
    }

    private void changed() {
        if (!scheduled && !coordinator.isShutdown()) {
            scheduled = true;
            run = Math.max(run, cancelledUpTo) + 1;
            coordinator.execute(this::compute);
        }
    }

    /** On the coordinator. */
    private void compute() {
        Set<StructureObservation> seen;
        OptionalLong hashed;
        List<Integer> pillarSeeds;
        long thisRun;
        synchronized (this) {
            scheduled = false;
            seen = Set.copyOf(observations);
            hashed = hashedSeed;
            pillarSeeds = this.pillarSeeds;
            thisRun = run;
        }
        BooleanSupplier cancelled = () -> thisRun <= cancelledUpTo;
        try {
            if (cancelled.getAsBoolean()) {
                return;
            }
            CrackState result = step(seen, hashed, pillarSeeds, cancelled);
            List<Long> toPropose = null;
            synchronized (this) {
                if (cancelled.getAsBoolean()) {
                    return;
                }
                state = result;
                if (result == CrackState.FOUND && !worldSeeds.equals(proposed)) {
                    proposed = worldSeeds;
                    toPropose = worldSeeds;
                }
            }
            if (toPropose != null) {
                seedCandidates.accept(toPropose);
            }
        } catch (CancellationException e) {
            // cancel() already says CANCELLED.
        } catch (RuntimeException e) {
            Constants.LOG.error("The Crack failed", e);
            state = CrackState.FAILED;
        }
    }

    /** The state this run reaches; {@code state} only says RUNNING meanwhile. */
    private CrackState step(Set<StructureObservation> seen, OptionalLong hashed, List<Integer> pillarSeeds,
                            BooleanSupplier cancelled) {
        if (structureSeeds == null) {
            boolean lifting = CrackProgress.liftingBits(seen) >= CrackProgress.LIFTING_BITS_NEEDED;
            boolean pillarsPath = pillarSeeds != null
                && CrackProgress.liftingBits(seen) + CrackProgress.filterBits(seen) >= CrackProgress.PILLAR_BITS_NEEDED;
            if (!lifting && !pillarsPath) {
                return CrackState.NEED_MORE_DATA;
            }
            running(cancelled);
            Found found;
            if (pillarsPath) {
                found = race(seen, pillarSeeds, cancelled);
            } else {
                // A lifting started with few structures may have hundreds of lower bits to lift (minutes); structures
                // seen meanwhile filter far more, and the lower bits take under 0.1 s: start over with them (next run),
                // as with the pillars, which may give the faster path.
                long count = liftingCount(seen);
                BooleanSupplier superseded = () -> cancelled.getAsBoolean() || liftingCount > count || this.pillarSeeds != null;
                SearchMeter meter = new SearchMeter();
                meters = List.of(meter);
                try {
                    found = new Found(Lifting.structureSeeds(seen, workers, superseded, meter), seen, CrackProgress.Path.LIFTING);
                } finally {
                    meters = List.of();
                }
            }
            structureSeeds = new HashSet<>(found.structureSeeds);
            liftedFrom = found.from;
            path = found.path;
            pillarsApplied = false;
        } else if (!liftedFrom.containsAll(seen)) {
            structureSeeds = Lifting.reduce(structureSeeds, seen);
            liftedFrom = seen;
        }
        if (pillarSeeds != null && !pillarsApplied) {
            // TimeMachine#pokeStructureReduce: the pillars narrow down what the lifting found.
            structureSeeds.removeIf(seed -> !pillarSeeds.contains(Pillars.pillarSeed(seed)));
            pillarsApplied = true;
        }
        structureSeedCount = structureSeeds.size();
        if (structureSeeds.isEmpty()) {
            return CrackState.FAILED;
        }
        if (structureSeeds.size() > MAX_STRUCTURE_SEEDS_FOR_HASH || hashed.isEmpty() && biomeCheck == null) {
            return CrackState.NEED_MORE_DATA;
        }
        if (hashed.isPresent()) {
            if (hashTriedOn == null || hashTried != hashed.getAsLong() || !hashTriedOn.equals(structureSeeds)) {
                // 2^16 hashes per Structure Seed: not again for every new biome Observation.
                running(cancelled);
                hashResult = List.copyOf(Lifting.worldSeeds(structureSeeds, hashed.getAsLong(), cancelled));
                hashTried = hashed.getAsLong();
                hashTriedOn = Set.copyOf(structureSeeds);
            }
            worldSeeds = hashResult;
            worldSeedCount = worldSeeds.size();
            if (!worldSeeds.isEmpty() || biomeCheck == null) {
                return worldSeeds.isEmpty() ? CrackState.FAILED : CrackState.FOUND;
            }
            // The Hashed Seed fits none of the Structure Seeds: the server spoofs it. The biomes tell instead.
        }
        return fromBiomes(seen.size(), cancelled);
    }

    /**
     * The upper 16 bits from the biome Observations (ticket 19): FOUND with a single World Seed that fits, FAILED
     * with none, NEED_MORE_DATA while the Observations are too few or fit several. Once a search over all the World
     * Seeds ran, later Observations only recheck the World Seeds it left (the true one is among them). A check in
     * progress starts over when structures arrive.
     */
    private CrackState fromBiomes(int observed, BooleanSupplier cancelled) {
        Optional<BiomeCheck.Snapshot> snapshot = biomeCheck.snapshot();
        worldSeeds = List.of();
        if (snapshot.isEmpty()) {
            worldSeedCount = 0;
            return CrackState.NEED_MORE_DATA;
        }
        BiomeCheck.Snapshot biomes = snapshot.get();
        List<Long> survivors;
        if (biomeSurvivors != null && !biomeSurvivors.isEmpty() && biomeSearched.containsAll(structureSeeds)) {
            survivors = biomeSurvivors.stream()
                .filter(seed -> structureSeeds.contains(UpperBits.structureSeed(seed)) && biomes.fits(seed))
                .toList();
        } else {
            biomeChecked.set(0);
            biomeToCheck = UpperBits.PER_STRUCTURE_SEED * structureSeeds.size();
            running(cancelled);
            // Structures seen meanwhile reduce the Structure Seeds at little cost, and the check is 0.1 ms per World
            // Seed: start over with them (next run), as the lifting does.
            meters = List.of(new SearchMeter(biomeChecked, biomeToCheck));
            try {
                survivors = UpperBits.fromBiomes(structureSeeds, biomes, workers,
                    () -> cancelled.getAsBoolean() || observationCount > observed, biomeChecked);
            } finally {
                meters = List.of();
            }
            biomeSearched = Set.copyOf(structureSeeds);
        }
        biomeSurvivors = survivors;
        worldSeedCount = survivors.size();
        if (survivors.size() == 1) {
            worldSeeds = survivors;
            return CrackState.FOUND;
        }
        return survivors.isEmpty() ? CrackState.FAILED : CrackState.NEED_MORE_DATA;
    }

    /** Structure Seeds found, the Observations they were found from, and by which path. */
    private record Found(Set<Long> structureSeeds, Set<StructureObservation> from, CrackProgress.Path path) {
    }

    private static long liftingCount(Set<StructureObservation> observations) {
        return observations.stream().filter(o -> o.kind().lifting()).count();
    }

    /**
     * The pillars path (2^32 tries per pillar seed, on the racer thread) against the lifting (on this thread, once
     * the lifting structures carry their 40 bits, started over when more arrive): the first to finish wins and the
     * other stops. Both put their tasks on the same worker pool.
     */
    private Found race(Set<StructureObservation> seen, List<Integer> pillarSeeds, BooleanSupplier cancelled) {
        AtomicBoolean liftingWon = new AtomicBoolean();
        SearchMeter pillarsMeter = new SearchMeter();
        meters = List.of(pillarsMeter);
        try {
            return race(seen, pillarSeeds, cancelled, liftingWon, pillarsMeter);
        } finally {
            meters = List.of();
        }
    }

    private Found race(Set<StructureObservation> seen, List<Integer> pillarSeeds, BooleanSupplier cancelled,
                       AtomicBoolean liftingWon, SearchMeter pillarsMeter) {
        CompletableFuture<Found> pillarsPath = CompletableFuture.supplyAsync(() -> new Found(
            Pillars.structureSeeds(pillarSeeds, seen, workers, () -> cancelled.getAsBoolean() || liftingWon.get(), pillarsMeter), seen,
            CrackProgress.Path.PILLARS), racer);
        Found lifted = null;
        while (lifted == null && !cancelled.getAsBoolean() && !pillarsPath.isDone()) {
            Set<StructureObservation> now;
            synchronized (this) {
                now = Set.copyOf(observations);
            }
            if (CrackProgress.liftingBits(now) < CrackProgress.LIFTING_BITS_NEEDED) {
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new CancellationException();
                }
                continue;
            }
            long count = liftingCount(now);
            SearchMeter liftingMeter = new SearchMeter();
            meters = List.of(pillarsMeter, liftingMeter);
            try {
                lifted = new Found(Lifting.structureSeeds(now, workers,
                    () -> cancelled.getAsBoolean() || pillarsPath.isDone() || liftingCount > count, liftingMeter), now,
                    CrackProgress.Path.LIFTING);
            } catch (CancellationException e) {
                // Superseded by more lifting structures, beaten by the pillars, or cancelled: the loop tells which.
            } finally {
                meters = List.of(pillarsMeter);
            }
        }
        if (lifted != null && liftingWon.compareAndSet(false, true)) {
            return lifted;
        }
        if (cancelled.getAsBoolean()) {
            throw new CancellationException();
        }
        try {
            return pillarsPath.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw e;
        }
    }

    private synchronized void running(BooleanSupplier cancelled) {
        if (!cancelled.getAsBoolean()) {
            state = CrackState.RUNNING;
        }
    }

    private static ThreadFactory threads(String name) {
        AtomicInteger count = new AtomicInteger();
        return task -> {
            Thread thread = new Thread(task, name + " #" + count.incrementAndGet());
            thread.setDaemon(true);
            // Normal priority: on Windows a lower one (lowest or below normal) is starved by any busy process of
            // normal priority, and the Crack stalled (a 1.5 s lifting past 120 s with 16 busy threads on 16 cores,
            // ticket 23). The game is spared by the bounded worker count instead (half the processors by default).
            // Linux and macOS ignore Java priorities by default, so this is how the Crack already ran there.
            thread.setPriority(Thread.NORM_PRIORITY);
            return thread;
        };
    }
}
