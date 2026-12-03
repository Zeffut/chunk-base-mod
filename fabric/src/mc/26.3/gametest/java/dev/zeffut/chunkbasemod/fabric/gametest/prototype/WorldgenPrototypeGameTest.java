package dev.zeffut.chunkbasemod.fabric.gametest.prototype;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.function.LongSupplier;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.slf4j.Logger;

/**
 * THROWAWAY PROTOTYPE (ticket 02, ADR-0002). Lives only in the gametest source set, never in the mod jar.
 *
 * <p>Answers: can the vanilla worldgen classes, built from a World Seed alone (no level), sample biomes and
 * place structures fast enough for the Seed Map? Two parts:
 * <ul>
 *   <li>{@link #clientPipelineMatchesServerWorldgen}: always on. Builds the worldgen objects the way a client
 *   would (registries loaded from the vanilla data pack shipped in the jar) and checks them against the
 *   server's own worldgen steps (createBiomes / createStructures on ProtoChunks, server registries).</li>
 *   <li>{@link #benchmark}: only with env {@code CHUNKBASEMOD_BENCH=1} (slow). Logs timings with the
 *   {@code [ChunkBaseModProto]} prefix to {@code fabric/build/run/gameTest/logs/latest.log}.</li>
 * </ul>
 */
public class WorldgenPrototypeGameTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    private static final int SURFACE_Y = 64;

    // ---------------------------------------------------------------------------------------------
    // "Client side" construction: World Seed -> worldgen objects, no server, no level.
    // ---------------------------------------------------------------------------------------------

    /** Loads the worldgen registries (with tags) from the vanilla data pack, exactly like WorldLoader does. */
    static RegistryAccess.Frozen loadVanillaWorldgenRegistries() {
        PackRepository packs = ServerPacksSource.createVanillaTrustedRepository();
        packs.reload();
        packs.setSelected(List.of("vanilla"));
        try (CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, packs.openAllSelected())) {
            LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
            List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC));
            List<HolderLookup.RegistryLookup<?>> context =
                TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.WORLD), staticTags);
            RegistryAccess.Frozen world =
                RegistryDataLoader.load(resources, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
            return layers.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
        }
    }

    /** Everything the Seed Map needs for the overworld, built from a World Seed. */
    record SeedWorldgen(
        RegistryAccess registries,
        NoiseBasedChunkGenerator generator,
        RandomState randomState,
        ChunkGeneratorStructureState structureState,
        LevelHeightAccessor height,
        long seed
    ) {
        static SeedWorldgen create(RegistryAccess registries, long seed) {
            Holder<NoiseGeneratorSettings> settings =
                registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
            MultiNoiseBiomeSource biomeSource = MultiNoiseBiomeSource.createFromPreset(
                registries.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
            NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(biomeSource, settings);
            // Same calls as ChunkMap's constructor.
            RandomState randomState = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, settings.value());
            ChunkGeneratorStructureState structureState =
                generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
            DimensionType type = registries.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD).value();
            return new SeedWorldgen(registries, generator, randomState, structureState, LevelHeightAccessor.create(type.minY(), type.height()), seed);
        }

        static SeedWorldgen fromServerPreset(RegistryAccess serverRegistries, long seed) {
            LevelStem stem = serverRegistries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow();
            NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) stem.generator();
            RandomState randomState = RandomState.create(serverRegistries.lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
            ChunkGeneratorStructureState structureState =
                generator.createState(serverRegistries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
            DimensionType type = stem.type().value();
            return new SeedWorldgen(serverRegistries, generator, randomState, structureState, LevelHeightAccessor.create(type.minY(), type.height()), seed);
        }

        Climate.Sampler newSampler() {
            return randomState.createClimateSampler(SamplerContext.builder().enableCaches().build());
        }

        // ---- biomes ----

        /** Per point: one climate sample + parameter-tree lookup per pixel. */
        Holder<Biome>[] biomeTilePerPoint(int minBlockX, int minBlockZ, int size, int step) {
            BiomeResolver resolver = generator.getBiomeSource().createResolver(newSampler());
            int n = size / step;
            @SuppressWarnings("unchecked")
            Holder<Biome>[] out = new Holder[n * n];
            int quartY = SURFACE_Y >> 2;
            for (int z = 0; z < n; z++) {
                for (int x = 0; x < n; x++) {
                    out[z * n + x] = resolver.getNoiseBiome((minBlockX + x * step) >> 2, quartY, (minBlockZ + z * step) >> 2);
                }
            }
            return out;
        }

        /** Batched: the six climate density functions are sampled over a DensityVolume (vanilla's chunk path). */
        Holder<Biome>[] biomeTileBatched(int minBlockX, int minBlockZ, int size, int step) {
            Climate.Sampler s = newSampler();
            int n = size / step;
            DensityVolume volume = new DensityVolume(n, 1, n, minBlockX, SURFACE_Y, minBlockZ, step, 1, step);
            DensityBuffer t = DensityBuffer.createUnpooled(volume.size()), h = DensityBuffer.createUnpooled(volume.size()),
                c = DensityBuffer.createUnpooled(volume.size()), e = DensityBuffer.createUnpooled(volume.size()),
                d = DensityBuffer.createUnpooled(volume.size()), w = DensityBuffer.createUnpooled(volume.size());
            s.temperature().sampleVolume(t, volume);
            s.humidity().sampleVolume(h, volume);
            s.continentalness().sampleVolume(c, volume);
            s.erosion().sampleVolume(e, volume);
            s.depth().sampleVolume(d, volume);
            s.weirdness().sampleVolume(w, volume);
            MultiNoiseBiomeSource source = (MultiNoiseBiomeSource) generator.getBiomeSource();
            @SuppressWarnings("unchecked")
            Holder<Biome>[] out = new Holder[n * n];
            for (int z = 0; z < n; z++) {
                for (int x = 0; x < n; x++) {
                    int i = volume.indexUnchecked(x, 0, z);
                    out[z * n + x] = source.getNoiseBiome(Climate.target(t.get(i), h.get(i), c.get(i), e.get(i), d.get(i), w.get(i)));
                }
            }
            return out;
        }

        // ---- structures ----

        /** Chunks where a set's placement fires inside [minChunk, minChunk+sizeChunks). Pure seed math (+ rings). */
        List<ChunkPos> placementCandidates(StructurePlacement placement, int minCX, int minCZ, int sizeChunks) {
            List<ChunkPos> out = new ArrayList<>();
            int maxCX = minCX + sizeChunks, maxCZ = minCZ + sizeChunks;
            if (placement instanceof RandomSpreadStructurePlacement spread) {
                int sp = spread.spacing();
                for (int rz = Math.floorDiv(minCZ, sp); rz <= Math.floorDiv(maxCZ - 1, sp); rz++) {
                    for (int rx = Math.floorDiv(minCX, sp); rx <= Math.floorDiv(maxCX - 1, sp); rx++) {
                        ChunkPos p = spread.getPotentialStructureChunk(seed, rx * sp, rz * sp);
                        if (p.x() >= minCX && p.x() < maxCX && p.z() >= minCZ && p.z() < maxCZ
                            && placement.isStructureChunk(structureState, p.x(), p.z())) {
                            out.add(p);
                        }
                    }
                }
            } else {
                for (int cz = minCZ; cz < maxCZ; cz++) {
                    for (int cx = minCX; cx < maxCX; cx++) {
                        if (placement.isStructureChunk(structureState, cx, cz)) {
                            out.add(new ChunkPos(cx, cz));
                        }
                    }
                }
            }
            return out;
        }

        static final int CHEAP = 0, SURFACE = 1, FULL = 2;

        /**
         * Same selection as ChunkGenerator#createStructures, then one of: CHEAP = biome at chunk centre, y=64;
         * SURFACE = biome at chunk centre on the WORLD_SURFACE_WG height (terrain column eval); FULL = Structure#generate.
         */
        List<String> structureStarts(int minCX, int minCZ, int sizeChunks, int mode, StructureTemplateManager templates, int[] candidateCount) {
            return structureStarts(minCX, minCZ, sizeChunks, mode, templates, candidateCount, set -> true);
        }

        List<String> structureStarts(int minCX, int minCZ, int sizeChunks, int mode, StructureTemplateManager templates, int[] candidateCount,
                                     java.util.function.Predicate<Holder<StructureSet>> setFilter) {
            List<String> found = new ArrayList<>();
            Climate.Sampler sampler = newSampler();
            BiomeResolver resolver = generator.getBiomeSource().createResolver(sampler);
            for (Holder<StructureSet> setHolder : structureState.possibleStructureSets()) {
                if (!setFilter.test(setHolder)) continue;
                StructureSet set = setHolder.value();
                for (ChunkPos pos : placementCandidates(set.placement(), minCX, minCZ, sizeChunks)) {
                    candidateCount[0]++;
                    List<StructureSet.StructureSelectionEntry> options = new ArrayList<>(set.structures());
                    WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
                    random.setLargeFeatureSeed(seed, pos.x(), pos.z());
                    int total = options.stream().mapToInt(StructureSet.StructureSelectionEntry::weight).sum();
                    while (!options.isEmpty()) {
                        StructureSet.StructureSelectionEntry selected;
                        if (set.structures().size() == 1) {
                            selected = options.getFirst();
                        } else {
                            int choice = random.nextInt(total);
                            int index = 0;
                            for (StructureSet.StructureSelectionEntry o : options) {
                                choice -= o.weight();
                                if (choice < 0) break;
                                index++;
                            }
                            selected = options.get(index);
                        }
                        Structure structure = selected.structure().value();
                        boolean ok;
                        if (mode == FULL) {
                            StructureStart start = structure.generate(selected.structure(), Level.OVERWORLD, registries, generator,
                                generator.getBiomeSource(), sampler, randomState, templates, seed, pos, 0, height, structure.biomes()::contains);
                            ok = start.isValid();
                        } else {
                            int y = mode == SURFACE
                                ? generator.getFirstOccupiedHeight(pos.getMiddleBlockX(), pos.getMiddleBlockZ(), Heightmap.Types.WORLD_SURFACE_WG, height, randomState)
                                : SURFACE_Y;
                            ok = structure.biomes().contains(resolver.getNoiseBiome(pos.getMiddleBlockX() >> 2, y >> 2, pos.getMiddleBlockZ() >> 2));
                        }
                        if (ok) {
                            found.add(key(selected.structure()) + "@" + pos.x() + "," + pos.z());
                            break;
                        }
                        if (set.structures().size() == 1) break;
                        options.remove(selected);
                        total -= selected.weight();
                    }
                }
            }
            return found;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Correctness: client-built pipeline vs the server's real worldgen steps.
    // ---------------------------------------------------------------------------------------------

    @GameTest(maxTicks = 1200)
    public void clientPipelineMatchesServerWorldgen(GameTestHelper helper) {
        RegistryAccess serverRegistries = helper.getLevel().getServer().registryAccess();
        StructureTemplateManager templates = helper.getLevel().getServer().getStructureTemplateManager();
        SeedWorldgen client = SeedWorldgen.create(loadVanillaWorldgenRegistries(), SEED);
        SeedWorldgen server = SeedWorldgen.fromServerPreset(serverRegistries, SEED);
        StructureManager structureManager = new StructureManager(helper.getLevel(), new WorldOptions(SEED, true, false), null);

        // Biomes: ProtoChunk filled by the server generator's createBiomes (the BIOMES chunk status) vs client prediction.
        Random rnd = new Random(42);
        int biomePoints = 0, biomeMismatches = 0;
        BiomeResolver clientResolver = client.generator.getBiomeSource().createResolver(client.newSampler());
        for (int i = 0; i < 48; i++) {
            ChunkPos pos = new ChunkPos(rnd.nextInt(2500) - 1250, rnd.nextInt(2500) - 1250);
            ProtoChunk chunk = protoChunk(server, serverRegistries, pos);
            server.generator.createBiomes(server.randomState, Blender.empty(), structureManager, chunk).join();
            chunk.setPersistedStatus(ChunkStatus.BIOMES);
            for (int qy : new int[] {-10, 0, 16, 40}) {
                for (int dz = 0; dz < 4; dz++) {
                    for (int dx = 0; dx < 4; dx++) {
                        int qx = (pos.getMinBlockX() >> 2) + dx, qz = (pos.getMinBlockZ() >> 2) + dz;
                        biomePoints++;
                        String expected = key(chunk.getNoiseBiome(qx, qy, qz));
                        String predicted = key(clientResolver.getNoiseBiome(qx, qy, qz));
                        if (!expected.equals(predicted)) {
                            biomeMismatches++;
                            LOGGER.warn("[ChunkBaseModProto] biome mismatch at quart {},{},{}: server={} client={}", qx, qy, qz, expected, predicted);
                        }
                    }
                }
            }
        }
        LOGGER.info("[ChunkBaseModProto] biome cross-check: {} points, {} mismatches", biomePoints, biomeMismatches);

        // Structures: server createStructures (the STRUCTURE_STARTS chunk status) on every chunk where any placement
        // fires, vs the client's own placement + Structure#generate, over a 2048x2048 region.
        int minC = -64, size = 128;
        Set<String> expected = new HashSet<>();
        for (int cz = minC; cz < minC + size; cz++) {
            for (int cx = minC; cx < minC + size; cx++) {
                final int x = cx, z = cz;
                if (server.structureState.possibleStructureSets().stream().noneMatch(s -> s.value().placement().isStructureChunk(server.structureState, x, z))) {
                    continue;
                }
                ProtoChunk chunk = protoChunk(server, serverRegistries, new ChunkPos(cx, cz));
                server.generator.createStructures(serverRegistries, server.structureState, structureManager, chunk, templates, Level.OVERWORLD);
                chunk.getAllStarts().forEach((structure, start) -> expected.add(
                    serverRegistries.lookupOrThrow(Registries.STRUCTURE).getKey(structure) + "@" + start.getChunkPos().x() + "," + start.getChunkPos().z()));
            }
        }
        Set<String> predicted = new HashSet<>(client.structureStarts(minC, minC, size, SeedWorldgen.FULL, templates, new int[1]));
        Set<String> missing = new HashSet<>(expected);
        missing.removeAll(predicted);
        Set<String> extra = new HashSet<>(predicted);
        extra.removeAll(expected);
        LOGGER.info("[ChunkBaseModProto] structure cross-check (seed {}, 2048x2048 at origin): server={} client-full={} missing={} extra={}",
            SEED, expected.size(), predicted.size(), missing, extra);
        for (int mode : new int[] {SeedWorldgen.CHEAP, SeedWorldgen.SURFACE}) {
            Set<String> approx = new HashSet<>(client.structureStarts(minC, minC, size, mode, templates, new int[1]));
            Set<String> falsePos = new HashSet<>(approx);
            falsePos.removeAll(expected);
            Set<String> falseNeg = new HashSet<>(expected);
            falseNeg.removeAll(approx);
            LOGGER.info("[ChunkBaseModProto] approx filter {}: {} starts, false+={} {} false-={} {}",
                mode == SeedWorldgen.CHEAP ? "biome@y64" : "biome@surface", approx.size(), falsePos.size(), falsePos, falseNeg.size(), falseNeg);
        }
        LOGGER.info("[ChunkBaseModProto] sample of starts: {}", expected.stream().filter(s -> s.contains("village") || s.contains("ancient") || s.contains("trial")).sorted().limit(12).toList());

        // Bootstrap (code-built) registries: the other client-side candidate, VanillaRegistries.createWorldLookup().
        HolderLookup.Provider bootstrap = VanillaRegistries.createWorldLookup();
        HolderLookup.RegistryLookup<StructureSet> bootstrapSets = bootstrap.lookupOrThrow(Registries.STRUCTURE_SET);
        String bootstrapResult;
        try {
            long viable = bootstrapSets.listElements()
                .filter(s -> s.value().structures().stream().anyMatch(e -> e.structure().value().biomes().size() > 0))
                .count();
            bootstrapResult = viable + " sets with a non-empty biome HolderSet";
        } catch (UnsupportedOperationException e) {
            bootstrapResult = "unusable for structures: " + e.getMessage();
        }
        LOGGER.info("[ChunkBaseModProto] VanillaRegistries.createWorldLookup(): {} structure sets, {}", bootstrapSets.listElements().count(), bootstrapResult);

        helper.assertTrue(biomeMismatches == 0, "biome mismatches: " + biomeMismatches);
        helper.assertTrue(!expected.isEmpty() && missing.isEmpty() && extra.isEmpty(), "structure mismatch, missing=" + missing + " extra=" + extra);

        if ("1".equals(System.getenv("CHUNKBASEMOD_BENCH"))) {
            benchmark(client, templates);
        }
        helper.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // Benchmark (opt-in). Single thread: everything runs on the server thread.
    // ---------------------------------------------------------------------------------------------

    private static void benchmark(SeedWorldgen client, StructureTemplateManager templates) {
        LOGGER.info("[ChunkBaseModProto] machine: {} cores available, java {}, {}", Runtime.getRuntime().availableProcessors(),
            System.getProperty("java.version"), System.getProperty("os.name"));

        report("registries: load vanilla data pack (WORLD_REGISTRIES + tags)", 2, 10, () -> {
            long t = System.nanoTime();
            loadVanillaWorldgenRegistries();
            return System.nanoTime() - t;
        });
        RegistryAccess regs = client.registries;
        long[] seedCounter = {1};
        report("seed -> RandomState + ChunkGeneratorStructureState (+ spawn origin)", 3, 20, () -> {
            long t = System.nanoTime();
            SeedWorldgen.create(regs, seedCounter[0]++);
            return System.nanoTime() - t;
        });
        report("strongholds: ring positions (128, background executor)", 1, 5, () -> {
            SeedWorldgen w = SeedWorldgen.create(regs, seedCounter[0]++);
            long t = System.nanoTime();
            w.structureState.ensureStructuresGenerated();
            w.structureState.possibleStructureSets().forEach(s -> {
                if (s.value().placement() instanceof net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement rings) {
                    w.structureState.getRingPositionsFor(rings);
                }
            });
            return System.nanoTime() - t;
        });

        Random rnd = new Random(7);
        for (int step : new int[] {4, 8, 16}) {
            report("biome tile 256x256 step " + step + " (per point)", 30, 60, () -> {
                int x = (rnd.nextInt(4000) - 2000) * 256, z = (rnd.nextInt(4000) - 2000) * 256;
                long t = System.nanoTime();
                client.biomeTilePerPoint(x, z, 256, step);
                return System.nanoTime() - t;
            });
            report("biome tile 256x256 step " + step + " (batched DensityVolume)", 30, 60, () -> {
                int x = (rnd.nextInt(4000) - 2000) * 256, z = (rnd.nextInt(4000) - 2000) * 256;
                long t = System.nanoTime();
                client.biomeTileBatched(x, z, 256, step);
                return System.nanoTime() - t;
            });
        }
        // Batched and per-point must agree.
        int x0 = 123 * 256, z0 = -45 * 256;
        for (int step : new int[] {4, 8, 16}) {
            Holder<Biome>[] a = client.biomeTilePerPoint(x0, z0, 256, step), b = client.biomeTileBatched(x0, z0, 256, step);
            long diff = java.util.stream.IntStream.range(0, a.length).filter(i -> !a[i].equals(b[i])).count();
            LOGGER.info("[ChunkBaseModProto] step {}: per-point vs batched differ on {}/{} samples", step, diff, a.length);
        }

        int[] candidates = new int[1];
        int[] starts = new int[1];
        report("structures 4096x4096: placement only (all sets)", 3, 15, () -> {
            int cx = (rnd.nextInt(200) - 100) * 256, cz = (rnd.nextInt(200) - 100) * 256;
            long t = System.nanoTime();
            for (Holder<StructureSet> s : client.structureState.possibleStructureSets()) {
                client.placementCandidates(s.value().placement(), cx, cz, 256);
            }
            return System.nanoTime() - t;
        });
        report("structures 4096x4096: placement + biome at chunk centre", 3, 15, () -> {
            int cx = (rnd.nextInt(200) - 100) * 256, cz = (rnd.nextInt(200) - 100) * 256;
            candidates[0] = 0;
            long t = System.nanoTime();
            starts[0] = client.structureStarts(cx, cz, 256, SeedWorldgen.CHEAP, templates, candidates).size();
            return System.nanoTime() - t;
        });
        LOGGER.info("[ChunkBaseModProto]   (last region: {} placement candidates, {} cheap starts)", candidates[0], starts[0]);
        report("structures 4096x4096: placement + biome at surface height", 3, 15, () -> {
            int cx = (rnd.nextInt(200) - 100) * 256, cz = (rnd.nextInt(200) - 100) * 256;
            long t = System.nanoTime();
            client.structureStarts(cx, cz, 256, SeedWorldgen.SURFACE, templates, new int[1]);
            return System.nanoTime() - t;
        });
        report("structures 4096x4096: placement + full Structure#generate", 2, 8, () -> {
            int cx = (rnd.nextInt(200) - 100) * 256, cz = (rnd.nextInt(200) - 100) * 256;
            candidates[0] = 0;
            long t = System.nanoTime();
            starts[0] = client.structureStarts(cx, cz, 256, SeedWorldgen.FULL, templates, candidates).size();
            return System.nanoTime() - t;
        });
        LOGGER.info("[ChunkBaseModProto]   (last region: {} placement candidates, {} valid starts)", candidates[0], starts[0]);
        for (String kind : new String[] {"villages", "ancient_cities", "trial_chambers"}) {
            report("structures 4096x4096: full generate, " + kind + " only", 2, 8, () -> {
                int cx = (rnd.nextInt(200) - 100) * 256, cz = (rnd.nextInt(200) - 100) * 256;
                long t = System.nanoTime();
                client.structureStarts(cx, cz, 256, SeedWorldgen.FULL, templates, new int[1], set -> key(set).equals("minecraft:" + kind));
                return System.nanoTime() - t;
            });
        }
    }

    private static void report(String label, int warmup, int iterations, LongSupplier run) {
        for (int i = 0; i < warmup; i++) run.getAsLong();
        long[] ns = new long[iterations];
        for (int i = 0; i < iterations; i++) ns[i] = run.getAsLong();
        Arrays.sort(ns);
        double median = ns[iterations / 2] / 1e6;
        double p95 = ns[Math.min(iterations - 1, (int) Math.ceil(iterations * 0.95) - 1)] / 1e6;
        LOGGER.info(String.format(Locale.ROOT, "[ChunkBaseModProto] %-70s median %9.2f ms  p95 %9.2f ms  (n=%d)", label, median, p95, iterations));
    }

    private static ProtoChunk protoChunk(SeedWorldgen w, RegistryAccess registries, ChunkPos pos) {
        return new ProtoChunk(pos, UpgradeData.EMPTY, w.height, PalettedContainerFactory.create(registries), null);
    }

    private static String key(Holder<?> holder) {
        return holder.unwrapKey().map(ResourceKey::identifier).map(Object::toString).orElse("?");
    }
}
