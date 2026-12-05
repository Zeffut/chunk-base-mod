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
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The client side of Chunk Base Mod, the same on every loader. Each loader module only wires its own hooks to it:
 * {@link #start} at client start, {@link #makeOpenSeedMapKey} registered as a key mapping, {@link #endClientTick} at the
 * end of every client tick, {@link SeedSession#join}/{@link SeedSession#disconnect} on the connection events, the
 * client commands ({@link dev.zeffut.chunkbasemod.client.seed.SeedCommands}) and the packet mixin.
 */
public final class ChunkBaseModClient {

    /** The id of the mod's key category, which each loader registers its own way. */
    public static final Identifier KEY_CATEGORY = Identifier.fromNamespaceAndPath(Constants.MOD_ID, Constants.MOD_ID);

    private static @Nullable KeyMapping openSeedMap;

    private static final BiomeObserver BIOMES = new BiomeObserver();

    /** Set by {@code /chunkbasemod map}: the Seed Map opens at the next tick, once the chat is closed. */
    private static volatile boolean seedMapRequested;

    private ChunkBaseModClient() {
    }

    /** The mod's only key, which opens the Seed Map (its Settings tab shows it and links to the vanilla controls). */
    public static KeyMapping openSeedMapKey() {
        return Objects.requireNonNull(openSeedMap, "the Seed Map key is made at client start");
    }

    /**
     * The name of the key bound to the Seed Map, as the vanilla controls show it ("²", "`", "M"...), if the key is made
     * and bound to something.
     */
    public static Optional<Component> openSeedMapKeyName() {
        KeyMapping key = openSeedMap;
        return key == null || key.isUnbound() ? Optional.empty() : Optional.of(key.getTranslatedKeyMessage());
    }

    /** Opens the Seed Map at the next client tick ({@code /chunkbasemod map}, typed in the chat). */
    public static void requestSeedMap() {
        seedMapRequested = true;
    }

    /** Makes the Seed Map key in the loader's registered {@code category}, once, for the loader to register. */
    public static KeyMapping makeOpenSeedMapKey(KeyMapping.Category category) {
        // The mod's only key. Default: the key left of 1 (` in QWERTY, ² in AZERTY), free in vanilla and in the usual
        // Map Mods (M, N...). Every setting lives in the Settings tab of the Seed Map screen.
        openSeedMap = new KeyMapping("key.chunkbasemod.open_seed_map", InputConstants.KEY_GRAVE, category);
        return openSeedMap;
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
        while (openSeedMap != null && openSeedMap.consumeClick()) {
            if (VersionedScreens.current(minecraft) == null && minecraft.level != null) {
                VersionedScreens.set(minecraft, SeedMapScreen.open(minecraft));
            }
        }
        if (seedMapRequested) {
            seedMapRequested = false;
            Screen current = VersionedScreens.current(minecraft);
            if ((current == null || current instanceof ChatScreen) && minecraft.level != null) {
                VersionedScreens.set(minecraft, SeedMapScreen.open(minecraft));
            }
        }
    }
}
