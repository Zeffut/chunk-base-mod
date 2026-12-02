package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.client.crack.BiomeLookup;
import dev.zeffut.chunkbasemod.client.crack.StructureFinders;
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
 * Known-answer test of the structure finders ported from SeedcrackerX (tickets 16 and 17). For a fixed World Seed,
 * the structures the server really starts (normal world preset, STRUCTURE_STARTS step on ProtoChunks) are built by
 * vanilla's own piece code ({@code StructureStart#placeInChunk}) into the flat GameTest level at their true
 * coordinates: desert pyramids, jungle pyramids, swamp huts, igloos, shipwrecks, buried treasures, ocean monuments and
 * trial chambers of the Overworld, and end cities of the End. The finders, run on every chunk around them with that
 * dimension's biomes, must report exactly each structure's Feature Kind and start chunk, and nothing on bare chunks;
 * the Overworld finders never report an end city. Orientation is the hard part (rotated igloos, shipwrecks, trial
 * chambers, end cities): several of each are checked. A single test builds them all, so that no other test builds
 * structures at the same places meanwhile.
 */
public class StructureFindersGameTest {

    private static final long SEED = 8675309L;
    private static final int REGION_RADIUS = 16;
    private static final int PER_KIND = 4;
    private static final int FILTERS_PER_KIND = 3;
    /** Buried treasures are searched chunk by chunk in this radius around the origin. */
    private static final int TREASURE_RADIUS = 96;
    /** Trial chambers span dozens of chunks: only the chunks around the start piece are built. */
    private static final int TRIAL_CHAMBERS_BUILT_RADIUS = 2;

    static final Map<StructureObservation.Kind, ResourceKey<StructureSet>> SETS = new EnumMap<>(Map.of(
        StructureObservation.Kind.DESERT_PYRAMID, BuiltinStructureSets.DESERT_PYRAMIDS,
        StructureObservation.Kind.JUNGLE_PYRAMID, BuiltinStructureSets.JUNGLE_TEMPLES,
        StructureObservation.Kind.SWAMP_HUT, BuiltinStructureSets.SWAMP_HUTS,
        StructureObservation.Kind.IGLOO, BuiltinStructureSets.IGLOOS,
        StructureObservation.Kind.SHIPWRECK, BuiltinStructureSets.SHIPWRECKS,
        StructureObservation.Kind.BURIED_TREASURE, BuiltinStructureSets.BURIED_TREASURES,
        StructureObservation.Kind.OCEAN_MONUMENT, BuiltinStructureSets.OCEAN_MONUMENTS,
        StructureObservation.Kind.TRIAL_CHAMBERS, BuiltinStructureSets.TRIAL_CHAMBERS,
        StructureObservation.Kind.END_CITY, BuiltinStructureSets.END_CITIES));
    static final Map<ResourceKey<Structure>, StructureObservation.Kind> STRUCTURES = Map.ofEntries(
        Map.entry(BuiltinStructures.DESERT_PYRAMID, StructureObservation.Kind.DESERT_PYRAMID),
        Map.entry(BuiltinStructures.JUNGLE_TEMPLE, StructureObservation.Kind.JUNGLE_PYRAMID),
        Map.entry(BuiltinStructures.SWAMP_HUT, StructureObservation.Kind.SWAMP_HUT),
        Map.entry(BuiltinStructures.IGLOO, StructureObservation.Kind.IGLOO),
        Map.entry(BuiltinStructures.SHIPWRECK, StructureObservation.Kind.SHIPWRECK),
        Map.entry(BuiltinStructures.SHIPWRECK_BEACHED, StructureObservation.Kind.SHIPWRECK),
        Map.entry(BuiltinStructures.BURIED_TREASURE, StructureObservation.Kind.BURIED_TREASURE),
        Map.entry(BuiltinStructures.OCEAN_MONUMENT, StructureObservation.Kind.OCEAN_MONUMENT),
        Map.entry(BuiltinStructures.TRIAL_CHAMBERS, StructureObservation.Kind.TRIAL_CHAMBERS),
        Map.entry(BuiltinStructures.END_CITY, StructureObservation.Kind.END_CITY));

    @GameTest(maxTicks = 20 * 60 * 10)
    public void findersReportTheKindAndStartChunkOfRealStructures(GameTestHelper helper) {
        long started = System.nanoTime();
        Generated overworld = new Generated(helper, SEED, LevelStem.OVERWORLD);
        Generated end = new Generated(helper, SEED, LevelStem.END);
        Map<StructureObservation, StructureStart> starts = new LinkedHashMap<>();
        for (StructureObservation.Kind kind : SETS.keySet()) {
            if (kind.lifting()) {
                starts.putAll(overworld.regionStarts(kind, 0, PER_KIND));
            }
        }
        starts.putAll(overworld.treasureStarts());
        starts.putAll(overworld.regionStarts(StructureObservation.Kind.OCEAN_MONUMENT, 0, FILTERS_PER_KIND));
        starts.putAll(overworld.regionStarts(StructureObservation.Kind.TRIAL_CHAMBERS, 0, FILTERS_PER_KIND));
        // End cities stand on the outer islands, past about 1000 blocks: from the third ring of regions on.
        starts.putAll(end.regionStarts(StructureObservation.Kind.END_CITY, 3, FILTERS_PER_KIND));
        ServerLevel level = helper.getLevel();
        StructureFinders finders = new StructureFinders();

        List<String> errors = new ArrayList<>();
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
            if (expected.kind().lifting() || expected.kind() == StructureObservation.Kind.BURIED_TREASURE) {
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
            BiomeLookup biomes = world::noiseBiome;
            Set<StructureObservation> found = new HashSet<>();
            Set<StructureObservation> foundAsOverworld = new HashSet<>();
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                    found.addAll(inEnd ? finders.findInEnd(level, biomes, cx, cz) : finders.find(level, biomes, cx, cz));
                    if (inEnd) {
                        foundAsOverworld.addAll(finders.find(level, overworld::noiseBiome, cx, cz));
                    }
                }
            }
            // Other structures of this test built nearby are no error (each run starts from a fresh world: see fabric/build.gradle).
            found.removeIf(o -> starts.containsKey(o) && !o.equals(expected));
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
            int cx = 3000 + random.nextInt(200), cz = -3000 - random.nextInt(200);
            level.getChunk(cx, cz);
            Set<StructureObservation> found = new HashSet<>(finders.find(level, overworld::noiseBiome, cx, cz));
            found.addAll(finders.findInEnd(level, end::noiseBiome, cx, cz));
            if (!found.isEmpty()) {
                errors.add("bare chunk " + cx + ", " + cz + ": found " + found);
            }
        }

        Map<StructureObservation.Kind, Integer> perKind = new EnumMap<>(StructureObservation.Kind.class);
        starts.keySet().forEach(o -> perKind.merge(o.kind(), 1, Integer::sum));
        Constants.LOG.info("[ChunkBaseModFinders] seed {}: {} structures {} checked in {} s, {} errors", SEED, starts.size(), perKind,
            String.format("%.1f", (System.nanoTime() - started) / 1e9), errors.size());
        errors.forEach(error -> Constants.LOG.error("[ChunkBaseModFinders] {}", error));
        helper.assertTrue(perKind.size() == StructureObservation.Kind.values().length, "every Feature Kind generated: " + perKind);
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

        /**
         * The flat level's ground is at the bottom of the world, and pieces settle on the level's heightmaps: a floor of
         * stone at each column's real generated height for this seed puts them where they would be in that world.
         */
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

        /** {@code count} structures of {@code kind} at most, nearest region rings from {@code firstRing} outwards. */
        Map<StructureObservation, StructureStart> regionStarts(StructureObservation.Kind kind, int firstRing, int count) {
            RandomSpreadStructurePlacement placement = placement(kind);
            Map<StructureObservation, StructureStart> found = new LinkedHashMap<>();
            for (int ring = firstRing; ring <= REGION_RADIUS && found.size() < count; ring++) {
                for (int rz = -ring; rz <= ring && found.size() < count; rz++) {
                    for (int rx = -ring; rx <= ring && found.size() < count; rx++) {
                        if (Math.max(Math.abs(rx), Math.abs(rz)) == ring) {
                            ChunkPos start = placement.getPotentialStructureChunk(seed, rx * placement.spacing(), rz * placement.spacing());
                            startsIn(start, kind).forEach(found::putIfAbsent);
                        }
                    }
                }
            }
            return found;
        }

        /** {@link #FILTERS_PER_KIND} buried treasures at most, chunks nearest the origin first. */
        Map<StructureObservation, StructureStart> treasureStarts() {
            RandomSpreadStructurePlacement placement = placement(StructureObservation.Kind.BURIED_TREASURE);
            Map<StructureObservation, StructureStart> found = new LinkedHashMap<>();
            for (int ring = 0; ring <= TREASURE_RADIUS && found.size() < FILTERS_PER_KIND; ring++) {
                for (int cz = -ring; cz <= ring && found.size() < FILTERS_PER_KIND; cz++) {
                    for (int cx = -ring; cx <= ring && found.size() < FILTERS_PER_KIND; cx++) {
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
