package dev.zeffut.seedatlas.fabric;

import dev.zeffut.seedatlas.Constants;
import net.fabricmc.api.ClientModInitializer;

public final class SeedAtlasFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        Constants.LOG.info("{} loaded on Fabric client", Constants.MOD_NAME);
    }
}
