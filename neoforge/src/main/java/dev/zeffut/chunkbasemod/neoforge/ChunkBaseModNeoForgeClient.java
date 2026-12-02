package dev.zeffut.chunkbasemod.neoforge;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.client.ChunkBaseModClient;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedCommands;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Wires {@link ChunkBaseModClient} to NeoForge's hooks (the packet mixin calls the Seed Session itself). Client only:
 * on a dedicated server NeoForge never makes this class.
 */
@Mod(value = Constants.MOD_ID, dist = Dist.CLIENT)
public final class ChunkBaseModNeoForgeClient {

    public ChunkBaseModNeoForgeClient(IEventBus modBus, ModContainer container) {
        modBus.addListener(RegisterKeyMappingsEvent.class, event -> {
            KeyMapping.Category category = new KeyMapping.Category(ChunkBaseModClient.KEY_CATEGORY);
            event.registerCategory(category);
            event.register(ChunkBaseModClient.makeOpenSeedMapKey(category));
        });
        // After every mod is made, so the Map Mods are known; before any world is joined.
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> {
            ChunkBaseModClient.start(FMLPaths.CONFIGDIR.get(), ModList.get()::isLoaded);
            Constants.LOG.info("{} loaded on NeoForge client, key mapping {} registered", Constants.MOD_NAME,
                ChunkBaseModClient.openSeedMapKey().getName());
        }));
        // The mods list's "Config" button opens the Seed Map interface on its Settings tab, like Mod Menu on Fabric.
        container.registerExtensionPoint(IConfigScreenFactory.class,
            (mod, parent) -> SeedMapScreen.openSettings(Minecraft.getInstance(), parent));

        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> {
            Minecraft minecraft = Minecraft.getInstance();
            ClientPacketListener handler = minecraft.getConnection();
            if (handler != null) {
                SeedSession.join(handler, minecraft);
            }
        });
        game.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> SeedSession.disconnect());
        SeedCommands<CommandSourceStack> commands = new SeedCommands<>(
            (source, message) -> source.sendSuccess(() -> message, false), CommandSourceStack::sendFailure);
        game.addListener(RegisterClientCommandsEvent.class, event -> commands.register(event.getDispatcher()));
        game.addListener(ClientTickEvent.Post.class, event -> ChunkBaseModClient.endClientTick(Minecraft.getInstance()));
    }
}
