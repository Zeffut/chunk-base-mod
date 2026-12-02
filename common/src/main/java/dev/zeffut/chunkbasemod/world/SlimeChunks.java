package dev.zeffut.chunkbasemod.world;

import java.util.BitSet;
import net.minecraft.world.level.levelgen.WorldgenRandom;

/**
 * Slime chunks: the chunks where slimes may spawn below y = 40 whatever the biome. The game's own rule
 * ({@code Slime#checkSlimeSpawnRules}): the chunk's slime random, seeded from the World Seed, draws 0 out of 10.
 * Pure arithmetic on the World Seed, no registry needed.
 */
public final class SlimeChunks {

    /** The salt the game mixes into the slime chunk random. */
    private static final long SALT = 987234911L;

    private SlimeChunks() {
    }

    /** True if slimes may spawn in chunk ({@code chunkX}, {@code chunkZ}) of a world of {@code worldSeed}. */
    public static boolean isSlimeChunk(long worldSeed, int chunkX, int chunkZ) {
        return WorldgenRandom.seedSlimeChunk(chunkX, chunkZ, worldSeed, SALT).nextInt(10) == 0;
    }

    /** The slime chunks of {@code region} (1 024 chunks, well under a millisecond). */
    public static Region inRegion(long worldSeed, FeatureRegion region) {
        BitSet chunks = new BitSet(FeatureRegion.SIZE_CHUNKS * FeatureRegion.SIZE_CHUNKS);
        for (int z = 0; z < FeatureRegion.SIZE_CHUNKS; z++) {
            for (int x = 0; x < FeatureRegion.SIZE_CHUNKS; x++) {
                if (isSlimeChunk(worldSeed, region.minChunkX() + x, region.minChunkZ() + z)) {
                    chunks.set(z * FeatureRegion.SIZE_CHUNKS + x);
                }
            }
        }
        return new Region(region, chunks);
    }

    /** The slime chunks of one {@link FeatureRegion}. Immutable once built. */
    public static final class Region {
        private final FeatureRegion region;
        private final BitSet chunks;

        private Region(FeatureRegion region, BitSet chunks) {
            this.region = region;
            this.chunks = chunks;
        }

        public FeatureRegion region() {
            return region;
        }

        /** True if chunk ({@code chunkX}, {@code chunkZ}) is in this region and is a slime chunk. */
        public boolean isSlimeChunk(int chunkX, int chunkZ) {
            int x = chunkX - region.minChunkX(), z = chunkZ - region.minChunkZ();
            return x >= 0 && z >= 0 && x < FeatureRegion.SIZE_CHUNKS && z < FeatureRegion.SIZE_CHUNKS
                && chunks.get(z * FeatureRegion.SIZE_CHUNKS + x);
        }

        /** Number of slime chunks in the region (about a tenth of them). */
        public int count() {
            return chunks.cardinality();
        }
    }
}
