package dev.zeffut.chunkbasemod.crack;

import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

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
 * <p>World Fingerprints (ticket 39): every Observation is kept with the Hashed Seed the server sent when it was made,
 * the world it was seen in. While that Hashed Seed is reliable ({@link #fingerprintsReliable(boolean)}), the Crack
 * never mixes worlds: it only counts the Observations of the current Hashed Seed and those of an unknown world (made
 * before ticket 39, or before any Hashed Seed came). {@link #setAside(OptionalLong)} takes the others (or all) out,
 * {@link #restore} puts them back.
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
    /** The World Fingerprint each Observation was made in, for those made with a Hashed Seed. */
    private final Map<StructureObservation, Long> fingerprints = new HashMap<>();
    private OptionalLong hashedSeed = OptionalLong.empty();
    /** Whether the Hashed Seed tells this server's worlds apart (kept in the Seed Profile). */
    private boolean fingerprintsReliable = true;
    private PillarObservation pillars;
    private OptionalLong pillarsFingerprint = OptionalLong.empty();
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
        boolean reliable = profiles.fingerprint(world).reliable();
        synchronized (session) {
            session.observations.addAll(stored.observations());
            session.fingerprints.putAll(stored.fingerprints());
            session.collecting = stored.collecting();
            stored.pillars().ifPresent(session::setPillars);
            session.pillarsFingerprint = stored.pillarsFingerprint();
            session.fingerprintsReliable = reliable;
        }
        return session;
    }

    public PlayedWorld world() {
        return world;
    }

    /** The structure Observations recorded, in the order they were made (those of every world). */
    public synchronized List<StructureObservation> observations() {
        return List.copyOf(observations);
    }

    /**
     * The structure Observations the Crack counts, in the order they were made: while the Hashed Seed is reliable,
     * those of the current world and of an unknown world; else all of them.
     */
    public synchronized List<StructureObservation> usedObservations() {
        return used().stream().toList();
    }

    /** The World Fingerprint {@code observation} was made in, if it was recorded with one. */
    public synchronized OptionalLong fingerprint(StructureObservation observation) {
        Long fingerprint = fingerprints.get(observation);
        return fingerprint != null ? OptionalLong.of(fingerprint) : OptionalLong.empty();
    }

    /** The current World Fingerprint: the Hashed Seed the server sent, if any. */
    public synchronized OptionalLong currentFingerprint() {
        return hashedSeed;
    }

    /**
     * Whether the recorded Observations (and pillars) come from more than one world: different fingerprints, or some
     * with a fingerprint and some of an unknown world. "Keep only this world's structures" then has something to do.
     */
    public synchronized boolean spansWorlds() {
        Set<OptionalLong> worlds = new HashSet<>();
        observations.forEach(observation -> worlds.add(fingerprint(observation)));
        if (pillars != null) {
            worlds.add(pillarsFingerprint);
        }
        return worlds.size() > 1;
    }

    /**
     * Whether the Hashed Seed tells this server's worlds apart (see {@link SeedProfiles.WorldFingerprint}): if not,
     * the Crack counts every Observation, whatever its fingerprint.
     */
    public synchronized void fingerprintsReliable(boolean reliable) {
        if (fingerprintsReliable == reliable || closed) {
            return;
        }
        fingerprintsReliable = reliable;
        restartCrack();
    }

    /**
     * Takes out every Observation and the pillars not made in the world {@code keep} (all of them if empty), here and
     * in the Seed Profile, and ends the computation; returns what was taken out, for a Set-Aside World. The collection
     * goes on if it ran.
     */
    public synchronized SeedProfiles.StoredCrack setAside(OptionalLong keep) {
        List<StructureObservation> taken = new ArrayList<>();
        Map<StructureObservation, Long> takenFingerprints = new HashMap<>();
        for (StructureObservation observation : observations) {
            OptionalLong fingerprint = fingerprint(observation);
            if (keep.isEmpty() || !fingerprint.equals(keep)) {
                taken.add(observation);
                fingerprint.ifPresent(f -> takenFingerprints.put(observation, f));
            }
        }
        Optional<PillarObservation> takenPillars = Optional.empty();
        OptionalLong takenPillarsFingerprint = OptionalLong.empty();
        if (pillars != null && (keep.isEmpty() || !pillarsFingerprint.equals(keep))) {
            takenPillars = Optional.of(pillars);
            takenPillarsFingerprint = pillarsFingerprint;
            pillars = null;
            pillarSeeds = List.of();
            pillarsFingerprint = OptionalLong.empty();
        }
        if (taken.isEmpty() && takenPillars.isEmpty()) {
            return SeedProfiles.StoredCrack.NONE;
        }
        taken.forEach(observation -> {
            observations.remove(observation);
            fingerprints.remove(observation);
        });
        computeWanted = false;
        stopCrack();
        stopped = null;
        update();
        save();
        return new SeedProfiles.StoredCrack(taken, false, takenPillars, takenFingerprints, takenPillarsFingerprint);
    }

    /**
     * Puts back Observations and pillars set aside (the Undo): those not recorded already, with their fingerprints,
     * the pillars only if none are recorded. Saved to the Seed Profile; a computation running starts over with them.
     */
    public synchronized void restore(SeedProfiles.StoredCrack setAside) {
        if (closed) {
            return;
        }
        for (StructureObservation observation : setAside.observations()) {
            if (observations.add(observation)) {
                Long fingerprint = setAside.fingerprints().get(observation);
                if (fingerprint != null) {
                    fingerprints.put(observation, fingerprint);
                }
            }
        }
        if (pillars == null && setAside.pillars().isPresent()) {
            setPillars(setAside.pillars().get());
            pillarsFingerprint = setAside.pillarsFingerprint();
        }
        restartCrack();
        save();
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
        hashedSeed.ifPresent(fingerprint -> fingerprints.put(observation, fingerprint));
        if (observations.size() == 1) {
            milestones.add(Milestone.FIRST_STRUCTURE);
        }
        if (!before && enoughBits()) {
            milestones.add(Milestone.ENOUGH_BITS);
        }
        if (crack != null && used(observation)) {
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
        pillarsFingerprint = hashedSeed;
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

    /** The Hashed Seed sent by the server: also the World Fingerprint of the Observations made from now on. */
    public synchronized void hashedSeed(long hashedSeed) {
        boolean worldChanged = this.hashedSeed.isPresent() && this.hashedSeed.getAsLong() != hashedSeed;
        this.hashedSeed = OptionalLong.of(hashedSeed);
        if (worldChanged) {
            restartCrack();
        } else if (crack != null) {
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
        fingerprints.clear();
        pillars = null;
        pillarSeeds = List.of();
        pillarsFingerprint = OptionalLong.empty();
        update();
        save();
    }

    /** Where the Crack stands (never blocks on the computation). */
    public synchronized CrackStatus status() {
        Set<StructureObservation> used = used();
        CrackProgress progress = crack != null ? crack.progress()
            : stopped != null && stopped.observations() == used.size() && stopped.pillarsSeen() == (usedPillars() != null) ? stopped
            : idleProgress();
        Map<StructureObservation.Kind, Integer> perKind = new EnumMap<>(StructureObservation.Kind.class);
        used.forEach(o -> perKind.merge(o.kind(), 1, Integer::sum));
        CrackRequirements requirements = requirements();
        boolean computing = crack != null;
        return new CrackStatus(progress, Collections.unmodifiableMap(perKind), collects(), computing, requirements,
            hint(progress, computing, requirements));
    }

    private CrackRequirements requirements() {
        boolean pillarsUsed = usedPillars() != null;
        return CrackRequirements.of(used(), pillarsUsed, pillarsUsed ? pillarSeeds : List.of(), hashedSeed.isPresent());
    }

    /** Whether the Crack counts Observations of {@code fingerprint}: the current world's, an unknown world's, or any. */
    private boolean usedFingerprint(OptionalLong fingerprint) {
        return !fingerprintsReliable || hashedSeed.isEmpty() || fingerprint.isEmpty() || fingerprint.equals(hashedSeed);
    }

    private boolean used(StructureObservation observation) {
        return usedFingerprint(fingerprint(observation));
    }

    /** The Observations the Crack counts, in the order they were made. */
    private Set<StructureObservation> used() {
        Set<StructureObservation> used = new LinkedHashSet<>();
        observations.stream().filter(this::used).forEach(used::add);
        return used;
    }

    /** The pillars, if the Crack counts them. */
    private @Nullable PillarObservation usedPillars() {
        return pillars != null && usedFingerprint(pillarsFingerprint) ? pillars : null;
    }

    /** A computation running starts over on the Observations counted now. */
    private void restartCrack() {
        if (crack != null) {
            crack.close();
            crack = null;
            stopped = null;
        }
        update();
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
        used().forEach(crack::observe);
        PillarObservation counted = usedPillars();
        if (counted != null) {
            crack.observe(counted);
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
        Set<StructureObservation> used = used();
        boolean pillarsUsed = usedPillars() != null;
        return new CrackProgress(CrackState.NEED_MORE_DATA, CrackProgress.liftingBits(used),
            CrackProgress.filterBits(used), used.size(), 0, 0, pillarsUsed, pillarsUsed ? pillarSeeds : List.of());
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
            Optional.ofNullable(pillars), Map.copyOf(fingerprints), pillarsFingerprint);
        io.execute(() -> profiles.saveCrack(world, snapshot));
    }
}
