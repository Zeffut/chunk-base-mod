package dev.zeffut.seedatlas.fabric.gametest;

import dev.zeffut.seedatlas.Constants;
import dev.zeffut.seedatlas.crack.StructureObservation;
import dev.zeffut.seedatlas.fabric.crack.BiomeLookup;
import dev.zeffut.seedatlas.fabric.crack.StructureFinders;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/**
 * Known-answer test of the filter finders ported from SeedcrackerX (ticket 17), like {@link StructureFindersGameTest}:
 * the buried treasures, ocean monuments and trial chambers the server really starts in the Overworld, and the end
 * cities it starts in the End (normal world preset, STRUCTURE_STARTS step on ProtoChunks), are built by vanilla's own
 * piece code into the flat GameTest level at their true coordinates. The finders, run on every chunk around them with
 * that dimension's biomes, must report exactly each structure's Feature Kind and start chunk, and nothing on bare
 * chunks; the Overworld finders never report an end city.
 */
public class FilterFindersGameTest {

    /** Another seed than StructureFindersGameTest's, whose structures share the GameTest level. */
    private static final long SEED = -4530634556500121041L;
    private static final int PER_KIND = 3;
    private static final int REGION_RADIUS = 16;
    /** Buried treasures are searched chunk by chunk in this radius around the origin. */
    private static final int TREASURE_RADIUS = 96;
    /** Trial chambers span dozens of chunks: only the chunks around the start piece are built. */
    private static final int TRIAL_CHAMBERS_BUILT_RADIUS = 2;

    private static final Map<StructureObservation.Kind, ResourceKey<StructureSet>> SETS = new EnumMap<>(Map.of(
        StructureObservation.Kind.BURIED_TREASURE, BuiltinStructureSets.BURIED_TREASURES,
        StructureObservation.Kind.OCEAN_MONUMENT, BuiltinStructureSets.OCEAN_MONUMENTS,
        StructureObservation.Kind.TRIAL_CHAMBERS, BuiltinStructureSets.TRIAL_CHAMBERS,
        StructureObservation.Kind.END_CITY, BuiltinStructureSets.END_CITIES));
    private static final Map<ResourceKey<Structure>, StructureObservation.Kind> STRUCTURES = Map.of(
        BuiltinStructures.BURIED_TREASURE, StructureObservation.Kind.BURIED_TREASURE,
        BuiltinStructures.OCEAN_MONUMENT, StructureObservation.Kind.OCEAN_MONUMENT,
        BuiltinStructures.TRIAL_CHAMBERS, StructureObservation.Kind.TRIAL_CHAMBERS,
        BuiltinStructures.END_CITY, StructureObservation.Kind.END_CITY);

    @GameTest(maxTicks = 20 * 60 * 10)
    public void filterFindersReportTheKindAndStartChunkOfRealStructures(GameTestHelper helper) {
        long started = System.nanoTime();
        ServerLevel level = helper.getLevel();
        StructureFinders finders = new StructureFinders();
        Generated overworld = new Generated(helper, SEED, LevelStem.OVERWORLD);
        Generated end = new Generated(helper, SEED, LevelStem.END);

        Map<StructureObservation, StructureStart> starts = new LinkedHashMap<>();
        starts.putAll(overworld.treasureStarts());
        starts.putAll(overworld.regionStarts(StructureObservation.Kind.OCEAN_MONUMENT, 0));
        starts.putAll(overworld.regionStarts(StructureObservation.Kind.TRIAL_CHAMBERS, 0));
        // End cities stand on the outer islands, past about 1000 blocks: from the third ring of regions on.
        starts.putAll(end.regionStarts(StructureObservation.Kind.END_CITY, 3));

        List<String> errors = new ArrayList<>();
        Set<StructureObservation> placed = new HashSet<>();
        for (Map.Entry<StructureObservation, StructureStart> entry : starts.entrySet()) {
            StructureObservation expected = entry.getKey();
            boolean inEnd = expected.kind() == StructureObservation.Kind.END_CITY;
            Generated world = inEnd ? end : overworld;
            BoundingBox box = entry.getValue().getBoundingBox();
            int minChunkX = (box.minX() >> 4) - 1, maxChunkX = (box.maxX() >> 4) + 1;
            int minChunkZ = (box.minZ() >> 4) - 1, maxChunkZ = (box.maxZ() >> 4) + 1;
            if (expected.kind() == StructureObservation.Kind.TRIAL_CHAMBERS) {
                minChunkX = expected.chunkX() - TRIAL_CHAMBERS_BUILT_RADIUS;
                maxChunkX = expected.chunkX() + TRIAL_CHAMBERS_BUILT_RADIUS;
                minChunkZ = expected.chunkZ() - TRIAL_CHAMBERS_BUILT_RADIUS;
                maxChunkZ = expected.chunkZ() + TRIAL_CHAMBERS_BUILT_RADIUS;
            }
            if (expected.kind() == StructureObservation.Kind.BURIED_TREASURE) {
                world.layGround(level, minChunkX, minChunkZ, maxChunkX, maxChunkZ);
            }
            RandomSource random = RandomSource.create(SEED ^ expected.hashCode());
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                    level.getChunk(cx, cz);
                    ChunkPos chunk = new ChunkPos(cx, cz);
                    BoundingBox chunkBox = new BoundingBox(chunk.getMinBlockX(), level.getMinY(), chunk.getMinBlockZ(),
                        chunk.getMaxBlockX(), level.getMaxY(), chunk.getMaxBlockZ());
                    entry.getValue().placeInChunk(level, level.structureManager(), world.generator, random, chunkBox, chunk);
                }
            }
            placed.add(expected);
            BiomeLookup biomes = world::noiseBiome;
            Set<StructureObservation> found = new HashSet<>();
            Set<StructureObservation> foundAsOverworld = new HashSet<>();
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                    found.addAll(inEnd ? finders.findInEnd(level, biomes, cx, cz) : finders.find(level, biomes, cx, cz));
                    if (inEnd) {
                        foundAsOverworld.addAll(finders.find(level, biomes, cx, cz));
                    }
                }
            }
            found.removeIf(o -> placed.contains(o) && !o.equals(expected));
            if (!found.equals(Set.of(expected))) {
                errors.add("placed " + expected + " (pieces " + entry.getValue().getPieces().size() + ", box " + box + "), found " + found);
            }
            if (foundAsOverworld.stream().anyMatch(o -> o.kind() == StructureObservation.Kind.END_CITY)) {
                errors.add("end city " + expected + " reported by the Overworld finders");
            }
        }

        // Bare chunks of the flat level far from any placed structure: nothing, in either dimension.
        Random random = new Random(SEED);
        for (int i = 0; i < 12; i++) {
            int cx = -3000 - random.nextInt(200), cz = 3000 + random.nextInt(200);
            level.getChunk(cx, cz);
            Set<StructureObservation> found = new HashSet<>(finders.find(level, overworld::noiseBiome, cx, cz));
            found.addAll(finders.findInEnd(level, end::noiseBiome, cx, cz));
            if (!found.isEmpty()) {
                errors.add("bare chunk " + cx + ", " + cz + ": found " + found);
            }
        }

        Map<StructureObservation.Kind, Integer> perKind = new EnumMap<>(StructureObservation.Kind.class);
        starts.keySet().forEach(o -> perKind.merge(o.kind(), 1, Integer::sum));
        Constants.LOG.info("[SeedAtlasFinders] filters, seed {}: {} structures {} checked in {} s, {} errors", SEED, starts.size(),
            perKind, String.format("%.1f", (System.nanoTime() - started) / 1e9), errors.size());
        errors.forEach(error -> Constants.LOG.error("[SeedAtlasFinders] {}", error));
        helper.assertTrue(perKind.size() == SETS.size(), "every filter Feature Kind generated: " + perKind);
        helper.assertTrue(errors.isEmpty(), errors.size() + " finder errors, first: " + (errors.isEmpty() ? "" : errors.getFirst()));
        helper.succeed();
    }

    /** The server's real worldgen for a seed in one dimension of the normal preset, chunk steps on ProtoChunks. */
    private static final class Generated {
        private final RegistryAccess registries;
        final NoiseBasedChunkGenerator generator;
        private final RandomState randomState;
        private final ChunkGeneratorStructureState structureState;
        private final LevelHeightAccessor height;
        private final StructureManager structureManager;
        private final GameTestHelper helper;
        private final ResourceKey<Level> dimension;
        private final long seed;

        Generated(GameTestHelper helper, long seed, ResourceKey<LevelStem> stemKey) {
            this.helper = helper;
            this.seed = seed;
            this.registries = helper.getLevel().getServer().registryAccess();
            LevelStem stem = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value()
                .createWorldDimensions().dimensions().get(stemKey);
            this.dimension = stemKey == LevelStem.END ? Level.END : Level.OVERWORLD;
            this.generator = (NoiseBasedChunkGenerator) stem.generator();
            this.randomState = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
            this.structureState = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
            this.height = LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
            this.structureManager = new StructureManager(helper.getLevel(), new WorldOptions(seed, true, false), null);
        }

        /** A floor of stone at each column's real ocean floor height (buried treasures settle on the heightmap). */
        void layGround(ServerLevel level, int minChunkX, int minChunkZ, int maxChunkX, int maxChunkZ) {
            for (int x = minChunkX << 4; x < (maxChunkX + 1) << 4; x++) {
                for (int z = minChunkZ << 4; z < (maxChunkZ + 1) << 4; z++) {
                    int y = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, height, randomState);
                    level.setBlock(new BlockPos(x, y - 1, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }

        Holder<Biome> noiseBiome(int quartX, int quartY, int quartZ) {
            return generator.getBiomeSource().createUncachedResolver(randomState).getNoiseBiome(quartX, quartY, quartZ);
        }

        private RandomSpreadStructurePlacement placement(StructureObservation.Kind kind) {
            return (RandomSpreadStructurePlacement) registries.lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(SETS.get(kind)).value().placement();
        }

        /** {@link #PER_KIND} structures of {@code kind}, region rings from {@code firstRing} outwards. */
        Map<StructureObservation, StructureStart> regionStarts(StructureObservation.Kind kind, int firstRing) {
            RandomSpreadStructurePlacement placement = placement(kind);
            Map<StructureObservation, StructureStart> found = new LinkedHashMap<>();
            for (int ring = firstRing; ring <= REGION_RADIUS && found.size() < PER_KIND; ring++) {
                for (int rz = -ring; rz <= ring && found.size() < PER_KIND; rz++) {
                    for (int rx = -ring; rx <= ring && found.size() < PER_KIND; rx++) {
                        if (Math.max(Math.abs(rx), Math.abs(rz)) == ring) {
                            ChunkPos start = placement.getPotentialStructureChunk(seed, rx * placement.spacing(), rz * placement.spacing());
                            startsIn(start, kind).forEach(found::putIfAbsent);
                        }
                    }
                }
            }
            return found;
        }

        /** {@link #PER_KIND} buried treasures, chunks nearest the origin first. */
        Map<StructureObservation, StructureStart> treasureStarts() {
            RandomSpreadStructurePlacement placement = placement(StructureObservation.Kind.BURIED_TREASURE);
            Map<StructureObservation, StructureStart> found = new LinkedHashMap<>();
            for (int ring = 0; ring <= TREASURE_RADIUS && found.size() < PER_KIND; ring++) {
                for (int cz = -ring; cz <= ring && found.size() < PER_KIND; cz++) {
                    for (int cx = -ring; cx <= ring && found.size() < PER_KIND; cx++) {
                        if (Math.max(Math.abs(cx), Math.abs(cz)) == ring && placement.applyAdditionalChunkRestrictions(cx, cz, seed)) {
                            startsIn(new ChunkPos(cx, cz), StructureObservation.Kind.BURIED_TREASURE).forEach(found::putIfAbsent);
                        }
                    }
                }
            }
            return found;
        }

        private Map<StructureObservation, StructureStart> startsIn(ChunkPos pos, StructureObservation.Kind kind) {
            ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, PalettedContainerFactory.create(registries), null);
            generator.createStructures(registries, structureState, structureManager, chunk,
                helper.getLevel().getServer().getStructureTemplateManager(), dimension);
            chunk.setPersistedStatus(ChunkStatus.STRUCTURE_STARTS);
            Map<StructureObservation, StructureStart> starts = new LinkedHashMap<>();
            chunk.getAllStarts().forEach((structure, start) -> {
                if (start.isValid()) {
                    registries.lookupOrThrow(Registries.STRUCTURE).getResourceKey(structure).map(STRUCTURES::get)
                        .filter(k -> k == kind)
                        .ifPresent(k -> starts.put(new StructureObservation(k, start.getChunkPos().x(), start.getChunkPos().z()), start));
                }
            });
            return starts;
        }
    }
}
