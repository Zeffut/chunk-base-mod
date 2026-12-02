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
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/**
 * Known-answer test of the structure finders ported from SeedcrackerX (ticket 16). For a fixed World Seed, the
 * desert pyramids, jungle pyramids, swamp huts, igloos and shipwrecks the server really starts (normal world preset,
 * STRUCTURE_STARTS step on ProtoChunks) are built by vanilla's own piece code ({@code StructureStart#placeInChunk})
 * into the flat GameTest level at their true coordinates; the finders, run on every chunk around them with that
 * seed's biomes, must report exactly each structure's Feature Kind and start chunk, and nothing on bare chunks.
 * Orientation is the hard part (rotated igloos and shipwrecks): several of each are checked.
 */
public class StructureFindersGameTest {

    private static final long SEED = 8675309L;
    private static final int REGION_RADIUS = 16;
    private static final int PER_KIND = 4;

    private static final Map<StructureObservation.Kind, ResourceKey<StructureSet>> SETS = new EnumMap<>(Map.of(
        StructureObservation.Kind.DESERT_PYRAMID, BuiltinStructureSets.DESERT_PYRAMIDS,
        StructureObservation.Kind.JUNGLE_PYRAMID, BuiltinStructureSets.JUNGLE_TEMPLES,
        StructureObservation.Kind.SWAMP_HUT, BuiltinStructureSets.SWAMP_HUTS,
        StructureObservation.Kind.IGLOO, BuiltinStructureSets.IGLOOS,
        StructureObservation.Kind.SHIPWRECK, BuiltinStructureSets.SHIPWRECKS));
    private static final Map<ResourceKey<Structure>, StructureObservation.Kind> STRUCTURES = Map.of(
        BuiltinStructures.DESERT_PYRAMID, StructureObservation.Kind.DESERT_PYRAMID,
        BuiltinStructures.JUNGLE_TEMPLE, StructureObservation.Kind.JUNGLE_PYRAMID,
        BuiltinStructures.SWAMP_HUT, StructureObservation.Kind.SWAMP_HUT,
        BuiltinStructures.IGLOO, StructureObservation.Kind.IGLOO,
        BuiltinStructures.SHIPWRECK, StructureObservation.Kind.SHIPWRECK,
        BuiltinStructures.SHIPWRECK_BEACHED, StructureObservation.Kind.SHIPWRECK);

    @GameTest(maxTicks = 20 * 60 * 5)
    public void findersReportTheKindAndStartChunkOfRealStructures(GameTestHelper helper) {
        long started = System.nanoTime();
        Generated world = new Generated(helper, SEED);
        Map<StructureObservation, StructureStart> starts = world.liftingStarts();
        ServerLevel level = helper.getLevel();
        StructureFinders finders = new StructureFinders();
        BiomeLookup biomes = world::noiseBiome;

        List<String> errors = new ArrayList<>();
        Set<StructureObservation> placed = new HashSet<>();
        for (Map.Entry<StructureObservation, StructureStart> entry : starts.entrySet()) {
            StructureObservation expected = entry.getKey();
            BoundingBox box = entry.getValue().getBoundingBox();
            int minChunkX = (box.minX() >> 4) - 1, maxChunkX = (box.maxX() >> 4) + 1;
            int minChunkZ = (box.minZ() >> 4) - 1, maxChunkZ = (box.maxZ() >> 4) + 1;
            RandomSource random = RandomSource.create(SEED ^ expected.hashCode());
            world.layGround(level, minChunkX, minChunkZ, maxChunkX, maxChunkZ);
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
            Set<StructureObservation> found = new HashSet<>();
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                    found.addAll(finders.find(level, biomes, cx, cz));
                }
            }
            found.removeIf(o -> placed.contains(o) && !o.equals(expected));
            if (!found.equals(Set.of(expected))) {
                errors.add("placed " + expected + " (pieces " + entry.getValue().getPieces().size() + ", box " + box + "), found " + found);
            }
        }

        // Bare chunks of the flat level far from any placed structure: nothing.
        Random random = new Random(SEED);
        for (int i = 0; i < 12; i++) {
            int cx = 3000 + random.nextInt(200), cz = -3000 - random.nextInt(200);
            level.getChunk(cx, cz);
            Set<StructureObservation> found = finders.find(level, biomes, cx, cz);
            if (!found.isEmpty()) {
                errors.add("bare chunk " + cx + ", " + cz + ": found " + found);
            }
        }

        Map<StructureObservation.Kind, Integer> perKind = new EnumMap<>(StructureObservation.Kind.class);
        starts.keySet().forEach(o -> perKind.merge(o.kind(), 1, Integer::sum));
        Constants.LOG.info("[SeedAtlasFinders] seed {}: {} structures {} checked in {} s, {} errors", SEED, starts.size(), perKind,
            String.format("%.1f", (System.nanoTime() - started) / 1e9), errors.size());
        errors.forEach(error -> Constants.LOG.error("[SeedAtlasFinders] {}", error));
        helper.assertTrue(perKind.size() == StructureObservation.Kind.values().length, "every Feature Kind generated: " + perKind);
        helper.assertTrue(errors.isEmpty(), errors.size() + " finder errors, first: " + (errors.isEmpty() ? "" : errors.getFirst()));
        helper.succeed();
    }

    /** The server's real worldgen for a seed: normal preset overworld generator, real chunk steps on ProtoChunks. */
    private static final class Generated {
        private final RegistryAccess registries;
        private final NoiseBasedChunkGenerator generator;
        private final RandomState randomState;
        private final ChunkGeneratorStructureState structureState;
        private final LevelHeightAccessor height;
        private final StructureManager structureManager;
        private final GameTestHelper helper;
        private final long seed;

        Generated(GameTestHelper helper, long seed) {
            this.helper = helper;
            this.seed = seed;
            this.registries = helper.getLevel().getServer().registryAccess();
            LevelStem stem = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow();
            this.generator = (NoiseBasedChunkGenerator) stem.generator();
            this.randomState = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
            this.structureState = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
            this.height = LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
            this.structureManager = new StructureManager(helper.getLevel(), new WorldOptions(seed, true, false), null);
        }

        /**
         * The flat level's ground is at the bottom of the world, and pieces settle on the level's heightmaps: a floor of
         * stone at each column's real generated height for this seed puts them where they would be in that world.
         */
        void layGround(ServerLevel level, int minChunkX, int minChunkZ, int maxChunkX, int maxChunkZ) {
            net.minecraft.world.level.block.state.BlockState stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
            for (int x = minChunkX << 4; x < (maxChunkX + 1) << 4; x++) {
                for (int z = minChunkZ << 4; z < (maxChunkZ + 1) << 4; z++) {
                    int y = generator.getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, height, randomState);
                    level.setBlock(new net.minecraft.core.BlockPos(x, y - 1, z), stone, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
                }
            }
        }

        net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> noiseBiome(int quartX, int quartY, int quartZ) {
            return generator.getBiomeSource().createUncachedResolver(randomState).getNoiseBiome(quartX, quartY, quartZ);
        }

        /** The lifting structures that start in the regions around the origin, nearest first, {@link #PER_KIND} of each. */
        Map<StructureObservation, StructureStart> liftingStarts() {
            Map<StructureObservation, StructureStart> found = new LinkedHashMap<>();
            for (Map.Entry<StructureObservation.Kind, ResourceKey<StructureSet>> set : SETS.entrySet()) {
                RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement)
                    registries.lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(set.getValue()).value().placement();
                int kept = 0;
                for (int ring = 0; ring <= REGION_RADIUS && kept < PER_KIND; ring++) {
                    for (int rz = -ring; rz <= ring && kept < PER_KIND; rz++) {
                        for (int rx = -ring; rx <= ring && kept < PER_KIND; rx++) {
                            if (Math.max(Math.abs(rx), Math.abs(rz)) != ring) {
                                continue;
                            }
                            ChunkPos start = placement.getPotentialStructureChunk(seed, rx * placement.spacing(), rz * placement.spacing());
                            for (Map.Entry<StructureObservation, StructureStart> seen : startsIn(start).entrySet()) {
                                if (seen.getKey().kind() == set.getKey() && found.putIfAbsent(seen.getKey(), seen.getValue()) == null) {
                                    kept++;
                                }
                            }
                        }
                    }
                }
            }
            return found;
        }

        private Map<StructureObservation, StructureStart> startsIn(ChunkPos pos) {
            ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, PalettedContainerFactory.create(registries), null);
            generator.createStructures(registries, structureState, structureManager, chunk,
                helper.getLevel().getServer().getStructureTemplateManager(), Level.OVERWORLD);
            chunk.setPersistedStatus(ChunkStatus.STRUCTURE_STARTS);
            Map<StructureObservation, StructureStart> starts = new LinkedHashMap<>();
            chunk.getAllStarts().forEach((structure, start) -> {
                if (start.isValid()) {
                    registries.lookupOrThrow(Registries.STRUCTURE).getResourceKey(structure).map(STRUCTURES::get).ifPresent(kind ->
                        starts.put(new StructureObservation(kind, start.getChunkPos().x(), start.getChunkPos().z()), start));
                }
            });
            return starts;
        }
    }
}
