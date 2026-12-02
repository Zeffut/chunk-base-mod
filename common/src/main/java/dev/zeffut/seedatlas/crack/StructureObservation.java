package dev.zeffut.seedatlas.crack;

/**
 * An Observation for the Crack: a structure of {@code kind} starts in chunk ({@code chunkX}, {@code chunkZ}) of the
 * Overworld. The chunk is the structure's start chunk, the one its placement picked in its region.
 */
public record StructureObservation(Kind kind, int chunkX, int chunkZ) {

    /** The Feature Kinds the lifting path uses (ADR-0006). */
    public enum Kind {
        DESERT_PYRAMID,
        JUNGLE_PYRAMID,
        SWAMP_HUT,
        IGLOO,
        SHIPWRECK;

        /** The placement the Crack assumes for this structure (checked against vanilla 26.3 by the tests). */
        public RegionPlacement placement() {
            return Lifting.placement(this);
        }
    }
}
