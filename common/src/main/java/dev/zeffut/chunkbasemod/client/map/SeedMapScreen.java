package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.client.crack.PlayedDimension;
import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.blaze3d.platform.InputConstants;
import dev.zeffut.chunkbasemod.SettingsStore;
import dev.zeffut.chunkbasemod.client.ChunkBaseModClient;
import dev.zeffut.chunkbasemod.client.seed.AreaPinText;
import dev.zeffut.chunkbasemod.client.seed.CrackStatusText;
import dev.zeffut.chunkbasemod.client.seed.ManualSeed;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.client.seed.SeedStatusText;
import dev.zeffut.chunkbasemod.client.seed.Wording;
import dev.zeffut.chunkbasemod.map.BiomePalette;
import dev.zeffut.chunkbasemod.map.BiomeTile;
import dev.zeffut.chunkbasemod.map.CompletedFeatures;
import dev.zeffut.chunkbasemod.map.FeatureBudget;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.map.MapCamera;
import dev.zeffut.chunkbasemod.map.MeasureTool;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.map.TileKey;
import dev.zeffut.chunkbasemod.pin.AreaPins;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.Pins;
import dev.zeffut.chunkbasemod.pin.WaypointExport;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import dev.zeffut.chunkbasemod.world.BlockArea;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import dev.zeffut.chunkbasemod.world.NearestBiome;
import dev.zeffut.chunkbasemod.world.NearestFeature;
import dev.zeffut.chunkbasemod.world.PortalLink;
import dev.zeffut.chunkbasemod.world.SlimeChunks;
import dev.zeffut.chunkbasemod.world.WorldSpawn;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * The Seed Map interface, opened by the mod's only key, in two tabs. The Map tab: the biomes of the resolved World
 * Seed in the player's dimension (Overworld, Nether or End; buttons at the bottom left switch dimension), centred on
 * the player, with a status panel (state
 * and Seed Source, and the built-in Crack's progress while the seed is not confirmed). Without a usable seed (unknown
 * or rejected) it explains how to get one instead, with the Crack's progress; an unconfirmed seed is drawn with a
 * visible warning. Once the Crack's seed is verified the screen switches to the map by itself. Drag to pan, wheel to zoom, hover for
 * the biome and coordinates. Tiles are computed by the {@link SeedMap} in the background and shown as they arrive.
 * Feature icons of the shown Feature Kinds come the same way: estimated first (faded), then checked by the exact
 * generation; hover one for its kind and coordinates. The world spawn has its icon at any zoom, and the slime chunks
 * tint their chunks green once zoomed in close enough to tell chunks apart. Far out, the densest kinds and then all Features are left out
 * so icons never pile up. The {@link LayerSidebar} on the right shows or hides each Layer of the dimension, which
 * changes its default in the Settings tab. Ticket 36: the Layers shown, the folded sidebar, the zoom and the biomes and
 * Feature Kinds checked in the tools are kept in the settings file; the map always opens centred on the player. A click on the map marks a point; the status panel gives its coordinates and, in the Overworld and the
 * Nether, the point a Nether portal links it to in the other dimension (the hover tooltip gives the same for the block
 * under the mouse). Switching between the Overworld and the Nether keeps the view on the linked place.
 * The {@link MapToolbar} next to the dimension buttons holds the map tools: go to coordinates, nearest Feature of the
 * kinds checked, biome highlight (several biomes, with a search of the nearest patch) and distance measuring, the
 * Biome and Nearest tools with a searchable checklist ({@link SearchablePicker}, ticket 30). While the measure tool is
 * open, a click sets an end of the measurement instead of marking a point. Shift + click on the map adds the biome under
 * the mouse to the highlighted biomes, or removes it, whatever tool is open. Esc empties a picker's filter, clears the
 * measurement, then closes the open tool, then the screen.
 * A right-click on the map opens a {@link ContextMenu} (ticket 34, review item F8) for what is under the mouse: on a
 * Pin, edit it (name and colour) or delete it; on a Feature (or the world spawn), pin it, mark it Completed or not; and
 * everywhere, add a Pin there, copy the coordinates (the game's clipboard) or centre the map there. A new Pin is named
 * and coloured in the {@link PinEditor} first (Enter confirms, Esc cancels), then told in chat with coordinates to copy
 * and in the {@link MapToast}, with where it was exported (F21) and an Undo; deleting a Pin offers Undo too (Ctrl + Z
 * while the toast shows). Pins are drawn as coloured markers (hover for their name and place) and managed in the Pins
 * tool of the {@link MapToolbar} (rename, recolour, delete, show). A click on a Feature's icon selects it: framed, its
 * name, coordinates and distance in the status panel.
 * Shift + right-click on a Feature's icon marks it Completed (visited or looted), or unmarks it; the Nearest panel has
 * the same toggle, reachable with the keyboard, for the Feature it found. Completed Features are drawn dimmed with a
 * green tick, or left off the map (and out of Nearest searches) when the setting says to hide them; the mark is kept in
 * the Seed Profile.
 * Features the player saw in game (structures recognised in the chunks received, {@link SeedSession#observed()}) are
 * Observed: their icon carries a small blue eye badge at its top right, and their tooltip says Observed instead of
 * Predicted.
 * In multiplayer the World Seed can be typed in the screen ({@link SeedEntry}, ticket 22), as with
 * {@code /chunkbasemod seed <seed>}: on the "World Seed unknown" (or rejected) page of the Map tab, and in the World Seed
 * section of the Settings tab, which also tells the current seed and can forget it. Enter in the field submits. In
 * singleplayer there is no entry: the World Seed is read from the world.
 * The Settings tab ({@link SettingsTab}) holds every setting of the mod, applied at once: Layers shown when the map
 * opens, biome palette, Crack on or off, and a reminder of the key with a way to the vanilla controls. Mod Menu, when
 * installed, opens this same screen on the Settings tab.
 * Ticket 32 (review items F2, F7, F20): a "?" button next to the tabs, or the H key, shows or hides the
 * {@link ControlsHelp}, shown by itself the first time the map is opened; a "Me" button at the bottom right of the map,
 * or the C key, centres the map on the player (in the player's dimension); the arrow keys and the movement keys pan the
 * map and + and - zoom it while no text field has the focus; the Seed Map key closes the screen like Esc; a scale bar
 * with a round length sits left of the "Me" button.
 */
public final class SeedMapScreen extends Screen {

    private static final int BACKGROUND = 0xFF101418;
    private static final int PENDING_TILE = 0xFF1C2228;
    private static final int PANEL = 0xB0101418;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int TEXT_DIM = 0xFFB0B8C0;
    private static final double WHEEL_ZOOM_STEP = 0.8;
    /** GUI pixels the map moves per press of an arrow or movement key (held keys repeat). */
    private static final int KEY_PAN_STEP = 48;
    /** Side of the "?" button, next to the tabs. */
    private static final int HELP_BUTTON = 20;
    /** Room kept on the bottom row for the scale bar, right of the tools when they share the row of the dimensions. */
    private static final int SCALE_ROOM = 64;
    private static final int TAB_WIDTH = 80;
    /** Feature icon side, in GUI pixels (one texture pixel per GUI pixel). */
    private static final int FEATURE_ICON = FeatureIcons.TEXTURE_SIZE;
    /**
     * Feature icons drawn per frame, at most: beyond, the densest Feature Kinds of the view are left out whole
     * ({@link FeatureBudget#drawn}), never the icons far from the centre.
     */
    private static final int MAX_FEATURE_ICONS = 3000;
    /** Frames whose Feature drawing time is kept, for {@link #featureFrameMillis()}. */
    private static final int TIMED_FRAMES = 120;
    /** Estimated Features are drawn faded until the exact check confirms them. */
    private static final int ESTIMATED_TINT = 0x99FFFFFF;
    /** Features marked Completed are drawn dimmed, with a tick in a green badge. */
    private static final int COMPLETED_TINT = 0x55FFFFFF;
    /** The badge's green, Chunk Base Mod's own (screenshots of the tests count it). */
    public static final int COMPLETED_BADGE = 0xFF3CC85A;
    /** The blue of the eye badge of Observed Features, Chunk Base Mod's own (screenshots of the tests count it). */
    public static final int OBSERVED_BADGE = 0xFF3C8CE6;
    /** No slime chunk beyond this zoom: a chunk would be under 4 GUI pixels wide. */
    static final double MAX_SLIME_BLOCKS_PER_PIXEL = 4;
    private static final int SLIME_FILL = 0x6048E048;
    private static final int SLIME_EDGE = 0xA0207020;

    /** The tabs of the screen. */
    public enum Tab {
        MAP, SETTINGS
    }

    /** Mapped dimensions, in the order of the selector. */
    private static final List<ResourceKey<Level>> DIMENSIONS = List.of(Level.OVERWORLD, Level.NETHER, Level.END);
    private static final int DIMENSION_BUTTON_HEIGHT = 16;
    /** Height of the seed entry's field and button on the "World Seed unknown" page. */
    private static final int NO_SEED_ROW = 20;
    private static final int PORTAL_LINK = 0xFF80E0FF;
    private static final int MARK = 0xFFFFD040;
    private static final int TOOL = 0xFFFFA0A0;
    /** The status panel's corner, line height, widest width, and the side of its "×". */
    private static final int STATUS_TOP = 2, STATUS_LINE = 11, STATUS_MAX_WIDTH = 260, CLEAR_SIZE = 9;
    /** Half the side of a Pin's hover box, in GUI pixels. */
    private static final int PIN_HALF = 7;

    /**
     * The maps opened for {@link #lastSeed}, one per dimension, reused while the World Seed does not change so their
     * tiles stay cached between openings and dimension switches.
     */
    private static final Map<ResourceKey<Level>, SeedMap> lastMaps = new HashMap<>();
    private static long lastSeed;

    private @Nullable SeedMap map;
    private ResourceKey<Level> dimension;
    /** Whether each dimension of the open world uses its default generator, asked once per dimension. */
    private final Map<ResourceKey<Level>, Boolean> vanillaDimensions = new HashMap<>();
    /** The status panel as last drawn: its box, its lines and the box of its "×" (clicks and tests). */
    private int @Nullable [] statusBounds, clearBounds;
    private List<String> statusDrawn = List.of();
    /** The point the player clicked on the map, in {@link #dimension}, if any. */
    private int @Nullable [] markedPoint;
    /** Where the left button went down on the map, and whether it moved since (a drag, not a click). */
    private double pressX, pressY;
    private boolean dragged;
    /** True once {@link #init} has run: widgets exist and are rebuilt on a dimension switch. */
    private boolean widgetsBuilt;
    private final TileTextures textures = new TileTextures();
    private final SettingsTab settingsTab = new SettingsTab();
    /** The World Seed entry, kept when the screen is reopened for a new seed. */
    private SeedEntry seedEntry = new SeedEntry();
    /** The seed status the widgets were built for: the Settings tab's World Seed rows show it. */
    private SeedStatus builtStatus = SeedStatus.UNKNOWN;
    /** The seed entry of the "World Seed unknown" page, placed under its text at each frame. */
    private @Nullable EditBox noSeedField;
    private @Nullable Button noSeedButton;
    /** The seed cracker of the "World Seed unknown" page, in multiplayer (ticket 25). */
    private final CrackPanel crackPanel = new CrackPanel();
    /** Whether the widgets were built with the Crack panel. */
    private boolean crackPanelBuilt;
    private int crackPanelBottom;
    private @Nullable MapCamera camera;
    private Tab tab = Tab.MAP;
    /** The screen to go back to when closed (Mod Menu's list), or none to go back to the game. */
    private @Nullable Screen parent;
    /** Layers drawn now: their defaults in the settings, changed by the sidebar and the Settings tab alike (ticket 36). */
    private final ShownLayers shownLayers = new ShownLayers(settings());
    private final LayerSidebar sidebar = new LayerSidebar();
    private final LayerSidebar.Target sidebarTarget = new LayerSidebar.Target() {
        @Override
        public boolean shows(Layer layer) {
            return shownLayers.contains(layer);
        }

        @Override
        public void setShown(Layer layer, boolean shown) {
            SeedMapScreen.this.setShown(layer, shown);
        }

        @Override
        public void setAllShown(List<Layer> layers, boolean shown) {
            shownLayers.setAll(layers, shown);
        }

        @Override
        public boolean folded() {
            return settings().get().sidebarFolded();
        }

        @Override
        public void setFolded(boolean folded) {
            settings().update(s -> s.withSidebarFolded(folded));
        }

        @Override
        public boolean tooDenseAtThisZoom(Layer layer) {
            if (camera == null) {
                return false;
            }
            if (layer == Layer.SLIME_CHUNKS) {
                return camera.blocksPerPixel() > MAX_SLIME_BLOCKS_PER_PIXEL;
            }
            return layer.featureKind().map(tooDenseKinds::contains).orElse(false);
        }
    };
    /** The icons drawn last frame (Features, world spawn), with their screen position, for hovering. */
    private final List<DrawnIcon> drawnIcons = new ArrayList<>();
    private SeedMap.@Nullable FeatureView featureView;
    /** Feature Kinds shown in the sidebar but not drawn at this zoom (too dense, or beyond a frame's budget), as of last frame. */
    private final Set<FeatureKind> tooDenseKinds = EnumSet.noneOf(FeatureKind.class);
    /** The Feature Kinds asked for last frame, and the (kind, region) pairs that made. */
    private List<FeatureKind> askedKinds = List.of();
    private int askedPairs;
    /** Nanoseconds spent asking for and drawing the Features, over the last {@link #TIMED_FRAMES} frames. */
    private final long[] featureNanos = new long[TIMED_FRAMES];
    private int timedFrames;
    /** Tiles of the last frame drawn as pending (not computed or not uploaded yet), and drawn at all. */
    private int pendingTiles, drawnTiles;
    private SeedMap.@Nullable SlimeChunkView slimeChunkView;
    /** True while a left-button drag that started on the map (not on a widget) pans it. */
    private boolean panning;
    /** The tools at the bottom left: go to, nearest Feature, biome highlight, measure. */
    private final MapToolbar toolbar = new MapToolbar(new MapToolbar.Host() {
        @Override
        public MapCamera camera() {
            return camera;
        }

        @Override
        public void centreOn(double blockX, double blockZ) {
            SeedMapScreen.this.centreOn(blockX, blockZ);
        }

        @Override
        public ResourceKey<Level> dimension() {
            return dimension;
        }

        @Override
        public @Nullable SeedMap map() {
            return map;
        }

        @Override
        public Optional<double[]> playerPosition() {
            LocalPlayer player = minecraft.player;
            return player != null && PlayedDimension.of(player.level()).filter(dimension::equals).isPresent()
                ? Optional.of(new double[] {player.getX(), player.getZ()}) : Optional.empty();
        }

        @Override
        public void relayout() {
            rebuildWidgets();
        }

        @Override
        public Optional<Pins> pins() {
            return SeedSession.pins();
        }

        @Override
        public void show(Pin pin) {
            showPin(pin);
        }

        @Override
        public boolean isCompleted(Feature feature) {
            return SeedMapScreen.isCompleted(feature);
        }

        @Override
        public void toggleCompleted(Feature feature) {
            SeedMapScreen.this.toggleCompleted(feature);
        }

        @Override
        public Predicate<Feature> skippedInSearches() {
            Optional<CompletedFeatures> completed = SeedSession.completed();
            return completed.isPresent() && settings().get().hideCompleted() ? completed.get()::isCompleted : feature -> false;
        }

        @Override
        public BiomePalette palette() {
            return settings().get().palette();
        }

        @Override
        public SettingsStore settings() {
            return SeedMapScreen.settings();
        }

        @Override
        public void newPin(Component name, int x, int z, Optional<Pin.FeatureRef> feature) {
            openNewPin(name, x, z, feature);
        }

        @Override
        public void editPin(Pin pin) {
            openPinEditor(pin);
        }

        @Override
        public void deletePin(Pin pin) {
            deleteWithUndo(pin);
        }

        @Override
        public Optional<double[]> player(ResourceKey<Level> dimension) {
            LocalPlayer player = minecraft.player;
            return player != null && PlayedDimension.of(player.level()).filter(dimension::equals).isPresent()
                ? Optional.of(new double[] {player.getX(), player.getZ()}) : Optional.empty();
        }

        @Override
        public void focus(GuiEventListener widget) {
            // Given once the event that rebuilt the widgets is over: a click on a tool button focuses that button last.
            pendingFocus = widget;
        }

        @Override
        public Set<FeatureKind> shownKinds() {
            Set<FeatureKind> kinds = EnumSet.noneOf(FeatureKind.class);
            shownLayers.all().stream().filter(layer -> layer.isIn(dimension)).forEach(layer -> layer.featureKind().ifPresent(kinds::add));
            return kinds;
        }

        @Override
        public void pinArea(AreaPins.Survey survey) {
            SeedMapScreen.this.pinArea(survey);
        }

        @Override
        public void showGroup(List<Pin> group) {
            SeedMapScreen.this.showGroup(group);
        }

        @Override
        public void deleteGroup(Pin.Group group) {
            deleteGroupWithUndo(group);
        }
    });

    /**
     * An icon drawn last frame, with its screen position, for hovering; {@code target} is what the right-click menu pins
     * (a Feature, the world spawn), none for a Pin, which is {@code pin}.
     */
    private record DrawnIcon(int x, int y, Supplier<List<Component>> tooltip, @Nullable PinTarget target, @Nullable Feature feature,
                             @Nullable Pin pin) {
        DrawnIcon(int x, int y, Supplier<List<Component>> tooltip, Pin pin) {
            this(x, y, tooltip, null, null, pin);
        }

        DrawnIcon(int x, int y, Supplier<List<Component>> tooltip, PinTarget target) {
            this(x, y, tooltip, target, null, null);
        }

        DrawnIcon(int x, int y, Supplier<List<Component>> tooltip, PinTarget target, Feature feature) {
            this(x, y, tooltip, target, feature, null);
        }
    }

    /** What the right-click menu makes a Pin of: its name and the Feature it is. */
    private record PinTarget(Component name, Pin.FeatureRef feature) {
    }

    /** The controls help, drawn over the map while {@link #helpShown}. */
    private final ControlsHelp controlsHelp = new ControlsHelp();
    /** The right-click menu (ticket 34). */
    private final ContextMenu menu = new ContextMenu();
    /** The toast at the bottom of the map: Pin added or deleted (with Undo), coordinates copied. */
    private final MapToast toast = new MapToast();
    /** The dialog naming a new Pin or editing one, while open: the screen then builds only its widgets. */
    private @Nullable PinEditor pinEditor;
    /** The Feature selected by a click on its icon, if any. */
    private @Nullable Feature selected;
    private boolean helpShown;
    /** The "?" and "Me" buttons, while the map is shown. */
    private @Nullable Button helpButton, meButton;
    /** Where the scale bar may go on the bottom row, from {@link #scaleLeft} to {@link #scaleRight}. */
    private int scaleLeft, scaleRight;
    /** The scale bar last drawn, and its left edge, if any. */
    private @Nullable ScaleBar drawnScale;
    private int drawnScaleX;

    /** A widget to give the focus to once the current input event is handled (a picker's filter as its panel opens). */
    private @Nullable GuiEventListener pendingFocus;

    /** The Features drawn last frame, and those of them marked Completed (tests and tooling). */
    private final List<Feature> drawnFeatures = new ArrayList<>();
    private final List<Feature> drawnCompleted = new ArrayList<>();
    private final List<Feature> drawnObserved = new ArrayList<>();

    /** The Pins drawn last frame, hovered before the other icons. */
    private final List<DrawnIcon> drawnPins = new ArrayList<>();
    private final List<String> drawnPinIds = new ArrayList<>();

    private SeedMapScreen(@Nullable SeedMap map, ResourceKey<Level> dimension) {
        super(Component.translatable("screen.chunkbasemod.seed_map"));
        this.map = map;
        this.dimension = dimension;
    }

    /**
     * Opens the Seed Map for the World Seed resolved for the current world, on the player's dimension (the Overworld
     * when it has no map, e.g. a modded dimension), or explains why there is no seed.
     */
    public static SeedMapScreen open(Minecraft minecraft) {
        ResourceKey<Level> dimension = minecraft.player == null ? Level.OVERWORLD
            : PlayedDimension.of(minecraft.player.level()).filter(DIMENSIONS::contains).orElse(Level.OVERWORLD);
        SeedStatus status = SeedSession.status();
        if (!usable(status)) {
            return new SeedMapScreen(null, dimension);
        }
        return new SeedMapScreen(mapFor(status.worldSeed().getAsLong(), dimension), dimension);
    }

    /**
     * The map of {@code dimension} for the World Seed resolved for the current world, the one the Seed Map shows (the
     * {@code pins area} command, ticket 37); none without a usable World Seed or for a dimension without a map.
     */
    public static Optional<SeedMap> mapFor(ResourceKey<Level> dimension) {
        SeedStatus status = SeedSession.status();
        return usable(status) && DIMENSIONS.contains(dimension) ? Optional.of(mapFor(status.worldSeed().getAsLong(), dimension)) : Optional.empty();
    }

    /** The map of {@code dimension} for {@code worldSeed}, reused if already opened (and not failed). */
    private static SeedMap mapFor(long worldSeed, ResourceKey<Level> dimension) {
        if (worldSeed != lastSeed) {
            lastMaps.clear();
            lastSeed = worldSeed;
        }
        SeedMap map = lastMaps.get(dimension);
        if (map == null || map.hasFailed()) {
            map = SeedMap.open(worldSeed, dimension);
            lastMaps.put(dimension, map);
        }
        return map;
    }

    /** A map is drawn for a Confirmed seed, and for a Candidate with a warning; never for a Rejected one. */
    private static boolean usable(SeedStatus status) {
        return status.worldSeed().isPresent()
            && (status.state() == SeedState.CONFIRMED || status.state() == SeedState.CANDIDATE);
    }

    /**
     * Opens the Seed Map interface on its Settings tab, going back to {@code parent} when closed (Mod Menu's
     * configuration button). Works in the title screen too, where there is no map to show.
     */
    public static SeedMapScreen openSettings(Minecraft minecraft, @Nullable Screen parent) {
        SeedMapScreen screen = open(minecraft);
        screen.tab = Tab.SETTINGS;
        screen.parent = parent;
        return screen;
    }

    private static SettingsStore settings() {
        return SeedSession.settings();
    }

    /** The tab shown (for tests and tooling). */
    public Tab tab() {
        return tab;
    }

    /** True if {@code layer} is drawn now (for tests and tooling). */
    public boolean shows(Layer layer) {
        return shownLayers.contains(layer);
    }

    /**
     * Shows or hides {@code layer} on the open map and whenever it opens: changes its default in the settings, saved at
     * once (the sidebar, tests and tooling).
     */
    public void setShown(Layer layer, boolean shown) {
        shownLayers.set(layer, shown);
    }

    /** The map currently shown, if any (for tests and tooling). */
    public @Nullable SeedMap map() {
        return map;
    }

    /** The dimension shown (for tests and tooling). */
    public ResourceKey<Level> dimension() {
        return dimension;
    }

    /**
     * Shows the map of {@code target} (the dimension buttons, tests and tooling). Between the Overworld and the Nether
     * the view moves to the linked place (coordinates divided or multiplied by 8) and the marked point to its portal
     * counterpart; otherwise the view keeps its coordinates and the marked point is dropped.
     */
    public void showDimension(ResourceKey<Level> target) {
        if (target.equals(dimension) || !DIMENSIONS.contains(target)) {
            return;
        }
        if (map != null) {
            // Drops the old map's queued work.
            map.retainOnly(List.of());
            map.features(List.of(), Set.of());
            map.slimeChunks(List.of());
            map = mapFor(map.worldSeed(), target);
        }
        double scale = Level.OVERWORLD.equals(dimension) && Level.NETHER.equals(target) ? 1.0 / PortalLink.NETHER_SCALE
            : Level.NETHER.equals(dimension) && Level.OVERWORLD.equals(target) ? PortalLink.NETHER_SCALE : 1;
        if (camera != null) {
            camera = new MapCamera(camera.centreX() * scale, camera.centreZ() * scale, camera.blocksPerPixel());
        }
        int[] point = markedPoint;
        markedPoint = point == null ? null : PortalLink.from(dimension, point[0], point[1])
            .filter(link -> link.dimension().equals(target))
            .map(link -> new int[] {link.blockX(), link.blockZ()})
            .orElse(null);
        dimension = target;
        selected = null;
        menu.close();
        toolbar.dimensionChanged();
        featureView = null;
        slimeChunkView = null;
        drawnIcons.clear();
        textures.close();
        if (widgetsBuilt) {
            rebuildWidgets();
        }
    }

    /** Centres the view on a block, keeping the zoom (tests and tooling). */
    public void centreOn(double blockX, double blockZ) {
        camera = new MapCamera(blockX, blockZ, camera != null ? camera.blocksPerPixel() : settings().get().zoom());
    }

    /** The point clicked on the map, {x, z} in the dimension shown, or null (tests and tooling). */
    public int @Nullable [] markedPoint() {
        return markedPoint == null ? null : markedPoint.clone();
    }

    /**
     * Every line of information the map gives besides the tooltip: the status panel's, folded or not, then the open
     * tool's result written next to it (tests and tooling; {@link #statusPanelLines()} for what the panel shows now).
     */
    public List<String> statusLines() {
        if (map == null) {
            return List.of();
        }
        List<String> lines = new ArrayList<>(statusEntries().stream().map(line -> line.text().text().getString()).toList());
        lines.addAll(toolResultLines());
        return lines;
    }

    /** The Features of the last frame and how far their computation is, if any were asked for (tests and tooling). */
    public SeedMap.@Nullable FeatureView featureView() {
        return featureView;
    }

    /** Biome tiles of the last frame still drawn as pending, {pending, all}; zeros without biome Layer (tests and tooling). */
    public int[] pendingTiles() {
        return new int[] {pendingTiles, drawnTiles};
    }

    /** The slime chunks of the last frame, if the Layer is shown and the zoom close enough (tests and tooling). */
    public SeedMap.@Nullable SlimeChunkView slimeChunkView() {
        return slimeChunkView;
    }

    /**
     * Top edge of the controls at the bottom left (dimension buttons, tools and the open tool's panel) in GUI pixels, or
     * the screen height without them (tests and tooling).
     */
    public int bottomControlsTop() {
        return tab == Tab.MAP && map != null ? Math.min(height - DIMENSION_BUTTON_HEIGHT - 4, toolbar.top() - 2) : height;
    }

    /** The block at the centre of the view, {x, z} (tests and tooling). */
    public double[] centre() {
        return camera == null ? new double[] {0, 0} : new double[] {camera.centreX(), camera.centreZ()};
    }

    /** The measurement on the map, once both points are clicked (tests and tooling). */
    public Optional<MeasureTool.Measurement> measurement() {
        return toolbar.measureTool().measurement();
    }

    /** The biomes highlighted in the dimension shown (tests and tooling). */
    public Set<ResourceKey<Biome>> highlightedBiomes() {
        return toolbar.highlighted();
    }

    /** The Feature Kinds checked in the Nearest tool for the dimension shown (tests and tooling). */
    public Set<FeatureKind> nearestKinds() {
        return toolbar.checkedKinds();
    }

    /** The last nearest biome search, once finished (tests and tooling). */
    public Optional<NearestBiome> nearestBiome() {
        return toolbar.biomeResult().map(MapToolbar.BiomeResult::found);
    }

    /** True while a nearest biome search runs (tests and tooling). */
    public boolean searchingBiome() {
        return toolbar.searchingBiome();
    }

    /** The row of {@code biome} in the open Biome tool's list, {x, y, width, height} in GUI pixels, if in view (tests). */
    public int @Nullable [] biomeRow(ResourceKey<Biome> biome) {
        return toolbar.biomeRow(biome);
    }

    /** The row of {@code kind} in the open Nearest tool's list, if in view (tests and tooling). */
    public int @Nullable [] featureKindRow(FeatureKind kind) {
        return toolbar.kindRow(kind);
    }

    /** The ids of the rows the open tool's list shows with its filter (tests and tooling). */
    public List<String> pickerRows() {
        return toolbar.pickerRows();
    }

    /** True if the open tool's filter field has the keyboard focus (tests and tooling). */
    public boolean pickerFilterFocused() {
        return toolbar.pickerFilterFocused();
    }

    /** The biome drawn under GUI pixel ({@code x}, {@code y}) of the map, once its tile is ready (tests and tooling). */
    public Optional<ResourceKey<Biome>> biomeUnder(double x, double y) {
        if (map == null || camera == null || !map.isReady()) {
            return Optional.empty();
        }
        int sampleStep = sampleStep();
        int blockX = (int) Math.floor(camera.blockX(x, width)), blockZ = (int) Math.floor(camera.blockZ(y, height));
        TileKey key = TileKey.containing(blockX, blockZ, sampleStep);
        return map.tile(key).map(tile -> tile.biomeAt(Math.floorDiv(blockX - key.minBlockX(), sampleStep),
            Math.floorDiv(blockZ - key.minBlockZ(), sampleStep)));
    }

    /** The last nearest Feature search, once finished (tests and tooling). */
    public Optional<NearestFeature> nearestFeature() {
        return toolbar.nearest().map(MapToolbar.NearestResult::nearest);
    }

    /** True while a nearest Feature search runs (tests and tooling). */
    public boolean searchingNearest() {
        return toolbar.searching();
    }

    /** The ids of the Pins drawn last frame (tests and tooling). */
    public List<String> drawnPins() {
        return List.copyOf(drawnPinIds);
    }

    /** The Features whose icons were drawn last frame (tests and tooling). */
    public List<Feature> drawnFeatures() {
        return List.copyOf(drawnFeatures);
    }

    /** The Features drawn last frame as Observed, with the eye badge (tests and tooling). */
    public List<Feature> drawnObservedFeatures() {
        return List.copyOf(drawnObserved);
    }

    /** The Features drawn last frame as Completed, dimmed with a tick (tests and tooling). */
    public List<Feature> drawnCompletedFeatures() {
        return List.copyOf(drawnCompleted);
    }

    /** The ids of the right-click menu's entries, if it is open (tests and tooling). */
    public List<String> menuEntries() {
        return menu.entries().stream().map(ContextMenu.Entry::id).toList();
    }

    /** The texts of the right-click menu's entries, if it is open (tests and tooling). */
    public List<String> menuLabels() {
        return menu.entries().stream().map(entry -> entry.label().getString()).toList();
    }

    /** The screen rectangle {x, y, width, height} of the menu's entry {@code id}, if shown (tests and tooling). */
    public int @Nullable [] menuEntryBounds(String id) {
        return menu.entryBounds(id);
    }

    /** The right-click menu as drawn, {x, y, width, height}, or null when closed (tests and tooling). */
    public int @Nullable [] menuBounds() {
        return menu.bounds();
    }

    /** True while the dialog naming or editing a Pin is open (tests and tooling). */
    public boolean pinEditorOpen() {
        return pinEditor != null;
    }

    /** The Pin dialog's bounds {x, y, width, height}, while open (tests and tooling). */
    public int @Nullable [] pinEditorBounds() {
        return pinEditor == null ? null : pinEditor.bounds();
    }

    /** The Pin dialog's name field, while open (tests and tooling). */
    public Optional<EditBox> pinEditorField() {
        return pinEditor == null ? Optional.empty() : pinEditor.field();
    }

    /** The Pin dialog's colour swatches, in the order of {@link Pin#COLOURS}, while open (tests and tooling). */
    public List<Button> pinEditorSwatches() {
        return pinEditor == null ? List.of() : pinEditor.swatches();
    }

    /** The colour chosen in the Pin dialog, while open (tests and tooling). */
    public OptionalInt pinEditorColour() {
        return pinEditor == null ? OptionalInt.empty() : OptionalInt.of(pinEditor.colour());
    }

    /** True while the Forget button of the Settings tab waits for its second click (tests and tooling). */
    public boolean forgetAsksConfirmation() {
        return seedEntry.forgetAsksConfirmation();
    }

    /** The toast's text, while it shows (tests and tooling). */
    public Optional<String> toastText() {
        return toast.text();
    }

    /** The toast's action button as last drawn, {x, y, width, height}, if any (tests and tooling). */
    public int @Nullable [] toastActionBounds() {
        return toast.actionBounds();
    }

    /** The Pins panel's backing, {x, y, width, height}, while it is open (tests and tooling). */
    public int @Nullable [] pinsPanelBacking() {
        return toolbar.pinsPanelBacking();
    }

    /** The Pins panel's empty message as wrapped, while it is open (tests and tooling). */
    public List<String> pinsPanelEmptyMessage() {
        return toolbar.pinsPanelEmptyMessage();
    }

    /** Opens the Pins panel, or closes the open tool with false (tests and tooling). */
    public void showPinsPanel(boolean shown) {
        toolbar.open(shown ? MapToolbar.Tool.PINS : null);
    }

    /** Opens "Pin an area", or closes the open tool with false (tests and tooling). */
    public void showAreaTool(boolean shown) {
        toolbar.open(shown ? MapToolbar.Tool.AREA : null);
    }

    /** True while "Pin an area" is open (tests and tooling). */
    public boolean areaToolOpen() {
        return toolbar.drawsArea();
    }

    /** The area of "Pin an area", drawn or typed, if any (tests and tooling). */
    public Optional<BlockArea> pinArea() {
        return toolbar.areaTool().area();
    }

    /** The Feature Kinds checked in "Pin an area" (tests and tooling). */
    public Set<FeatureKind> areaKinds() {
        return toolbar.areaTool().kinds();
    }

    /** Checks exactly {@code kinds} in "Pin an area" (tests and tooling). */
    public void setAreaKinds(Set<FeatureKind> kinds) {
        toolbar.areaTool().setKinds(kinds);
    }

    /** The finished survey of the area and kinds of "Pin an area", if any (tests and tooling). */
    public Optional<AreaPins.Survey> areaSurvey() {
        return toolbar.areaTool().current();
    }

    /** The confirm button of "Pin an area", if built (tests and tooling). */
    public Optional<Button> areaConfirmButton() {
        return Optional.ofNullable(toolbar.areaTool().confirmButton());
    }

    /** The label over the area as last drawn, {x, y, width, height}, or null (tests and tooling). */
    public int @Nullable [] areaLabelBounds() {
        return toolbar.areaTool().labelBounds();
    }

    /** Where block ({@code x}, {@code z}) is drawn, in GUI pixels, {x, y} (tests and tooling). */
    public double[] guiPosition(double x, double z) {
        return new double[] {camera.screenX(x, width), camera.screenY(z, height)};
    }

    /** The block under GUI pixel ({@code x}, {@code y}) of the map, {x, z} (tests and tooling). */
    public double[] blockAt(double x, double y) {
        return new double[] {camera.blockX(x, width), camera.blockZ(y, height)};
    }

    /** The screen position of a block of the dimension shown, in GUI pixels (tests and tooling). */
    public double[] screenPosition(double blockX, double blockZ) {
        return new double[] {camera.screenX(blockX, width), camera.screenY(blockZ, height)};
    }

    /** Left edge of the Layer sidebar in GUI pixels, or the screen width when it is folded (tests and tooling). */
    public int sidebarLeft() {
        return tab == Tab.MAP && map != null ? sidebar.left() : width;
    }

    /** The rows of the Layer sidebar as drawn now, empty when it is folded or not shown (tests and tooling). */
    public List<LayerRow> layerRows() {
        return tab == Tab.MAP && map != null ? sidebar.rows() : List.of();
    }

    /** True if the rows of the Layer sidebar do not all fit and it scrolls (tests and tooling). */
    public boolean layerSidebarScrolls() {
        return tab == Tab.MAP && map != null && sidebar.scrolls();
    }

    @Override
    public void tick() {
        toolbar.tick();
        seedEntry.tick();
        // The language changed: the Layer names have new widths.
        if (tab == Tab.MAP && map != null && sidebar.needsLayout()) {
            rebuildWidgets();
        }
        // The seed changed while the screen was open (typed, forgotten, rejected): show the right map or message.
        SeedStatus status = SeedSession.status();
        boolean shown = map != null;
        if (usable(status) != shown || shown && status.worldSeed().getAsLong() != map.worldSeed()) {
            SeedMapScreen next = open(minecraft);
            next.showDimension(dimension);
            next.markedPoint = markedPoint;
            next.camera = camera;
            next.tab = tab;
            next.parent = parent;
            seedEntry.statusChanged();
            next.seedEntry = seedEntry;
            VersionedScreens.set(minecraft, next);
            return;
        }
        // Same seed, new status (verified, forgotten...): the World Seed rows and the entry's message follow.
        if (!sameSeedStatus(status, builtStatus) && widgetsBuilt) {
            seedEntry.statusChanged();
            rebuildWidgets();
        }
    }

    private static boolean sameSeedStatus(SeedStatus a, SeedStatus b) {
        return a.state() == b.state() && a.worldSeed().equals(b.worldSeed()) && a.source().equals(b.source())
            && a.reason().equals(b.reason());
    }

    /** The seed entry's text field shown now, if any (tests and tooling). */
    public Optional<EditBox> seedField() {
        return children().stream().filter(seedEntry::isField).map(EditBox.class::cast).findFirst();
    }

    /** The seed cracker's "Start the seed cracker" / "Stop" button shown now, if any (tests and tooling). */
    public Optional<Button> crackStartStopButton() {
        return crackPanelBuilt ? crackPanel.startStopButton() : Optional.empty();
    }

    /** The seed cracker's "Crack the seed" / "Cancel" button shown now, if any (tests and tooling). */
    public Optional<Button> crackComputeButton() {
        return crackPanelBuilt ? crackPanel.computeCancelButton() : Optional.empty();
    }

    /** The seed cracker's "Undo" under what was set aside, if shown (ticket 39, tests and tooling). */
    public Optional<Button> crackUndoButton() {
        return crackPanelBuilt ? crackPanel.undoButton() : Optional.empty();
    }

    /** The seed cracker's "Keep only this world's structures", if shown (ticket 39, tests and tooling). */
    public Optional<Button> crackKeepThisWorldButton() {
        return crackPanelBuilt ? crackPanel.keepThisWorldButton() : Optional.empty();
    }

    /** The seed cracker's "Clear all", if shown (ticket 39, tests and tooling). */
    public Optional<Button> crackClearAllButton() {
        return crackPanelBuilt ? crackPanel.clearAllButton() : Optional.empty();
    }

    /** The message of the last seed typed or forgotten in the screen, until the seed status changes (tests and tooling). */
    public Optional<String> seedEntryMessage() {
        return seedEntry.feedback().map(outcome -> outcome.message().getString());
    }

    @Override
    protected void init() {
        widgetsBuilt = true;
        builtStatus = SeedSession.status();
        helpButton = null;
        meButton = null;
        noSeedField = null;
        noSeedButton = null;
        crackPanelBuilt = false;
        if (camera == null) {
            LocalPlayer player = minecraft.player;
            // Centred on the player, at the zoom the map was last left at (ticket 36).
            double zoom = settings().get().zoom();
            camera = player != null ? new MapCamera(player.getX(), player.getZ(), zoom) : new MapCamera(0, 0, zoom);
        }
        if (pinEditor != null && tab == Tab.MAP && map != null) {
            // Modal: only the dialog's widgets, over the dimmed map.
            EditBox field = pinEditor.init(font, 0, 0, width, height, this::addRenderableWidget);
            setFocused(field);
            pendingFocus = field;
            return;
        }
        pinEditor = null;
        addRenderableWidget(tabButton(Tab.MAP, "screen.chunkbasemod.tab.map", width - 2 * TAB_WIDTH - 6));
        addRenderableWidget(tabButton(Tab.SETTINGS, "screen.chunkbasemod.tab.settings", width - TAB_WIDTH - 2));
        if (tab == Tab.SETTINGS) {
            settingsTab.init(new SettingsTab.Context(minecraft, settings(), this, seedEntry, this::settingsDone), width, height, 26,
                this::addRenderableWidget);
        } else if (map != null) {
            sidebar.init(minecraft, sidebarTarget, Layer.in(dimension), Layer.featureKindsIn(dimension), width, height, this::addRenderableWidget, this::rebuildWidgets);
            helpButton = addRenderableWidget(Button.builder(Component.literal("?"), pressed -> showControlsHelp(!helpShown))
                .tooltip(Tooltip.create(Component.translatable("screen.chunkbasemod.help.tooltip")))
                .bounds(width - 2 * TAB_WIDTH - 6 - HELP_BUTTON - 4, 2, HELP_BUTTON, SettingsTab.ROW_HEIGHT)
                .build());
            Component me = Component.translatable("screen.chunkbasemod.me");
            int meWidth = font.width(me) + 12;
            meButton = addRenderableWidget(Button.builder(me, pressed -> centreOnPlayer())
                .tooltip(Tooltip.create(Component.translatable("screen.chunkbasemod.me.tooltip")))
                .bounds(sidebar.left() - 4 - meWidth, height - DIMENSION_BUTTON_HEIGHT - 2, meWidth, DIMENSION_BUTTON_HEIGHT)
                .build());
            meButton.active = playerDimension().isPresent();
            int x = 2;
            for (ResourceKey<Level> target : DIMENSIONS) {
                Component name = dimensionName(target);
                Button button = Button.builder(target.equals(dimension) ? selectedLabel(name) : name, pressed -> showDimension(target))
                    .tooltip(Tooltip.create(Component.translatable("screen.chunkbasemod.dimension.tooltip."
                        + target.identifier().getPath())))
                    .bounds(x, height - DIMENSION_BUTTON_HEIGHT - 2, font.width(name) + 12, DIMENSION_BUTTON_HEIGHT)
                    .build();
                // The dimension shown looks selected, like the current tab and the open tool (ticket 35, F17).
                addRenderableWidget(button);
                x += button.getWidth() + 2;
            }
            int rowEnd = toolbar.init(font, x + 6, height - DIMENSION_BUTTON_HEIGHT - 2, meButton.getX() - 4 - SCALE_ROOM, sidebar.left() - 4,
                width, height, this::addRenderableWidget);
            scaleLeft = rowEnd + 6;
            scaleRight = meButton.getX() - 6;
            // The first opening of the map shows how to use it, once.
            if (!settings().get().controlsHelpSeen()) {
                helpShown = true;
                settings().update(s -> s.withControlsHelpSeen(true));
            }
        } else if (ManualSeed.available()) {
            // "World Seed unknown": the field and its button, centred; drawNoSeed puts them under the text.
            int buttonWidth = Math.max(60, font.width(Component.translatable("screen.chunkbasemod.seed_entry.use")) + 16);
            int fieldWidth = Math.min(200, width - buttonWidth - 24);
            int left = (width - fieldWidth - 4 - buttonWidth) / 2;
            noSeedField = addRenderableWidget(seedEntry.field(font, left, height / 2, fieldWidth, NO_SEED_ROW));
            noSeedButton = seedEntry.submitButton("screen.chunkbasemod.seed_entry.use");
            noSeedButton.setRectangle(buttonWidth, NO_SEED_ROW, left + fieldWidth + 4, height / 2);
            addRenderableWidget(noSeedButton);
            if (CrackPanel.available()) {
                crackPanel.init(font, this::addRenderableWidget);
                crackPanelBuilt = true;
            }
        }
    }

    private static Component dimensionName(ResourceKey<Level> dimension) {
        return Component.translatable("chunkbasemod.dimension." + dimension.identifier().getPath());
    }

    private Button tabButton(Tab target, String key, int x) {
        // The current tab looks selected (yellow, underlined, as the open tool), not greyed out as if it could not be
        // used (ticket 35, review item F17); clicking it does nothing.
        Component label = Component.translatable(key);
        return Button.builder(tab == target ? selectedLabel(label) : label, pressed -> showTab(target))
            .bounds(x, 2, TAB_WIDTH, SettingsTab.ROW_HEIGHT)
            .build();
    }

    /** The label of the selected tab, dimension or tool: yellow and underlined. */
    static Component selectedLabel(Component label) {
        return label.copy().withStyle(ChatFormatting.YELLOW, ChatFormatting.UNDERLINE);
    }

    /** True if {@code label} is drawn as selected (tests and tooling). */
    public static boolean looksSelected(Component label) {
        return label.getStyle().isUnderlined() && net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.YELLOW)
            .equals(label.getStyle().getColor());
    }

    /**
     * The Settings tab's "Done" (ticket 35, review item F13): back to the map, or, opened from Mod Menu, back to its
     * list.
     */
    private void settingsDone() {
        if (parent != null) {
            onClose();
        } else {
            showTab(Tab.MAP);
        }
    }

    /** The Settings tab's "Done" button, while the tab is shown (tests and tooling). */
    public Optional<Button> settingsDoneButton() {
        return tab == Tab.SETTINGS ? settingsTab.doneButton() : Optional.empty();
    }

    /** Every section title and heading of the Settings tab, in order (tests and tooling). */
    public List<String> settingsHeadings() {
        return tab == Tab.SETTINGS ? settingsTab.headings() : List.of();
    }

    /** True if the Settings tab's rows do not all fit and it scrolls (tests and tooling). */
    public boolean settingsScroll() {
        return tab == Tab.SETTINGS && settingsTab.scrolls();
    }

    /** Switches to {@code target} (for the tab buttons, tests and tooling). */
    public void showTab(Tab target) {
        if (tab != target) {
            tab = target;
            rebuildWidgets();
        }
    }

    @Override
    public void onClose() {
        if (parent != null) {
            VersionedScreens.set(minecraft, parent);
        } else {
            super.onClose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        toolbar.commitPinNames();
        if (camera != null && map != null) {
            // The zoom is remembered when the screen goes, not at each wheel step (ticket 36).
            double zoom = camera.blocksPerPixel();
            settings().update(s -> s.withZoom(zoom));
        }
        textures.close();
        if (map != null) {
            // Nothing is on screen any more: the map may evict the view's tiles and drops its queued work.
            map.retainOnly(List.of());
            map.features(List.of(), Set.of());
            map.slimeChunks(List.of());
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, BACKGROUND);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        applyPendingFocus();
        boolean mapTab = tab == Tab.MAP;
        if (map == null) {
            if (mapTab) {
                drawNoSeed(graphics);
                if (crackPanelBuilt) {
                    crackPanel.tooltip(graphics, font, mouseX, mouseY);
                }
            }
        } else if (map.hasFailed()) {
            graphics.centeredText(font, Component.translatable("screen.chunkbasemod.failed"), width / 2, height / 2 - 4, TEXT);
        } else if (!map.isReady()) {
            graphics.centeredText(font, Component.translatable("screen.chunkbasemod.preparing"), width / 2, height / 2 - 4, TEXT_DIM);
        } else {
            int sampleStep = sampleStep();
            if (shownLayers.contains(Layer.BIOMES)) {
                drawTiles(graphics, sampleStep);
            } else {
                map.retainOnly(List.of());
            }
            drawSlimeChunks(graphics);
            drawFeatures(graphics);
            drawWorldSpawn(graphics);
            drawPins(graphics);
            drawSelected(graphics);
            drawMarkedPoint(graphics);
            drawPlayer(graphics);
            if (mapTab && pinEditor != null) {
                drawHud(graphics, -1, -1);
                pinEditor.extractBackground(graphics, font, width, height);
            } else if (mapTab) {
                toolbar.extract(graphics, font, width, height, mouseX, mouseY);
                drawHud(graphics, mouseX, mouseY);
                drawScaleBar(graphics);
                sidebar.extract(graphics);
                // No map tooltip over the sidebar or over a widget (the tools' panels lie on the map), the help, the
                // menu or the toast; none while an area is drawn (it would hide the area and its count).
                boolean drawingArea = panning && dragged && toolbar.drawsArea();
                if (!drawingArea && !sidebar.contains(mouseX, mouseY) && !toolbar.overPanel(mouseX, mouseY) && !helpShown && !menu.isOpen()
                    && !overStatus(mouseX, mouseY)
                    && !toast.contains(mouseX, mouseY) && children().stream().noneMatch(widget -> widget.isMouseOver(mouseX, mouseY))) {
                    hoverTooltip(graphics, mouseX, mouseY, sampleStep);
                }
            }
        }
        if (!mapTab) {
            settingsTab.extract(graphics, font);
        }
        // Widgets (tab buttons, sidebar, settings) on top of the map.
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        boolean mapShown = mapTab && map != null && map.isReady();
        if (mapShown && pinEditor != null) {
            pinEditor.extractSwatches(graphics);
            return;
        }
        if (mapShown) {
            sidebar.extractScrollbar(graphics);
            toolbar.extractOverWidgets(graphics);
            toast.extract(graphics, font, 0, sidebarLeft(), bottomControlsTop() - 2, mouseX, mouseY);
        } else {
            menu.close();
        }
        if (mapTab && map != null && helpShown) {
            controlsHelp.extract(graphics, font, controlsHelpRows(), 0, 26, sidebarLeft(), bottomControlsTop(), height - 2);
        } else {
            controlsHelp.hidden();
        }
        if (mapShown) {
            menu.extract(graphics, font, mouseX, mouseY);
        }
    }

    private List<ControlsHelp.Row> controlsHelpRows() {
        Component key = ChunkBaseModClient.openSeedMapKeyName().orElse(Component.literal("-"));
        return ControlsHelp.rows(minecraft, key);
    }

    /**
     * The scale bar: a round length in blocks, as long as the room on the bottom row allows (at most 100 GUI pixels),
     * right-aligned against the "Me" button, its length written above it. Nothing when the row has no room.
     */
    private void drawScaleBar(GuiGraphicsExtractor graphics) {
        drawnScale = null;
        if (camera == null || meButton == null) {
            return;
        }
        Optional<ScaleBar> bar = ScaleBar.fitting(camera.blocksPerPixel(), Math.min(100, scaleRight - scaleLeft));
        if (bar.isEmpty()) {
            return;
        }
        Component label = Component.translatable("chunkbasemod.tool.measure.length", bar.get().blocks());
        int labelWidth = font.width(label);
        int barWidth = bar.get().pixels();
        if (Math.max(barWidth, labelWidth) > scaleRight - scaleLeft) {
            return;
        }
        int right = scaleRight;
        int left = right - barWidth;
        int y = height - 5;
        graphics.fill(left - 1, y - 3, right + 1, y + 2, 0xA0000000);
        graphics.fill(left, y, right, y + 1, TEXT);
        graphics.fill(left, y - 2, left + 1, y + 1, TEXT);
        graphics.fill(right - 1, y - 2, right, y + 1, TEXT);
        int labelX = Math.min(right - labelWidth, left + (barWidth - labelWidth) / 2);
        graphics.fill(labelX - 2, y - 13, labelX + labelWidth + 1, y - 3, 0xA0000000);
        graphics.text(font, label, labelX, y - 12, TEXT);
        drawnScale = bar.get();
        drawnScaleX = left;
    }

    /** The scale bar drawn last frame: its length in blocks and in GUI pixels, if one fitted (tests and tooling). */
    public Optional<int[]> scaleBar() {
        return Optional.ofNullable(drawnScale).map(bar -> new int[] {bar.blocks(), bar.pixels(), drawnScaleX, height - 5});
    }

    /** True while the controls help is shown over the map (tests and tooling). */
    public boolean controlsHelpShown() {
        return helpShown;
    }

    /** The controls help as last drawn, {x, y, width, height}, or null when hidden (tests and tooling). */
    public int @Nullable [] controlsHelpBounds() {
        return controlsHelp.bounds();
    }

    /** The lines of the controls help, gesture then action (tests and tooling). */
    public List<String> controlsHelpLines() {
        return controlsHelpRows().stream().map(row -> row.gesture().getString() + " | " + row.action().getString()).toList();
    }

    /** Shows or hides the controls help (the "?" button, the H key, tests and tooling). */
    public void showControlsHelp(boolean shown) {
        helpShown = shown;
    }

    /** The "Me" button, while the map is shown (tests and tooling). */
    public Optional<Button> meButton() {
        return Optional.ofNullable(meButton);
    }

    /** The "?" button, while the map is shown (tests and tooling). */
    public Optional<Button> helpButton() {
        return Optional.ofNullable(helpButton);
    }

    /** The player's dimension, if the Seed Map has one for it. */
    private Optional<ResourceKey<Level>> playerDimension() {
        LocalPlayer player = minecraft.player;
        return player == null ? Optional.empty() : PlayedDimension.of(player.level()).filter(DIMENSIONS::contains);
    }

    /**
     * Centres the map on the player, keeping the zoom; shows the player's dimension first if another one is shown (the
     * "Me" button, the C key, tests and tooling).
     */
    public void centreOnPlayer() {
        Optional<ResourceKey<Level>> playerDimension = playerDimension();
        if (playerDimension.isEmpty()) {
            return;
        }
        if (!playerDimension.get().equals(dimension)) {
            showDimension(playerDimension.get());
        }
        LocalPlayer player = minecraft.player;
        centreOn(player.getX(), player.getZ());
    }

    /**
     * Draws the icons of the shown Feature Kinds over the whole view, as the Seed Map has them (estimated ones faded
     * until checked). Which kinds: {@link FeatureBudget} (ticket 35, review item F5): those far enough apart at this
     * zoom, sparsest first, as many as a frame's work allows over every region of the view, then as many as a frame's
     * icons allow; the others are "too dense at this zoom" in the sidebar. A kind is drawn whole or not at all. Asks for
     * nothing when no Feature Layer is drawn, which also drops queued work.
     */
    private void drawFeatures(GuiGraphicsExtractor graphics) {
        long start = System.nanoTime();
        try {
            drawFeaturesTimed(graphics);
        } finally {
            featureNanos[timedFrames++ % TIMED_FRAMES] = System.nanoTime() - start;
        }
    }

    private void drawFeaturesTimed(GuiGraphicsExtractor graphics) {
        drawnIcons.clear();
        drawnFeatures.clear();
        drawnCompleted.clear();
        drawnObserved.clear();
        tooDenseKinds.clear();
        double blocksPerPixel = camera.blocksPerPixel();
        Set<FeatureKind> shown = EnumSet.noneOf(FeatureKind.class);
        for (Layer layer : shownLayers.all()) {
            if (layer.isIn(dimension)) {
                layer.featureKind().ifPresent(shown::add);
            }
        }
        // A margin of half an icon, so icons of Features just off screen still show their visible half.
        double margin = FEATURE_ICON / 2.0 * blocksPerPixel;
        // Regions are listed only for the kinds drawn: far out there are millions of them (ticket 41).
        FeatureBudget.View view = FeatureBudget.view(shown, blocksPerPixel, camera.blockX(0, width) - margin,
            camera.blockZ(0, height) - margin, camera.blockX(width, width) + margin, camera.blockZ(height, height) + margin);
        List<FeatureRegion> regions = view.regions();
        FeatureBudget.Choice choice = view.choice();
        tooDenseKinds.addAll(choice.tooDense());
        askedKinds = choice.asked();
        if (askedKinds.isEmpty()) {
            map.features(List.of(), Set.of());
            featureView = null;
            askedPairs = 0;
            return;
        }
        askedPairs = askedKinds.size() * regions.size();
        featureView = map.features(regions, EnumSet.copyOf(askedKinds));
        boolean hideCompleted = settings().get().hideCompleted();
        Map<FeatureKind, Integer> counts = new HashMap<>();
        for (Feature feature : featureView.features()) {
            counts.merge(feature.kind(), 1, Integer::sum);
        }
        Set<FeatureKind> drawable = FeatureBudget.drawn(askedKinds, counts, MAX_FEATURE_ICONS);
        askedKinds.stream().filter(kind -> !drawable.contains(kind)).forEach(tooDenseKinds::add);
        int half = FEATURE_ICON / 2;
        for (Feature feature : featureView.features()) {
            if (!drawable.contains(feature.kind())) {
                continue;
            }
            boolean completed = isCompleted(feature);
            if (completed && hideCompleted) {
                continue;
            }
            int x = (int) Math.round(camera.screenX(feature.blockX() + 0.5, width));
            int y = (int) Math.round(camera.screenY(feature.blockZ() + 0.5, height));
            if (x < -half || y < -half || x > width + half || y > height + half || tab == Tab.MAP && sidebar.contains(x, y)) {
                continue;
            }
            int tint = completed ? COMPLETED_TINT : feature.checked() ? 0xFFFFFFFF : ESTIMATED_TINT;
            FeatureIcons.draw(graphics, feature.kind(), x - half, y - half, FEATURE_ICON, tint);
            if (completed) {
                drawCompletedBadge(graphics, x + half - 6, y + half - 6);
                drawnCompleted.add(feature);
            }
            if (isObserved(feature)) {
                drawObservedBadge(graphics, x + half - 6, y - half - 2);
                drawnObserved.add(feature);
            }
            drawnFeatures.add(feature);
            drawnIcons.add(new DrawnIcon(x, y, () -> featureTooltip(feature),
                new PinTarget(kindName(feature.kind()), new Pin.FeatureRef(feature.kind().id(), feature.blockX(), feature.blockZ())), feature));
        }
    }

    /** The Feature Kinds asked for last frame, sparsest first (tests and tooling). */
    public List<FeatureKind> askedFeatureKinds() {
        return askedKinds;
    }

    /** The Feature Kinds shown in the sidebar but not drawn last frame: too dense at this zoom (tests and tooling). */
    public Set<FeatureKind> tooDenseFeatureKinds() {
        return Set.copyOf(tooDenseKinds);
    }

    /** The (Feature Kind, region) pairs asked for last frame (tests and tooling). */
    public int askedFeaturePairs() {
        return askedPairs;
    }

    /**
     * The time spent asking for and drawing the Features per frame over the last frames, {average, worst}, in
     * milliseconds (tests and measurements).
     */
    public double[] featureFrameMillis() {
        int frames = Math.min(timedFrames, TIMED_FRAMES);
        long total = 0, worst = 0;
        for (int i = 0; i < frames; i++) {
            total += featureNanos[i];
            worst = Math.max(worst, featureNanos[i]);
        }
        return frames == 0 ? new double[] {0, 0} : new double[] {total / 1e6 / frames, worst / 1e6};
    }

    /** An 8 × 8 green badge with a white tick, top left at ({@code x}, {@code y}): the Feature is Completed. */
    private static void drawCompletedBadge(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.fill(x, y, x + 8, y + 8, 0xFF000000);
        graphics.fill(x + 1, y + 1, x + 7, y + 7, COMPLETED_BADGE);
        graphics.fill(x + 2, y + 4, x + 3, y + 5, 0xFFFFFFFF);
        graphics.fill(x + 3, y + 5, x + 4, y + 6, 0xFFFFFFFF);
        graphics.fill(x + 4, y + 4, x + 5, y + 5, 0xFFFFFFFF);
        graphics.fill(x + 5, y + 3, x + 6, y + 4, 0xFFFFFFFF);
        graphics.fill(x + 6, y + 2, x + 7, y + 3, 0xFFFFFFFF);
    }

    /**
     * An 8 × 8 blue badge with a white eye and a dark pupil, top left at ({@code x}, {@code y}): the Feature was seen
     * in game (Observed).
     */
    private static void drawObservedBadge(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.fill(x, y, x + 8, y + 8, 0xFF000000);
        graphics.fill(x + 1, y + 1, x + 7, y + 7, OBSERVED_BADGE);
        graphics.fill(x + 2, y + 3, x + 6, y + 5, 0xFFFFFFFF);
        graphics.fill(x + 3, y + 2, x + 5, y + 6, 0xFFFFFFFF);
        graphics.fill(x + 3, y + 3, x + 5, y + 5, 0xFF102030);
    }

    /** True if the player saw {@code feature} in game in the world being played. */
    private static boolean isObserved(Feature feature) {
        return SeedSession.observed().map(observed -> observed.isObserved(feature)).orElse(false);
    }

    /** True if the player marked {@code feature} Completed in the world being played. */
    private static boolean isCompleted(Feature feature) {
        return SeedSession.completed().map(completed -> completed.isCompleted(feature)).orElse(false);
    }

    /**
     * Marks {@code feature} Completed, or unmarks it if it is, saved in the Seed Profile at once, and tells it in chat
     * (Shift + right-click on its icon, the Nearest panel's button, tests and tooling).
     */
    public void toggleCompleted(Feature feature) {
        Optional<CompletedFeatures> completed = SeedSession.completed();
        if (completed.isEmpty()) {
            return;
        }
        boolean done = !completed.get().isCompleted(feature);
        completed.get().setCompleted(feature, done);
        LocalPlayer player = minecraft.player;
        if (player != null) {
            player.sendSystemMessage(Component.translatable("chunkbasemod.announce", Component.translatable(
                done ? "chunkbasemod.completed.marked" : "chunkbasemod.completed.unmarked", kindName(feature.kind()), feature.blockX(), feature.blockZ())));
        }
        if (toolbar.openTool() == MapToolbar.Tool.NEAREST) {
            rebuildWidgets();
        }
    }

    /**
     * Tints the slime chunks of the view, once zoomed in to {@link #MAX_SLIME_BLOCKS_PER_PIXEL} or closer. They are
     * computed per region in the background; asks for nothing when the Layer is hidden or the zoom too far, which
     * also drops queued work.
     */
    private void drawSlimeChunks(GuiGraphicsExtractor graphics) {
        if (!shownLayers.contains(Layer.SLIME_CHUNKS) || !Layer.SLIME_CHUNKS.isIn(dimension) || camera.blocksPerPixel() > MAX_SLIME_BLOCKS_PER_PIXEL) {
            map.slimeChunks(List.of());
            slimeChunkView = null;
            return;
        }
        double minX = camera.blockX(0, width), minZ = camera.blockZ(0, height);
        double maxX = camera.blockX(width, width), maxZ = camera.blockZ(height, height);
        slimeChunkView = map.slimeChunks(FeatureRegion.covering(minX, minZ, maxX, maxZ));
        int minCx = Math.floorDiv((int) Math.floor(minX), 16), maxCx = Math.floorDiv((int) Math.floor(maxX), 16);
        int minCz = Math.floorDiv((int) Math.floor(minZ), 16), maxCz = Math.floorDiv((int) Math.floor(maxZ), 16);
        for (SlimeChunks.Region region : slimeChunkView.regions()) {
            FeatureRegion r = region.region();
            for (int cz = Math.max(minCz, r.minChunkZ()); cz <= Math.min(maxCz, r.minChunkZ() + FeatureRegion.SIZE_CHUNKS - 1); cz++) {
                for (int cx = Math.max(minCx, r.minChunkX()); cx <= Math.min(maxCx, r.minChunkX() + FeatureRegion.SIZE_CHUNKS - 1); cx++) {
                    if (!region.isSlimeChunk(cx, cz)) {
                        continue;
                    }
                    // Rounded like the tiles, so neighbouring slime chunks meet without seams.
                    int x0 = (int) Math.round(camera.screenX(cx * 16, width)), x1 = (int) Math.round(camera.screenX(cx * 16 + 16, width));
                    int y0 = (int) Math.round(camera.screenY(cz * 16, height)), y1 = (int) Math.round(camera.screenY(cz * 16 + 16, height));
                    graphics.fill(x0, y0, x1, y1, SLIME_FILL);
                    if (x1 - x0 >= 8) {
                        graphics.outline(x0, y0, x1 - x0, y1 - y0, SLIME_EDGE);
                    }
                }
            }
        }
    }

    /** True if the slime chunks are drawn now and chunk ({@code chunkX}, {@code chunkZ}) is one. */
    private boolean drawnSlimeChunk(int chunkX, int chunkZ) {
        if (slimeChunkView == null) {
            return false;
        }
        FeatureRegion region = FeatureRegion.ofChunk(chunkX, chunkZ);
        return slimeChunkView.regions().stream().anyMatch(r -> r.region().equals(region) && r.isSlimeChunk(chunkX, chunkZ));
    }

    /** Draws the world spawn's icon, at any zoom: one icon, the map's landmark. */
    private void drawWorldSpawn(GuiGraphicsExtractor graphics) {
        if (!shownLayers.contains(Layer.WORLD_SPAWN) || !Layer.WORLD_SPAWN.isIn(dimension)) {
            return;
        }
        map.worldSpawn().ifPresent(spawn -> {
            int half = FEATURE_ICON / 2;
            int x = (int) Math.round(camera.screenX(spawn.blockX() + 0.5, width));
            int y = (int) Math.round(camera.screenY(spawn.blockZ() + 0.5, height));
            if (x < -half || y < -half || x > width + half || y > height + half || tab == Tab.MAP && sidebar.contains(x, y)) {
                return;
            }
            FeatureIcons.draw(graphics, Layer.WORLD_SPAWN, x - half, y - half, FEATURE_ICON, 0xFFFFFFFF);
            drawnIcons.add(new DrawnIcon(x, y, () -> spawnTooltip(spawn), new PinTarget(Component.translatable("chunkbasemod.feature.world_spawn"),
                new Pin.FeatureRef(Layer.WORLD_SPAWN.id(), spawn.blockX(), spawn.blockZ()))));
        });
    }

    private static List<Component> spawnTooltip(WorldSpawn spawn) {
        return List.of(Component.translatable("chunkbasemod.feature.world_spawn"),
            Component.translatable("screen.chunkbasemod.coordinates", spawn.blockX(), spawn.blockZ()),
            Component.translatable("chunkbasemod.feature.world_spawn.chunk", spawn.chunkX(), spawn.chunkZ()).withStyle(ChatFormatting.GRAY));
    }

    private int sampleStep() {
        // Tile resolution follows real (framebuffer) pixels, not GUI pixels.
        return TileKey.sampleStepFor(camera.blocksPerPixel() / minecraft.getWindow().getGuiScale());
    }

    private void drawTiles(GuiGraphicsExtractor graphics, int sampleStep) {
        List<TileKey> visible = TileKey.covering(camera.blockX(0, width), camera.blockZ(0, height),
            camera.blockX(width, width), camera.blockZ(height, height), sampleStep);
        map.retainOnly(visible);
        textures.beginFrame();
        drawnTiles = visible.size();
        pendingTiles = 0;
        BiomePalette palette = settings().get().palette();
        Set<ResourceKey<Biome>> highlighted = toolbar.highlighted();
        for (TileKey key : visible) {
            // Whole GUI pixels, rounded the same way for neighbouring tiles, so tiles meet without seams.
            int x0 = (int) Math.round(camera.screenX(key.minBlockX(), width));
            int y0 = (int) Math.round(camera.screenY(key.minBlockZ(), height));
            int x1 = (int) Math.round(camera.screenX(key.minBlockX() + key.blockSpan(), width));
            int y1 = (int) Math.round(camera.screenY(key.minBlockZ() + key.blockSpan(), height));
            Optional<BiomeTile> tile = map.tile(key);
            DynamicTexture texture = tile.map(t -> textures.texture(t, palette, highlighted)).orElse(null);
            if (texture != null) {
                graphics.blit(texture.getTextureView(), texture.getSampler(), x0, y0, x1, y1, 0, 1, 0, 1);
            } else {
                graphics.fill(x0, y0, x1, y1, PENDING_TILE);
                pendingTiles++;
            }
        }
        textures.endFrame();
    }

    /**
     * Opens the right-click menu for what is under ({@code mouseX}, {@code mouseY}): a Pin (edit, delete), a Feature
     * or the world spawn (pin it, mark it Completed or not), or the block; with, always, add a Pin there, copy the
     * coordinates and centre the map there.
     */
    private void openMenu(double mouseX, double mouseY) {
        int iconX = (int) mouseX, iconY = (int) mouseY;
        int blockX = (int) Math.floor(camera.blockX(mouseX, width)), blockZ = (int) Math.floor(camera.blockZ(mouseY, height));
        boolean canPin = SeedSession.pins().isPresent();
        List<ContextMenu.Entry> entries = new ArrayList<>();
        Component title;
        int titleColour = TEXT_DIM;
        Optional<Pin> pin = closest(drawnPins, iconX, iconY, PIN_HALF).map(DrawnIcon::pin)
            .flatMap(drawn -> SeedSession.pins().flatMap(pins -> pins.get(drawn.id())));
        Optional<DrawnIcon> icon = pin.isPresent() ? Optional.empty()
            : closest(drawnIcons, iconX, iconY, FEATURE_ICON / 2).filter(drawn -> drawn.target() != null);
        int x = blockX, z = blockZ;
        OptionalInt y = OptionalInt.empty();
        if (pin.isPresent()) {
            Pin target = pin.get();
            title = Component.literal(target.name());
            titleColour = target.colour();
            entries.add(new ContextMenu.Entry("edit_pin", Component.translatable("chunkbasemod.menu.edit_pin"), true, () -> openPinEditor(target)));
            entries.add(new ContextMenu.Entry("delete_pin", Component.translatable("chunkbasemod.menu.delete_pin"), true, () -> deleteWithUndo(target)));
            x = target.x();
            z = target.z();
            y = OptionalInt.of(target.y());
        } else if (icon.isPresent()) {
            PinTarget target = icon.get().target();
            Feature feature = icon.get().feature();
            title = feature != null ? featureTitle(feature) : target.name();
            x = target.feature().blockX();
            z = target.feature().blockZ();
            int fx = x, fz = z;
            entries.add(new ContextMenu.Entry("pin_feature", Component.translatable("chunkbasemod.menu.pin_feature", target.name()), canPin,
                () -> openNewPin(target.name(), fx, fz, Optional.of(target.feature()))));
            if (feature != null) {
                boolean completed = isCompleted(feature);
                entries.add(new ContextMenu.Entry("complete", Component.translatable(completed ? "chunkbasemod.menu.unmark_completed"
                    : "chunkbasemod.menu.mark_completed"), SeedSession.completed().isPresent(), () -> toggleCompleted(feature)));
            }
        } else {
            title = Component.translatable("chunkbasemod.menu.title.block", blockX, blockZ);
        }
        Component hereName = biomeUnder(mouseX, mouseY).map(MapToolbar::biomeName)
            .orElseGet(() -> Component.translatable("chunkbasemod.pin.default_name", blockX, blockZ));
        entries.add(new ContextMenu.Entry("add_pin", Component.translatable("chunkbasemod.menu.add_pin"), canPin,
            () -> openNewPin(hereName, blockX, blockZ, Optional.empty())));
        String coordinates = coordinatesText(x, y.isPresent() ? y : knownGroundHeight(x, z), z);
        entries.add(new ContextMenu.Entry("copy", Component.translatable("chunkbasemod.menu.copy"), true, () -> copy(coordinates)));
        int cx = x, cz = z;
        entries.add(new ContextMenu.Entry("centre", Component.translatable("chunkbasemod.menu.centre"), true, () -> centreOn(cx + 0.5, cz + 0.5)));
        entries.add(new ContextMenu.Entry("pin_area", Component.translatable("chunkbasemod.menu.pin_area"), canPin,
            () -> toolbar.open(MapToolbar.Tool.AREA)));
        menu.open(title, titleColour, entries, mouseX, mouseY, font, width, height);
    }

    /** "-268 64 349", or "-268 ~ 349" when the height is unknown (a teleport keeps the player's own). */
    static String coordinatesText(int x, OptionalInt y, int z) {
        return x + " " + (y.isPresent() ? Integer.toString(y.getAsInt()) : "~") + " " + z;
    }

    /** Puts {@code text} in the clipboard, through the game, and says so in the toast. */
    private void copy(String text) {
        minecraft.keyboardHandler.setClipboard(text);
        toast.show(Component.translatable("chunkbasemod.toast.copied", text));
    }

    /** Opens the dialog of a new Pin named {@code name} at block ({@code x}, {@code z}) of the dimension shown. */
    private void openNewPin(Component name, int x, int z, Optional<Pin.FeatureRef> feature) {
        Optional<Pins> pins = SeedSession.pins();
        if (pins.isEmpty()) {
            return;
        }
        openPinEditor(new PinEditor.Request(null, name.getString(), pins.get().suggestedColour(), dimension, x, z, feature));
    }

    /** Opens the edit dialog of {@code pin} (the menu's "Edit", the Pins panel's colour, tests and tooling). */
    public void openPinEditor(Pin pin) {
        openPinEditor(new PinEditor.Request(pin.id(), pin.name(), pin.colour(), pin.dimension(), pin.x(), pin.z(), pin.feature()));
    }

    private void openPinEditor(PinEditor.Request request) {
        menu.close();
        helpShown = false;
        toolbar.commitPinNames();
        pinEditor = new PinEditor(request, this::pinEditorConfirmed, this::closePinEditor);
        rebuildWidgets();
    }

    private void closePinEditor() {
        pinEditor = null;
        rebuildWidgets();
    }

    private void pinEditorConfirmed(PinEditor.Result result) {
        pinEditor = null;
        PinEditor.Request request = result.request();
        Optional<Pins> pins = SeedSession.pins();
        if (pins.isPresent() && request.creates()) {
            createPin(pins.get(), result.name(), result.colour(), request.dimension(), request.x(), request.z(), request.feature());
        } else if (pins.isPresent()) {
            pins.get().edit(request.pinId(), result.name(), result.colour())
                .ifPresent(pin -> toast.show(Component.translatable("chunkbasemod.toast.pin_saved", pin.name())));
        }
        rebuildWidgets();
    }

    /**
     * Makes a Pin named {@code name}, of {@code colour}, at block ({@code x}, {@code z}) of {@code in}; tells it in chat
     * and in the toast, with where it was exported, and an Undo.
     */
    private void createPin(Pins pins, String name, int colour, ResourceKey<Level> in, int x, int z, Optional<Pin.FeatureRef> feature) {
        Pin pin = pins.create(name, colour, in, x, in.equals(dimension) ? groundHeight(x, z) : Pin.DEFAULT_Y, z, feature);
        Component export = pins.exportReport(pin.id()).map(SeedMapScreen::exportText).orElse(Component.empty());
        LocalPlayer player = minecraft.player;
        if (player != null) {
            player.sendSystemMessage(Component.translatable("chunkbasemod.announce", pinCreatedText(pin, export)));
        }
        toast.show(Component.translatable("chunkbasemod.toast.with_export", Component.translatable("chunkbasemod.toast.pin_added", pin.name()), export),
            Component.translatable("chunkbasemod.toast.undo"), () -> {
                pins.delete(pin.id());
                toast.show(Component.translatable("chunkbasemod.toast.pin_removed", pin.name()));
                rebuildWidgets();
            });
    }

    /** Deletes {@code pin} (and its Waypoints), with an Undo in the toast that puts it back (the menu, the Pins panel's ×). */
    public void deleteWithUndo(Pin pin) {
        Optional<Pins> pins = SeedSession.pins();
        if (pins.isEmpty() || !pins.get().delete(pin.id())) {
            return;
        }
        toast.show(Component.translatable("chunkbasemod.toast.pin_deleted", pin.name()), Component.translatable("chunkbasemod.toast.undo"), () -> {
            if (pins.get().restore(pin)) {
                toast.show(Component.translatable("chunkbasemod.toast.pin_restored", pin.name()));
            }
            rebuildWidgets();
        });
        rebuildWidgets();
    }

    /**
     * Pins the Features of {@code survey} as one Pin Group ("Pin an area", ticket 37): told in chat and in the toast,
     * with where they were exported and an Undo that deletes the group; the tool closes once they are made.
     */
    private void pinArea(AreaPins.Survey survey) {
        Optional<Pins> pins = SeedSession.pins();
        if (pins.isEmpty()) {
            return;
        }
        Pins.GroupResult result = AreaPins.pin(pins.get(), survey, AreaPinText.NAMING);
        Component export = result instanceof Pins.GroupResult.Created created
            ? pins.get().exportReport(created.pins().getFirst().id()).map(AreaPinText::export).orElse(Component.empty()) : Component.empty();
        Set<FeatureKind> kinds = survey.counts().isEmpty() ? survey.kinds() : survey.counts().keySet();
        Component text = AreaPinText.result(kinds, result, export);
        LocalPlayer player = minecraft.player;
        if (player != null) {
            player.sendSystemMessage(Component.translatable("chunkbasemod.announce", text));
        }
        if (result instanceof Pins.GroupResult.Created created) {
            toolbar.open(null);
            toast.show(text, Component.translatable("chunkbasemod.toast.undo"), () -> {
                pins.get().deleteGroup(created.group().id());
                toast.show(Component.translatable("chunkbasemod.toast.group_removed", created.group().name()));
                rebuildWidgets();
            });
        } else {
            toast.show(text);
        }
        rebuildWidgets();
    }

    /** Deletes the Pin Group {@code group} and its Waypoints, with an Undo in the toast that puts it back (the Pins panel). */
    public void deleteGroupWithUndo(Pin.Group group) {
        Optional<Pins> pins = SeedSession.pins();
        List<Pin> deleted = pins.map(all -> all.deleteGroup(group.id())).orElse(List.of());
        if (deleted.isEmpty()) {
            return;
        }
        toast.show(Wording.counted("chunkbasemod.toast.group_deleted", deleted.size(), group.name()), Component.translatable("chunkbasemod.toast.undo"),
            () -> {
                if (pins.get().restoreAll(deleted) > 0) {
                    toast.show(Component.translatable("chunkbasemod.toast.group_restored", group.name()));
                }
                rebuildWidgets();
            });
        rebuildWidgets();
    }

    /** Centres the map on the middle of {@code group}'s Pins, in their dimension (the Pins panel's "Show" on a group). */
    public void showGroup(List<Pin> group) {
        if (group.isEmpty()) {
            return;
        }
        showPin(group.getFirst());
        double x = group.stream().mapToInt(Pin::x).average().orElse(0), z = group.stream().mapToInt(Pin::z).average().orElse(0);
        centreOn(x + 0.5, z + 0.5);
    }

    /**
     * Where a new Pin went (review item F21): "sent to JourneyMap, Xaero's Minimap", or why it went to no Map Mod (none
     * installed, export turned off, not ready yet).
     */
    public static Component exportText(WaypointExport.Report report) {
        return AreaPinText.export(report);
    }

    /**
     * The ground height at a block of the dimension shown when the game has its chunk (around the player, outside the
     * Nether whose roof hides the ground), otherwise {@link Pin#DEFAULT_Y}.
     */
    private int groundHeight(int x, int z) {
        return knownGroundHeight(x, z).orElse(Pin.DEFAULT_Y);
    }

    /** The ground height at a block of the dimension shown, when the game has its chunk (and it is not the Nether). */
    private OptionalInt knownGroundHeight(int x, int z) {
        ClientLevel level = minecraft.level;
        if (level != null && level.dimension().equals(dimension) && !Level.NETHER.equals(dimension)
            && level.hasChunk(Math.floorDiv(x, 16), Math.floorDiv(z, 16))) {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (y > level.getMinY()) {
                return OptionalInt.of(y);
            }
        }
        return OptionalInt.empty();
    }

    /** "Pin “Village” created at [X -268  Y 64  Z 349] (Overworld)", the coordinates copied to the clipboard by a click. */
    public static Component pinCreatedText(Pin pin) {
        String coordinates = pin.x() + " " + pin.y() + " " + pin.z();
        Component place = Component.translatable("chunkbasemod.pin.coordinates", pin.x(), pin.y(), pin.z()).withStyle(style -> style
            .withColor(ChatFormatting.GREEN)
            .withUnderlined(true)
            .withClickEvent(new ClickEvent.CopyToClipboard(coordinates))
            .withHoverEvent(new HoverEvent.ShowText(Component.translatable("chunkbasemod.pin.copy", coordinates))));
        return Component.translatable("chunkbasemod.pin.created", pin.name(), place, dimensionName(pin.dimension()));
    }

    /** {@link #pinCreatedText(Pin)}, then where it was exported. */
    public static Component pinCreatedText(Pin pin, Component export) {
        return Component.translatable("chunkbasemod.toast.with_export", pinCreatedText(pin), export);
    }

    /** Shows {@code pin}: its dimension, centred on it (the Pins panel's "Show"). */
    public void showPin(Pin pin) {
        if (!pin.dimension().equals(dimension)) {
            showDimension(pin.dimension());
        }
        centreOn(pin.x() + 0.5, pin.z() + 0.5);
    }

    /** Draws the Pins of the dimension shown: a marker of the Pin's colour whose tip is on its block. */
    private void drawPins(GuiGraphicsExtractor graphics) {
        drawnPins.clear();
        drawnPinIds.clear();
        Optional<Pins> pins = SeedSession.pins();
        if (pins.isEmpty()) {
            return;
        }
        for (Pin pin : pins.get().in(dimension)) {
            int x = (int) Math.round(camera.screenX(pin.x() + 0.5, width));
            int y = (int) Math.round(camera.screenY(pin.z() + 0.5, height));
            if (x < -PIN_HALF || y < -2 * PIN_HALF || x > width + PIN_HALF || y > height + PIN_HALF || tab == Tab.MAP && sidebar.contains(x, y)) {
                continue;
            }
            PinMarker.draw(graphics, x, y, pin.colour());
            drawnPins.add(new DrawnIcon(x, y - PinMarker.HEAD_CENTRE, () -> pinTooltip(pin), pin));
            drawnPinIds.add(pin.id());
        }
    }

    private static List<Component> pinTooltip(Pin pin) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(pin.name()).withStyle(style -> style.withColor(pin.colour())));
        lines.add(Component.translatable("chunkbasemod.pin.coordinates", pin.x(), pin.y(), pin.z()));
        pin.feature().ifPresent(feature -> {
            String key = "chunkbasemod.feature." + feature.kind();
            if (Language.getInstance().has(key)) {
                lines.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
            }
        });
        lines.add(Component.translatable("chunkbasemod.pin.tooltip.hint").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    /** A white frame around the icon of the Feature selected, if it is drawn. */
    private void drawSelected(GuiGraphicsExtractor graphics) {
        if (selected == null || !drawnFeatures.contains(selected)) {
            return;
        }
        int x = (int) Math.round(camera.screenX(selected.blockX() + 0.5, width));
        int y = (int) Math.round(camera.screenY(selected.blockZ() + 0.5, height));
        int half = FEATURE_ICON / 2 + 2;
        graphics.outline(x - half - 1, y - half - 1, 2 * half + 2, 2 * half + 2, 0xFF000000);
        graphics.outline(x - half, y - half, 2 * half, 2 * half, 0xFFFFFFFF);
        graphics.outline(x - half + 1, y - half + 1, 2 * half - 2, 2 * half - 2, 0xFF000000);
    }

    /** The Feature selected by a click on its icon, if any (tests and tooling). */
    public Optional<Feature> selectedFeature() {
        return Optional.ofNullable(selected);
    }

    /** A cross on the point the player clicked. */
    private void drawMarkedPoint(GuiGraphicsExtractor graphics) {
        if (markedPoint == null) {
            return;
        }
        int x = (int) Math.round(camera.screenX(markedPoint[0] + 0.5, width));
        int y = (int) Math.round(camera.screenY(markedPoint[1] + 0.5, height));
        graphics.fill(x - 5, y - 1, x + 6, y + 2, 0xFF000000);
        graphics.fill(x - 1, y - 5, x + 2, y + 6, 0xFF000000);
        graphics.fill(x - 4, y, x + 5, y + 1, MARK);
        graphics.fill(x, y - 4, x + 1, y + 5, MARK);
    }

    private void drawPlayer(GuiGraphicsExtractor graphics) {
        LocalPlayer player = minecraft.player;
        if (player == null || !PlayedDimension.of(player.level()).filter(dimension::equals).isPresent()) {
            return;
        }
        float x = (float) camera.screenX(player.getX(), width);
        float y = (float) camera.screenY(player.getZ(), height);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        // Yaw 0 faces +Z (down on the map); the marker is drawn pointing up, hence the half turn.
        graphics.pose().rotate((float) Math.toRadians(player.getYRot()) + (float) Math.PI);
        graphics.fill(-4, -4, 4, 4, 0xFF000000);
        graphics.fill(-3, -3, 3, 3, 0xFFFFFFFF);
        graphics.fill(-1, -9, 1, -3, 0xFFFFFFFF);
        graphics.fill(-2, -8, -1, -5, 0xFFFFFFFF);
        graphics.fill(1, -8, 2, -5, 0xFFFFFFFF);
        graphics.pose().popMatrix();
    }

    /**
     * The "World Seed unknown" (or rejected) page: why, how to get one; in multiplayer the seed entry under the text,
     * the message of the last seed typed, then the seed cracker ({@link CrackPanel}: start, requirements, crack, progress).
     * The whole block is centred, below the tabs.
     */
    private void drawNoSeed(GuiGraphicsExtractor graphics) {
        SeedStatus status = SeedSession.status();
        List<Line> lines = new ArrayList<>();
        if (status.state() == SeedState.REJECTED) {
            lines.add(new Line(Component.translatable("screen.chunkbasemod.seed_rejected",
                Long.toString(status.worldSeed().orElse(0))), SeedStatusText.REJECTED_COLOUR));
            lines.add(new Line(SeedStatusText.reason(status), TEXT_DIM));
        } else {
            lines.add(new Line(Component.translatable("screen.chunkbasemod.seed_unknown"), TEXT));
            lines.add(new Line(Component.translatable("screen.chunkbasemod.seed_unknown.why"), TEXT_DIM));
        }
        boolean entry = noSeedField != null && noSeedButton != null;
        lines.add(new Line(Component.translatable(entry ? "screen.chunkbasemod.seed_entry.how_to" : "chunkbasemod.status.how_to"), TEXT));
        List<Line> after = new ArrayList<>();
        if (entry) {
            seedEntry.feedback().ifPresent(outcome -> after.add(new Line(outcome.message(), SeedEntry.colour(outcome))));
        }
        int entryHeight = entry ? NO_SEED_ROW + 8 : 0;
        int crackHeight = crackPanelBuilt ? 8 + crackPanel.render(graphics, font, 0, width, Integer.MAX_VALUE, false) : 0;
        int top = 28;
        if (12 * (wrappedCount(lines) + wrappedCount(after)) + entryHeight + crackHeight > height - top - 2) {
            // The seed cracker's checklist and progress need the room (a small window, a large GUI scale): only the
            // page's title stays above the seed entry, whose field already says what it takes.
            lines = lines.subList(0, 1);
        }
        int y = Math.max(top, height / 2 - (12 * (wrappedCount(lines) + wrappedCount(after)) + entryHeight + crackHeight) / 2);
        y = drawCentred(graphics, lines, y);
        if (entry) {
            noSeedField.setY(y + 2);
            noSeedButton.setY(y + 2);
            y += entryHeight;
        }
        y = drawCentred(graphics, after, y);
        if (crackPanelBuilt) {
            crackPanelBottom = crackPanel.render(graphics, font, y + 8, width, height - 2, true);
        }
    }

    /** Where the seed cracker's methods were last drawn, {x0, y0, x1, y1} each (tests: their details on hover). */
    public List<int[]> crackRouteBoxes() {
        return crackPanelBuilt ? crackPanel.routeBoxes() : List.of();
    }

    /** Where the seed cracker's panel last drawn ends (tests: it stays on screen). */
    public int crackPanelBottom() {
        return crackPanelBottom;
    }

    /** How many text lines {@code lines} take once wrapped to the screen width. */
    private int wrappedCount(List<Line> lines) {
        return lines.stream().mapToInt(line -> font.split(line.text(), width - 20).size()).sum();
    }

    /** Draws {@code lines} centred from {@code y}, each in its colour; returns the y below them. */
    private int drawCentred(GuiGraphicsExtractor graphics, List<Line> lines, int y) {
        for (Line line : lines) {
            for (FormattedCharSequence part : font.split(line.text(), width - 20)) {
                graphics.centeredText(font, part, width / 2, y, line.colour());
                y += 12;
            }
        }
        return y;
    }

    private record Line(Component text, int colour) {
    }

    /**
     * The status panel at the top left (ticket 35, review item F6), on a dark backing: one line with the seed and its
     * status in short, then the marked point (or selected Feature) with a "×" that clears it, and its portal
     * counterpart; unfolded, the warnings and the details too ({@link StatusPanel}). A click on the seed line folds or
     * unfolds the details, remembered in the settings; folded, the seed line counts the warnings, listed in its tooltip.
     * It never reaches down to the tools at the bottom left: lines that do not fit are left out. A line too long for the
     * panel is cut, in full in its tooltip.
     */
    private void drawHud(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        boolean expanded = settings().get().statusExpanded();
        List<StatusPanel.Line<Line>> all = statusEntries();
        int maxLines = (bottomControlsTop() - 2 - STATUS_TOP - 4) / STATUS_LINE;
        StatusPanel.Shown<Line> shown = StatusPanel.shown(all, expanded, maxLines);
        List<StatusPanel.Line<Line>> lines = new ArrayList<>(shown.lines());
        if (shown.clipped() > 0 && lines.size() > 1) {
            lines.set(lines.size() - 1, new StatusPanel.Line<>(StatusPanel.Kind.DETAIL, new Line(Component.translatable(
                "screen.chunkbasemod.status.clipped", shown.clipped() + 1), TEXT_DIM)));
        }
        int right = helpButton != null ? helpButton.getX() - 4 : width - 2 * TAB_WIDTH - 10;
        int maxWidth = Math.max(80, Math.min(STATUS_MAX_WIDTH, right - STATUS_TOP - 8));
        Component arrow = Component.literal(expanded ? "\u25BC" : "\u25B6");
        int arrowWidth = font.width(arrow) + 3;
        boolean pointShown = lines.stream().anyMatch(line -> line.kind() == StatusPanel.Kind.POINT);
        int crossRoom = pointShown ? CLEAR_SIZE + 4 : 0;
        Component header = lines.getFirst().text().text();
        Component warnings = shown.foldedWarnings() > 0 ? Component.literal(" \u26A0 ").append(Wording.counted("screen.chunkbasemod.status.warnings",
            shown.foldedWarnings())).withColor(SeedStatusText.WARNING_COLOUR) : Component.empty();
        int panelWidth = arrowWidth + font.width(header) + font.width(warnings);
        for (int i = 1; i < lines.size(); i++) {
            panelWidth = Math.max(panelWidth, font.width(lines.get(i).text().text()) + (i == 1 && pointShown ? crossRoom : 0));
        }
        panelWidth = Math.min(panelWidth, maxWidth);
        int x = STATUS_TOP + 4, y = STATUS_TOP + 4;
        graphics.fill(STATUS_TOP, STATUS_TOP, x + panelWidth + 4, y + lines.size() * STATUS_LINE + 1, PANEL);
        statusBounds = new int[] {STATUS_TOP, STATUS_TOP, panelWidth + 8, lines.size() * STATUS_LINE + 5};
        statusDrawn = lines.stream().map(line -> line.text().text().getString()).toList();
        clearBounds = null;
        Component tooltip = null;
        // The seed line: the arrow, the seed and its status, the folded warnings.
        boolean overHeader = mouseX >= STATUS_TOP && mouseX < x + panelWidth + 4 && mouseY >= STATUS_TOP && mouseY < y + STATUS_LINE - 1;
        graphics.fill(STATUS_TOP, STATUS_TOP, x + panelWidth + 4, y + STATUS_LINE - 1, overHeader ? 0x30FFFFFF : 0);
        graphics.text(font, arrow, x, y, TEXT_DIM);
        int headerRoom = panelWidth - arrowWidth;
        Component seedLine = Component.empty().append(header).append(warnings);
        List<String> drawn = new ArrayList<>(statusDrawn);
        drawn.set(0, seedLine.getString());
        statusDrawn = List.copyOf(drawn);
        if (font.width(seedLine) > headerRoom) {
            graphics.text(font, font.plainSubstrByWidth(seedLine.getString(), headerRoom - font.width("...")) + "...", x + arrowWidth, y, TEXT);
        } else {
            graphics.text(font, seedLine, x + arrowWidth, y, TEXT);
        }
        if (overHeader) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.empty().append(header));
            all.stream().filter(line -> line.kind() == StatusPanel.Kind.WARNING && !expanded)
                .forEach(line -> tip.add(line.text().text().copy().withColor(SeedStatusText.WARNING_COLOUR)));
            tip.add(Component.translatable(expanded ? "screen.chunkbasemod.status.fold" : "screen.chunkbasemod.status.unfold")
                .withStyle(ChatFormatting.DARK_GRAY));
            graphics.setComponentTooltipForNextFrame(font, tip, mouseX, mouseY);
        }
        for (int i = 1; i < lines.size(); i++) {
            Line line = lines.get(i).text();
            int lineY = y + i * STATUS_LINE;
            int room = panelWidth - (i == 1 && pointShown ? crossRoom : 0);
            if (font.width(line.text()) > room) {
                graphics.text(font, font.plainSubstrByWidth(line.text().getString(), room - font.width("...")) + "...", x, lineY, line.colour());
                if (mouseX >= x && mouseX < x + room && mouseY >= lineY - 1 && mouseY < lineY + STATUS_LINE - 1) {
                    tooltip = line.text();
                }
            } else {
                graphics.text(font, line.text(), x, lineY, line.colour());
            }
            if (i == 1 && pointShown) {
                // The "×" clearing the marked point (review item F19), at the end of its line.
                int cx = x + panelWidth - CLEAR_SIZE, cy = lineY - 1;
                boolean over = mouseX >= cx && mouseX < cx + CLEAR_SIZE && mouseY >= cy && mouseY < cy + CLEAR_SIZE;
                graphics.fill(cx, cy, cx + CLEAR_SIZE, cy + CLEAR_SIZE, over ? 0xFFA03030 : 0xFF503030);
                graphics.centeredText(font, Component.literal("\u00D7"), cx + CLEAR_SIZE / 2 + 1, cy + 1, TEXT);
                clearBounds = new int[] {cx, cy, CLEAR_SIZE, CLEAR_SIZE};
                if (over) {
                    tooltip = Component.translatable("screen.chunkbasemod.status.clear_point");
                }
            }
        }
        if (tooltip != null) {
            graphics.setComponentTooltipForNextFrame(font, List.of(tooltip), mouseX, mouseY);
        }
    }

    /**
     * Every line of information of the status panel, by kind: the seed line, the marked point, the warnings and the
     * details, whether the panel shows them now or not.
     */
    private List<StatusPanel.Line<Line>> statusEntries() {
        SeedStatus status = SeedSession.status();
        List<StatusPanel.Line<Line>> lines = new ArrayList<>();
        Component state = Component.translatable("screen.chunkbasemod.status.short." + status.state().name().toLowerCase(java.util.Locale.ROOT))
            .withColor(SeedStatusText.colour(status.state()));
        lines.add(entry(StatusPanel.Kind.HEADER, Component.translatable("screen.chunkbasemod.status.header", Long.toString(map.worldSeed()), state), TEXT));
        if (selected != null && markedPoint != null && markedPoint[0] == selected.blockX() && markedPoint[1] == selected.blockZ()) {
            lines.add(entry(StatusPanel.Kind.POINT, selectedText(selected), MARK));
        } else if (markedPoint != null) {
            lines.add(entry(StatusPanel.Kind.POINT, Component.translatable("screen.chunkbasemod.marked_point", markedPoint[0], markedPoint[1]), MARK));
        }
        if (markedPoint != null) {
            PortalLink.from(dimension, markedPoint[0], markedPoint[1])
                .ifPresent(link -> lines.add(entry(StatusPanel.Kind.POINT, portalLinkText(link), PORTAL_LINK)));
        }
        if (status.state() == SeedState.CANDIDATE) {
            lines.add(entry(StatusPanel.Kind.WARNING, Component.translatable("screen.chunkbasemod.unconfirmed"), SeedStatusText.WARNING_COLOUR));
            status.reason().ifPresent(reason -> lines.add(entry(StatusPanel.Kind.WARNING, SeedStatusText.reason(status), SeedStatusText.WARNING_COLOUR)));
        }
        if (!vanillaDimensions.computeIfAbsent(dimension, d -> SingleplayerSeed.vanillaGenerator(minecraft, d))) {
            lines.add(entry(StatusPanel.Kind.WARNING, Component.translatable("screen.chunkbasemod.not_vanilla"), SeedStatusText.WARNING_COLOUR));
        }
        lines.add(entry(StatusPanel.Kind.DETAIL, SeedStatusText.summary(status), SeedStatusText.colour(status.state())));
        if (status.state() != SeedState.CONFIRMED) {
            // A Candidate seed is drawn: the Crack, if the player runs it, in short (its checklist is on the unknown page).
            SeedSession.crack().map(crack -> crack.status()).filter(crack -> crack.collecting() || crack.computing()).ifPresent(crack -> {
                List<CrackStatusText.Line> crackLines = new ArrayList<>();
                crackLines.add(CrackStatusText.title(crack));
                crackLines.addAll(CrackStatusText.computation(crack));
                crackLines.add(CrackStatusText.hint(crack));
                crackLines.forEach(line -> lines.add(entry(StatusPanel.Kind.DETAIL, line.text(), line.colour())));
            });
        }
        LocalPlayer player = minecraft.player;
        if (player != null && !PlayedDimension.of(player.level()).filter(dimension::equals).isPresent()) {
            lines.add(entry(StatusPanel.Kind.DETAIL, Component.translatable("screen.chunkbasemod.player_elsewhere"), TEXT_DIM));
        }
        if (featureView != null && featureView.waiting() > 0) {
            lines.add(entry(StatusPanel.Kind.DETAIL, Component.translatable("screen.chunkbasemod.features.estimating", featureView.waiting()), TEXT_DIM));
        } else if (featureView != null && featureView.unchecked() > 0) {
            lines.add(entry(StatusPanel.Kind.DETAIL, Component.translatable("screen.chunkbasemod.features.checking", featureView.unchecked()), TEXT_DIM));
        }
        if (!tooDenseKinds.isEmpty()) {
            lines.add(entry(StatusPanel.Kind.DETAIL, Wording.counted("screen.chunkbasemod.features.zoom_in_for", tooDenseKinds.size()), TEXT_DIM));
        }
        if (slimeChunkView == null && shownLayers.contains(Layer.SLIME_CHUNKS) && Layer.SLIME_CHUNKS.isIn(dimension)) {
            lines.add(entry(StatusPanel.Kind.DETAIL, Component.translatable("screen.chunkbasemod.slime_chunks.zoom_in"), TEXT_DIM));
        }
        toolbar.statusLines().forEach(line -> lines.add(entry(StatusPanel.Kind.DETAIL, line, TOOL)));
        return lines;
    }

    private static StatusPanel.Line<Line> entry(StatusPanel.Kind kind, Component text, int colour) {
        return new StatusPanel.Line<>(kind, new Line(text, colour));
    }

    /** Folds or unfolds the details of the status panel, remembered in the settings (a click on its seed line, tests). */
    public void setStatusExpanded(boolean expanded) {
        settings().update(s -> s.withStatusExpanded(expanded));
    }

    /** True if the details of the status panel are unfolded (tests and tooling). */
    public boolean statusExpanded() {
        return settings().get().statusExpanded();
    }

    /** The lines of the status panel as drawn last, cut lines in full (tests and tooling). */
    public List<String> statusPanelLines() {
        return statusDrawn;
    }

    /** The status panel as drawn last, {x, y, width, height} (tests and tooling). */
    public int @Nullable [] statusPanelBounds() {
        return statusBounds;
    }

    /** The "×" that clears the marked point, as drawn last, {x, y, width, height}, or null (tests and tooling). */
    public int @Nullable [] clearPointBounds() {
        return clearBounds;
    }

    /** The open tool's result next to it, as drawn last, {x, y, width, height}, or null (tests and tooling). */
    public int @Nullable [] toolResultBounds() {
        return toolbar.resultBounds();
    }

    /** The open tool's searchable list (Nearest, Biome), {x, y, width, height}, or null (tests and tooling). */
    public int @Nullable [] pickerBounds() {
        return toolbar.pickerBounds();
    }

    /** Opens the Nearest tool, or closes the open tool with false (tests and tooling). */
    public void showNearestTool(boolean shown) {
        toolbar.open(shown ? MapToolbar.Tool.NEAREST : null);
    }

    /** Checks exactly {@code kinds} in the Nearest tool for the dimension shown (tests and tooling). */
    public void setNearestKinds(Set<FeatureKind> kinds) {
        toolbar.checkKinds(kinds);
    }

    /** Starts the Nearest tool's search for the kinds checked in it (its "Find" button; tests and tooling). */
    public void findNearest() {
        toolbar.findNearest();
    }

    /** The open tool's result lines (tests and tooling). */
    public List<String> toolResultLines() {
        return toolbar.resultLines().stream().map(Component::getString).toList();
    }

    /** Clears the marked point and the selected Feature (Esc, the status panel's "×", a click on the cross, tests). */
    public void clearMarkedPoint() {
        markedPoint = null;
        selected = null;
    }

    /** True if ({@code x}, {@code y}) is on the status panel drawn last. */
    private boolean overStatus(double x, double y) {
        int[] box = statusBounds;
        return tab == Tab.MAP && map != null && box != null && x >= box[0] && x < box[0] + box[2] && y >= box[1] && y < box[1] + box[3];
    }

    /** A click on the status panel: its "×" clears the marked point, its seed line folds or unfolds the details. */
    private boolean statusClicked(double x, double y) {
        if (!overStatus(x, y)) {
            return false;
        }
        int[] clear = clearBounds;
        if (clear != null && x >= clear[0] && x < clear[0] + clear[2] && y >= clear[1] && y < clear[1] + clear[3]) {
            clearMarkedPoint();
        } else if (y < STATUS_TOP + 4 + STATUS_LINE - 1) {
            setStatusExpanded(!statusExpanded());
        }
        return true;
    }

    /** "Village (plains): X -268  Z 349, 391 blocks from you" (without the distance when the player is elsewhere). */
    private Component selectedText(Feature feature) {
        LocalPlayer player = minecraft.player;
        if (player != null && PlayedDimension.of(player.level()).filter(dimension::equals).isPresent()) {
            long distance = Math.round(Math.hypot(feature.blockX() + 0.5 - player.getX(), feature.blockZ() + 0.5 - player.getZ()));
            return Component.translatable("screen.chunkbasemod.selected.player", featureTitle(feature), feature.blockX(), feature.blockZ(), distance);
        }
        return Component.translatable("screen.chunkbasemod.selected", featureTitle(feature), feature.blockX(), feature.blockZ());
    }

    /**
     * "Nether portal: X 100  Z -25": where a Nether portal at the point leads ("Nether portal to the Overworld" from the
     * Nether). Said as a portal so that it is not read as the biome under the mouse (ticket 25).
     */
    private static Component portalLinkText(PortalLink link) {
        return Component.translatable("screen.chunkbasemod.portal_link." + link.dimension().identifier().getPath(),
            link.blockX(), link.blockZ());
    }

    private void hoverTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int sampleStep) {
        Optional<DrawnIcon> icon = iconUnder(mouseX, mouseY);
        if (icon.isPresent()) {
            graphics.setComponentTooltipForNextFrame(font, icon.get().tooltip().get(), mouseX, mouseY);
            return;
        }
        int blockX = (int) Math.floor(camera.blockX(mouseX, width));
        int blockZ = (int) Math.floor(camera.blockZ(mouseY, height));
        List<Component> lines = new ArrayList<>();
        if (shownLayers.contains(Layer.BIOMES)) {
            TileKey key = TileKey.containing(blockX, blockZ, sampleStep);
            map.tile(key).ifPresent(tile -> {
                ResourceKey<Biome> biome = tile.biomeAt(Math.floorDiv(blockX - key.minBlockX(), sampleStep),
                    Math.floorDiv(blockZ - key.minBlockZ(), sampleStep));
                lines.add(Component.translatable(biome.identifier().toLanguageKey("biome")));
                lines.add(Component.translatable(toolbar.highlighted().contains(biome) ? "screen.chunkbasemod.biome.unhighlight_hint"
                    : "screen.chunkbasemod.biome.highlight_hint").withStyle(ChatFormatting.DARK_GRAY));
            });
        }
        lines.add(Component.translatable("screen.chunkbasemod.coordinates", blockX, blockZ));
        PortalLink.from(dimension, blockX, blockZ).ifPresent(link -> lines.add(portalLinkText(link).copy().withStyle(ChatFormatting.AQUA)));
        int chunkX = Math.floorDiv(blockX, 16), chunkZ = Math.floorDiv(blockZ, 16);
        if (drawnSlimeChunk(chunkX, chunkZ)) {
            lines.add(Component.translatable("screen.chunkbasemod.slime_chunk", chunkX, chunkZ).withStyle(ChatFormatting.GREEN));
        }
        graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
    }

    /** The drawn icon under the mouse, the closest to its centre if icons overlap. */
    private Optional<DrawnIcon> iconUnder(int mouseX, int mouseY) {
        Optional<DrawnIcon> pin = closest(drawnPins, mouseX, mouseY, PIN_HALF);
        return pin.isPresent() ? pin : closest(drawnIcons, mouseX, mouseY, FEATURE_ICON / 2);
    }

    private static Optional<DrawnIcon> closest(List<DrawnIcon> icons, int mouseX, int mouseY, int half) {
        DrawnIcon best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (DrawnIcon drawn : icons) {
            int dx = Math.abs(drawn.x() - mouseX), dz = Math.abs(drawn.y() - mouseY);
            if (dx <= half && dz <= half && dx * dx + dz * dz < bestDistance) {
                best = drawn;
                bestDistance = dx * dx + dz * dz;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Kind (and variant when it has a name, e.g. "Village (desert)"), coordinates, and whether it is checked yet. */
    private static Component kindName(FeatureKind kind) {
        return Component.translatable("chunkbasemod.feature." + kind.id());
    }

    /** "Village (desert)": the kind, and the variant when it has a name. */
    private static Component featureTitle(Feature feature) {
        Component kind = kindName(feature.kind());
        String variantKey = "chunkbasemod.feature.variant." + feature.variant();
        return Language.getInstance().has(variantKey)
            ? Component.translatable("chunkbasemod.feature.with_variant", kind, Component.translatable(variantKey))
            : kind;
    }

    private static List<Component> featureTooltip(Feature feature) {
        List<Component> lines = new ArrayList<>();
        lines.add(featureTitle(feature));
        lines.add(Component.translatable("screen.chunkbasemod.coordinates", feature.blockX(), feature.blockZ()));
        if (isObserved(feature)) {
            lines.add(Component.translatable("chunkbasemod.feature.observed").withStyle(ChatFormatting.AQUA));
        } else {
            lines.add(Component.translatable("chunkbasemod.feature.predicted").withStyle(ChatFormatting.GRAY));
        }
        if (!feature.checked()) {
            lines.add(Component.translatable("chunkbasemod.feature.estimated").withStyle(ChatFormatting.GRAY));
        }
        boolean completed = isCompleted(feature);
        if (completed) {
            lines.add(Component.translatable("chunkbasemod.feature.completed").withStyle(ChatFormatting.GREEN));
        }
        lines.add(Component.translatable(completed ? "chunkbasemod.feature.completed.unmark_hint" : "chunkbasemod.feature.completed.hint")
            .withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("chunkbasemod.feature.menu_hint").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        panning = false;
        // The Pin dialog is modal: its widgets only.
        if (pinEditor != null) {
            super.mouseClicked(event, doubleClick);
            applyPendingFocus();
            return true;
        }
        // An open menu takes the click: an entry runs, a click elsewhere closes it (a right-click elsewhere opens it there).
        if (menu.isOpen()) {
            boolean reopen = event.button() == InputConstants.MOUSE_BUTTON_RIGHT && !menu.contains(event.x(), event.y());
            if (!reopen) {
                if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                    menu.click(event.x(), event.y());
                } else if (!menu.contains(event.x(), event.y())) {
                    menu.close();
                }
                return true;
            }
            menu.close();
        }
        // A click on the controls help closes it, even over a widget it covers; elsewhere the map works as usual.
        if (tab == Tab.MAP && helpShown && controlsHelp.contains(event.x(), event.y())) {
            helpShown = false;
            return true;
        }
        if (tab == Tab.MAP && event.button() == InputConstants.MOUSE_BUTTON_LEFT && toast.mouseClicked(event.x(), event.y())) {
            return true;
        }
        // The status panel: its seed line folds or unfolds the details, its "×" clears the marked point; nothing else
        // happens there (no menu, no panning, no point).
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && statusClicked(event.x(), event.y())
            || event.button() == InputConstants.MOUSE_BUTTON_RIGHT && overStatus(event.x(), event.y())) {
            return true;
        }
        boolean handled = super.mouseClicked(event, doubleClick);
        applyPendingFocus();
        if (!handled && tab == Tab.MAP && map != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT && sidebar.mouseClicked(event.x(), event.y())) {
            panning = false;
            return true;
        }
        if (!handled) {
            // A click on the map leaves the Go to fields, so typing no longer goes there.
            setFocused(null);
        }
        // A right-click on the map opens the menu of what is under the mouse; with Shift, on a Feature, it marks the
        // Feature Completed or unmarks it at once instead.
        if (!handled && event.button() == InputConstants.MOUSE_BUTTON_RIGHT && tab == Tab.MAP && map != null && map.isReady()
            && camera != null && !sidebar.contains(event.x(), event.y())
            && children().stream().noneMatch(widget -> widget.isMouseOver(event.x(), event.y()))) {
            Optional<Feature> feature = event.hasShiftDown() || minecraft.hasShiftDown()
                ? closest(drawnIcons, (int) event.x(), (int) event.y(), FEATURE_ICON / 2).map(DrawnIcon::feature) : Optional.empty();
            if (feature.isPresent()) {
                toggleCompleted(feature.get());
            } else {
                openMenu(event.x(), event.y());
            }
            panning = false;
            return true;
        }
        // Only a press on the map itself starts panning, not one on a widget, the sidebar or a tool's panel.
        panning = !handled && tab == Tab.MAP && !sidebar.contains(event.x(), event.y()) && !toolbar.overPanel(event.x(), event.y())
            && !overStatus(event.x(), event.y());
        pressX = event.x();
        pressY = event.y();
        dragged = false;
        return handled;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        // A left click on the map that did not pan it marks the point under the mouse, or, with the measure tool open,
        // sets an end of the measurement instead.
        if (panning && !dragged && event.button() == InputConstants.MOUSE_BUTTON_LEFT && camera != null && map != null) {
            int blockX = (int) Math.floor(camera.blockX(event.x(), width)), blockZ = (int) Math.floor(camera.blockZ(event.y(), height));
            if (event.hasShiftDown() || minecraft.hasShiftDown()) {
                // Shift + click: the biome under the mouse joins the highlighted biomes, or leaves them.
                biomeUnder(event.x(), event.y()).ifPresent(toolbar::toggleHighlighted);
            } else if (toolbar.measuring()) {
                toolbar.measureTool().click(blockX, blockZ);
            } else {
                // On a Feature's icon: selects it (its block is the point); elsewhere: marks the point. A click on the
                // point's cross, or on the selected Feature, clears it (review item F19).
                Optional<Feature> feature = closest(drawnIcons, (int) event.x(), (int) event.y(), FEATURE_ICON / 2).map(DrawnIcon::feature);
                if (feature.isPresent() ? feature.get().equals(selected) : onMarkedPoint(event.x(), event.y())) {
                    clearMarkedPoint();
                } else {
                    selected = feature.orElse(null);
                    markedPoint = feature.map(f -> new int[] {f.blockX(), f.blockZ()}).orElseGet(() -> new int[] {blockX, blockZ});
                }
            }
        }
        if (dragged) {
            toolbar.areaTool().dragEnd();
        }
        panning = false;
        sidebar.mouseReleased();
        return super.mouseReleased(event);
    }

    /** The block X (or Z, {@code x} false) under GUI coordinate {@code at}. */
    private int blockUnder(double at, boolean x) {
        return (int) Math.floor(x ? camera.blockX(at, width) : camera.blockZ(at, height));
    }

    /** True if ({@code x}, {@code y}) is on the cross of the marked point. */
    private boolean onMarkedPoint(double x, double y) {
        if (markedPoint == null) {
            return false;
        }
        double px = camera.screenX(markedPoint[0] + 0.5, width), py = camera.screenY(markedPoint[1] + 0.5, height);
        return Math.abs(px - x) <= 4 && Math.abs(py - y) <= 4;
    }

    /** The screen position of the marked point's cross, {x, y}, or null without one (tests and tooling). */
    public double @Nullable [] markedPointOnScreen() {
        return markedPoint == null ? null : new double[] {camera.screenX(markedPoint[0] + 0.5, width), camera.screenY(markedPoint[1] + 0.5, height)};
    }

    private void applyPendingFocus() {
        GuiEventListener widget = pendingFocus;
        pendingFocus = null;
        if (widget != null && children().contains(widget)) {
            setFocused(widget);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        try {
            return handleKey(event);
        } finally {
            applyPendingFocus();
        }
    }

    private boolean handleKey(KeyEvent event) {
        boolean enterKey = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER;
        if (pinEditor != null) {
            // Esc cancels the dialog, Enter in its name or on a swatch confirms it; Tab and the rest as usual.
            if (event.key() == InputConstants.KEY_ESCAPE) {
                pinEditor.cancel();
                return true;
            }
            if (enterKey && pinEditor.confirmsOnEnter(getFocused())) {
                pinEditor.confirm();
                return true;
            }
            return super.keyPressed(event);
        }
        if (menu.keyPressed(event)) {
            return true;
        }
        // Ctrl + Z: the toast's Undo, while it shows (not while typing, where it is the field's own).
        if (event.key() == InputConstants.KEY_Z && (event.hasControlDown() || minecraft.hasControlDown()) && !(getFocused() instanceof EditBox) && toast.act()) {
            return true;
        }
        if (enterKey && seedEntry.isField(getFocused())) {
            seedEntry.submit();
            return true;
        }
        if (tab == Tab.MAP && map != null) {
            boolean typing = getFocused() instanceof EditBox;
            // The Seed Map key closes the map like Esc (not while typing, where it may be a character).
            boolean escape = event.key() == InputConstants.KEY_ESCAPE
                || !typing && ChunkBaseModClient.openSeedMapKeyName().isPresent() && ChunkBaseModClient.openSeedMapKey().matches(event);
            // Esc first hides the controls help, clears the measurement, leaves the open tool, clears the marked point;
            // only then closes the screen.
            if (escape && helpShown) {
                helpShown = false;
                return true;
            }
            if (escape && toolbar.escape()) {
                return true;
            }
            // Then Esc clears the marked point (and the selected Feature), like the measurement (review item F19).
            if (event.key() == InputConstants.KEY_ESCAPE && markedPoint != null) {
                clearMarkedPoint();
                return true;
            }
            if (escape && event.key() != InputConstants.KEY_ESCAPE) {
                onClose();
                return true;
            }
            if (!typing && mapKey(event)) {
                return true;
            }
            boolean enter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER;
            if (enter && toolbar.isPinNameField(getFocused())) {
                toolbar.commitPinNames();
                setFocused(null);
                return true;
            }
            if (enter && toolbar.isGoToField(getFocused())) {
                toolbar.goTo();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    /**
     * The map's keys while no text field has the focus: H shows or hides the controls help, C centres on the player,
     * the arrow keys and the player's movement keys pan the map.
     */
    private boolean mapKey(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_H) {
            showControlsHelp(!helpShown);
            return true;
        }
        if (key == InputConstants.KEY_C) {
            centreOnPlayer();
            return true;
        }
        if (camera == null) {
            return false;
        }
        int dx = 0, dy = 0;
        if (key == InputConstants.KEY_LEFT || minecraft.options.keyLeft.matches(event)) {
            dx = -1;
        } else if (key == InputConstants.KEY_RIGHT || minecraft.options.keyRight.matches(event)) {
            dx = 1;
        } else if (key == InputConstants.KEY_UP || minecraft.options.keyUp.matches(event)) {
            dy = -1;
        } else if (key == InputConstants.KEY_DOWN || minecraft.options.keyDown.matches(event)) {
            dy = 1;
        }
        if (dx == 0 && dy == 0) {
            return false;
        }
        // The view moves the way the key points: the map slides the other way, as when dragged.
        camera.drag(-dx * KEY_PAN_STEP, -dy * KEY_PAN_STEP);
        return true;
    }

    /** + (or =) zooms in and - zooms out around the centre of the map while no text field has the focus. */
    @Override
    public boolean charTyped(CharacterEvent event) {
        if (tab == Tab.MAP && map != null && camera != null && pinEditor == null && !(getFocused() instanceof EditBox)) {
            int character = event.codepoint();
            if (character == '+' || character == '=' || character == '-') {
                zoomKey(character != '-');
                return true;
            }
        }
        return super.charTyped(event);
    }

    /** Zooms the map in or out one wheel step, around the centre of the map (+ and - keys, tests and tooling). */
    public void zoomKey(boolean in) {
        if (camera != null) {
            camera.zoomAt(in ? WHEEL_ZOOM_STEP : 1 / WHEEL_ZOOM_STEP, width / 2.0, height / 2.0, width, height);
        }
    }

    /** The zoom of the map, in blocks per GUI pixel (tests and tooling). */
    public double blocksPerPixel() {
        return camera == null ? 2 : camera.blocksPerPixel();
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (pinEditor != null) {
            return super.mouseDragged(event, dx, dy);
        }
        if (tab == Tab.MAP && sidebar.mouseDragged(event.y())) {
            return true;
        }
        if (panning && tab == Tab.MAP && camera != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            boolean started = !dragged;
            dragged |= Math.abs(event.x() - pressX) > 2 || Math.abs(event.y() - pressY) > 2;
            if (toolbar.drawsArea()) {
                // "Pin an area": the drag draws the area, from where it was pressed (ticket 37).
                if (dragged && started) {
                    toolbar.areaTool().dragFrom(blockUnder(pressX, true), blockUnder(pressY, false));
                }
                if (dragged) {
                    toolbar.areaTool().dragTo(blockUnder(event.x(), true), blockUnder(event.y(), false));
                }
                return true;
            }
            camera.drag(dx, dy);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (pinEditor != null || menu.isOpen()) {
            return true;
        }
        if (tab == Tab.SETTINGS && scrollY != 0 && settingsTab.mouseScrolled(mouseX, scrollY)) {
            return true;
        }
        if (tab == Tab.MAP && sidebar.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (tab == Tab.MAP && (toolbar.mouseScrolled(mouseX, mouseY, scrollY) || toolbar.overPanel(mouseX, mouseY))) {
            return true;
        }
        if (tab == Tab.MAP && camera != null && scrollY != 0) {
            camera.zoomAt(Math.pow(WHEEL_ZOOM_STEP, scrollY), mouseX, mouseY, width, height);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}
