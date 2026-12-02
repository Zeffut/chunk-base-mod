package dev.zeffut.chunkbasemod.crack;

import java.util.Map;

/**
 * What the player is shown of a {@link CrackSession}.
 *
 * @param perKind      structure Observations recorded per Feature Kind
 * @param collecting   the Crack records the structures met (started by the player, or by the automatic collection)
 * @param computing    the player asked the Crack to compute and it runs
 * @param requirements what each path has, and whether one can compute
 * @param hint         what the player can do next
 */
public record CrackStatus(CrackProgress progress, Map<StructureObservation.Kind, Integer> perKind, boolean collecting,
                          boolean computing, CrackRequirements requirements, Hint hint) {

    /** What the player can do next for the Crack to progress. */
    public enum Hint {
        /** The Crack is off (the default): start it from the Seed Map or with {@code /chunkbasemod crack start}. */
        NOT_STARTED,
        /**
         * Fewer than 40 lifting bits and no pillars: find desert or jungle pyramids, swamp huts, igloos or shipwrecks,
         * or visit the End's central island, whose pillars then need only 32 bits of any structures.
         */
        FIND_STRUCTURES,
        /** The End's pillars are recorded: structures of any kind, up to 32 bits, are enough. */
        FIND_ANY_STRUCTURES,
        /** A path has what it needs: press "Crack the seed" ({@code /chunkbasemod crack compute}). */
        READY,
        /**
         * Lifted, but more than 1000 Structure Seeds are left (SeedcrackerX's cap before trying the Hashed Seed):
         * every further structure narrows them down cheaply.
         */
        KEEP_COLLECTING,
        /** Few Structure Seeds left, but the server has not sent the Hashed Seed (rejoin or change dimension). */
        WAIT_HASHED_SEED,
        /**
         * Few Structure Seeds left, but the Hashed Seed fits none of them (the server spoofs it) or never came, and
         * the biome Observations are too few, or still fit several World Seeds: explore the Overworld (ticket 19).
         */
        FIND_BIOMES,
        /** The 2^16 World Seeds of each Structure Seed left are being checked against the observed biomes. */
        BIOME_CHECK,
        /** The Crack is computing in the background. */
        COMPUTING,
        /** No World Seed fits: likely a wrong Observation ({@code /chunkbasemod crack reset}). */
        RESET,
        /** The World Seed was found. */
        DONE
    }
}
