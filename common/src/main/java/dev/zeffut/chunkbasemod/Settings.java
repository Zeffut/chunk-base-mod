package dev.zeffut.chunkbasemod;

import dev.zeffut.chunkbasemod.map.BiomePalette;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.map.MapCamera;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.VanillaDimensions;
import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/**
 * The player's settings, a value: {@link SettingsStore} reads and changes them, the Settings tab of the Seed Map
 * shows them. Kept in a plain properties file in the game's config folder
 * ({@code config/chunkbasemod/chunkbasemod.properties}) that can also be edited by hand: written with its defaults when
 * missing, an unreadable value keeps its default, and keys this version does not know (written by a later version,
 * or by the player) are kept as they are when the file is saved again.
 *
 * <p>Each setting is a {@link Setting} listed in {@link #KNOWN}; a new one (hide Completed, Map Mods receiving Pins...)
 * is a new constant there plus its row in the Settings tab.
 */
public final class Settings {

    /**
     * Whether the Crack starts collecting structures by itself on joining a server whose World Seed is unknown (ticket
     * 25). Off by default: the player starts it from the Seed Map or with {@code /chunkbasemod crack start}. Computing
     * always waits for the player ("Crack the seed" or {@code /chunkbasemod crack compute}).
     */
    public static final Setting<Boolean> CRACK_AUTO_COLLECT = Setting.bool("crack.auto_collect", false,
        "Collect structures for the seed cracker automatically on joining a server whose World Seed is unknown (true or false); computing always waits for the Crack the seed button");
    public static final Setting<BiomePalette> BIOME_PALETTE = Setting.choice("map.palette", BiomePalette.IN_GAME,
        "Colours of the biome Layer: in_game or classic", BiomePalette::byId, BiomePalette::id);
    public static final Setting<Boolean> HIDE_COMPLETED = Setting.bool("map.hide_completed", false,
        "Hide the Features marked Completed on the Seed Map, and skip them in nearest searches (true or false); shown dimmed otherwise");
    /**
     * Whether a line in chat tells, on joining a world, how to open the Seed Map (and, on a server whose World Seed is
     * unknown, how to get it), once per world and game session (ticket 32). On by default.
     */
    public static final Setting<Boolean> JOIN_MESSAGE = Setting.bool("chat.join_message", true,
        "On joining a world, tell in chat once per game session how to open the Seed Map (true or false)");
    /**
     * Whether the controls help of the Seed Map was already shown by itself, at the first opening of the map (ticket
     * 32): it is not shown by itself again, the "?" button and the H key still show it.
     */
    public static final Setting<Boolean> CONTROLS_HELP_SEEN = Setting.bool("map.controls_help_seen", false,
        "Whether the controls help of the Seed Map was already shown by itself at its first opening (true or false)");
    /**
     * Whether the details of the Seed Map's status panel are unfolded (ticket 35, review item F6): folded, the panel is
     * one line (the seed and its status) plus the marked point; a click on it unfolds or folds the details. Folded by
     * default.
     */
    public static final Setting<Boolean> STATUS_EXPANDED = Setting.bool("map.status_expanded", false,
        "Whether the details of the Seed Map's status panel are unfolded (true or false); a click on the panel switches");
    /**
     * The zoom the Seed Map opens at, in blocks per GUI pixel, as the player left it (ticket 36); kept within the
     * limits of the map. The map still opens centred on the player.
     */
    public static final Setting<Double> ZOOM = Setting.number("map.zoom", 2, MapCamera.MIN_BLOCKS_PER_PIXEL, MapCamera.MAX_BLOCKS_PER_PIXEL,
        "Zoom of the Seed Map when it opens, in blocks per pixel (" + MapCamera.MIN_BLOCKS_PER_PIXEL + " to " + MapCamera.MAX_BLOCKS_PER_PIXEL
            + "), as last left");
    /** Whether the Layer sidebar of the Seed Map is folded away, as the player left it (ticket 36). Shown by default. */
    public static final Setting<Boolean> SIDEBAR_FOLDED = Setting.bool("map.sidebar_folded", false,
        "Whether the Layer sidebar of the Seed Map is folded away (true or false)");
    /** The dimensions whose map choices are kept, with the last part of their key ({@code map.highlighted.<that>}). */
    private static final List<ResourceKey<Level>> MAP_DIMENSIONS = List.of(VanillaDimensions.OVERWORLD, VanillaDimensions.NETHER, VanillaDimensions.END);
    private static final Map<ResourceKey<Level>, Setting<List<ResourceKey<Biome>>>> HIGHLIGHTED = highlighted();
    private static final Map<ResourceKey<Level>, Setting<List<FeatureKind>>> NEAREST = nearest();
    private static final Map<Layer, Setting<Boolean>> LAYER_DEFAULTS = layerDefaults();
    private static final String EXPORT_PREFIX = "export.";
    /**
     * Keys of earlier versions dropped on reading, so that they neither apply nor stay in the file: {@code crack.enabled}
     * was the always-on Crack's switch (before ticket 25), written {@code true} as a mere default in every file.
     */
    private static final List<String> RETIRED = List.of("crack.enabled");
    private static final Map<String, Setting<Boolean>> RECEIVES_PINS = new ConcurrentHashMap<>();

    /** Every setting this version knows, in the order they are written to the file. */
    public static final List<Setting<?>> KNOWN = known();

    public static final Settings DEFAULTS = new Settings(Map.of());

    private static final String HEADER = "Chunk Base Mod settings, also changed in game in the Settings tab of the Seed Map.";

    /** Text value of every known setting, and of the unknown keys read from the file. */
    private final Map<String, String> values;

    private Settings(Map<String, String> read) {
        Map<String, String> all = new TreeMap<>(read);
        RETIRED.forEach(all::remove);
        for (Setting<?> setting : KNOWN) {
            all.put(setting.key(), normalised(setting, read.get(setting.key())));
        }
        this.values = Collections.unmodifiableMap(all);
    }

    private static <T> String normalised(Setting<T> setting, String text) {
        return setting.format(setting.parse(text));
    }

    /** Reads {@code file}, writing it with the defaults if it is missing. */
    public static Settings load(Path file) {
        if (!Files.isRegularFile(file)) {
            DEFAULTS.save(file);
            return DEFAULTS;
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException | IllegalArgumentException e) {
            Constants.LOG.warn("Ignoring unreadable settings {}", file, e);
            return DEFAULTS;
        }
        Map<String, String> read = new LinkedHashMap<>();
        properties.stringPropertyNames().forEach(key -> read.put(key, properties.getProperty(key)));
        return new Settings(read);
    }

    /** Writes every setting, with a comment for each known one, then the unknown keys as they were read. */
    public void save(Path file) {
        StringBuilder text = new StringBuilder("# ").append(HEADER).append('\n');
        for (Setting<?> setting : KNOWN) {
            text.append('\n').append("# ").append(setting.comment()).append('\n')
                .append(line(setting.key(), values.get(setting.key())));
        }
        List<String> unknown = new ArrayList<>(values.keySet());
        KNOWN.forEach(setting -> unknown.remove(setting.key()));
        List<String> export = unknown.stream().filter(key -> key.startsWith(EXPORT_PREFIX) && key.endsWith(".enabled")).toList();
        if (!export.isEmpty()) {
            text.append('\n').append("# Map Mods receiving new Pins as Waypoints (true or false), one line per Map Mod").append('\n');
            export.forEach(key -> text.append(line(key, values.get(key))));
            unknown.removeAll(export);
        }
        if (!unknown.isEmpty()) {
            text.append('\n').append("# Not used by this version of Chunk Base Mod, kept as they were").append('\n');
            unknown.forEach(key -> text.append(line(key, values.get(key))));
        }
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                writer.write(text.toString());
            }
        } catch (IOException e) {
            Constants.LOG.error("Could not save settings {}", file, e);
        }
    }

    /** {@code key=value} with the escapes of the properties format. */
    private static String line(String key, String value) {
        Properties single = new Properties();
        single.setProperty(key, value);
        StringWriter out = new StringWriter();
        try {
            single.store(out, null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        StringBuilder line = new StringBuilder();
        out.toString().lines().filter(l -> !l.startsWith("#")).forEach(l -> line.append(l).append('\n'));
        return line.toString();
    }

    /** The value of a setting (its default if the file had none or an unreadable one). */
    public <T> T get(Setting<T> setting) {
        return setting.parse(values.get(setting.key()));
    }

    /** These settings with {@code setting} changed to {@code value}. */
    public <T> Settings with(Setting<T> setting, T value) {
        Map<String, String> changed = new TreeMap<>(values);
        changed.put(setting.key(), setting.format(value));
        return new Settings(changed);
    }

    /** Whether the Crack collects structures by itself on servers whose World Seed is unknown (off by default). */
    public boolean crackAutoCollect() {
        return get(CRACK_AUTO_COLLECT);
    }

    public Settings withCrackAutoCollect(boolean auto) {
        return with(CRACK_AUTO_COLLECT, auto);
    }

    /** The colours of the biome Layer. */
    public BiomePalette palette() {
        return get(BIOME_PALETTE);
    }

    public Settings withPalette(BiomePalette palette) {
        return with(BIOME_PALETTE, palette);
    }

    /** Whether the Features marked Completed are left off the Seed Map (and out of nearest searches). */
    public boolean hideCompleted() {
        return get(HIDE_COMPLETED);
    }

    public Settings withHideCompleted(boolean hide) {
        return with(HIDE_COMPLETED, hide);
    }

    /** Whether joining a world tells in chat how to open the Seed Map (on by default). */
    public boolean joinMessage() {
        return get(JOIN_MESSAGE);
    }

    public Settings withJoinMessage(boolean shown) {
        return with(JOIN_MESSAGE, shown);
    }

    /** Whether the controls help of the Seed Map was already shown by itself. */
    public boolean controlsHelpSeen() {
        return get(CONTROLS_HELP_SEEN);
    }

    public Settings withControlsHelpSeen(boolean seen) {
        return with(CONTROLS_HELP_SEEN, seen);
    }

    /** Whether the details of the Seed Map's status panel are unfolded (folded by default). */
    public boolean statusExpanded() {
        return get(STATUS_EXPANDED);
    }

    public Settings withStatusExpanded(boolean expanded) {
        return with(STATUS_EXPANDED, expanded);
    }

    /** The zoom the Seed Map opens at, in blocks per GUI pixel (as last left, 2 in a new file). */
    public double zoom() {
        return get(ZOOM);
    }

    /** These settings with the zoom changed, brought within the limits of the map. */
    public Settings withZoom(double blocksPerPixel) {
        return with(ZOOM, blocksPerPixel);
    }

    /** Whether the Layer sidebar of the Seed Map is folded away. */
    public boolean sidebarFolded() {
        return get(SIDEBAR_FOLDED);
    }

    public Settings withSidebarFolded(boolean folded) {
        return with(SIDEBAR_FOLDED, folded);
    }

    /**
     * The biomes highlighted with the Biome tool in {@code dimension}, in the order they were checked (none in a new
     * file, nor for a dimension without a Seed Map). A biome id that cannot be read is left out; one the map does not
     * know is left out by the map.
     */
    public Set<ResourceKey<Biome>> highlightedBiomes(ResourceKey<Level> dimension) {
        Setting<List<ResourceKey<Biome>>> setting = HIGHLIGHTED.get(dimension);
        return setting == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(get(setting)));
    }

    public Settings withHighlightedBiomes(ResourceKey<Level> dimension, Set<ResourceKey<Biome>> biomes) {
        Setting<List<ResourceKey<Biome>>> setting = HIGHLIGHTED.get(dimension);
        return setting == null ? this : with(setting, List.copyOf(biomes));
    }

    /**
     * The Feature Kinds checked in the Nearest tool in {@code dimension} (the first kind of the dimension in a new file).
     * A kind this version does not know, or of another dimension, is left out.
     */
    public Set<FeatureKind> nearestKinds(ResourceKey<Level> dimension) {
        Setting<List<FeatureKind>> setting = NEAREST.get(dimension);
        if (setting == null) {
            return Set.of();
        }
        List<FeatureKind> kinds = get(setting);
        return kinds.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(kinds));
    }

    public Settings withNearestKinds(ResourceKey<Level> dimension, Set<FeatureKind> kinds) {
        Setting<List<FeatureKind>> setting = NEAREST.get(dimension);
        return setting == null ? this : with(setting, kinds.isEmpty() ? List.of() : List.copyOf(EnumSet.copyOf(kinds)));
    }

    /**
     * The setting {@code export.<exporterId>.enabled}: whether the Map Mod of that Waypoint exporter receives new Pins
     * (on by default). Made on demand, since exporters are registered at run time (only for the Map Mods installed);
     * kept in the file even while that Map Mod is not installed.
     */
    public static Setting<Boolean> receivesPins(String exporterId) {
        return RECEIVES_PINS.computeIfAbsent(exporterId, id -> Setting.bool(EXPORT_PREFIX + id + ".enabled", true,
            "Export new Pins as Waypoints of the Map Mod " + id + " (true or false)"));
    }

    /** The setting saying whether {@code layer} is shown when the Seed Map opens. */
    public static Setting<Boolean> shownByDefaultSetting(Layer layer) {
        return LAYER_DEFAULTS.get(layer);
    }

    /** Whether {@code layer} is shown when the Seed Map opens. */
    public boolean shownByDefault(Layer layer) {
        return get(shownByDefaultSetting(layer));
    }

    public Settings withShownByDefault(Layer layer, boolean shown) {
        return with(shownByDefaultSetting(layer), shown);
    }

    private static Map<Layer, Setting<Boolean>> layerDefaults() {
        Map<Layer, Setting<Boolean>> settings = new EnumMap<>(Layer.class);
        for (Layer layer : Layer.values()) {
            settings.put(layer, Setting.bool("layer." + layer.id() + ".default", layer.shownByDefault(),
                "Show the " + layer.id() + " Layer when the Seed Map opens (true or false)"));
        }
        return Collections.unmodifiableMap(settings);
    }

    private static String dimensionKey(ResourceKey<Level> dimension) {
        return dimension.identifier().getPath();
    }

    private static Map<ResourceKey<Level>, Setting<List<ResourceKey<Biome>>>> highlighted() {
        Map<ResourceKey<Level>, Setting<List<ResourceKey<Biome>>>> settings = new LinkedHashMap<>();
        for (ResourceKey<Level> dimension : MAP_DIMENSIONS) {
            settings.put(dimension, Setting.list("map.highlighted." + dimensionKey(dimension), List.of(),
                "Biomes highlighted with the Biome tool of the Seed Map in the " + dimensionKey(dimension) + ", ids separated by commas",
                id -> Optional.ofNullable(Identifier.tryParse(id)).map(identifier -> ResourceKey.create(Registries.BIOME, identifier)),
                biome -> biome.identifier().toString()));
        }
        return Collections.unmodifiableMap(settings);
    }

    private static Map<ResourceKey<Level>, Setting<List<FeatureKind>>> nearest() {
        Map<ResourceKey<Level>, Setting<List<FeatureKind>>> settings = new LinkedHashMap<>();
        for (ResourceKey<Level> dimension : MAP_DIMENSIONS) {
            List<FeatureKind> first = Arrays.stream(FeatureKind.values()).filter(kind -> kind.dimension().equals(dimension)).limit(1).toList();
            settings.put(dimension, Setting.list("map.nearest." + dimensionKey(dimension), first,
                "Feature Kinds checked in the Nearest tool of the Seed Map in the " + dimensionKey(dimension) + ", ids separated by commas",
                id -> Arrays.stream(FeatureKind.values()).filter(kind -> kind.id().equals(id) && kind.dimension().equals(dimension)).findFirst(),
                FeatureKind::id));
        }
        return Collections.unmodifiableMap(settings);
    }

    private static List<Setting<?>> known() {
        List<Setting<?>> known = new ArrayList<>();
        known.add(CRACK_AUTO_COLLECT);
        known.add(BIOME_PALETTE);
        known.add(HIDE_COMPLETED);
        known.add(JOIN_MESSAGE);
        known.add(CONTROLS_HELP_SEEN);
        known.add(STATUS_EXPANDED);
        known.add(ZOOM);
        known.add(SIDEBAR_FOLDED);
        known.addAll(HIGHLIGHTED.values());
        known.addAll(NEAREST.values());
        known.addAll(LAYER_DEFAULTS.values());
        return List.copyOf(known);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Settings settings && values.equals(settings.values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    @Override
    public String toString() {
        return "Settings" + values;
    }
}
