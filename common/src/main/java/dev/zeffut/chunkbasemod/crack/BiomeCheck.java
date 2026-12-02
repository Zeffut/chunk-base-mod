package dev.zeffut.chunkbasemod.crack;

import java.util.Optional;

/**
 * The biome Observations the {@link Crack} checks World Seeds against when the Hashed Seed cannot give the upper 16
 * bits of the World Seed (ticket 19): the server spoofs it, or never sent it. Seed Resolution provides it
 * ({@code SeedResolution#biomeCheck}), so that the Crack and the verification of its result use the same Observations
 * and the same tolerance.
 */
public interface BiomeCheck {

    /** The biome Observations as they are now, or empty while they are too few to tell World Seeds apart. */
    Optional<Snapshot> snapshot();

    /** Biome Observations frozen at one moment. Safe to use from several threads at once. */
    interface Snapshot {

        /** How many biome Observations there are. */
        int observations();

        /** Whether {@code worldSeed} generates these biomes (within the tolerance of Seed Resolution). */
        boolean fits(long worldSeed);
    }
}
