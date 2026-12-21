package dev.zeffut.chunkbasemod.world;

import com.mojang.datafixers.util.Pair;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * The worldgen calls whose signatures change between Minecraft versions (ADR-0008), here for Minecraft 26.3: climate
 * samplers built from a {@link SamplerContext}, batched density sampling, the climate sampler passed to structure
 * generation, the single WORLD registry layer. The other versions have the same class in their own src/mc folder.
 */
final class VersionedWorldgen {

    private VersionedWorldgen() {
    }

    /** The vanilla data pack shipped in the game jar. */
    static PackResources vanillaPack() {
        return ServerPacksSource.createVanillaPackSource().fullResources();
    }

    /** The world registries (worldgen, dimension types...) with their tags, loaded the way WorldLoader does. */
    static RegistryAccess.Frozen loadRegistries(ResourceManager resources) {
        LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
        List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC));
        List<HolderLookup.RegistryLookup<?>> context =
            TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.WORLD), staticTags);
        RegistryAccess.Frozen world =
            RegistryDataLoader.load(resources, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
        return layers.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
    }

    /** The noises and density functions of {@code settings} for a World Seed. Same call as ChunkMap's constructor. */
    static RandomState randomState(RegistryAccess registries, NoiseGeneratorSettings settings, long worldSeed) {
        return RandomState.create(registries.lookupOrThrow(Registries.NOISE), worldSeed, settings);
    }

    /** A climate sampler with per-call caches: not to be shared between threads. */
    static Climate.Sampler cachedSampler(RandomState randomState) {
        return randomState.createClimateSampler(SamplerContext.builder().enableCaches().build());
    }

    /**
     * The climate sampler of {@code settings} for a World Seed, the cheapest to build (about 0.1 ms): the game's
     * RandomState, which only compiles what is asked, and a sampler without caches.
     */
    static Climate.Sampler climateSampler(RegistryAccess registries, NoiseGeneratorSettings settings, long worldSeed) {
        return randomState(registries, settings, worldSeed).createClimateSampler(SamplerContext.EMPTY_UNCACHED);
    }

    /** The biomes of {@code biomeSource} with {@code sampler}. */
    static QuartBiomes biomes(BiomeSource biomeSource, Climate.Sampler sampler) {
        return biomeSource.createResolver(sampler)::getNoiseBiome;
    }

    /**
     * The climate on a {@code size} x {@code size} grid of blocks at height {@code blockY} (a whole quart), one sample
     * every {@code sampleStep} blocks from ({@code minBlockX}, {@code minBlockZ}), row by row ({@code z * size + x}).
     * Batched like MultiNoiseBiomeSource#createResolverForChunk, with a free horizontal step.
     */
    static Climate.TargetPoint[] sampleClimate(Climate.Sampler sampler, int minBlockX, int blockY, int minBlockZ, int size, int sampleStep) {
        DensityVolume volume = new DensityVolume(size, 1, size, minBlockX, blockY, minBlockZ, sampleStep, 1, sampleStep);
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
        Climate.TargetPoint[] targets = new Climate.TargetPoint[size * size];
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int i = volume.indexUnchecked(x, 0, z);
                targets[z * size + x] = Climate.target(temperature.get(i), humidity.get(i), continentalness.get(i),
                    erosion.get(i), depth.get(i), weirdness.get(i));
            }
        }
        return targets;
    }

    /** The game's own generation of {@code structure} starting in {@code chunk} (the STRUCTURE_STARTS step). */
    static StructureStart generate(Holder<Structure> structure, ResourceKey<Level> dimension, RegistryAccess registries,
                                   ChunkGenerator generator, BiomeSource biomeSource, Climate.Sampler sampler, RandomState randomState,
                                   StructureTemplateManager templates, long worldSeed, ChunkPos chunk, LevelHeightAccessor height,
                                   Predicate<Holder<Biome>> validBiome) {
        return structure.value().generate(structure, dimension, registries, generator, biomeSource, sampler, randomState, templates,
            worldSeed, chunk, 0, height, validBiome);
    }

    /** The generation context of a structure starting in {@code chunk}. */
    static Structure.GenerationContext context(RegistryAccess registries, ChunkGenerator generator, BiomeSource biomeSource,
                                               Climate.Sampler sampler, RandomState randomState, StructureTemplateManager templates,
                                               long worldSeed, ChunkPos chunk, LevelHeightAccessor height,
                                               Predicate<Holder<Biome>> validBiome) {
        return new Structure.GenerationContext(registries, generator, biomeSource, sampler, randomState, templates, worldSeed, chunk,
            height, validBiome);
    }

    /** The chunk of the world spawn: the generator's origin, which the structure state keeps. */
    static ChunkPos worldSpawnChunk(ChunkGeneratorStructureState structureState, RandomState randomState) {
        return structureState.getDimensionOrigin();
    }

    /**
     * The game's horizontal biome search from ({@code x}, {@code y}, {@code z}) within {@code radius} blocks, as the
     * stronghold rings use it ({@code ChunkGeneratorStructureState#generateRingPositions}).
     */
    static Pair<BlockPos, Holder<Biome>> findBiomeHorizontal(BiomeSource biomeSource, int x, int y, int z, int radius,
                                                            Predicate<Holder<Biome>> allowed, RandomSource random, RandomState randomState) {
        return biomeSource.findBiomeHorizontal(x, y, z, radius, allowed, random, randomState);
    }
}
