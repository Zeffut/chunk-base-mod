package dev.zeffut.chunkbasemod.crack;

import java.util.Collection;
import java.util.List;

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
 */
public record CrackProgress(CrackState state, double liftingBits, double filterBits, int observations,
                            int structureSeedCandidates, int worldSeedCandidates, boolean pillarsSeen,
                            List<Integer> pillarSeeds, long biomeChecked, long biomeToCheck, Path path) {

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
            Path.NONE);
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
            pillarsSeen, pillarSeeds, biomeChecked, biomeToCheck, path);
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
