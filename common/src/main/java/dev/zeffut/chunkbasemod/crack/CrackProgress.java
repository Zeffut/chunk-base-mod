package dev.zeffut.chunkbasemod.crack;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * A snapshot of a {@link Crack}.
 *
 * @param liftingBits             bits of information the lifting structure Observations give on the Structure Seed,
 *                                towards {@link #LIFTING_BITS_NEEDED}
 * @param filterBits              bits the filter Observations (buried treasures, monuments, trial chambers, end cities)
 *                                add: they narrow the Structure Seeds down once lifted, never start the lifting
 * @param observations            distinct structure Observations recorded
 * @param structureSeedCandidates Structure Seeds still possible once lifted (0 before)
 * @param worldSeedCandidates     Seed Candidates found (0 before)
 * @param pillarsSeen             the End's pillars were observed
 * @param pillarSeeds             the pillar seeds their heights allow (one, rarely two; none if they are wrong)
 * @param biomeChecked            World Seeds checked against the biome Observations so far, when the Hashed Seed
 *                                gives none (ticket 19)
 * @param biomeToCheck            World Seeds the biome check has to try: 2^16 per Structure Seed (0 when it never ran)
 * @param path                    the path that found the Structure Seeds ({@link Path#NONE} before)
 * @param search                  the search running now, for a progress bar ({@link Search#NONE} between searches)
 */
public record CrackProgress(CrackState state, double liftingBits, double filterBits, int observations,
                            int structureSeedCandidates, int worldSeedCandidates, boolean pillarsSeen,
                            List<Integer> pillarSeeds, long biomeChecked, long biomeToCheck, Path path, Search search) {

    /**
     * How far a brute-force search of the Crack is (ticket 25): the lifting's upper bits (2^29 per lower bits left),
     * the pillars path (2^32 per pillar seed) or the biome check (2^16 per Structure Seed). When the lifting and the
     * pillars race, the one further along.
     *
     * @param done    seeds tried
     * @param total   seeds to try (0: no search runs, or its size is not known yet)
     * @param elapsed time since the search started
     */
    public record Search(long done, long total, Duration elapsed) {
        public static final Search NONE = new Search(0, 0, Duration.ZERO);

        /** Whether a search of known size runs. */
        public boolean known() {
            return total > 0;
        }

        /** The part done, from 0 to 1. */
        public double fraction() {
            return total <= 0 ? 0 : Math.min(1, (double) done / total);
        }

        /** The time left at the pace so far, once some of the search is done. */
        public Optional<Duration> eta() {
            if (total <= 0 || done <= 0) {
                return Optional.empty();
            }
            long left = Math.max(0, total - done);
            return Optional.of(Duration.ofNanos((long) (elapsed.toNanos() * ((double) left / done))));
        }
    }

    /** How the Structure Seeds were found: the lifting, or the End's pillars (ticket 18) when they won the race. */
    public enum Path {
        NONE, LIFTING, PILLARS
    }

    /** Lifting bits needed before the lifting starts (SeedcrackerX's threshold). */
    public static final int LIFTING_BITS_NEEDED = 40;
    /**
     * Bits of structures of any kind needed, with the End's pillars, before the 2^32 search of the pillars path
     * starts (SeedcrackerX's DataStorage#getWantedBits).
     */
    public static final int PILLAR_BITS_NEEDED = 32;

    public CrackProgress {
        pillarSeeds = List.copyOf(pillarSeeds);
    }

    /** Before any biome check. */
    public CrackProgress(CrackState state, double liftingBits, double filterBits, int observations,
                         int structureSeedCandidates, int worldSeedCandidates, boolean pillarsSeen, List<Integer> pillarSeeds) {
        this(state, liftingBits, filterBits, observations, structureSeedCandidates, worldSeedCandidates, pillarsSeen, pillarSeeds, 0, 0,
            Path.NONE, Search.NONE);
    }

    /** Without the End's pillars. */
    public CrackProgress(CrackState state, double liftingBits, double filterBits, int observations,
                         int structureSeedCandidates, int worldSeedCandidates) {
        this(state, liftingBits, filterBits, observations, structureSeedCandidates, worldSeedCandidates, false, List.of());
    }

    /** The bits of every structure Observation, lifting and filters (SeedcrackerX's base bits), for the pillars path. */
    public double baseBits() {
        return liftingBits + filterBits;
    }

    /** Whether the Observations are enough to search: 40 lifting bits, or the pillars and 32 bits of any structures. */
    public boolean enoughBits() {
        return liftingBits >= LIFTING_BITS_NEEDED || pillarsSeen && baseBits() >= PILLAR_BITS_NEEDED;
    }

    /** The same progress in another state. */
    public CrackProgress withState(CrackState state) {
        return new CrackProgress(state, liftingBits, filterBits, observations, structureSeedCandidates, worldSeedCandidates,
            pillarsSeen, pillarSeeds, biomeChecked, biomeToCheck, path, state == CrackState.RUNNING ? search : Search.NONE);
    }

    /** Whether the biome check is trying World Seeds right now. */
    public boolean biomeCheckRunning() {
        return state == CrackState.RUNNING && biomeToCheck > 0 && biomeChecked < biomeToCheck;
    }

    /** The lifting bits of {@code observations} (filters count none). */
    public static double liftingBits(Collection<StructureObservation> observations) {
        return bits(observations, true);
    }

    /** The filter bits of {@code observations} (the lifting structures count none). */
    public static double filterBits(Collection<StructureObservation> observations) {
        return bits(observations, false);
    }

    private static double bits(Collection<StructureObservation> observations, boolean lifting) {
        double bits = 0;
        for (StructureObservation observation : observations) {
            if (observation.kind().lifting() == lifting) {
                bits += observation.kind().bits();
            }
        }
        return bits;
    }
}
