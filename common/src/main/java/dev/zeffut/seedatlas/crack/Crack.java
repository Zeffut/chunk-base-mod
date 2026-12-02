package dev.zeffut.seedatlas.crack;

import dev.zeffut.seedatlas.Constants;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The built-in Crack (ADR-0003, ADR-0006): finds the World Seed of a played world from Observations, with the
 * lifting path of SeedcrackerX. Structure Observations (desert pyramids, jungle pyramids, swamp huts, igloos,
 * shipwrecks) give the 48-bit Structure Seed once they carry {@value CrackProgress#LIFTING_BITS_NEEDED} bits; the
 * filters (buried treasures, monuments, trial chambers, end cities) narrow those Structure Seeds down; the Hashed Seed
 * then gives the upper 16 bits. The Seed Candidates found go to the listener, which is meant to be the
 * Seed Sources' port of Seed Resolution:
 *
 * <pre>{@code Crack crack = Crack.start(seeds -> resolution.propose(SeedSource.CRACK, seeds));}</pre>
 *
 * <p>Inputs are accepted from any thread and return at once. The computation runs on the Crack's own daemon
 * threads: one coordinator and a bounded pool of workers. Each new input reruns what it affects: the lifting runs
 * once, later structures only reduce the Structure Seeds found (a lifting still in progress starts over with them,
 * which is cheaper). Never computes before enough bits are observed.
 */
public final class Crack implements AutoCloseable {

    /** Above this many Structure Seeds, SeedcrackerX asks for more structures rather than trying the Hashed Seed. */
    static final int MAX_STRUCTURE_SEEDS_FOR_HASH = 1000;

    private static final AtomicInteger CRACKS = new AtomicInteger();

    private final Consumer<List<Long>> seedCandidates;
    private final ExecutorService coordinator;
    private final ExecutorService workers;

    // Inputs, guarded by this.
    private final Set<StructureObservation> observations = new LinkedHashSet<>();
    private OptionalLong hashedSeed = OptionalLong.empty();
    private boolean scheduled;
    /**
     * Lifting structures in {@code observations}, read by a lifting in progress to start over with more of them (a
     * filter does not change the lower bits to lift: it is applied once the lifting is done).
     */
    private volatile int liftingCount;

    // Results, written by the coordinator only.
    private volatile CrackState state = CrackState.NEED_MORE_DATA;
    private volatile int structureSeedCount;
    private volatile int worldSeedCount;
    private Set<Long> structureSeeds;
    private Set<StructureObservation> liftedFrom = Set.of();
    private List<Long> worldSeeds = List.of();
    private List<Long> proposed = List.of();

    /** Runs are numbered; a run whose number is at most {@code cancelledUpTo} stops. */
    private volatile long run;
    private volatile long cancelledUpTo;

    private Crack(Consumer<List<Long>> seedCandidates, int workerThreads) {
        this.seedCandidates = seedCandidates;
        int id = CRACKS.incrementAndGet();
        this.coordinator = Executors.newSingleThreadExecutor(threads("Seed Atlas Crack " + id));
        this.workers = Executors.newFixedThreadPool(workerThreads, threads("Seed Atlas Crack " + id + " worker"));
    }

    /** A Crack on half the processors (at least one), leaving the rest to the game. */
    public static Crack start(Consumer<List<Long>> seedCandidates) {
        return start(seedCandidates, Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
    }

    /** A Crack computing on {@code workerThreads} background threads. */
    public static Crack start(Consumer<List<Long>> seedCandidates, int workerThreads) {
        return new Crack(seedCandidates, workerThreads);
    }

    /** A structure seen in the world. Repeated Observations are ignored. */
    public synchronized void observe(StructureObservation observation) {
        if (observations.add(observation)) {
            if (observation.kind().lifting()) {
                liftingCount++;
            }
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
        return new CrackProgress(state, CrackProgress.liftingBits(observations), CrackProgress.filterBits(observations),
            observations.size(), structureSeedCount, worldSeedCount);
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
        long thisRun;
        synchronized (this) {
            scheduled = false;
            seen = Set.copyOf(observations);
            hashed = hashedSeed;
            thisRun = run;
        }
        BooleanSupplier cancelled = () -> thisRun <= cancelledUpTo;
        try {
            if (cancelled.getAsBoolean()) {
                return;
            }
            CrackState result = step(seen, hashed, cancelled);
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
    private CrackState step(Set<StructureObservation> seen, OptionalLong hashed, BooleanSupplier cancelled) {
        if (structureSeeds == null) {
            if (CrackProgress.liftingBits(seen) < CrackProgress.LIFTING_BITS_NEEDED) {
                return CrackState.NEED_MORE_DATA;
            }
            running(cancelled);
            // A lifting started with few structures may have hundreds of lower bits to lift (minutes); structures
            // seen meanwhile filter far more, and the lower bits take under 0.1 s: start over with them (next run).
            long lifting = seen.stream().filter(o -> o.kind().lifting()).count();
            BooleanSupplier superseded = () -> cancelled.getAsBoolean() || liftingCount > lifting;
            structureSeeds = Lifting.structureSeeds(seen, workers, superseded);
            liftedFrom = seen;
        } else if (!liftedFrom.containsAll(seen)) {
            structureSeeds = Lifting.reduce(structureSeeds, seen);
            liftedFrom = seen;
        }
        structureSeedCount = structureSeeds.size();
        if (structureSeeds.isEmpty()) {
            return CrackState.FAILED;
        }
        if (hashed.isEmpty() || structureSeeds.size() > MAX_STRUCTURE_SEEDS_FOR_HASH) {
            return CrackState.NEED_MORE_DATA;
        }
        running(cancelled);
        worldSeeds = List.copyOf(Lifting.worldSeeds(structureSeeds, hashed.getAsLong(), cancelled));
        worldSeedCount = worldSeeds.size();
        return worldSeeds.isEmpty() ? CrackState.FAILED : CrackState.FOUND;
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
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        };
    }
}
