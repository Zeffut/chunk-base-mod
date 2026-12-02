package dev.zeffut.seedatlas.crack;

import java.util.Collection;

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
 */
public record CrackProgress(CrackState state, double liftingBits, double filterBits, int observations,
                            int structureSeedCandidates, int worldSeedCandidates) {

    /** Lifting bits needed before the lifting starts (SeedcrackerX's threshold). */
    public static final int LIFTING_BITS_NEEDED = 40;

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
