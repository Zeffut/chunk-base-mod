package dev.zeffut.chunkbasemod.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.fabric.compat.journeymap.JourneyMapCompat;
import dev.zeffut.chunkbasemod.fabric.compat.xaero.XaeroCompat;
import dev.zeffut.chunkbasemod.fabric.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.fabric.seed.BiomeObserver;
import dev.zeffut.chunkbasemod.fabric.seed.SeedCommands;
import dev.zeffut.chunkbasemod.fabric.seed.SeedSession;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public final class ChunkBaseModFabricClient implements ClientModInitializer {

    private static final KeyMapping.Category CATEGORY =
        KeyMapping.Category.register(Identifier.fromNamespaceAndPath(Constants.MOD_ID, Constants.MOD_ID));

    private static KeyMapping openSeedMap;

    /** The mod's only key, which opens the Seed Map (its Settings tab shows it and links to the vanilla controls). */
    public static KeyMapping openSeedMapKey() {
        return openSeedMap;
    }

    @Override
    public void onInitializeClient() {
        // The mod's only key. Default: the key left of 1 (` in QWERTY, ² in AZERTY), free in vanilla and in the usual
        // Map Mods (M, N...). Every setting lives in the Settings tab of the Seed Map screen.
        openSeedMap = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.chunkbasemod.open_seed_map", InputConstants.KEY_GRAVE, CATEGORY));
        SeedSession.register();
        // Map Mods receiving the Pins as Waypoints, each only when installed (ADR-0004): their classes refer to it.
        XaeroCompat.registerIfLoaded();
        JourneyMapCompat.registerIfLoaded();
        SeedCommands.register();
        BiomeObserver biomeObserver = new BiomeObserver();
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            biomeObserver.tick(minecraft);
            SeedSession.tick(minecraft);
            while (openSeedMap.consumeClick()) {
                if (minecraft.gui.screen() == null && minecraft.level != null) {
                    minecraft.gui.setScreen(SeedMapScreen.open(minecraft));
                }
            }
        });
        Constants.LOG.info("{} loaded on Fabric client, key mapping {} registered", Constants.MOD_NAME, openSeedMap.getName());
    }
}
