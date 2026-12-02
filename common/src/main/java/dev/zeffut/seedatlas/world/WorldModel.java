package dev.zeffut.seedatlas.world;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * What a World Seed generates in one dimension, computed with the game's own worldgen classes and no chunk
 * (ADR-0002). Stateless towards callers and safe to share between threads (tile workers, tooltip).
 *
 * <p>This first version answers biomes only; Features come with later tickets.
 */
public final class WorldModel {

    private final long worldSeed;
    private final ResourceKey<Level> dimension;
    private final MultiNoiseBiomeSource biomeSource;
    private final RandomState randomState;

    private WorldModel(long worldSeed, ResourceKey<Level> dimension, MultiNoiseBiomeSource biomeSource, RandomState randomState) {
        this.worldSeed = worldSeed;
        this.dimension = dimension;
        this.biomeSource = biomeSource;
        this.randomState = randomState;
    }

    /**
     * Builds the model of {@code dimension} for {@code worldSeed}. The first call in a session also loads the
     * vanilla worldgen registries (tens of ms): call it off the render thread.
     *
     * @throws IllegalArgumentException for a dimension not supported yet (only the Overworld for now)
     */
    public static WorldModel create(long worldSeed, ResourceKey<Level> dimension) {
        if (!Level.OVERWORLD.equals(dimension)) {
            throw new IllegalArgumentException("Dimension not supported yet: " + dimension.identifier());
        }
        RegistryAccess registries = VanillaWorldgen.registries();
        Holder<NoiseGeneratorSettings> settings =
            registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        MultiNoiseBiomeSource biomeSource = MultiNoiseBiomeSource.createFromPreset(
            registries.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        // Same call as ChunkMap's constructor.
        RandomState randomState = RandomState.create(registries.lookupOrThrow(Registries.NOISE), worldSeed, settings.value());
        return new WorldModel(worldSeed, dimension, biomeSource, randomState);
    }

    public long worldSeed() {
        return worldSeed;
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    /** The biome generated at a block. Biomes are stored per quart (4 x 4 x 4 blocks), like the game does. */
    public ResourceKey<Biome> biomeAt(int blockX, int blockY, int blockZ) {
        Holder<Biome> biome = biomeSource.createResolver(newSampler()).getNoiseBiome(blockX >> 2, blockY >> 2, blockZ >> 2);
        return key(biome);
    }

    /**
     * Biomes on a {@code size} x {@code size} grid at height {@code blockY}, one sample every {@code sampleStep}
     * blocks from ({@code minBlockX}, {@code minBlockZ}). Batched: much faster than one {@link #biomeAt} per sample.
     *
     * @throws IllegalArgumentException unless the origin and step are whole quarts (multiples of 4)
     */
    public BiomeGrid sampleBiomes(int minBlockX, int minBlockZ, int size, int sampleStep, int blockY) {
        if ((minBlockX & 3) != 0 || (minBlockZ & 3) != 0 || sampleStep <= 0 || (sampleStep & 3) != 0 || size <= 0) {
            throw new IllegalArgumentException("Grid must be quart-aligned: origin " + minBlockX + "," + minBlockZ
                + ", step " + sampleStep + ", size " + size);
        }
        Climate.Sampler sampler = newSampler();
        int quartY = blockY & ~3;
        DensityVolume volume = new DensityVolume(size, 1, size, minBlockX, quartY, minBlockZ, sampleStep, 1, sampleStep);
        // Same batched sampling as MultiNoiseBiomeSource#createResolverForChunk, with a free horizontal step.
        DensityBuffer temperature = DensityBuffer.createUnpooled(volume.size());
        DensityBuffer humidity = DensityBuffer.createUnpooled(volume.size());
        DensityBuffer continentalness = DensityBuffer.createUnpooled(volume.size());
        DensityBuffer erosion = DensityBuffer.createUnpooled(volume.size());
        DensityBuffer depth = DensityBuffer.createUnpooled(volume.size());
        DensityBuffer weirdness = DensityBuffer.createUnpooled(volume.size());
        sampler.temperature().sampleVolume(temperature, volume);
        sampler.humidity().sampleVolume(humidity, volume);
        sampler.continentalness().sampleVolume(continentalness, volume);
        sampler.erosion().sampleVolume(erosion, volume);
        sampler.depth().sampleVolume(depth, volume);
        sampler.weirdness().sampleVolume(weirdness, volume);
        @SuppressWarnings("unchecked")
        ResourceKey<Biome>[] biomes = new ResourceKey[size * size];
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int i = volume.indexUnchecked(x, 0, z);
                biomes[z * size + x] = key(biomeSource.getNoiseBiome(Climate.target(temperature.get(i), humidity.get(i),
                    continentalness.get(i), erosion.get(i), depth.get(i), weirdness.get(i))));
            }
        }
        return new BiomeGrid(minBlockX, minBlockZ, size, sampleStep, biomes);
    }

    /** A fresh sampler per query: samplers carry per-call caches and are not shared between threads. */
    private Climate.Sampler newSampler() {
        return randomState.createClimateSampler(SamplerContext.builder().enableCaches().build());
    }

    private static ResourceKey<Biome> key(Holder<Biome> biome) {
        return biome.unwrapKey().orElseThrow(() -> new IllegalStateException("Unregistered biome " + biome));
    }
}
