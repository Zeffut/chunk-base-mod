package dev.zeffut.seedatlas.map;

import dev.zeffut.seedatlas.world.BiomeGrid;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/**
 * One rendered tile of the biome Layer: {@link TileKey#SIZE}² ARGB pixels (row-major, z then x) and the biome of
 * each pixel, for the hover tooltip. Never modified once built.
 */
public record BiomeTile(TileKey key, int[] argb, BiomeGrid biomes) {

    static BiomeTile render(TileKey key, BiomeGrid biomes) {
        int[] argb = new int[TileKey.SIZE * TileKey.SIZE];
        for (int sz = 0; sz < TileKey.SIZE; sz++) {
            for (int sx = 0; sx < TileKey.SIZE; sx++) {
                argb[sz * TileKey.SIZE + sx] = BiomePalette.argb(biomes.biomeAt(sx, sz).identifier().toString());
            }
        }
        return new BiomeTile(key, argb, biomes);
    }

    /** Biome shown at pixel (sx, sz) of the tile. */
    public ResourceKey<Biome> biomeAt(int sx, int sz) {
        return biomes.biomeAt(sx, sz);
    }
}
