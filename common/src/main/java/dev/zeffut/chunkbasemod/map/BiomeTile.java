package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.BiomeGrid;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/**
 * One tile of the biome Layer: the biome of each of its {@link TileKey#SIZE}² pixels, sampled once, and their
 * colours in a {@link BiomePalette}, worked out (and kept) the first time that palette is asked for. Changing the
 * palette, or the biomes highlighted, recolours the tiles without sampling the world again. Safe between threads.
 */
public final class BiomeTile {

    private final TileKey key;
    private final BiomeGrid biomes;
    /**
     * Colours worked out lately, per palette and highlighted biomes (none for the plain palette): the last
     * {@link #COLOURINGS} used, since every change of the highlighted set makes a new one.
     */
    private final Map<Colouring, int[]> colours = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Colouring, int[]> eldest) {
            return size() > COLOURINGS;
        }
    };
    private static final int COLOURINGS = 4;

    private record Colouring(BiomePalette palette, Set<ResourceKey<Biome>> highlighted) {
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
        return argb(palette, Set.of());
    }

    /**
     * ARGB pixels in {@code palette} with every biome of {@code highlighted} standing out (ticket 30): their pixels keep
     * their colour, every other biome is dimmed ({@link BiomePalette#dim}). An empty set gives the palette's colours.
     * Do not modify the array.
     */
    public synchronized int[] argb(BiomePalette palette, Set<ResourceKey<Biome>> highlighted) {
        return colours.computeIfAbsent(new Colouring(palette, Set.copyOf(highlighted)), this::render);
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
                        return colouring.highlighted().isEmpty() || colouring.highlighted().contains(biome) ? colour : BiomePalette.dim(colour);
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
