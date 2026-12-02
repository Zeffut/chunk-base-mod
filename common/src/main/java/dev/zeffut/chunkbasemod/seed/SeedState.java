package dev.zeffut.chunkbasemod.seed;

/** How far a played world's World Seed is known. */
public enum SeedState {
    /** No Seed Candidate. */
    UNKNOWN,
    /** A Seed Candidate not (or not fully) confirmed by the Observations: the map may be wrong. */
    CANDIDATE,
    /** A World Seed the Observations agree with. */
    CONFIRMED,
    /** A Seed Candidate the Observations contradict. */
    REJECTED
}
