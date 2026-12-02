package dev.zeffut.chunkbasemod.fabric;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.client.ChunkBaseModClient;
import dev.zeffut.chunkbasemod.client.seed.SeedCommands;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;

/** Wires {@link ChunkBaseModClient} to Fabric's hooks (the packet mixin calls the Seed Session itself). */
public final class ChunkBaseModFabricClient implements ClientModInitializer {

    /** The client commands, answering through Fabric's client command source. */
    public static final SeedCommands<FabricClientCommandSource> COMMANDS =
        new SeedCommands<>(FabricClientCommandSource::sendFeedback, FabricClientCommandSource::sendError);

    @Override
    public void onInitializeClient() {
        KeyMappingHelper.registerKeyMapping(
            ChunkBaseModClient.makeOpenSeedMapKey(KeyMapping.Category.register(ChunkBaseModClient.KEY_CATEGORY)));
        FabricLoader loader = FabricLoader.getInstance();
        ChunkBaseModClient.start(loader.getConfigDir(), loader::isModLoaded);
        ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> SeedSession.join(handler, minecraft));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> SeedSession.disconnect());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> COMMANDS.register(dispatcher));
        ClientTickEvents.END_CLIENT_TICK.register(ChunkBaseModClient::endClientTick);
        Constants.LOG.info("{} loaded on Fabric client, key mapping {} registered", Constants.MOD_NAME,
            ChunkBaseModClient.openSeedMapKey().getName());
    }
}
