package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.BiomeGrid;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * One tile of the biome Layer: the biome of each of its {@link TileKey#SIZE}² pixels, sampled once, and their
 * colours in a {@link BiomePalette}, worked out (and kept) the first time that palette is asked for. Changing the
 * palette, or the biome highlighted, recolours the tiles without sampling the world again. Safe between threads.
 */
public final class BiomeTile {

    private final TileKey key;
    private final BiomeGrid biomes;
    /** Colours worked out so far, per palette and highlighted biome (none for the plain palette). */
    private final Map<Colouring, int[]> colours = new HashMap<>();

    private record Colouring(BiomePalette palette, @Nullable ResourceKey<Biome> highlighted) {
    }

    BiomeTile(TileKey key, BiomeGrid biomes) {
        this.key = key;
        this.biomes = biomes;
    }

    public TileKey key() {
        return key;
    }

    /** ARGB pixels in {@code palette}, row-major (z then x). Do not modify the array. */
    public int[] argb(BiomePalette palette) {
        return argb(palette, null);
    }

    /**
     * ARGB pixels in {@code palette} with {@code highlighted} standing out: its pixels keep their colour, every other
     * biome is dimmed ({@link BiomePalette#dim}). No highlight gives the palette's colours. Do not modify the array.
     */
    public synchronized int[] argb(BiomePalette palette, @Nullable ResourceKey<Biome> highlighted) {
        return colours.computeIfAbsent(new Colouring(palette, highlighted), this::render);
    }

    private int[] render(Colouring colouring) {
        BiomePalette palette = colouring.palette();
        int[] argb = new int[TileKey.SIZE * TileKey.SIZE];
        // A tile holds few distinct biomes: look each colour up once.
        Map<ResourceKey<Biome>, Integer> byBiome = new HashMap<>();
        for (int sz = 0; sz < TileKey.SIZE; sz++) {
            for (int sx = 0; sx < TileKey.SIZE; sx++) {
                argb[sz * TileKey.SIZE + sx] = byBiome.computeIfAbsent(biomes.biomeAt(sx, sz),
                    biome -> {
                        int colour = palette.argb(biome.identifier().toString());
                        return colouring.highlighted() == null || biome.equals(colouring.highlighted()) ? colour : BiomePalette.dim(colour);
                    });
            }
        }
        return argb;
    }

    /** Biome shown at pixel (sx, sz) of the tile. */
    public ResourceKey<Biome> biomeAt(int sx, int sz) {
        return biomes.biomeAt(sx, sz);
    }
}
