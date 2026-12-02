package dev.zeffut.seedatlas.crack;

import dev.zeffut.seedatlas.seed.PlayedWorld;
import dev.zeffut.seedatlas.seed.SeedProfiles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * The Crack of one played world, from join to disconnect (ticket 16). It records the structure Observations made in
 * play once each, keeps them in the world's Seed Profile so that a Crack spans sessions, and runs a {@link Crack} on
 * them while it is wanted: the player has not paused it and the World Seed is not confirmed yet. The Seed Candidates
 * found go to {@code seedCandidates}, meant to be Seed Resolution's port:
 *
 * <pre>{@code CrackSession.open(world, profiles, seeds -> resolution.propose(SeedSource.CRACK, seeds), io)}</pre>
 *
 * <p>Inputs are accepted from any thread and return at once; the Crack computes on its own threads and the Seed
 * Profile is written on {@code io}.
 */
public final class CrackSession implements AutoCloseable {

    /** The steps worth a chat message. */
    public enum Milestone {
        /** The first structure of this Crack was recorded. */
        FIRST_STRUCTURE,
        /** The structures now carry the {@value CrackProgress#LIFTING_BITS_NEEDED} bits the lifting needs. */
        ENOUGH_BITS,
        /** The Crack found the World Seed (handed to Seed Resolution for verification). */
        SEED_FOUND,
        /** The Observations admit no World Seed. */
        FAILED
    }

    private final PlayedWorld world;
    private final SeedProfiles profiles;
    private final Consumer<List<Long>> seedCandidates;
    private final Executor io;
    private final int workerThreads;

    // Guarded by this.
    private final Set<StructureObservation> observations = new LinkedHashSet<>();
    private OptionalLong hashedSeed = OptionalLong.empty();
    private boolean active;
    private boolean paused;
    private boolean closed;
    private Crack crack;
    /** What the last Crack reached, shown while none runs. */
    private CrackProgress stopped;
    private final List<Milestone> milestones = new ArrayList<>();
    private CrackState announced = CrackState.NEED_MORE_DATA;

    private CrackSession(PlayedWorld world, SeedProfiles profiles, Consumer<List<Long>> seedCandidates, Executor io,
                         int workerThreads) {
        this.world = world;
        this.profiles = profiles;
        this.seedCandidates = seedCandidates;
        this.io = io;
        this.workerThreads = workerThreads;
    }

    /**
     * The Crack of {@code world}, with the Observations its Seed Profile kept (read synchronously: one small local
     * file). Inactive until {@link #activate(boolean)}: nothing is computed before the game knows whether the World
     * Seed is already confirmed.
     */
    public static CrackSession open(PlayedWorld world, SeedProfiles profiles, Consumer<List<Long>> seedCandidates, Executor io) {
        return open(world, profiles, seedCandidates, io, Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
    }

    /** As {@link #open(PlayedWorld, SeedProfiles, Consumer, Executor)}, the Crack computing on {@code workerThreads}. */
    public static CrackSession open(PlayedWorld world, SeedProfiles profiles, Consumer<List<Long>> seedCandidates, Executor io,
                                    int workerThreads) {
        CrackSession session = new CrackSession(world, profiles, seedCandidates, io, workerThreads);
        SeedProfiles.StoredCrack stored = profiles.crack(world);
        synchronized (session) {
            session.observations.addAll(stored.observations());
            session.paused = stored.paused();
        }
        return session;
    }

    public PlayedWorld world() {
        return world;
    }

    /** The structure Observations recorded, in the order they were made. */
    public synchronized List<StructureObservation> observations() {
        return List.copyOf(observations);
    }

    /**
     * A structure seen in the world. Returns whether it is new and was recorded (a known one, or any while the
     * Crack is paused, is ignored).
     */
    public synchronized boolean observe(StructureObservation observation) {
        double before = bits();
        if (closed || paused || !observations.add(observation)) {
            return false;
        }
        if (observations.size() == 1) {
            milestones.add(Milestone.FIRST_STRUCTURE);
        }
        if (before < CrackProgress.LIFTING_BITS_NEEDED && bits() >= CrackProgress.LIFTING_BITS_NEEDED) {
            milestones.add(Milestone.ENOUGH_BITS);
        }
        if (crack != null) {
            crack.observe(observation);
        }
        save();
        return true;
    }

    /** The Hashed Seed sent by the server. */
    public synchronized void hashedSeed(long hashedSeed) {
        this.hashedSeed = OptionalLong.of(hashedSeed);
        if (crack != null) {
            crack.hashedSeed(hashedSeed);
        }
    }

    /**
     * Whether the Crack should compute: true while the World Seed is not confirmed. Observations are recorded either
     * way.
     */
    public synchronized void activate(boolean wanted) {
        if (active == wanted || closed) {
            return;
        }
        active = wanted;
        update();
    }

    /** The player stops the Crack: nothing is computed or recorded until {@link #resume()}, in later sessions too. */
    public synchronized void pause() {
        if (!paused && !closed) {
            paused = true;
            update();
            save();
        }
    }

    /** The player lets the Crack go on from the Observations recorded so far. */
    public synchronized void resume() {
        if (paused && !closed) {
            paused = false;
            update();
            save();
        }
    }

    /**
     * Starts over: forgets every structure Observation (here and in the Seed Profile) and stops the Crack, the way
     * out of {@link CrackState#FAILED} after a wrong Observation. A paused Crack stays paused.
     */
    public synchronized void reset() {
        if (closed) {
            return;
        }
        stopCrack();
        stopped = null;
        observations.clear();
        update();
        save();
    }

    /** Where the Crack stands (never blocks on the computation). */
    public synchronized CrackStatus status() {
        CrackProgress progress = crack != null ? crack.progress()
            : stopped != null && stopped.observations() == observations.size() ? stopped
            : new CrackProgress(CrackState.NEED_MORE_DATA, bits(), observations.size(), 0, 0);
        Map<StructureObservation.Kind, Integer> perKind = new EnumMap<>(StructureObservation.Kind.class);
        observations.forEach(o -> perKind.merge(o.kind(), 1, Integer::sum));
        return new CrackStatus(progress, Collections.unmodifiableMap(perKind), paused, hint(progress));
    }

    /** The steps reached since the last call, each once, for chat messages. */
    public synchronized List<Milestone> takeMilestones() {
        CrackState state = status().progress().state();
        if (state != announced && (state == CrackState.FOUND || state == CrackState.FAILED)) {
            milestones.add(state == CrackState.FOUND ? Milestone.SEED_FOUND : Milestone.FAILED);
        }
        announced = state;
        List<Milestone> taken = List.copyOf(milestones);
        milestones.clear();
        return taken;
    }

    private CrackStatus.Hint hint(CrackProgress progress) {
        if (paused) {
            return CrackStatus.Hint.PAUSED;
        }
        return switch (progress.state()) {
            case FOUND -> CrackStatus.Hint.DONE;
            case FAILED -> CrackStatus.Hint.RESET;
            case RUNNING, CANCELLED -> CrackStatus.Hint.COMPUTING;
            case NEED_MORE_DATA -> progress.liftingBits() < CrackProgress.LIFTING_BITS_NEEDED ? CrackStatus.Hint.FIND_STRUCTURES
                : progress.structureSeedCandidates() > Crack.MAX_STRUCTURE_SEEDS_FOR_HASH ? CrackStatus.Hint.KEEP_COLLECTING
                : progress.structureSeedCandidates() > 0 && hashedSeed.isEmpty() ? CrackStatus.Hint.WAIT_HASHED_SEED
                : CrackStatus.Hint.COMPUTING;
        };
    }

    /** Stops the Crack and its threads for good. */
    @Override
    public synchronized void close() {
        stopCrack();
        closed = true;
    }

    /** Runs a Crack exactly while it is wanted. */
    private void update() {
        boolean wanted = active && !paused && !closed;
        if (wanted && crack == null) {
            startCrack();
        } else if (!wanted) {
            stopCrack();
        }
    }

    private void startCrack() {
        crack = Crack.start(seedCandidates, workerThreads);
        observations.forEach(crack::observe);
        hashedSeed.ifPresent(crack::hashedSeed);
    }

    private void stopCrack() {
        if (crack != null) {
            CrackProgress progress = crack.progress();
            crack.close();
            crack = null;
            stopped = progress.state() == CrackState.RUNNING ? new CrackProgress(CrackState.CANCELLED,
                progress.liftingBits(), progress.observations(), progress.structureSeedCandidates(),
                progress.worldSeedCandidates()) : progress;
        }
    }

    private double bits() {
        double bits = 0;
        for (StructureObservation observation : observations) {
            bits += Lifting.bits(observation.kind());
        }
        return bits;
    }

    private void save() {
        SeedProfiles.StoredCrack snapshot = new SeedProfiles.StoredCrack(List.copyOf(observations), paused);
        io.execute(() -> profiles.saveCrack(world, snapshot));
    }
}
