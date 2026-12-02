package dev.zeffut.chunkbasemod.world;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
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
     * for the exact generation of Features. Templates load lazily on first use and stay cached; safe across threads:
     * each template is handed out only once its lazy lookups are filled ({@link ThreadSafeTemplates}).
     */
    public static StructureTemplateManager templates() {
        return Templates.MANAGER;
    }

    private static final class Loaded {
        private static final RegistryAccess.Frozen REGISTRIES = load();
    }

    private static final class Templates {
        private static final StructureTemplateManager MANAGER = newTemplates();
    }

    /**
     * The vanilla data pack of the game jar, and nothing else. Not through a PackRepository: Fabric adds its mod packs
     * to every repository and keeps them on whatever is selected, and other mods add their own sources there, so the
     * data of the mods installed (tags, worldgen, templates) would reach the Seed Map (ticket 25).
     */
    private static CloseableResourceManager vanillaData() {
        return new MultiPackResourceManager(PackType.SERVER_DATA, List.of(ServerPacksSource.createVanillaPackSource().fullResources()));
    }

    /**
     * The namespaces of the data read for the registries and the structure templates: only {@code minecraft}, the
     * vanilla data pack's (tests and diagnostics).
     */
    public static Set<String> dataNamespaces() {
        try (CloseableResourceManager resources = vanillaData()) {
            return Set.copyOf(resources.getNamespaces());
        }
    }

    private static RegistryAccess.Frozen load() {
        try (CloseableResourceManager resources = vanillaData()) {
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
     * A StructureTemplateManager on the vanilla data pack, as the server builds one, whose templates are safe to read
     * from several threads ({@link ThreadSafeTemplates}). Its resource manager stays open for the session (templates
     * are read lazily from the jar). The manager also wants a world folder for templates saved by structure blocks: it
     * gets an empty temporary one, deleted at once, so only the data pack is read. Each call builds a new, cold
     * manager: the session keeps one ({@link #templates()}), tests may build more.
     */
    static StructureTemplateManager newTemplates() {
        CloseableResourceManager resources = vanillaData();
        Path folder = null;
        try {
            folder = Files.createTempDirectory("chunkbasemod-templates");
            try (LevelStorageSource.LevelStorageAccess noWorld = LevelStorageSource.createDefault(folder).createAccess("none")) {
                return new ThreadSafeTemplates(resources, noWorld);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not set up the structure templates", e);
        } finally {
            deleteQuietly(folder);
        }
    }

    /**
     * Hands out each template only after filling the lookups the game caches lazily in it. A template palette caches
     * its blocks by type in a plain HashMap ({@code StructureTemplate.Palette#blocks(Block)}, then its jigsaw blocks)
     * on first use; exact checks run on several threads at once (map check workers, nearest searches), and two of them
     * reaching a fresh template together corrupt that map or throw ConcurrentModificationException. Structure
     * generation only ever asks the palettes for their jigsaw and structure blocks (jigsaw assembly, data markers):
     * both are filled once, while the template is loaded, before the concurrent map below publishes it. After that,
     * every read is a cache hit and nothing writes, without any lock on the hot path.
     */
    private static final class ThreadSafeTemplates extends StructureTemplateManager {
        /** Read with reflection: the game has no accessor for a template's palettes. */
        private static final Field PALETTES = palettesField();

        private final Map<Identifier, Optional<StructureTemplate>> ready = new ConcurrentHashMap<>();

        ThreadSafeTemplates(CloseableResourceManager resources, LevelStorageSource.LevelStorageAccess noWorld) {
            super(resources, noWorld, DataFixers.getDataFixer(), registries().lookupOrThrow(Registries.BLOCK));
        }

        @Override
        public Optional<StructureTemplate> get(Identifier id) {
            return ready.computeIfAbsent(id, key -> super.get(key).map(ThreadSafeTemplates::warm));
        }

        @Override
        public StructureTemplate getOrCreate(Identifier id) {
            // As the game: an unknown id gets one empty template (no palette, nothing to fill), the same every time.
            return ready.compute(id, (key, known) -> {
                Optional<StructureTemplate> template = known != null ? known : super.get(key).map(ThreadSafeTemplates::warm);
                return template.isPresent() ? template : Optional.of(new StructureTemplate());
            }).orElseThrow();
        }

        private static StructureTemplate warm(StructureTemplate template) {
            for (StructureTemplate.Palette palette : palettes(template)) {
                palette.jigsaws();
                palette.blocks(Blocks.JIGSAW);
                palette.blocks(Blocks.STRUCTURE_BLOCK);
            }
            return template;
        }

        @SuppressWarnings("unchecked")
        private static List<StructureTemplate.Palette> palettes(StructureTemplate template) {
            try {
                return (List<StructureTemplate.Palette>) PALETTES.get(template);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Cannot read the palettes of a structure template", e);
            }
        }

        private static Field palettesField() {
            try {
                Field field = StructureTemplate.class.getDeclaredField("palettes");
                field.setAccessible(true);
                return field;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("StructureTemplate#palettes not found: the game changed", e);
            }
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
