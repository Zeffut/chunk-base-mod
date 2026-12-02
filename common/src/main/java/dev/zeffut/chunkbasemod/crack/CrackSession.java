package dev.zeffut.chunkbasemod.crack;

import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * The Crack of one played world, from join to disconnect (ticket 16). It records the structure Observations made in
 * play once each, and the End's pillars (ticket 18), keeps them in the world's Seed Profile so that a Crack spans sessions, and runs a {@link Crack} on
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
        /** The End's pillars were recorded. */
        PILLARS,
        /**
         * The Observations are now enough to search: {@value CrackProgress#LIFTING_BITS_NEEDED} lifting bits, or the
         * pillars and {@value CrackProgress#PILLAR_BITS_NEEDED} bits of any structures.
         */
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
    /** Seed Resolution's biome Observations, for the upper bits without a Hashed Seed (ticket 19); null without. */
    private final BiomeCheck biomeCheck;

    // Guarded by this.
    private final Set<StructureObservation> observations = new LinkedHashSet<>();
    private OptionalLong hashedSeed = OptionalLong.empty();
    private PillarObservation pillars;
    /** The pillar seeds of {@code pillars} (2^16 tries: found once). */
    private List<Integer> pillarSeeds = List.of();
    private boolean active;
    private boolean paused;
    private boolean closed;
    private Crack crack;
    /** What the last Crack reached, shown while none runs. */
    private CrackProgress stopped;
    private final List<Milestone> milestones = new ArrayList<>();
    private CrackState announced = CrackState.NEED_MORE_DATA;

    private CrackSession(PlayedWorld world, SeedProfiles profiles, Consumer<List<Long>> seedCandidates, Executor io,
                         int workerThreads, BiomeCheck biomeCheck) {
        this.biomeCheck = biomeCheck;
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
        return open(world, profiles, seedCandidates, io, workerThreads, null);
    }

    /**
     * As {@link #open(PlayedWorld, SeedProfiles, Consumer, Executor, int)}, falling back on {@code biomeCheck} (Seed
     * Resolution's biome Observations) for the upper 16 bits when the Hashed Seed is spoofed or missing (ticket 19).
     */
    public static CrackSession open(PlayedWorld world, SeedProfiles profiles, Consumer<List<Long>> seedCandidates, Executor io,
                                    int workerThreads, BiomeCheck biomeCheck) {
        CrackSession session = new CrackSession(world, profiles, seedCandidates, io, workerThreads, biomeCheck);
        SeedProfiles.StoredCrack stored = profiles.crack(world);
        synchronized (session) {
            session.observations.addAll(stored.observations());
            session.paused = stored.paused();
            stored.pillars().ifPresent(session::setPillars);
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
        boolean before = enoughBits();
        if (closed || paused || !observations.add(observation)) {
            return false;
        }
        if (observations.size() == 1) {
            milestones.add(Milestone.FIRST_STRUCTURE);
        }
        if (!before && enoughBits()) {
            milestones.add(Milestone.ENOUGH_BITS);
        }
        if (crack != null) {
            crack.observe(observation);
        }
        save();
        return true;
    }

    /**
     * The End's pillars seen in the world. Returns whether they were recorded: only the first are (a world has one set
     * of pillars), and none while the Crack is paused.
     */
    public synchronized boolean observe(PillarObservation pillars) {
        boolean before = enoughBits();
        if (closed || paused || this.pillars != null) {
            return false;
        }
        setPillars(pillars);
        milestones.add(Milestone.PILLARS);
        if (!before && enoughBits()) {
            milestones.add(Milestone.ENOUGH_BITS);
        }
        if (crack != null) {
            crack.observe(pillars);
        }
        save();
        return true;
    }

    /** Whether the End's pillars are recorded (they need not be looked for any more). */
    public synchronized boolean pillarsSeen() {
        return pillars != null;
    }

    /** The Hashed Seed sent by the server. */
    public synchronized void hashedSeed(long hashedSeed) {
        this.hashedSeed = OptionalLong.of(hashedSeed);
        if (crack != null) {
            crack.hashedSeed(hashedSeed);
        }
    }

    /** The biome Observations changed (a new biome was seen): a biome check that waits for them goes on. */
    public synchronized void biomesChanged() {
        if (crack != null) {
            crack.biomesChanged();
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
        pillars = null;
        pillarSeeds = List.of();
        update();
        save();
    }

    /** Where the Crack stands (never blocks on the computation). */
    public synchronized CrackStatus status() {
        CrackProgress progress = crack != null ? crack.progress()
            : stopped != null && stopped.observations() == observations.size() && stopped.pillarsSeen() == (pillars != null) ? stopped
            : idleProgress();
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
            case RUNNING, CANCELLED -> progress.biomeCheckRunning() ? CrackStatus.Hint.BIOME_CHECK : CrackStatus.Hint.COMPUTING;
            case NEED_MORE_DATA -> !progress.enoughBits()
                ? progress.pillarsSeen() ? CrackStatus.Hint.FIND_ANY_STRUCTURES : CrackStatus.Hint.FIND_STRUCTURES
                : progress.structureSeedCandidates() > Crack.MAX_STRUCTURE_SEEDS_FOR_HASH ? CrackStatus.Hint.KEEP_COLLECTING
                : progress.structureSeedCandidates() > 0 && biomeCheck != null ? CrackStatus.Hint.FIND_BIOMES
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
        crack = biomeCheck != null ? Crack.start(seedCandidates, workerThreads, biomeCheck) : Crack.start(seedCandidates, workerThreads);
        observations.forEach(crack::observe);
        if (pillars != null) {
            crack.observe(pillars);
        }
        hashedSeed.ifPresent(crack::hashedSeed);
    }

    private void stopCrack() {
        if (crack != null) {
            CrackProgress progress = crack.progress();
            crack.close();
            crack = null;
            stopped = progress.state() == CrackState.RUNNING ? progress.withState(CrackState.CANCELLED) : progress;
        }
    }

    /** The progress while no Crack runs: what the Observations give, nothing computed. */
    private CrackProgress idleProgress() {
        return new CrackProgress(CrackState.NEED_MORE_DATA, CrackProgress.liftingBits(observations),
            CrackProgress.filterBits(observations), observations.size(), 0, 0, pillars != null, pillarSeeds);
    }

    private void setPillars(PillarObservation pillars) {
        this.pillars = pillars;
        this.pillarSeeds = List.copyOf(pillars.pillarSeeds());
    }

    private boolean enoughBits() {
        return new CrackProgress(CrackState.NEED_MORE_DATA, CrackProgress.liftingBits(observations),
            CrackProgress.filterBits(observations), observations.size(), 0, 0, pillars != null, List.of()).enoughBits();
    }

    private void save() {
        SeedProfiles.StoredCrack snapshot = new SeedProfiles.StoredCrack(List.copyOf(observations), paused,
            Optional.ofNullable(pillars));
        io.execute(() -> profiles.saveCrack(world, snapshot));
    }
}
