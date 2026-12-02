package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.crack.PillarObservation;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.fabric.crack.EndPillarsFinder;
import dev.zeffut.chunkbasemod.fabric.crack.StructureFinders;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import net.minecraft.world.phys.AABB;

/**
 * Known-answer test of the End pillars finder (ticket 18): for fixed World Seeds, the End's ten spikes as vanilla 26.3
 * computes them ({@link EndSpikeFeature#getSpikesForLevel}) are built by vanilla's own feature code
 * ({@link EndSpikeFeature#place}: obsidian, cages, crystal, bedrock and fire) in the flat GameTest level, around a far
 * origin instead of (0, 0) so that the kept GameTest world is not dug out. The finder, reading that origin as the
 * End's, must report the heights spike by spike; nothing once a bedrock is missing, nothing on bare ground, and the
 * Overworld finders see no structure in the pillars.
 */
public class EndPillarsFinderGameTest {

    private static final long[] SEEDS = {8675309L, -4530634556500121041L};
    /** Origins of the built islands, one per seed, far from the other tests' structures. */
    private static final int[][] ORIGINS = {{6000, 6000}, {6400, 6000}};

    @GameTest(maxTicks = 20 * 60 * 5)
    public void theFinderReadsThePillarHeightsVanillaBuilds(GameTestHelper helper) {
        long started = System.nanoTime();
        ServerLevel level = helper.getLevel();
        EndPillarsFinder finder = new EndPillarsFinder();
        StructureFinders structures = new StructureFinders();
        Holder<Biome> plains = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).getOrThrow(Biomes.PLAINS);
        List<String> errors = new ArrayList<>();
        for (int s = 0; s < SEEDS.length; s++) {
            long seed = SEEDS[s];
            int originX = ORIGINS[s][0], originZ = ORIGINS[s][1];
            List<EndSpikeFeature.EndSpike> spikes = vanillaSpikes(seed);
            List<Integer> heights = spikes.stream().map(EndSpikeFeature.EndSpike::getHeight).toList();
            List<EndSpikeFeature.EndSpike> moved = spikes.stream().map(spike -> new EndSpikeFeature.EndSpike(spike.getCenterX() + originX,
                spike.getCenterZ() + originZ, spike.getRadius(), spike.getHeight(), spike.isGuarded())).toList();
            EndSpikeFeature feature = new EndSpikeFeature(moved, false, Optional.empty());
            RandomSource random = RandomSource.create(seed);
            for (EndSpikeFeature.EndSpike spike : moved) {
                BlockPos chunkOrigin = new BlockPos(spike.getCenterX() & ~15, 0, spike.getCenterZ() & ~15);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        level.getChunk((spike.getCenterX() >> 4) + dx, (spike.getCenterZ() >> 4) + dz);
                    }
                }
                feature.place(level, level.getChunkSource().getGenerator(), random, chunkOrigin);
            }
            // The crystals are entities of the kept GameTest world: only the blocks matter here.
            level.getEntitiesOfClass(EndCrystal.class, new AABB(originX - 64, level.getMinY(), originZ - 64, originX + 64, level.getMaxY(), originZ + 64))
                .forEach(crystal -> crystal.discard());

            Optional<PillarObservation> found = finder.find(level, originX, originZ);
            if (!found.equals(Optional.of(new PillarObservation(heights)))) {
                errors.add("seed " + seed + ": built " + heights + ", found " + found);
            }

            // A bedrock missing (an unloaded or changed chunk): no partial pillars.
            BlockPos top = new BlockPos(moved.get(3).getCenterX(), moved.get(3).getHeight(), moved.get(3).getCenterZ());
            level.setBlock(top, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            Optional<PillarObservation> partial = finder.find(level, originX, originZ);
            level.setBlock(top, Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (partial.isPresent()) {
                errors.add("seed " + seed + ": a bedrock missing, found " + partial);
            }

            // The Overworld finders see no structure in the pillars.
            Set<StructureObservation> seen = new HashSet<>();
            for (int cx = (originX - 48) >> 4; cx <= (originX + 48) >> 4; cx++) {
                for (int cz = (originZ - 48) >> 4; cz <= (originZ + 48) >> 4; cz++) {
                    seen.addAll(structures.find(level, (x, y, z) -> plains, cx, cz));
                }
            }
            if (!seen.isEmpty()) {
                errors.add("seed " + seed + ": structures reported in the pillars " + seen);
            }
        }
        // Bare ground of the flat level: no pillars.
        if (finder.find(level, -6000, 6000).isPresent()) {
            errors.add("pillars found on bare ground");
        }

        Constants.LOG.info("[ChunkBaseModPillars] {} islands built and read in {} s, {} errors", SEEDS.length,
            String.format("%.1f", (System.nanoTime() - started) / 1e9), errors.size());
        errors.forEach(error -> Constants.LOG.error("[ChunkBaseModPillars] {}", error));
        helper.assertTrue(errors.isEmpty(), errors.size() + " pillar finder errors, first: " + (errors.isEmpty() ? "" : errors.getFirst()));
        helper.succeed();
    }

    /** The spikes vanilla 26.3 computes for a world of {@code seed} (getSpikesForLevel only reads the seed). */
    static List<EndSpikeFeature.EndSpike> vanillaSpikes(long seed) {
        WorldGenLevel level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class},
            (proxy, method, args) -> {
                if (method.getName().equals("getSeed")) {
                    return seed;
                }
                throw new UnsupportedOperationException(method.getName());
            });
        return EndSpikeFeature.getSpikesForLevel(level);
    }
}
