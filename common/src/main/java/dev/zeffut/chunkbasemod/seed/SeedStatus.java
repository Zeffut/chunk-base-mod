package dev.zeffut.chunkbasemod.seed;

import java.util.Optional;
import java.util.OptionalLong;

/**
 * What Seed Resolution knows about a played world's World Seed.
 *
 * @param reason          why the state is not plainly {@link SeedState#CONFIRMED} (warning or rejection cause)
 * @param biomesChecked   biome Observations compared with the Seed Candidate
 * @param biomeMismatches among them, those the Seed Candidate does not predict
 */
public record SeedStatus(SeedState state, OptionalLong worldSeed, Optional<SeedSource> source, Optional<Reason> reason,
                         int biomesChecked, int biomeMismatches) {

    public enum Reason {
        /** No Hashed Seed to compare with yet: waiting for enough biome Observations. */
        AWAITING_OBSERVATIONS,
        /** The Hashed Seed sent by the server does not match the Seed Candidate. */
        HASHED_SEED_MISMATCH,
        /** The observed biomes are not those the Seed Candidate generates. */
        BIOMES_MISMATCH,
        /** The biomes match but the Hashed Seed does not: the server likely spoofs it (anti-seedcrack). */
        HASHED_SEED_SPOOFED,
        /** The Hashed Seed matches but the biomes do not: the server's worldgen is not vanilla. */
        WORLDGEN_NOT_VANILLA
    }

    public static final SeedStatus UNKNOWN =
        new SeedStatus(SeedState.UNKNOWN, OptionalLong.empty(), Optional.empty(), Optional.empty(), 0, 0);
}
