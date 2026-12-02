package dev.zeffut.seedatlas.fabric.map;

import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The singleplayer Seed Source (ADR-0003): the World Seed read from the integrated server. Empty in multiplayer.
 *
 * @param saveFolder       the save's folder name, key of its Seed Profile
 * @param vanillaOverworld false when the world's Overworld is not the default noise generator (flat, amplified,
 *                         custom...), in which case the Seed Map is not what the world generates
 */
public record SingleplayerSeed(long worldSeed, String saveFolder, boolean vanillaOverworld) {

    public static Optional<SingleplayerSeed> read(Minecraft minecraft) {
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null) {
            return Optional.empty();
        }
        ServerLevel overworld = server.overworld();
        boolean vanilla = overworld.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator
            && generator.stable(NoiseGeneratorSettings.OVERWORLD);
        Path folder = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
        return Optional.of(new SingleplayerSeed(server.getWorldGenSettings().options().seed(),
            folder != null ? folder.toString() : "world", vanilla));
    }
}
