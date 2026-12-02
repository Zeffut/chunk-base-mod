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
 * The Crack of one played world, from join to disconnect (ticket 16), driven by the player (ticket 25). It is off by
 * default. Once the player starts it ({@link #start()}, or the automatic collection of the settings,
 * {@link #autoCollect(boolean)}), it records the structure Observations made in play once each, and the End's pillars
 * (ticket 18), and keeps them in the world's Seed Profile so that a Crack spans sessions (whether it collects is kept
 * there too). It never computes by itself: once the {@link CrackRequirements} of a path are met the player asks for it
 * ({@link #compute()}), and a {@link Crack} then runs on the Observations, those recorded meanwhile included, until it
 * is cancelled, stopped, reset, or the World Seed is confirmed. The Seed Candidates found go to {@code seedCandidates},
 * meant to be Seed Resolution's port:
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
         * pillars and {@value CrackProgress#PILLAR_BITS_NEEDED} bits of any structures. The player may crack the seed.
         */
        ENOUGH_BITS,
        /** The Crack found the World Seed (handed to Seed Resolution for verification). */
        SEED_FOUND,
        /** The Observations admit no World Seed. */
        FAILED
    }

    /** What {@link #compute()} did. */
    public enum Compute {
        /** The Crack computes now. */
        STARTED,
        /** It already did. */
        ALREADY_COMPUTING,
        /** No path has its requirements yet ({@link CrackStatus#requirements()} says what is missing). */
        NEED_MORE_DATA,
        /** The World Seed is confirmed, or a remembered one is still being checked: nothing to crack now. */
        SEED_KNOWN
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
    /** The player started the Crack on this world (kept in the Seed Profile). */
    private boolean collecting;
    /** The settings collect on every server whose World Seed is unknown. */
    private boolean autoCollect;
    /** The player stopped the Crack in this session: the automatic collection waits for the next one. */
    private boolean stoppedThisSession;
    /** The player asked the Crack to compute. */
    private boolean computeWanted;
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
     * Seed is already confirmed, nor before the player asks.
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
            session.collecting = stored.collecting();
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
     * A structure seen in the world. Returns whether it is new and was recorded (a known one, or any while the Crack
     * does not collect, is ignored).
     */
    public synchronized boolean observe(StructureObservation observation) {
        boolean before = enoughBits();
        if (!collects() || !observations.add(observation)) {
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
     * of pillars), and none while the Crack does not collect.
     */
    public synchronized boolean observe(PillarObservation pillars) {
        boolean before = enoughBits();
        if (!collects() || this.pillars != null) {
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
     * Whether the Crack may compute: true while the World Seed is not confirmed (and no remembered one is being
     * checked). Turned off, it also ends a computation the player asked for. Observations are recorded either way.
     */
    public synchronized void activate(boolean wanted) {
        if (active == wanted || closed) {
            return;
        }
        active = wanted;
        if (!wanted) {
            computeWanted = false;
        }
        update();
    }

    /**
     * The player starts the Crack: it records the structures and pillars met from now on, in later sessions on this
     * world too (kept in the Seed Profile), until {@link #stop()}. It does not compute until {@link #compute()}.
     */
    public synchronized void start() {
        if (closed) {
            return;
        }
        stoppedThisSession = false;
        if (!collecting) {
            collecting = true;
            save();
        }
    }

    /**
     * The player stops the Crack: it neither records nor computes any more, and the automatic collection waits for
     * the next session. The Observations recorded are kept.
     */
    public synchronized void stop() {
        if (closed) {
            return;
        }
        stoppedThisSession = true;
        computeWanted = false;
        update();
        if (collecting) {
            collecting = false;
            save();
        }
    }

    /** The settings' automatic collection: the Crack collects without a {@link #start()} (not kept in the profile). */
    public synchronized void autoCollect(boolean auto) {
        autoCollect = auto;
    }

    /**
     * The player asks the Crack to compute, which it does from now on, on the Observations recorded and those to
     * come, until {@link #cancel()}, {@link #stop()}, {@link #reset()} or the World Seed is confirmed. Refused while
     * no path has its requirements.
     */
    public synchronized Compute compute() {
        if (closed || !active) {
            return Compute.SEED_KNOWN;
        }
        if (computeWanted) {
            return Compute.ALREADY_COMPUTING;
        }
        if (!requirements().met()) {
            return Compute.NEED_MORE_DATA;
        }
        computeWanted = true;
        update();
        return Compute.STARTED;
    }

    /** The player stops the computation; the Crack still collects if it did. */
    public synchronized void cancel() {
        if (computeWanted && !closed) {
            computeWanted = false;
            update();
        }
    }

    /**
     * Starts over: forgets every structure Observation (here and in the Seed Profile) and ends the computation, the
     * way out of {@link CrackState#FAILED} after a wrong Observation. The collection goes on if it ran.
     */
    public synchronized void reset() {
        if (closed) {
            return;
        }
        computeWanted = false;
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
        CrackRequirements requirements = requirements();
        boolean computing = crack != null;
        return new CrackStatus(progress, Collections.unmodifiableMap(perKind), collects(), computing, requirements,
            hint(progress, computing, requirements));
    }

    private CrackRequirements requirements() {
        return CrackRequirements.of(observations, pillars != null, pillarSeeds, hashedSeed.isPresent());
    }

    /** Whether structures and pillars met are recorded now. */
    private boolean collects() {
        return !closed && (collecting || autoCollect && !stoppedThisSession);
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

    private CrackStatus.Hint hint(CrackProgress progress, boolean computing, CrackRequirements requirements) {
        if (!computing) {
            if (progress.state() == CrackState.FOUND) {
                return CrackStatus.Hint.DONE;
            }
            if (requirements.met()) {
                return CrackStatus.Hint.READY;
            }
            if (!collects()) {
                return CrackStatus.Hint.NOT_STARTED;
            }
            return requirements.pillarsSeen() ? CrackStatus.Hint.FIND_ANY_STRUCTURES : CrackStatus.Hint.FIND_STRUCTURES;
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

    /** Runs a Crack exactly while it is wanted: asked by the player, and the World Seed not confirmed. */
    private void update() {
        boolean wanted = active && computeWanted && !closed;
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
        return requirements().met();
    }

    private void save() {
        SeedProfiles.StoredCrack snapshot = new SeedProfiles.StoredCrack(List.copyOf(observations), collecting,
            Optional.ofNullable(pillars));
        io.execute(() -> profiles.saveCrack(world, snapshot));
    }
}
