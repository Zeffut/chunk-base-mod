package dev.zeffut.chunkbasemod.world;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.biome.TheEndBiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * What a World Seed generates in one dimension (the Overworld, the Nether or the End), computed with the game's own
 * worldgen classes and no chunk (ADR-0002): biomes, and the Features of the dimension's Feature Kinds. Each dimension
 * uses its vanilla generator, as the normal world preset builds it: its noise settings, and its biome source (the
 * multi-noise Overworld and Nether presets, the End's own source). Stateless towards callers and safe to share between
 * threads (tile and Feature workers, tooltip).
 */
public final class WorldModel {

    private final long worldSeed;
    private final ResourceKey<Level> dimension;
    private final RegistryAccess registries;
    private final BiomeSource biomeSource;
    private final RandomState randomState;
    private final NoiseBasedChunkGenerator generator;
    private final ChunkGeneratorStructureState structureState;
    private final LevelHeightAccessor height;
    /** The structure templates of exact checks: {@link VanillaWorldgen#templates()}, or a fresh set in tests. */
    private final StructureTemplateManager templates;
    /** The structure set of each Feature Kind that can generate in this dimension. */
    private final Map<FeatureKind, Holder<StructureSet>> featureSets = new EnumMap<>(FeatureKind.class);
    /** The stronghold chunks, computed on first use (about 100 ms), guarded by {@code this}. */
    private @Nullable List<ChunkPos> strongholdChunks;

    private WorldModel(long worldSeed, ResourceKey<Level> dimension, RegistryAccess registries, BiomeSource biomeSource,
                       NoiseBasedChunkGenerator generator, RandomState randomState, LevelHeightAccessor height,
                       StructureTemplateManager templates) {
        this.worldSeed = worldSeed;
        this.dimension = dimension;
        this.registries = registries;
        this.biomeSource = biomeSource;
        this.generator = generator;
        this.randomState = randomState;
        this.height = height;
        this.templates = templates;
        // Same call as ChunkMap's constructor: keeps the sets whose structures have a biome in this dimension.
        this.structureState = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, worldSeed);
        for (FeatureKind kind : FeatureKind.values()) {
            if (!kind.dimension().equals(dimension)) {
                continue;
            }
            structureState.possibleStructureSets().stream()
                .filter(set -> set.is(kind.structureSet()))
                .findFirst()
                .ifPresent(set -> featureSets.put(kind, set));
        }
    }

    /**
     * Builds the model of {@code dimension} for {@code worldSeed}. The first call in a session also loads the
     * vanilla worldgen registries (tens of ms): call it off the render thread.
     *
     * @throws IllegalArgumentException for a dimension other than the Overworld, the Nether and the End
     */
    public static WorldModel create(long worldSeed, ResourceKey<Level> dimension) {
        return create(worldSeed, dimension, VanillaWorldgen.templates());
    }

    /** Same as {@link #create(long, ResourceKey)}, with its own structure templates (tests: a fresh, cold set). */
    static WorldModel create(long worldSeed, ResourceKey<Level> dimension, StructureTemplateManager templates) {
        RegistryAccess registries = VanillaWorldgen.registries();
        ResourceKey<NoiseGeneratorSettings> settingsKey;
        ResourceKey<DimensionType> typeKey;
        BiomeSource biomeSource;
        // The generators of the normal world preset (data/minecraft/worldgen/world_preset/normal.json).
        if (Level.OVERWORLD.equals(dimension)) {
            settingsKey = NoiseGeneratorSettings.OVERWORLD;
            typeKey = BuiltinDimensionTypes.OVERWORLD;
            biomeSource = multiNoise(registries, MultiNoiseBiomeSourceParameterLists.OVERWORLD);
        } else if (Level.NETHER.equals(dimension)) {
            settingsKey = NoiseGeneratorSettings.NETHER;
            typeKey = BuiltinDimensionTypes.NETHER;
            biomeSource = multiNoise(registries, MultiNoiseBiomeSourceParameterLists.NETHER);
        } else if (Level.END.equals(dimension)) {
            settingsKey = NoiseGeneratorSettings.END;
            typeKey = BuiltinDimensionTypes.END;
            biomeSource = TheEndBiomeSource.create(registries.lookupOrThrow(Registries.BIOME));
        } else {
            throw new IllegalArgumentException("Not a vanilla dimension: " + dimension.identifier());
        }
        Holder<NoiseGeneratorSettings> settings = registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(settingsKey);
        NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(biomeSource, settings);
        // Same call as ChunkMap's constructor.
        RandomState randomState = VersionedWorldgen.randomState(registries, settings.value(), worldSeed);
        DimensionType type = registries.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(typeKey).value();
        return new WorldModel(worldSeed, dimension, registries, biomeSource, generator, randomState,
            LevelHeightAccessor.create(type.minY(), type.height()), templates);
    }

    private static MultiNoiseBiomeSource multiNoise(RegistryAccess registries, ResourceKey<MultiNoiseBiomeSourceParameterList> preset) {
        return MultiNoiseBiomeSource.createFromPreset(registries.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(preset));
    }

    public long worldSeed() {
        return worldSeed;
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    /** The biomes this dimension's generator can place, sorted by id. */
    public List<ResourceKey<Biome>> biomes() {
        return biomeSource.possibleBiomes().stream().map(WorldModel::key)
            .sorted(java.util.Comparator.comparing(biome -> biome.identifier().toString())).toList();
    }

    /** The biome generated at a block. Biomes are stored per quart (4 x 4 x 4 blocks), like the game does. */
    public ResourceKey<Biome> biomeAt(int blockX, int blockY, int blockZ) {
        Holder<Biome> biome = VersionedWorldgen.biomes(biomeSource, newSampler()).at(blockX >> 2, blockY >> 2, blockZ >> 2);
        return key(biome);
    }

    /**
     * Biomes on a {@code size} x {@code size} grid at height {@code blockY}, one sample every {@code sampleStep}
     * blocks from ({@code minBlockX}, {@code minBlockZ}). Batched for the multi-noise sources (Overworld, Nether):
     * much faster than one {@link #biomeAt} per sample. The End's biome is decided once per chunk (from the island
     * noise at the chunk's centre, whatever the height), so it is computed once per chunk of the grid.
     *
     * @throws IllegalArgumentException unless the origin and step are whole quarts (multiples of 4)
     */
    public BiomeGrid sampleBiomes(int minBlockX, int minBlockZ, int size, int sampleStep, int blockY) {
        if ((minBlockX & 3) != 0 || (minBlockZ & 3) != 0 || sampleStep <= 0 || (sampleStep & 3) != 0 || size <= 0) {
            throw new IllegalArgumentException("Grid must be quart-aligned: origin " + minBlockX + "," + minBlockZ
                + ", step " + sampleStep + ", size " + size);
        }
        Climate.Sampler sampler = newSampler();
        if (!(biomeSource instanceof MultiNoiseBiomeSource multiNoise)) {
            return sampleOneByOne(minBlockX, minBlockZ, size, sampleStep, blockY, sampler);
        }
        // Same batched sampling as MultiNoiseBiomeSource#createResolverForChunk, with a free horizontal step.
        Climate.TargetPoint[] climate = VersionedWorldgen.sampleClimate(sampler, minBlockX, blockY & ~3, minBlockZ, size, sampleStep);
        @SuppressWarnings("unchecked")
        ResourceKey<Biome>[] biomes = new ResourceKey[size * size];
        for (int i = 0; i < biomes.length; i++) {
            biomes[i] = key(multiNoise.getNoiseBiome(climate[i]));
        }
        return new BiomeGrid(minBlockX, minBlockZ, size, sampleStep, biomes);
    }

    private BiomeGrid sampleOneByOne(int minBlockX, int minBlockZ, int size, int sampleStep, int blockY, Climate.Sampler sampler) {
        QuartBiomes resolver = VersionedWorldgen.biomes(biomeSource, sampler);
        // TheEndBiomeSource answers per chunk: several samples of one chunk share its answer.
        boolean perChunk = biomeSource instanceof TheEndBiomeSource;
        HashMap<Long, Holder<Biome>> chunks = new HashMap<>();
        @SuppressWarnings("unchecked")
        ResourceKey<Biome>[] biomes = new ResourceKey[size * size];
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int bx = minBlockX + x * sampleStep, bz = minBlockZ + z * sampleStep;
                Holder<Biome> biome = perChunk
                    ? chunks.computeIfAbsent(ChunkPos.pack(bx >> 4, bz >> 4), c -> resolver.at(bx >> 2, blockY >> 2, bz >> 2))
                    : resolver.at(bx >> 2, blockY >> 2, bz >> 2);
                biomes[z * size + x] = key(biome);
            }
        }
        return new BiomeGrid(minBlockX, minBlockZ, size, sampleStep, biomes);
    }

    /**
     * Fast estimate of the Features of {@code kind} starting in {@code region}: the structure set's placement, then
     * the biome where the structure usually starts, trying the set's structures in the game's order. A few
     * milliseconds per region and kind; a few percent of the answers differ from {@link #features} (structures
     * whose terrain or surroundings decide). Every Feature returned is unchecked.
     */
    public List<Feature> predictFeatures(FeatureKind kind, FeatureRegion region) {
        Holder<StructureSet> set = featureSets.get(kind);
        if (set == null) {
            return List.of();
        }
        Climate.Sampler sampler = newSampler();
        QuartBiomes resolver = VersionedWorldgen.biomes(biomeSource, sampler);
        List<Feature> features = new ArrayList<>();
        for (ChunkPos chunk : placementCandidates(set.value().placement(), region)) {
            int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
            if (kind == FeatureKind.END_CITY) {
                endCityStart(set.value(), chunk, sampler).ifPresent(features::add);
                continue;
            }
            Holder<Biome> biome = resolver.at(x >> 2, kind.probeY() >> 2, z >> 2);
            select(set.value(), chunk, structure -> structure.value().biomes().contains(biome)).filter(kind::keeps).ifPresent(structure -> {
                BlockPos locate = set.value().placement().getLocatePos(chunk);
                // The placement's locate offset (protected before Minecraft 26.3) moves the locate position off the chunk's corner.
                boolean offset = locate.getX() != chunk.getMinBlockX() || locate.getY() != 0 || locate.getZ() != chunk.getMinBlockZ();
                features.add(new Feature(kind, id(structure), chunk.x(), chunk.z(),
                    offset ? locate.getX() : x, offset ? locate.getZ() : z, false));
            });
        }
        return features;
    }

    /**
     * The Features of {@code kind} starting in {@code region}, exactly as the game generates them: the structure
     * set's placement, then the game's own {@link Structure#generate} (terrain heights, jigsaw assembly with the
     * vanilla templates, biome checks), as the server's STRUCTURE_STARTS step does. Every Feature returned is
     * checked and placed at the centre of the generated structure. Costs up to tens of milliseconds per region and
     * kind (villages and trial chambers the most): call it on a background thread.
     */
    public List<Feature> features(FeatureKind kind, FeatureRegion region) {
        Holder<StructureSet> set = featureSets.get(kind);
        if (set == null) {
            return List.of();
        }
        Climate.Sampler sampler = newSampler();
        List<Feature> features = new ArrayList<>();
        for (ChunkPos chunk : placementCandidates(set.value().placement(), region)) {
            StructureStart[] generated = new StructureStart[1];
            select(set.value(), chunk, structure -> {
                StructureStart start = VersionedWorldgen.generate(structure, dimension, registries, generator, biomeSource, sampler,
                    randomState, templates, worldSeed, chunk, height, structure.value().biomes()::contains);
                generated[0] = start;
                return start.isValid();
            }).filter(kind::keeps).ifPresent(structure -> {
                BoundingBox box = generated[0].getBoundingBox();
                Identifier id = id(structure);
                String variant = kind == FeatureKind.END_CITY && hasShip(generated[0]) ? END_CITY_SHIP : id.getPath();
                features.add(new Feature(kind, id, chunk.x(), chunk.z(),
                    (box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2, true, variant));
            });
        }
        return features;
    }

    /**
     * The nearest checked Feature of {@code kind} from block ({@code blockX}, {@code blockZ}) within {@code maxRadius}
     * blocks, searching ring by ring of regions with {@link #features} ({@link NearestFeature}). Runs in the calling
     * thread and may take seconds for rare kinds far away: call it on a background thread.
     */
    public NearestFeature nearestFeature(FeatureKind kind, double blockX, double blockZ, int maxRadius) {
        return NearestFeature.search(region -> features(kind, region), blockX, blockZ, maxRadius, null, () -> false);
    }

    /**
     * The estimate of an end city: the game's own start search ({@link Structure#findValidGenerationPoint}: a few
     * terrain heights, the city needs ground at y 60 or more, and the biome), without assembling the towers. Most
     * placement chunks of the outer islands are void or low islands, which a biome check alone would keep.
     */
    private Optional<Feature> endCityStart(StructureSet set, ChunkPos chunk, Climate.Sampler sampler) {
        Holder<Structure> city = set.structures().getFirst().structure();
        Structure.GenerationContext context = VersionedWorldgen.context(registries, generator, biomeSource, sampler, randomState,
            templates, worldSeed, chunk, height, city.value().biomes()::contains);
        return city.value().findValidGenerationPoint(context).map(stub ->
            new Feature(FeatureKind.END_CITY, id(city), chunk.x(), chunk.z(), stub.position().getX(), stub.position().getZ(), false));
    }

    /** The variant of a checked end city that carries an end ship (and its elytra). */
    public static final String END_CITY_SHIP = "end_city_ship";

    /** True if the end city has the ship piece, which only some cities draw while their towers are assembled. */
    private boolean hasShip(StructureStart start) {
        var ship = templates.getOrCreate(Identifier.withDefaultNamespace("end_city/ship"));
        for (StructurePiece piece : start.getPieces()) {
            if (piece instanceof TemplateStructurePiece template && template.template() == ship) {
                return true;
            }
        }
        return false;
    }

    /**
     * The world spawn of a new world of this seed: the chunk the server picks, found when the model is built (the
     * generator's origin, which the structure state already needs). Instant.
     *
     * @throws IllegalStateException outside the Overworld, where nobody spawns
     */
    public WorldSpawn worldSpawn() {
        if (!Level.OVERWORLD.equals(dimension)) {
            throw new IllegalStateException("No world spawn in " + dimension.identifier());
        }
        ChunkPos origin = VersionedWorldgen.worldSpawnChunk(structureState, randomState);
        return new WorldSpawn(origin.x(), origin.z());
    }

    /**
     * The chunks where the 128 strongholds start, in the game's ring order (the 3 of the first ring, then the 6 of
     * the second...): the stronghold set's concentric rings, each position moved to a nearby preferred biome, as the
     * game computes them once per world ({@code ChunkGeneratorStructureState#getRingPositionsFor}, which
     * {@code /locate} and chunk generation use). Computed by {@link StrongholdRings} on the first call (under a
     * second on one thread), then kept; call it off the render thread.
     *
     * <p>Never through the game's structure state: its lazy generation breaks with some mods and then runs again at
     * every call, growing without end (ticket 41). Nothing in the World Model triggers it.
     */
    public List<ChunkPos> strongholdChunks() {
        synchronized (this) {
            if (strongholdChunks == null) {
                Holder<StructureSet> set = featureSets.get(FeatureKind.STRONGHOLD);
                strongholdChunks = set != null && set.value().placement() instanceof ConcentricRingsStructurePlacement rings
                    ? StrongholdRings.positions(rings, worldSeed, biomeSource, randomState) : List.of();
            }
            return strongholdChunks;
        }
    }

    /**
     * The stronghold chunks as the game's own structure state computes them, through the lazy generation the World
     * Model avoids (tests compare {@link #strongholdChunks()} with it). Builds a state of its own each call.
     */
    List<ChunkPos> vanillaStrongholdChunks() {
        Holder<StructureSet> set = featureSets.get(FeatureKind.STRONGHOLD);
        if (set == null || !(set.value().placement() instanceof ConcentricRingsStructurePlacement rings)) {
            return List.of();
        }
        ChunkGeneratorStructureState fresh = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, worldSeed);
        List<ChunkPos> positions = fresh.getRingPositionsFor(rings);
        return positions == null ? List.of() : List.copyOf(positions);
    }

    /**
     * True if the lazy generation of the model's structure state ever ran (it must not: ticket 41); read from the
     * game's private fields (tests).
     */
    boolean structureStateGenerated() {
        try {
            var generated = ChunkGeneratorStructureState.class.getDeclaredField("hasGeneratedPositions");
            var placements = ChunkGeneratorStructureState.class.getDeclaredField("placementsForStructure");
            generated.setAccessible(true);
            placements.setAccessible(true);
            return generated.getBoolean(structureState) || !((Map<?, ?>) placements.get(structureState)).isEmpty();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("ChunkGeneratorStructureState changed", e);
        }
    }

    /** Chunks of {@code region} where the placement lets a structure of the set start. Pure seed arithmetic. */
    private List<ChunkPos> placementCandidates(StructurePlacement placement, FeatureRegion region) {
        List<ChunkPos> chunks = new ArrayList<>();
        if (placement instanceof ConcentricRingsStructurePlacement) {
            // The ring positions are computed once for the world; asking the placement chunk by chunk would compute
            // them on whichever worker comes first, unguarded.
            for (ChunkPos chunk : strongholdChunks()) {
                if (region.containsChunk(chunk.x(), chunk.z())) {
                    chunks.add(chunk);
                }
            }
            return chunks;
        }
        int minX = region.minChunkX(), minZ = region.minChunkZ();
        int maxX = minX + FeatureRegion.SIZE_CHUNKS, maxZ = minZ + FeatureRegion.SIZE_CHUNKS;
        if (placement instanceof RandomSpreadStructurePlacement spread) {
            // One potential chunk per spacing cell: only the cells overlapping the region are asked.
            int spacing = spread.spacing();
            for (int cellZ = Math.floorDiv(minZ, spacing); cellZ <= Math.floorDiv(maxZ - 1, spacing); cellZ++) {
                for (int cellX = Math.floorDiv(minX, spacing); cellX <= Math.floorDiv(maxX - 1, spacing); cellX++) {
                    ChunkPos chunk = spread.getPotentialStructureChunk(worldSeed, cellX * spacing, cellZ * spacing);
                    if (region.containsChunk(chunk.x(), chunk.z()) && placement.isStructureChunk(structureState, chunk.x(), chunk.z())) {
                        chunks.add(chunk);
                    }
                }
            }
        } else {
            for (int z = minZ; z < maxZ; z++) {
                for (int x = minX; x < maxX; x++) {
                    if (placement.isStructureChunk(structureState, x, z)) {
                        chunks.add(new ChunkPos(x, z));
                    }
                }
            }
        }
        return chunks;
    }

    /**
     * The structure of {@code set} that starts in {@code chunk}, as ChunkGenerator#createStructures picks it: the
     * only structure, or the set's structures drawn by weight with the chunk's large-feature seed until one is
     * {@code valid}.
     */
    private Optional<Holder<Structure>> select(StructureSet set, ChunkPos chunk, Predicate<Holder<Structure>> valid) {
        List<StructureSet.StructureSelectionEntry> structures = set.structures();
        if (structures.size() == 1) {
            Holder<Structure> only = structures.getFirst().structure();
            return valid.test(only) ? Optional.of(only) : Optional.empty();
        }
        List<StructureSet.StructureSelectionEntry> options = new ArrayList<>(structures);
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureSeed(worldSeed, chunk.x(), chunk.z());
        int total = options.stream().mapToInt(StructureSet.StructureSelectionEntry::weight).sum();
        while (!options.isEmpty()) {
            int choice = random.nextInt(total);
            int index = 0;
            for (StructureSet.StructureSelectionEntry option : options) {
                choice -= option.weight();
                if (choice < 0) {
                    break;
                }
                index++;
            }
            StructureSet.StructureSelectionEntry selected = options.get(index);
            if (valid.test(selected.structure())) {
                return Optional.of(selected.structure());
            }
            options.remove(index);
            total -= selected.weight();
        }
        return Optional.empty();
    }

    /** A fresh sampler per query: samplers carry per-call caches and are not shared between threads. */
    private Climate.Sampler newSampler() {
        return VersionedWorldgen.cachedSampler(randomState);
    }

    private static Identifier id(Holder<Structure> structure) {
        return structure.unwrapKey().orElseThrow(() -> new IllegalStateException("Unregistered structure " + structure)).identifier();
    }

    private static ResourceKey<Biome> key(Holder<Biome> biome) {
        return biome.unwrapKey().orElseThrow(() -> new IllegalStateException("Unregistered biome " + biome));
    }
}
