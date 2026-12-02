package dev.zeffut.chunkbasemod.fabric.compat.journeymap;

import dev.zeffut.chunkbasemod.Constants;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.common.JourneyMapPlugin;
import org.jspecify.annotations.Nullable;

/**
 * Chunk Base Mod's JourneyMap plugin (entrypoint {@code journeymap} in {@code fabric.mod.json}): JourneyMap finds it, makes
 * it and hands it its client API, which {@link JourneyMapExporter} then uses. Loaded only by JourneyMap, so never
 * without it.
 */
@JourneyMapPlugin(apiVersion = IClientAPI.API_VERSION)
public final class ChunkBaseModJourneyMapPlugin implements IClientPlugin {

    private static volatile @Nullable IClientAPI api;

    /** JourneyMap's client API, once JourneyMap initialized this plugin. */
    static @Nullable IClientAPI api() {
        return api;
    }

    @Override
    public String getModId() {
        return Constants.MOD_ID;
    }

    @Override
    public void initialize(IClientAPI jmClientApi) {
        api = jmClientApi;
        Constants.LOG.info("{}: JourneyMap client API {} received", Constants.MOD_NAME, IClientAPI.API_VERSION);
    }
}
