package dev.zeffut.chunkbasemod.fabric.map;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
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

    /** The default noise settings of each mapped dimension. */
    private static final Map<ResourceKey<Level>, ResourceKey<NoiseGeneratorSettings>> DEFAULT_SETTINGS = Map.of(
        Level.OVERWORLD, NoiseGeneratorSettings.OVERWORLD, Level.NETHER, NoiseGeneratorSettings.NETHER, Level.END, NoiseGeneratorSettings.END);

    /**
     * False when, in singleplayer, {@code dimension} of the open world is not its default noise generator (flat,
     * amplified, custom...), in which case its Seed Map is not what the world generates; true otherwise, and in
     * multiplayer, where the client cannot tell.
     */
    public static boolean vanillaGenerator(Minecraft minecraft, ResourceKey<Level> dimension) {
        IntegratedServer server = minecraft.getSingleplayerServer();
        ResourceKey<NoiseGeneratorSettings> settings = DEFAULT_SETTINGS.get(dimension);
        ServerLevel level = server != null ? server.getLevel(dimension) : null;
        if (level == null || settings == null) {
            return true;
        }
        return level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator && generator.stable(settings);
    }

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
