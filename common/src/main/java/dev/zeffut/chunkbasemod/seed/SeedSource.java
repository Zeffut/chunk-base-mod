package dev.zeffut.chunkbasemod.seed;

/** Where a World Seed comes from (ADR-0003). */
public enum SeedSource {
    /** Read from the integrated server: always right. */
    SINGLEPLAYER,
    /** Typed by the player ({@code /chunkbasemod seed <seed>}). */
    MANUAL,
    /** Pushed by a third-party crack mod (SeedcrackerX bridge, ticket 05). */
    THIRD_PARTY,
    /** Found by the built-in Crack (milestone 2). */
    CRACK
}
