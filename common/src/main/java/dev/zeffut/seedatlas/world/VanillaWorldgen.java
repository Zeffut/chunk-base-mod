package dev.zeffut.seedatlas.world;

import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;

/**
 * The worldgen registries (noise settings, density functions, biomes, structure sets... with their tags), loaded
 * once from the vanilla data pack shipped in the game jar, the way WorldLoader does (ADR-0002). A connected client
 * only receives the biome registry from the server, so the World Model never uses the client's registries.
 */
public final class VanillaWorldgen {

    private VanillaWorldgen() {
    }

    /** Loaded on first use (about 80 ms), then shared by every World Model. Immutable, safe across threads. */
    public static RegistryAccess registries() {
        return Holder.REGISTRIES;
    }

    private static final class Holder {
        private static final RegistryAccess.Frozen REGISTRIES = load();
    }

    private static RegistryAccess.Frozen load() {
        PackRepository packs = ServerPacksSource.createVanillaTrustedRepository();
        packs.reload();
        packs.setSelected(List.of("vanilla"));
        try (CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, packs.openAllSelected())) {
            LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
            List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC));
            List<HolderLookup.RegistryLookup<?>> context =
                TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.WORLD), staticTags);
            RegistryAccess.Frozen world =
                RegistryDataLoader.load(resources, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
            return layers.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
        }
    }
}
