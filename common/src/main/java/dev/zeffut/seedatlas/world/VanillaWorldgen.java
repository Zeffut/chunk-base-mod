package dev.zeffut.seedatlas.world;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.LevelStorageSource;

/**
 * The worldgen registries (noise settings, density functions, biomes, structure sets... with their tags) and the
 * structure templates, loaded from the vanilla data pack shipped in the game jar, the way WorldLoader and the server
 * do (ADR-0002). A connected client only receives the biome registry from the server, so the World Model never uses
 * the client's registries.
 */
public final class VanillaWorldgen {

    private VanillaWorldgen() {
    }

    /** Loaded on first use (about 80 ms), then shared by every World Model. Immutable, safe across threads. */
    public static RegistryAccess registries() {
        return Loaded.REGISTRIES;
    }

    /**
     * The structure templates (jigsaw pieces of villages, ancient cities, trial chambers...) of the vanilla data pack,
     * for the exact generation of Features. Templates load lazily on first use and stay cached; safe across threads.
     */
    public static StructureTemplateManager templates() {
        return Templates.MANAGER;
    }

    private static final class Loaded {
        private static final RegistryAccess.Frozen REGISTRIES = load();
    }

    private static final class Templates {
        private static final StructureTemplateManager MANAGER = loadTemplates();
    }

    private static PackRepository vanillaPack() {
        PackRepository packs = ServerPacksSource.createVanillaTrustedRepository();
        packs.reload();
        packs.setSelected(List.of("vanilla"));
        return packs;
    }

    private static RegistryAccess.Frozen load() {
        try (CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, vanillaPack().openAllSelected())) {
            LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
            List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC));
            List<HolderLookup.RegistryLookup<?>> context =
                TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.WORLD), staticTags);
            RegistryAccess.Frozen world =
                RegistryDataLoader.load(resources, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
            return layers.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
        }
    }

    /**
     * A StructureTemplateManager on the vanilla data pack, as the server builds one. Its resource manager stays open
     * for the session (templates are read lazily from the jar). The manager also wants a world folder for templates
     * saved by structure blocks: it gets an empty temporary one, deleted at once, so only the data pack is read.
     */
    private static StructureTemplateManager loadTemplates() {
        CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, vanillaPack().openAllSelected());
        Path folder = null;
        try {
            folder = Files.createTempDirectory("seedatlas-templates");
            try (LevelStorageSource.LevelStorageAccess noWorld = LevelStorageSource.createDefault(folder).createAccess("none")) {
                return new StructureTemplateManager(resources, noWorld, DataFixers.getDataFixer(),
                    registries().lookupOrThrow(Registries.BLOCK));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not set up the structure templates", e);
        } finally {
            deleteQuietly(folder);
        }
    }

    private static void deleteQuietly(Path folder) {
        if (folder == null) {
            return;
        }
        try (Stream<Path> paths = Files.walk(folder)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        } catch (IOException ignored) {
            folder.toFile().deleteOnExit();
        }
    }
}
