package dev.zeffut.chunkbasemod.world;

import java.util.HashMap;
import com.mojang.datafixers.util.Pair;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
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
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/**
 * The worldgen calls whose signatures change between Minecraft versions (ADR-0008), here for Minecraft 26.1.2 and
 * 26.2: one climate sampler per {@link RandomState} (its density functions keep no cache outside a chunk, so it is
 * safe across threads), sampled point by point; structure generation takes the sampler from the RandomState; the
 * WORLDGEN registry layer. Minecraft 26.3 has the same class in src/mc/26.3.
 */
final class VersionedWorldgen {

    private VersionedWorldgen() {
    }

    /** The vanilla data pack shipped in the game jar. */
    static PackResources vanillaPack() {
        return ServerPacksSource.createVanillaPackSource();
    }

    /** The worldgen registries (dimension types included) with their tags, loaded the way WorldLoader does. */
    static RegistryAccess.Frozen loadRegistries(ResourceManager resources) {
        LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
        List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC));
        List<HolderLookup.RegistryLookup<?>> context =
            TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.WORLDGEN), staticTags);
        RegistryAccess.Frozen worldgen =
            RegistryDataLoader.load(resources, context, RegistryDataLoader.WORLDGEN_REGISTRIES, Runnable::run).join();
        return layers.replaceFrom(RegistryLayer.WORLDGEN, worldgen).compositeAccess();
    }

    /** The noises and density functions of {@code settings} for a World Seed. Same call as ChunkMap's constructor. */
    static RandomState randomState(RegistryAccess registries, NoiseGeneratorSettings settings, long worldSeed) {
        return RandomState.create(settings, registries.lookupOrThrow(Registries.NOISE), worldSeed);
    }

    /**
     * The climate sampler of {@code settings} for a World Seed, without the rest of a {@link RandomState}: the same
     * noises, wired the same way as RandomState's constructor wires the router's six climate functions, but without
     * the surface system and the terrain, aquifer and ore noises, which these versions build eagerly (a RandomState
     * costs about ten times more here than in 26.3). The Overworld's climate has no End island function, which needs
     * the game's package; the Nether's legacy noises are wired as the game does.
     */
    static Climate.Sampler climateSampler(RegistryAccess registries, NoiseGeneratorSettings settings, long worldSeed) {
        HolderGetter<NormalNoise.NoiseParameters> noises = registries.lookupOrThrow(Registries.NOISE);
        PositionalRandomFactory random = settings.getRandomSource().newInstance(worldSeed).forkPositional();
        Map<ResourceKey<NormalNoise.NoiseParameters>, NormalNoise> instances = new HashMap<>();
        DensityFunction.Visitor wiring = new DensityFunction.Visitor() {
            private final Map<DensityFunction, DensityFunction> wrapped = new HashMap<>();

            @Override
            public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder noise) {
                Holder<NormalNoise.NoiseParameters> data = noise.noiseData();
                if (data.is(Noises.TEMPERATURE_NETHER)) {
                    return new DensityFunction.NoiseHolder(data, NormalNoise.createLegacyNetherBiome(new LegacyRandomSource(worldSeed), data.value()));
                } else if (data.is(Noises.VEGETATION_NETHER)) {
                    return new DensityFunction.NoiseHolder(data, NormalNoise.createLegacyNetherBiome(new LegacyRandomSource(worldSeed + 1L), data.value()));
                }
                return new DensityFunction.NoiseHolder(data,
                    instances.computeIfAbsent(data.unwrapKey().orElseThrow(), key -> Noises.instantiate(noises, random, key)));
            }

            @Override
            public DensityFunction apply(DensityFunction function) {
                return wrapped.computeIfAbsent(function, VersionedWorldgen::rewire);
            }
        };
        DensityFunction.Visitor flattener = new DensityFunction.Visitor() {
            private final Map<DensityFunction, DensityFunction> wrapped = new HashMap<>();

            @Override
            public DensityFunction apply(DensityFunction function) {
                return wrapped.computeIfAbsent(function, f -> f instanceof DensityFunctions.HolderHolder holder ? holder.function().value()
                    : f instanceof DensityFunctions.MarkerOrMarked marker ? marker.wrapped() : f);
            }
        };
        NoiseRouter router = settings.noiseRouter();
        return new Climate.Sampler(
            router.temperature().mapAll(wiring).mapAll(flattener),
            router.vegetation().mapAll(wiring).mapAll(flattener),
            router.continents().mapAll(wiring).mapAll(flattener),
            router.erosion().mapAll(wiring).mapAll(flattener),
            router.depth().mapAll(wiring).mapAll(flattener),
            router.ridges().mapAll(wiring).mapAll(flattener),
            settings.spawnTarget());
    }

    private static DensityFunction rewire(DensityFunction function) {
        if (function instanceof BlendedNoise || function.getClass().getSimpleName().equals("EndIslandDensityFunction")) {
            // RandomState reseeds these; no climate function of the Overworld or the Nether has one.
            throw new IllegalStateException("Climate function needing a RandomState: " + function);
        }
        return function;
    }

    /** The RandomState's climate sampler (these versions have one, without caches, shared by all threads). */
    static Climate.Sampler cachedSampler(RandomState randomState) {
        return randomState.sampler();
    }

    /** The biomes of {@code biomeSource} with {@code sampler}. */
    static QuartBiomes biomes(BiomeSource biomeSource, Climate.Sampler sampler) {
        return (quartX, quartY, quartZ) -> biomeSource.getNoiseBiome(quartX, quartY, quartZ, sampler);
    }

    /**
     * The climate on a {@code size} x {@code size} grid of blocks at height {@code blockY} (a whole quart), one sample
     * every {@code sampleStep} blocks from ({@code minBlockX}, {@code minBlockZ}), row by row ({@code z * size + x}).
     * Point by point: these versions have no batched sampling.
     */
    static Climate.TargetPoint[] sampleClimate(Climate.Sampler sampler, int minBlockX, int blockY, int minBlockZ, int size, int sampleStep) {
        Climate.TargetPoint[] targets = new Climate.TargetPoint[size * size];
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                targets[z * size + x] = sampler.sample((minBlockX + x * sampleStep) >> 2, blockY >> 2, (minBlockZ + z * sampleStep) >> 2);
            }
        }
        return targets;
    }

    /** The game's own generation of {@code structure} starting in {@code chunk} (the STRUCTURE_STARTS step). */
    static StructureStart generate(Holder<Structure> structure, ResourceKey<Level> dimension, RegistryAccess registries,
                                   ChunkGenerator generator, BiomeSource biomeSource, Climate.Sampler sampler, RandomState randomState,
                                   StructureTemplateManager templates, long worldSeed, ChunkPos chunk, LevelHeightAccessor height,
                                   Predicate<Holder<Biome>> validBiome) {
        return structure.value().generate(structure, dimension, registries, generator, biomeSource, randomState, templates,
            worldSeed, chunk, 0, height, validBiome);
    }

    /** The generation context of a structure starting in {@code chunk}. */
    static Structure.GenerationContext context(RegistryAccess registries, ChunkGenerator generator, BiomeSource biomeSource,
                                               Climate.Sampler sampler, RandomState randomState, StructureTemplateManager templates,
                                               long worldSeed, ChunkPos chunk, LevelHeightAccessor height,
                                               Predicate<Holder<Biome>> validBiome) {
        return new Structure.GenerationContext(registries, generator, biomeSource, randomState, templates, worldSeed, chunk,
            height, validBiome);
    }

    /** The chunk of the world spawn: the climate's spawn search, as MinecraftServer#setInitialSpawn starts from. */
    static ChunkPos worldSpawnChunk(ChunkGeneratorStructureState structureState, RandomState randomState) {
        return ChunkPos.containing(randomState.sampler().findSpawnPosition());
    }

    /**
     * The game's horizontal biome search from ({@code x}, {@code y}, {@code z}) within {@code radius} blocks, as the
     * stronghold rings use it ({@code ChunkGeneratorStructureState#generateRingPositions}).
     */
    static Pair<BlockPos, Holder<Biome>> findBiomeHorizontal(BiomeSource biomeSource, int x, int y, int z, int radius,
                                                            Predicate<Holder<Biome>> allowed, RandomSource random, RandomState randomState) {
        return biomeSource.findBiomeHorizontal(x, y, z, radius, allowed, random, randomState.sampler());
    }
}
