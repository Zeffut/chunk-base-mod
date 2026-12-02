package dev.zeffut.chunkbasemod.crack;

/**
 * An Observation for the Crack: a structure of {@code kind} starts in chunk ({@code chunkX}, {@code chunkZ}) of its
 * dimension (the Overworld, the End for end cities). The chunk is the structure's start chunk, the one its placement
 * picked in its region.
 */
public record StructureObservation(Kind kind, int chunkX, int chunkZ) {

    /**
     * The Feature Kinds the Crack uses (ADR-0006): the lifting path's structures, then the filters, which only narrow
     * down the Structure Seeds the lifting found.
     */
    public enum Kind {
        DESERT_PYRAMID(true),
        JUNGLE_PYRAMID(true),
        SWAMP_HUT(true),
        IGLOO(true),
        SHIPWRECK(true),
        BURIED_TREASURE(false),
        OCEAN_MONUMENT(false),
        TRIAL_CHAMBERS(false),
        /** In the End. */
        END_CITY(false);

        private final boolean lifting;

        Kind(boolean lifting) {
            this.lifting = lifting;
        }

        /**
         * Whether the lifting uses it and its bits count towards {@value CrackProgress#LIFTING_BITS_NEEDED}; the other
         * kinds are filters.
         */
        public boolean lifting() {
            return lifting;
        }

        /** Bits of information one structure of this kind gives on the Structure Seed (SeedcrackerX's count). */
        public double bits() {
            return Lifting.bits(this);
        }

        /** The placement the Crack assumes for this structure (checked against vanilla 26.3 by the tests). */
        public RegionPlacement placement() {
            return Lifting.placement(this);
        }
    }

    /**
     * Whether this structure's placement lets it start in this chunk for {@code structureSeed} (the lower 48 bits of a
     * World Seed). Placement only: biomes and terrain are not checked.
     */
    public boolean fits(long structureSeed) {
        return Lifting.fits(this, structureSeed);
    }
}
