package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.world.WorldModel;
import dev.zeffut.chunkbasemod.world.WorldSpawn;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;

/**
 * Known-answer test of the world spawn (ticket 07): for fixed World Seeds, the World Model's spawn chunk (its own
 * client-side registries) is the chunk the server picks when it creates a world, {@code ChunkGenerator#getOrigin}
 * as {@code MinecraftServer#setInitialSpawn} calls it (normal world preset, server registries). The block inside that
 * chunk needs the generated terrain: {@code WorldSpawnClientGameTest} compares with real new worlds.
 */
public class WorldSpawnKnownAnswerGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long[] SEEDS = {8675309L, -4530634556500121041L, 1L, 0L, 42L, 123456789L};

    @GameTest(maxTicks = 600)
    public void spawnChunkIsTheServersOrigin(GameTestHelper helper) {
        RegistryAccess registries = helper.getLevel().getServer().registryAccess();
        LevelStem stem = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow();
        NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) stem.generator();
        StringBuilder failures = new StringBuilder();
        for (long seed : SEEDS) {
            RandomState randomState = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
            long t0 = System.nanoTime();
            ChunkPos server = generator.getOrigin(randomState);
            long t1 = System.nanoTime();
            WorldSpawn ours = WorldModel.create(seed, Level.OVERWORLD).worldSpawn();
            LOGGER.info("[ChunkBaseModSpawn] seed {}: server spawn chunk {}, ours {} (block {}, {}); server search {} ms",
                seed, server, ours, ours.blockX(), ours.blockZ(), (t1 - t0) / 1_000_000);
            if (ours.chunkX() != server.x() || ours.chunkZ() != server.z()) {
                failures.append("seed ").append(seed).append(": ours ").append(ours).append(" server ").append(server).append("; ");
            }
        }
        helper.assertTrue(failures.isEmpty(), failures.toString());
        helper.succeed();
    }
}
