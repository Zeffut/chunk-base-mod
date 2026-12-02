package dev.zeffut.chunkbasemod.crack;

/** Where a {@link Crack} stands. */
public enum CrackState {
    /** Not enough Observations yet (fewer than 40 lifting bits), or the Structure Seed is known but not the Hashed Seed. */
    NEED_MORE_DATA,
    /** Computing on the background pool. */
    RUNNING,
    /** Seed Candidates were found and handed to the listener. */
    FOUND,
    /** The Observations (or the Hashed Seed) admit no World Seed: a wrong Observation or a spoofed Hashed Seed. */
    FAILED,
    /** Stopped by {@link Crack#cancel()}; the next Observation or Hashed Seed starts it again. */
    CANCELLED
}
