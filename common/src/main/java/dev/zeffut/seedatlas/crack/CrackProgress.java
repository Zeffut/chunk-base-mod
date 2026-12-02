package dev.zeffut.seedatlas.crack;

/**
 * A snapshot of a {@link Crack}.
 *
 * @param liftingBits             bits of information the structure Observations give on the Structure Seed, towards
 *                                {@link #LIFTING_BITS_NEEDED}
 * @param observations            distinct structure Observations recorded
 * @param structureSeedCandidates Structure Seeds still possible once lifted (0 before)
 * @param worldSeedCandidates     Seed Candidates found (0 before)
 */
public record CrackProgress(CrackState state, double liftingBits, int observations, int structureSeedCandidates,
                            int worldSeedCandidates) {

    /** Lifting bits needed before the lifting starts (SeedcrackerX's threshold). */
    public static final int LIFTING_BITS_NEEDED = 40;
}
