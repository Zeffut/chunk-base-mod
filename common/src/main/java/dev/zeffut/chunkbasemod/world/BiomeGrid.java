package dev.zeffut.chunkbasemod.world;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/**
 * Biomes sampled on a square grid: {@code size} x {@code size} samples, {@code sampleStep} blocks apart, starting at
 * ({@code minBlockX}, {@code minBlockZ}). Immutable once returned by the World Model.
 */
public final class BiomeGrid {

    private final int minBlockX;
    private final int minBlockZ;
    private final int size;
    private final int sampleStep;
    private final ResourceKey<Biome>[] biomes;

    BiomeGrid(int minBlockX, int minBlockZ, int size, int sampleStep, ResourceKey<Biome>[] biomes) {
        this.minBlockX = minBlockX;
        this.minBlockZ = minBlockZ;
        this.size = size;
        this.sampleStep = sampleStep;
        this.biomes = biomes;
    }

    /** Biome of sample (sx, sz), 0 <= sx, sz < size. */
    public ResourceKey<Biome> biomeAt(int sx, int sz) {
        return biomes[sz * size + sx];
    }

    public int size() {
        return size;
    }

    public int sampleStep() {
        return sampleStep;
    }

    public int minBlockX() {
        return minBlockX;
    }

    public int minBlockZ() {
        return minBlockZ;
    }
}
