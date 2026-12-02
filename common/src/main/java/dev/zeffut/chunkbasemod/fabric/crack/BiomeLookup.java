package dev.zeffut.chunkbasemod.fabric.crack;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;

/**
 * The biomes the finders check a structure's start chunk against: the level's own in play ({@code level::getNoiseBiome}),
 * the generator's in tests.
 */
@FunctionalInterface
public interface BiomeLookup {

    /** Heights sampled: vanilla checks the biome at the surface, which the finders do not know. */
    int[] SAMPLE_Y = {48, 64, 80, 96, 128, 160};

    Holder<Biome> noiseBiome(int quartX, int quartY, int quartZ);

    /**
     * Whether a structure whose biomes are {@code tag} may start in {@code chunk}: the tag holds at the chunk's middle
     * (where vanilla checks it) at one of the sampled heights. Loose on purpose: the blocks decide, this only rules
     * out impossible places.
     */
    default boolean allows(ChunkPos chunk, TagKey<Biome> tag) {
        int quartX = QuartPos.fromBlock(chunk.getMiddleBlockX()), quartZ = QuartPos.fromBlock(chunk.getMiddleBlockZ());
        for (int y : SAMPLE_Y) {
            if (noiseBiome(quartX, QuartPos.fromBlock(y), quartZ).is(tag)) {
                return true;
            }
        }
        return false;
    }
}
