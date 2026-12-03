package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.world.BiomeGrid;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import dev.zeffut.chunkbasemod.world.WorldModel;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.slf4j.Logger;

/**
 * Known-answer tests of the Nether and the End (ticket 08), against the server's own generator of each dimension in
 * the normal world preset (server registries, server templates), for fixed World Seeds:
 * <ul>
 *   <li>biomes: the World Model's biome equals the server's BIOMES chunk step (ProtoChunk), at several heights for
 *   point queries and at the map's height for the tile path;</li>
 *   <li>Features: the checked fortresses, bastion remnants and Nether ruined portals of a 4096 x 4096 area, and the
 *   checked end cities of a 4096 x 4096 area of the outer islands, are exactly the starts of the server's
 *   STRUCTURE_STARTS step on ProtoChunks (0 missing, 0 extra), end ships included.</li>
 * </ul>
 * Logs the estimate's accuracy and the timings, prefixed {@code [ChunkBaseModNetherEnd]} in
 * {@code fabric/build/run/gameTest/logs/latest.log}.
 */
public class NetherEndKnownAnswerGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long[] SEEDS = {8675309L, -4530634556500121041L};
    private static final int POSITIONS_PER_SEED = 24;
    private static final int[] NETHER_HEIGHTS = {SeedMap.SAMPLE_Y, 32, 100};
    /** Nether: regions -4..3 on both axes, blocks [-2048, 2048). */
    private static final int NETHER_MIN_RX = -4, NETHER_MIN_RZ = -4;
    /** End: regions 2..9 on x, -4..3 on z, blocks [1024, 5120) x [-2048, 2048): the outer islands, where cities are. */
    private static final int END_MIN_RX = 2, END_MIN_RZ = -4;
    private static final int REGIONS = 8;

    @GameTest(maxTicks = 1200)
    public void netherAndEndBiomesEqualGeneratedBiomes(GameTestHelper helper) {
        RegistryAccess serverRegistries = helper.getLevel().getServer().registryAccess();
        List<String> mismatches = new ArrayList<>();
        int checked = 0;
        Set<ResourceKey<Biome>> seen = new HashSet<>();
        for (long seed : SEEDS) {
            for (ResourceKey<Level> dimension : List.of(Level.NETHER, Level.END)) {
                WorldModel model = WorldModel.create(seed, dimension);
                Reference reference = new Reference(serverRegistries, null, seed, dimension, helper);
                Random random = new Random(seed ^ dimension.identifier().hashCode());
                // End: from the central island out to the outer islands; Nether: anywhere players go.
                int range = dimension == Level.END ? 400 : 1000;
                for (int i = 0; i < POSITIONS_PER_SEED; i++) {
                    ChunkPos chunk = new ChunkPos(random.nextInt(2 * range) - range, random.nextInt(2 * range) - range);
                    ProtoChunk generated = reference.generateBiomes(chunk);
                    int x = chunk.getMinBlockX() + random.nextInt(16), z = chunk.getMinBlockZ() + random.nextInt(16);
                    for (int y : NETHER_HEIGHTS) {
                        checked++;
                        seen.add(compare(mismatches, seed, dimension, "biomeAt", x, y, z, generated.getNoiseBiome(x >> 2, y >> 2, z >> 2),
                            model.biomeAt(x, y, z)));
                    }
                    BiomeGrid grid = model.sampleBiomes(chunk.getMinBlockX(), chunk.getMinBlockZ(), 4, 4, SeedMap.SAMPLE_Y);
                    for (int sz = 0; sz < 4; sz++) {
                        for (int sx = 0; sx < 4; sx++) {
                            int bx = chunk.getMinBlockX() + sx * 4, bz = chunk.getMinBlockZ() + sz * 4;
                            checked++;
                            seen.add(compare(mismatches, seed, dimension, "grid", bx, SeedMap.SAMPLE_Y, bz,
                                generated.getNoiseBiome(bx >> 2, SeedMap.SAMPLE_Y >> 2, bz >> 2), grid.biomeAt(sx, sz)));
                        }
                    }
                }
            }
        }
        LOGGER.info("[ChunkBaseModNetherEnd] biomes: {} compared, {} mismatches, biomes seen {}", checked, mismatches.size(),
            seen.stream().map(key -> key.identifier().getPath()).sorted().toList());
        helper.assertTrue(mismatches.isEmpty(), mismatches.size() + "/" + checked + " biome mismatches: "
            + mismatches.subList(0, Math.min(10, mismatches.size())));
        helper.assertTrue(seen.size() >= 9, "the points cover the 5 Nether and 4 or 5 End biomes: " + seen);
        helper.succeed();
    }

    @GameTest(maxTicks = 2400)
    public void checkedNetherAndEndFeaturesEqualGeneratedStructureStarts(GameTestHelper helper) {
        RegistryAccess serverRegistries = helper.getLevel().getServer().registryAccess();
        StructureTemplateManager serverTemplates = VersionedVanilla.templates(helper.getLevel().getServer());
        StringBuilder failures = new StringBuilder();
        for (long seed : SEEDS) {
            for (ResourceKey<Level> dimension : List.of(Level.NETHER, Level.END)) {
                boolean nether = dimension == Level.NETHER;
                int minRx = nether ? NETHER_MIN_RX : END_MIN_RX, minRz = nether ? NETHER_MIN_RZ : END_MIN_RZ;
                long t0 = System.nanoTime();
                WorldModel model = WorldModel.create(seed, dimension);
                long modelNs = System.nanoTime() - t0;
                Set<String> predicted = new TreeSet<>(), checked = new TreeSet<>();
                long predictNs = 0, checkNs = 0;
                for (FeatureKind kind : FeatureKind.values()) {
                    if (kind.dimension() != dimension) {
                        continue;
                    }
                    for (int rz = minRz; rz < minRz + REGIONS; rz++) {
                        for (int rx = minRx; rx < minRx + REGIONS; rx++) {
                            FeatureRegion region = new FeatureRegion(rx, rz);
                            long a = System.nanoTime();
                            for (Feature feature : model.predictFeatures(kind, region)) {
                                helper.assertTrue(!feature.checked() && feature.kind() == kind && region.containsChunk(feature.chunkX(), feature.chunkZ()),
                                    "predicted feature out of place: " + feature);
                                predicted.add(feature.structure() + "@" + feature.chunkX() + "," + feature.chunkZ());
                            }
                            long b = System.nanoTime();
                            for (Feature feature : model.features(kind, region)) {
                                helper.assertTrue(feature.checked() && feature.kind() == kind && region.containsChunk(feature.chunkX(), feature.chunkZ()),
                                    "checked feature out of place: " + feature);
                                checked.add(feature.variant() + "@" + feature.chunkX() + "," + feature.chunkZ());
                            }
                            predictNs += b - a;
                            checkNs += System.nanoTime() - b;
                        }
                    }
                }
                Set<String> generated = new Reference(serverRegistries, serverTemplates, seed, dimension, helper).starts(minRx, minRz);
                Set<String> missing = minus(generated, checked), extra = minus(checked, generated);
                Set<String> generatedPlaces = withoutShip(generated);
                Set<String> predictedPlaces = new TreeSet<>();
                predicted.forEach(id -> predictedPlaces.add(id.replace("minecraft:", "")));
                LOGGER.info("[ChunkBaseModNetherEnd] seed {} {}: {} generated starts {}, {} checked (missing {} {}, extra {} {})",
                    seed, dimension.identifier().getPath(), generated.size(), counts(generated), checked.size(), missing.size(), missing,
                    extra.size(), extra);
                LOGGER.info("[ChunkBaseModNetherEnd] seed {} {}: estimate {} features, missing {} {}, extra {} {}",
                    seed, dimension.identifier().getPath(), predicted.size(), minus(generatedPlaces, predictedPlaces).size(),
                    minus(generatedPlaces, predictedPlaces), minus(predictedPlaces, generatedPlaces).size(), minus(predictedPlaces, generatedPlaces));
                LOGGER.info("[ChunkBaseModNetherEnd] seed {} {}: model {} ms, estimate {} ms, exact check {} ms for {} regions (one thread)",
                    seed, dimension.identifier().getPath(), modelNs / 1_000_000, predictNs / 1_000_000, checkNs / 1_000_000, REGIONS * REGIONS);
                if (!missing.isEmpty() || !extra.isEmpty()) {
                    failures.append("seed ").append(seed).append(' ').append(dimension.identifier()).append(": missing ").append(missing)
                        .append(" extra ").append(extra).append("; ");
                }
                List<String> expectedKinds = nether ? List.of("fortress", "bastion_remnant", "ruined_portal_nether") : List.of("end_city");
                for (String kind : expectedKinds) {
                    if (generated.stream().noneMatch(start -> start.startsWith(kind + "@"))) {
                        failures.append("seed ").append(seed).append(": the area has no ").append(kind).append(", pick another; ");
                    }
                }
            }
        }
        helper.assertTrue(failures.isEmpty(), failures.toString());
        helper.succeed();
    }

    private static ResourceKey<Biome> compare(List<String> mismatches, long seed, ResourceKey<Level> dimension, String path, int x, int y, int z,
                                              Holder<Biome> generated, ResourceKey<Biome> predicted) {
        ResourceKey<Biome> expected = generated.unwrapKey().orElseThrow();
        if (!expected.equals(predicted)) {
            mismatches.add(path + " seed " + seed + " " + dimension.identifier().getPath() + " at " + x + "," + y + "," + z
                + ": generated " + expected.identifier() + ", predicted " + predicted.identifier());
        }
        return expected;
    }

    /** "end_city@..." for "end_city_ship@...", to compare with the estimate, which cannot tell ships. */
    private static Set<String> withoutShip(Set<String> starts) {
        Set<String> out = new TreeSet<>();
        starts.forEach(start -> out.add(start.replace(WorldModel.END_CITY_SHIP + "@", "end_city@")));
        return out;
    }

    private static String counts(Set<String> starts) {
        java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
        starts.forEach(start -> counts.merge(start.substring(0, start.indexOf('@')), 1, Integer::sum));
        return counts.toString();
    }

    private static Set<String> minus(Set<String> a, Set<String> b) {
        Set<String> out = new TreeSet<>(a);
        out.removeAll(b);
        return out;
    }

    /** The server's real worldgen of one dimension for a seed: the normal preset's generator, chunk steps on ProtoChunks. */
    private static final class Reference {
        private final RegistryAccess registries;
        private final StructureTemplateManager templates;
        private final ResourceKey<Level> dimension;
        private final NoiseBasedChunkGenerator generator;
        private final RandomState randomState;
        private final ChunkGeneratorStructureState structureState;
        private final LevelHeightAccessor height;
        private final MinecraftServer server;
        private final StructureManager structureManager;
        private final Set<Holder<StructureSet>> featureSets = new HashSet<>();

        Reference(RegistryAccess registries, StructureTemplateManager templates, long seed, ResourceKey<Level> dimension, GameTestHelper helper) {
            this.registries = registries;
            this.templates = templates;
            this.dimension = dimension;
            ResourceKey<LevelStem> stemKey = dimension == Level.NETHER ? LevelStem.NETHER : LevelStem.END;
            LevelStem stem = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value()
                .createWorldDimensions().get(stemKey).orElseThrow();
            this.generator = (NoiseBasedChunkGenerator) stem.generator();
            this.randomState = VersionedVanilla.randomState(registries, generator, seed);
            this.structureState = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
            this.height = LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
            this.server = helper.getLevel().getServer();
            this.structureManager = new StructureManager(helper.getLevel(), new WorldOptions(seed, true, false), null);
            for (FeatureKind kind : FeatureKind.values()) {
                if (kind.dimension() == dimension) {
                    featureSets.add(registries.lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(kind.structureSet()));
                }
            }
        }

        ProtoChunk generateBiomes(ChunkPos pos) {
            ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, PalettedContainerFactory.create(registries), null);
            GeneratedBiomes.fill(server, generator, randomState, structureManager, chunk);
            chunk.setPersistedStatus(ChunkStatus.BIOMES);
            return chunk;
        }

        /** "variant@chunkX,chunkZ" of every start of the dimension's Feature Kind sets in the area (end_city_ship for a city with its ship). */
        Set<String> starts(int minRegionX, int minRegionZ) {
            Set<String> starts = new TreeSet<>();
            var ship = templates.getOrCreate(Identifier.withDefaultNamespace("end_city/ship"));
            int minX = minRegionX * FeatureRegion.SIZE_CHUNKS, minZ = minRegionZ * FeatureRegion.SIZE_CHUNKS, size = REGIONS * FeatureRegion.SIZE_CHUNKS;
            for (int cz = minZ; cz < minZ + size; cz++) {
                for (int cx = minX; cx < minX + size; cx++) {
                    final int x = cx, z = cz;
                    if (featureSets.stream().noneMatch(set -> set.value().placement().isStructureChunk(structureState, x, z))) {
                        continue;
                    }
                    ProtoChunk chunk = new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, height, PalettedContainerFactory.create(registries), null);
                    generator.createStructures(registries, structureState, structureManager, chunk, templates, dimension);
                    chunk.getAllStarts().forEach((structure, start) -> {
                        Identifier id = registries.lookupOrThrow(Registries.STRUCTURE).getKey(structure);
                        boolean ofAFeatureKind = featureSets.stream().anyMatch(set -> set.value().structures().stream()
                            .anyMatch(entry -> entry.structure().value() == structure));
                        if (ofAFeatureKind) {
                            String variant = id.getPath().equals("end_city") && hasPiece(start, ship) ? WorldModel.END_CITY_SHIP : id.getPath();
                            starts.add(variant + "@" + start.getChunkPos().x() + "," + start.getChunkPos().z());
                        }
                    });
                }
            }
            return starts;
        }

        private static boolean hasPiece(StructureStart start, Object template) {
            for (StructurePiece piece : start.getPieces()) {
                if (piece instanceof TemplateStructurePiece t && t.template() == template) {
                    return true;
                }
            }
            return false;
        }
    }
}
