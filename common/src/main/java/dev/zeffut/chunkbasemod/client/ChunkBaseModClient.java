package dev.zeffut.chunkbasemod.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.client.compat.WaypointCatchUps;
import dev.zeffut.chunkbasemod.client.compat.journeymap.JourneyMapCompat;
import dev.zeffut.chunkbasemod.client.compat.xaero.XaeroCompat;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.BiomeObserver;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import java.nio.file.Path;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * The client side of Chunk Base Mod, the same on every loader. Each loader module only wires its own hooks to it:
 * {@link #start} at client start, {@link #openSeedMapKey} registered as a key mapping, {@link #endClientTick} at the
 * end of every client tick, {@link SeedSession#join}/{@link SeedSession#disconnect} on the connection events, the
 * client commands ({@link dev.zeffut.chunkbasemod.client.seed.SeedCommands}) and the packet mixin.
 */
public final class ChunkBaseModClient {

    /** The key category of the mod. */
    public static final KeyMapping.Category CATEGORY =
        KeyMapping.Category.register(Identifier.fromNamespaceAndPath(Constants.MOD_ID, Constants.MOD_ID));

    // The mod's only key. Default: the key left of 1 (` in QWERTY, ² in AZERTY), free in vanilla and in the usual
    // Map Mods (M, N...). Every setting lives in the Settings tab of the Seed Map screen.
    private static final KeyMapping OPEN_SEED_MAP =
        new KeyMapping("key.chunkbasemod.open_seed_map", InputConstants.KEY_GRAVE, CATEGORY);

    private static final BiomeObserver BIOMES = new BiomeObserver();

    private ChunkBaseModClient() {
    }

    /** The mod's only key, which opens the Seed Map (its Settings tab shows it and links to the vanilla controls). */
    public static KeyMapping openSeedMapKey() {
        return OPEN_SEED_MAP;
    }

    /**
     * Starts the client side: the Seed Session (settings and Seed Profiles under {@code configDir}), then the Map Mods
     * receiving the Pins as Waypoints, each only when {@code isModLoaded} says it is installed (ADR-0004).
     */
    public static void start(Path configDir, Predicate<String> isModLoaded) {
        SeedSession.register(configDir);
        XaeroCompat.registerIfLoaded(isModLoaded);
        JourneyMapCompat.registerIfLoaded(isModLoaded);
    }

    /** At the end of every client tick: Waypoint catch-ups, biome Observations, Seed Session, the Seed Map key. */
    public static void endClientTick(Minecraft minecraft) {
        WaypointCatchUps.tick();
        BIOMES.tick(minecraft);
        SeedSession.tick(minecraft);
        while (OPEN_SEED_MAP.consumeClick()) {
            if (minecraft.gui.screen() == null && minecraft.level != null) {
                minecraft.gui.setScreen(SeedMapScreen.open(minecraft));
            }
        }
    }
}
