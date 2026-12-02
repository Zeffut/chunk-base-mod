package dev.zeffut.seedatlas.crack;

import java.util.Map;

/**
 * What the player is shown of a {@link CrackSession}.
 *
 * @param perKind structure Observations recorded per Feature Kind
 * @param paused  the player paused the Crack
 * @param hint    what the player can do next
 */
public record CrackStatus(CrackProgress progress, Map<StructureObservation.Kind, Integer> perKind, boolean paused, Hint hint) {

    /** What the player can do next for the Crack to progress. */
    public enum Hint {
        /** Fewer than 40 lifting bits: find desert or jungle pyramids, swamp huts, igloos or shipwrecks. */
        FIND_STRUCTURES,
        /**
         * Lifted, but more than 1000 Structure Seeds are left (SeedcrackerX's cap before trying the Hashed Seed):
         * every further structure narrows them down cheaply.
         */
        KEEP_COLLECTING,
        /** Few Structure Seeds left, but the server has not sent the Hashed Seed (rejoin or change dimension). */
        WAIT_HASHED_SEED,
        /** The Crack is computing in the background. */
        COMPUTING,
        /** Paused by the player ({@code /seedatlas crack resume}). */
        PAUSED,
        /** No World Seed fits: likely a wrong Observation ({@code /seedatlas crack reset}). */
        RESET,
        /** The World Seed was found. */
        DONE
    }
}
