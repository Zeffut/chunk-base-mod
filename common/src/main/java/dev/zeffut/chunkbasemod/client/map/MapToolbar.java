package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.SettingsStore;
import dev.zeffut.chunkbasemod.map.BiomePalette;
import dev.zeffut.chunkbasemod.map.MapCamera;
import dev.zeffut.chunkbasemod.map.MeasureTool;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.pin.AreaPins;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.Pins;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.NearestBiome;
import dev.zeffut.chunkbasemod.world.NearestFeature;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * The tools of the Map tab, in a row of buttons at the bottom left next to the dimension buttons (or just above them
 * when the window is too narrow), each opening its own small panel above the row; one tool is open at a time, and
 * clicking its button again closes it. Every control is a vanilla widget, reached with Tab and used with Enter.
 * <ul>
 *   <li><b>Go to</b>: X and Z fields and "Go" (or Enter in a field) centre the map on that block of the dimension
 *   shown.</li>
 *   <li><b>Nearest</b>: Feature Kinds of the dimension checked in a {@link SearchablePicker} and "Find": the nearest
 *   checked Feature of any of them from the player (or from the map centre when the player is in another dimension),
 *   searched in the background; the map centres on it, which pulses, and the status panel gives its distance, or that
 *   there is none within {@link #NEAREST_RADIUS}. Once found, a button marks it Completed or unmarks it (the keyboard's
 *   way to the Shift + right-click on the map), and "Pin it" opens the dialog of a new Pin on it (ticket 34, review item
 *   F10). While Completed Features are hidden, searches skip them.</li>
 *   <li><b>Biome</b>: biomes of the dimension checked in a {@link SearchablePicker}: they keep their colour while the
 *   others are dimmed (the tiles are recoloured, not sampled again); stays on when the panel closes. Shift + click on
 *   the map adds or removes the biome under the mouse, panel open or not. "Find nearest" searches the nearest block in
 *   a checked biome ({@link NearestBiome}), centres the map there and marks it; "Next" gives the next patch further
 *   away; "Pin it" opens the dialog of a new Pin there, named after its biome.</li>
 *   <li><b>Pins</b>: the {@link PinsPanel}, to rename, recolour, delete or show the Pins (made from the right-click menu of
 *   the map).</li>
 *   <li><b>Pin an area</b>: the {@link AreaTool} (ticket 37): a rectangle dragged on the map (or typed), the Feature Kinds
 *   checked (those shown on the map at first), the count of what it holds, and a button pinning them all as one Pin
 *   Group.</li>
 *   <li><b>Measure</b>: while open, a click on the map sets the start then the end of a measurement instead of marking
 *   a point; a line and its length in blocks are drawn. Esc clears it, a second Esc leaves the tool.</li>
 * </ul>
 * Dragging pans the map, except while "Pin an area" is open, where it draws the area. The checked biomes and Feature
 * Kinds are kept per dimension in the settings file (ticket 36: closing the map, switching dimension or restarting the
 * game keeps them); results, measurement and typed coordinates are forgotten when the
 * dimension shown changes. Esc empties a picker's filter, then closes the tool.
 * <p>The open tool's result (searching, found, nothing found, the measurement) is written next to the tool, just above
 * its row of action buttons, where no panel covers it (ticket 35, review item F6); a closed tool's result and the
 * highlighted biomes go to the status panel's details ({@link #statusLines()}).
 */
final class MapToolbar {

    /** Nearest searches look this far, in blocks. */
    static final int NEAREST_RADIUS = 10_000;
    static final int ROW_HEIGHT = 16;
    /** Widest a picker gets, in GUI pixels. */
    private static final int PICKER_WIDTH = 210;
    private static final int GAP = 2;
    private static final int MEASURE = 0xFFFF6060;
    private static final int OUTLINE = 0xFF000000;
    private static final int PULSE = 0xFFFFE040;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int ERROR = 0xFFFF7070;
    /** The tool results' colour and backing, as in the status panel before ticket 35. */
    private static final int RESULT_TEXT = 0xFFFFA0A0;
    private static final int RESULT_BACKING = 0xB0101418;

    enum Tool {
        GO_TO("go_to"), NEAREST("nearest"), BIOME("biome"), MEASURE("measure"), PINS("pins"), AREA("area");

        private final String id;

        Tool(String id) {
            this.id = id;
        }

        Component label() {
            return Component.translatable("chunkbasemod.tool." + id);
        }
    }

    /** What the tools act on: the screen. */
    interface Host {
        MapCamera camera();

        void centreOn(double blockX, double blockZ);

        ResourceKey<Level> dimension();

        @Nullable SeedMap map();

        /** The player's block if in the dimension shown, otherwise none (searches start from the map centre). */
        Optional<double[]> playerPosition();

        /** Rebuilds the screen's widgets (a tool opened or closed). */
        void relayout();

        /** The Pins of the world being played, if any. */
        Optional<Pins> pins();

        /** Centres the map on {@code pin}, switching to its dimension if needed. */
        void show(Pin pin);

        /** True if the player marked {@code feature} Completed. */
        boolean isCompleted(Feature feature);

        /** Marks {@code feature} Completed, or unmarks it. */
        void toggleCompleted(Feature feature);

        /** The Features a nearest search leaves out now: the Completed ones while they are hidden. */
        Predicate<Feature> skippedInSearches();

        /** The biome palette of the map (the pickers' swatches). */
        BiomePalette palette();

        /** The player's settings, where the checked biomes and Feature Kinds are kept. */
        SettingsStore settings();

        /**
         * Opens the dialog of a new Pin named {@code name} at block ({@code x}, {@code z}) of the dimension shown, on
         * {@code feature} if any.
         */
        void newPin(Component name, int x, int z, Optional<Pin.FeatureRef> feature);

        /** Opens the edit dialog of {@code pin}. */
        void editPin(Pin pin);

        /** Deletes {@code pin}, with an undo. */
        void deletePin(Pin pin);

        /** The player's position {x, z} if in {@code dimension}. */
        Optional<double[]> player(ResourceKey<Level> dimension);

        /** Gives the keyboard focus to {@code widget}. */
        void focus(GuiEventListener widget);

        /** The Feature Kinds of the dimension shown whose Layer is shown on the map. */
        Set<FeatureKind> shownKinds();

        /** Pins the Features of {@code survey} as one Pin Group, with an undo ("Pin an area"). */
        void pinArea(AreaPins.Survey survey);

        /** Centres the map on the Pins {@code group} (of one dimension). */
        void showGroup(List<Pin> group);

        /** Deletes the Pin Group {@code group}, with an undo. */
        void deleteGroup(Pin.Group group);
    }

    static Component biomeName(ResourceKey<Biome> biome) {
        return Component.translatable(biome.identifier().toLanguageKey("biome"));
    }

    /** A finished search, kept to draw and describe it. */
    record NearestResult(Set<FeatureKind> kinds, NearestFeature nearest, boolean fromPlayer) {
    }

    /**
     * A biome search, started or finished: the {@code index}-th patch (from 1) of {@code biomes} from the same starting
     * block; {@code found} is null while it runs.
     */
    record BiomeResult(Set<ResourceKey<Biome>> biomes, @Nullable NearestBiome found, int index, boolean fromPlayer, double fromX, double fromZ) {
    }

    /**
     * Biomes highlighted (ticket 30) per dimension, as read from the settings (once the map knows its biomes, those it
     * does not know left out); each change is written back to the settings (ticket 36).
     */
    private final Map<ResourceKey<Level>, Set<ResourceKey<Biome>>> highlighted = new HashMap<>();
    /** Feature Kinds checked in the Nearest tool per dimension, as read from the settings; each change is written back. */
    private final Map<ResourceKey<Level>, Set<FeatureKind>> nearestKinds = new HashMap<>();

    private final Host host;
    private @Nullable Tool open;
    private String goToX = "", goToZ = "";
    private boolean goToInvalid;
    private @Nullable CompletableFuture<NearestFeature> search;
    private Set<FeatureKind> searchKinds = Set.of();
    private boolean searchFromPlayer;
    private @Nullable NearestResult nearest;
    private boolean searchFailed;
    private @Nullable CompletableFuture<NearestBiome> biomeSearch;
    /** The biome search running, its {@code found} still null. */
    private @Nullable BiomeResult biomeSearchStart;
    /** The last biome search finished, its {@code found} set. */
    private @Nullable BiomeResult biomeResult;
    private boolean biomeSearchFailed;
    private final SearchablePicker<ResourceKey<Biome>> biomePicker;
    private final SearchablePicker<FeatureKind> kindPicker;
    /** The action buttons of the open picker tool, kept to follow the checked rows without rebuilding the screen. */
    private @Nullable Button findButton, nextButton, pinButton;
    /** The right edge of the map area left free by the sidebar, and the screen width, as of the last layout. */
    private int maxRight, screenWidth;
    private final MeasureTool measure = new MeasureTool();
    private @Nullable EditBox xField, zField;
    private int top;
    /** Height of a line of the open tool's result. */
    static final int RESULT_LINE = 11;
    /** The open tool's result lines as laid out (their count) and where: from {@link #resultTop}, right edge {@link #resultMaxRight}. */
    private int resultRows, resultTop, resultMaxRight;
    /** The result lines as last drawn, {x, y, width, height}, or null (tests and tooling). */
    private int @Nullable [] resultBounds;
    private final PinsPanel pinsPanel;
    private final AreaTool areaTool;
    private @Nullable Font font;

    MapToolbar(Host host) {
        this.host = host;
        this.areaTool = new AreaTool(new AreaTool.Host() {
            @Override
            public MapCamera camera() {
                return host.camera();
            }

            @Override
            public ResourceKey<Level> dimension() {
                return host.dimension();
            }

            @Override
            public @Nullable SeedMap map() {
                return host.map();
            }

            @Override
            public Optional<Pins> pins() {
                return host.pins();
            }

            @Override
            public Set<FeatureKind> shownKinds() {
                return host.shownKinds();
            }

            @Override
            public void pin(AreaPins.Survey survey) {
                host.pinArea(survey);
            }

            @Override
            public void close() {
                open(null);
            }

            @Override
            public void focus(GuiEventListener widget) {
                host.focus(widget);
            }
        }, this::kindEntries);
        this.biomePicker = new SearchablePicker<>(this::biomeEntries, new SearchablePicker.Selection<>() {
            @Override
            public boolean contains(ResourceKey<Biome> biome) {
                return highlightedSet().contains(biome);
            }

            @Override
            public void set(ResourceKey<Biome> biome, boolean checked) {
                setHighlighted(biome, checked);
            }
        }, Component.translatable("chunkbasemod.tool.biome.list"));
        this.kindPicker = new SearchablePicker<>(this::kindEntries, new SearchablePicker.Selection<>() {
            @Override
            public boolean contains(FeatureKind kind) {
                return nearestKinds().contains(kind);
            }

            @Override
            public void set(FeatureKind kind, boolean checked) {
                Set<FeatureKind> kinds = nearestKinds();
                if (checked) {
                    kinds.add(kind);
                } else {
                    kinds.remove(kind);
                }
                kindsChanged();
            }
        }, Component.translatable("chunkbasemod.tool.nearest.list"));
        this.pinsPanel = new PinsPanel(new PinsPanel.Host() {
            @Override
            public Optional<Pins> pins() {
                return host.pins();
            }

            @Override
            public ResourceKey<Level> dimension() {
                return host.dimension();
            }

            @Override
            public void show(Pin pin) {
                host.show(pin);
            }

            @Override
            public void edit(Pin pin) {
                host.editPin(pin);
            }

            @Override
            public void delete(Pin pin) {
                host.deletePin(pin);
            }

            @Override
            public Optional<double[]> player(ResourceKey<Level> dimension) {
                return host.player(dimension);
            }

            @Override
            public void relayout() {
                host.relayout();
            }

            @Override
            public void showGroup(List<Pin> group) {
                host.showGroup(group);
            }

            @Override
            public void deleteGroup(Pin.Group group) {
                host.deleteGroup(group);
            }
        });
    }

    /**
     * Builds the tool buttons from {@code x} on the row at {@code rowY} if they fit before {@code rowRight}, on the
     * row above from the left edge otherwise, then the open tool's panel above them (up to {@code maxRight}); adds them
     * with {@code add}. Returns the right edge of the buttons when they stayed on the row at {@code rowY}, {@code x}
     * otherwise: the room left on that row (for the scale bar, ticket 32).
     */
    int init(Font font, int x, int rowY, int rowRight, int maxRight, int screenWidth, int screenHeight, Consumer<AbstractWidget> add) {
        this.maxRight = maxRight;
        this.screenWidth = screenWidth;
        this.font = font;
        int buttonsWidth = 0;
        for (Tool tool : Tool.values()) {
            buttonsWidth += font.width(tool.label()) + 12 + GAP;
        }
        int rowEnd = x;
        boolean wrapped = x + buttonsWidth > rowRight;
        if (wrapped) {
            x = GAP;
            rowY -= ROW_HEIGHT + GAP;
            // The tools that do not fit before the sidebar go on rows above (a long translation at 854 x 480).
            int rows = 1;
            for (int at = GAP, i = 0; i < Tool.values().length; i++) {
                int width = font.width(Tool.values()[i].label()) + 12;
                if (at > GAP && at + width > maxRight) {
                    rows++;
                    at = GAP;
                }
                at += width + GAP;
            }
            rowY -= (rows - 1) * (ROW_HEIGHT + GAP);
        } else {
            rowEnd = x + buttonsWidth - GAP;
        }
        top = rowY;
        findButton = nextButton = pinButton = null;
        int buttonY = rowY;
        for (Tool tool : Tool.values()) {
            Component label = tool == open ? SeedMapScreen.selectedLabel(tool.label()) : tool.label();
            int width = font.width(tool.label()) + 12;
            if (wrapped && x > GAP && x + width > maxRight) {
                x = GAP;
                buttonY += ROW_HEIGHT + GAP;
            }
            Button button = Button.builder(label, pressed -> toggle(tool))
                .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool." + tool.id + ".tooltip")))
                .bounds(x, buttonY, width, ROW_HEIGHT)
                .build();
            add.accept(button);
            x += button.getWidth() + GAP;
        }
        if (open == null) {
            return rowEnd;
        }
        int panelY = rowY - ROW_HEIGHT - GAP;
        // "Pin an area" has two rows: its corner fields just above the tools, its actions above them.
        int fieldsY = panelY;
        if (open == Tool.AREA) {
            panelY -= ROW_HEIGHT + GAP;
        }
        top = panelY;
        // The result goes between the tool's action row and its list.
        resultRows = resultLines().size();
        resultTop = panelY - GAP - resultRows * RESULT_LINE;
        resultMaxRight = maxRight - GAP;
        int above = (resultRows > 0 ? resultTop : panelY) - GAP;
        switch (open) {
            case GO_TO -> goToPanel(font, panelY, add);
            case NEAREST -> top = nearestPanel(font, panelY, above, maxRight, screenHeight, add);
            case BIOME -> top = biomePanel(font, panelY, above, maxRight, screenHeight, add);
            case PINS -> top = pinsPanel.init(font, panelY, maxRight, add);
            case AREA -> {
                areaTool.init(font, fieldsY, panelY, maxRight, screenWidth, screenHeight, add);
                top = picker(areaTool.picker(), kindEntries().size(), font, above, maxRight, screenHeight, add);
            }
            case MEASURE -> {
                add.accept(Button.builder(Component.translatable("chunkbasemod.tool.measure.clear"), pressed -> measure.clear())
                    .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.measure.clear.tooltip")))
                    .bounds(GAP, panelY, font.width(Component.translatable("chunkbasemod.tool.measure.clear")) + 12, ROW_HEIGHT).build());
                top = resultRows > 0 ? resultTop - 2 : panelY;
            }
        }
        return rowEnd;
    }

    private void goToPanel(Font font, int y, Consumer<AbstractWidget> add) {
        int x = GAP;
        if (goToX.isEmpty() && goToZ.isEmpty()) {
            goToX = Long.toString(Math.round(host.camera().centreX()));
            goToZ = Long.toString(Math.round(host.camera().centreZ()));
        }
        xField = field(font, x + 10, y, "X", goToX, value -> goToX = value, add);
        add.accept(label(font, "X", x, y));
        x += 10 + xField.getWidth() + 4;
        add.accept(label(font, "Z", x, y));
        zField = field(font, x + 10, y, "Z", goToZ, value -> goToZ = value, add);
        x += 10 + zField.getWidth() + 4;
        Component go = Component.translatable("chunkbasemod.tool.go_to.go");
        add.accept(Button.builder(go, pressed -> goTo())
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.go_to.go.tooltip")))
            .bounds(x, y, font.width(go) + 12, ROW_HEIGHT).build());
    }

    private EditBox field(Font font, int x, int y, String axis, String value, Consumer<String> responder, Consumer<AbstractWidget> add) {
        EditBox field = new EditBox(font, x, y, 56, ROW_HEIGHT, Component.translatable("chunkbasemod.tool.go_to.field", axis));
        field.setMaxLength(9);
        field.setValue(value);
        field.setTextColor(goToInvalid ? ERROR : EditBox.DEFAULT_TEXT_COLOR);
        field.setResponder(text -> {
            responder.accept(text);
            goToInvalid = false;
            field.setTextColor(EditBox.DEFAULT_TEXT_COLOR);
        });
        field.setTooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.go_to.field.tooltip", axis)));
        add.accept(field);
        return field;
    }

    private static StringWidget label(Font font, String text, int x, int y) {
        return new StringWidget(x, y + 4, 8, 9, Component.literal(text), font);
    }

    /** The Feature Kinds of the dimension shown, in their order, with their icons. */
    private List<SearchablePicker.Entry<FeatureKind>> kindEntries() {
        return Arrays.stream(FeatureKind.values()).filter(kind -> kind.dimension().equals(host.dimension()))
            .map(kind -> new SearchablePicker.Entry<>(kind, kindName(kind), Constants.MOD_ID + ":" + kind.id(),
                (graphics, x, y) -> FeatureIcons.draw(graphics, kind, x - 1, y - 1, 12, 0xFFFFFFFF)))
            .toList();
    }

    /** The biomes of the dimension shown, by translated name, with their map colours. */
    private List<SearchablePicker.Entry<ResourceKey<Biome>>> biomeEntries() {
        SeedMap map = host.map();
        if (map == null) {
            return List.of();
        }
        BiomePalette palette = host.palette();
        return map.biomes().stream()
            .map(biome -> new SearchablePicker.Entry<>(biome, biomeName(biome), biome.identifier().toString(),
                SearchablePicker.Icon.swatch(palette.argb(biome.identifier().toString()))))
            .sorted(Comparator.comparing(entry -> PickerFilter.fold(entry.name().getString())))
            .toList();
    }

    /**
     * Lays {@code picker} out above the action row at {@code actionsY}: as many rows as fit between the lower part of
     * the screen (the status panel keeps its top lines) and the action row, 12 at most. Returns the panel's top.
     */
    private int picker(SearchablePicker<?> picker, int rowCount, Font font, int actionsY, int maxRight, int screenHeight,
                       Consumer<AbstractWidget> add) {
        int bottom = actionsY - 2;
        int minTop = Math.max(30, screenHeight * 3 / 10);
        int wanted = SearchablePicker.height(Math.clamp(rowCount, 3, 12));
        int pickerTop = Math.max(minTop, bottom - wanted);
        int width = Math.min(PICKER_WIDTH, maxRight - 3 * GAP);
        picker.init(font, GAP + 2, pickerTop, width, bottom, add, host::focus);
        return pickerTop - 2;
    }

    private int nearestPanel(Font font, int y, int above, int maxRight, int screenHeight, Consumer<AbstractWidget> add) {
        List<SearchablePicker.Entry<FeatureKind>> kinds = kindEntries();
        if (kinds.isEmpty()) {
            return y;
        }
        Component find = Component.translatable("chunkbasemod.tool.nearest.find");
        int findWidth = font.width(find) + 12;
        findButton = Button.builder(find, pressed -> findNearest())
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.nearest.find.tooltip", NEAREST_RADIUS)))
            .bounds(GAP, y, findWidth, ROW_HEIGHT).build();
        add.accept(findButton);
        refreshButtons();
        Optional<Feature> found = nearest == null ? Optional.empty() : nearest.nearest().feature();
        if (found.isPresent()) {
            Feature feature = found.get();
            String key = host.isCompleted(feature) ? "chunkbasemod.tool.nearest.unmark" : "chunkbasemod.tool.nearest.mark";
            Component label = Component.translatable(key);
            int x = GAP + findWidth + GAP;
            add.accept(Button.builder(label, pressed -> host.toggleCompleted(feature))
                .tooltip(Tooltip.create(Component.translatable(key + ".tooltip")))
                .bounds(x, y, font.width(label) + 12, ROW_HEIGHT).build());
            x += font.width(label) + 12 + GAP;
            Component pin = Component.translatable("chunkbasemod.tool.nearest.pin");
            Button pinIt = Button.builder(pin, pressed -> host.newPin(kindName(feature.kind()), feature.blockX(), feature.blockZ(),
                    Optional.of(new Pin.FeatureRef(feature.kind().id(), feature.blockX(), feature.blockZ()))))
                .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.nearest.pin.tooltip")))
                .bounds(x, y, font.width(pin) + 12, ROW_HEIGHT).build();
            pinIt.active = host.pins().isPresent();
            add.accept(pinIt);
        }
        return picker(kindPicker, kinds.size(), font, above, maxRight, screenHeight, add);
    }

    private int biomePanel(Font font, int y, int above, int maxRight, int screenHeight, Consumer<AbstractWidget> add) {
        int x = GAP;
        Component find = Component.translatable("chunkbasemod.tool.biome.find");
        findButton = Button.builder(find, pressed -> findNearestBiome())
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.biome.find.tooltip", NEAREST_RADIUS)))
            .bounds(x, y, font.width(find) + 12, ROW_HEIGHT).build();
        add.accept(findButton);
        x += findButton.getWidth() + GAP;
        Component next = Component.translatable("chunkbasemod.tool.biome.next");
        nextButton = Button.builder(next, pressed -> nextBiome())
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.biome.next.tooltip", NearestBiome.PATCH_RADIUS)))
            .bounds(x, y, font.width(next) + 12, ROW_HEIGHT).build();
        add.accept(nextButton);
        x += nextButton.getWidth() + GAP;
        Component pin = Component.translatable("chunkbasemod.tool.biome.pin");
        pinButton = Button.builder(pin, pressed -> pinBiomeResult())
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.biome.pin.tooltip")))
            .bounds(x, y, font.width(pin) + 12, ROW_HEIGHT).build();
        add.accept(pinButton);
        refreshButtons();
        return picker(biomePicker, biomeEntries().size(), font, above, maxRight, screenHeight, add);
    }

    /**
     * With a picker open on the left, moves the view so that block ({@code blockX}, {@code blockZ}), just centred, is
     * drawn in the middle of the map area between the picker and the sidebar instead of under the picker.
     */
    private void showBesidePanel(double blockX, double blockZ) {
        SearchablePicker<?> picker = openPicker();
        if (picker == null || screenWidth <= 0) {
            return;
        }
        double shift = (picker.right() + 2 + maxRight) / 2.0 - screenWidth / 2.0;
        if (shift > 0) {
            host.centreOn(blockX - shift * host.camera().blocksPerPixel(), blockZ);
        }
    }

    /** Greys out the action buttons that have nothing to act on (nothing checked, no result, a search running). */
    private void refreshButtons() {
        if (open == Tool.NEAREST && findButton != null) {
            findButton.active = !nearestKinds().isEmpty();
        } else if (open == Tool.BIOME && findButton != null) {
            findButton.active = !highlightedSet().isEmpty();
            if (nextButton != null) {
                nextButton.active = canFindNextBiome();
            }
            if (pinButton != null) {
                pinButton.active = biomeResult != null && biomeResult.found().spot().isPresent() && host.pins().isPresent();
            }
        }
    }

    private static Component kindName(FeatureKind kind) {
        return Component.translatable("chunkbasemod.feature." + kind.id());
    }

    private void toggle(Tool tool) {
        if (open == Tool.PINS) {
            pinsPanel.commitDrafts();
        }
        if (open == Tool.MEASURE && tool != Tool.MEASURE) {
            measure.clear();
        }
        if (open == Tool.AREA) {
            areaTool.reset();
        }
        if (open == tool) {
            if (tool == Tool.MEASURE) {
                measure.clear();
            }
            open = null;
        } else {
            open = tool;
            // Typing goes straight to the filter of a picker.
            if (tool == Tool.BIOME) {
                biomePicker.focusFilterNext();
            } else if (tool == Tool.NEAREST) {
                kindPicker.focusFilterNext();
            } else if (tool == Tool.AREA) {
                areaTool.opened();
            }
        }
        host.relayout();
    }

    /** Opens {@code tool}, or closes every tool with null (tests and tooling). */
    void open(@Nullable Tool tool) {
        if (open != tool) {
            toggle(tool == null ? open : tool);
        }
    }

    @Nullable Tool openTool() {
        return open;
    }

    /** Top of the toolbar (and its open panel), in GUI pixels. */
    int top() {
        return top;
    }

    /** True while "Pin an area" is open: a drag on the map draws the area instead of panning. */
    boolean drawsArea() {
        return open == Tool.AREA;
    }

    /** The "Pin an area" tool (its state outlives its panel). */
    AreaTool areaTool() {
        return areaTool;
    }

    /** True while the measure tool is open: clicks on the map measure instead of marking a point. */
    boolean measuring() {
        return open == Tool.MEASURE;
    }

    MeasureTool measureTool() {
        return measure;
    }

    /**
     * The biomes highlighted in the dimension shown (a live, modifiable set, written back with {@link #highlightChanged}).
     * Read from the settings; kept once the map knows its biomes, the unknown ones left out.
     */
    private Set<ResourceKey<Biome>> highlightedSet() {
        ResourceKey<Level> dimension = host.dimension();
        Set<ResourceKey<Biome>> kept = highlighted.get(dimension);
        if (kept != null) {
            return kept;
        }
        Set<ResourceKey<Biome>> read = new LinkedHashSet<>(host.settings().get().highlightedBiomes(dimension));
        SeedMap map = host.map();
        if (map != null && map.isReady()) {
            read.retainAll(Set.copyOf(map.biomes()));
            highlighted.put(dimension, read);
        }
        return read;
    }

    /** Writes the biomes highlighted in the dimension shown to the settings. */
    private void highlightChanged(Set<ResourceKey<Biome>> biomes) {
        ResourceKey<Level> dimension = host.dimension();
        host.settings().update(settings -> settings.withHighlightedBiomes(dimension, biomes));
        refreshButtons();
    }

    /** The biomes highlighted in the dimension shown. */
    Set<ResourceKey<Biome>> highlighted() {
        return Set.copyOf(highlightedSet());
    }

    /** Highlights {@code biome}, or stops highlighting it. */
    void setHighlighted(ResourceKey<Biome> biome, boolean highlighted) {
        Set<ResourceKey<Biome>> set = highlightedSet();
        if (highlighted) {
            set.add(biome);
        } else {
            set.remove(biome);
        }
        highlightChanged(set);
    }

    /** Shift + click on the map: adds {@code biome} to the highlighted biomes, or removes it. */
    void toggleHighlighted(ResourceKey<Biome> biome) {
        setHighlighted(biome, !highlightedSet().contains(biome));
    }

    /**
     * The Feature Kinds checked in the Nearest tool for the dimension shown (a live set, written back with
     * {@link #kindsChanged}; read from the settings, where the first kind of the dimension is the default).
     */
    private Set<FeatureKind> nearestKinds() {
        return nearestKinds.computeIfAbsent(host.dimension(), dimension -> {
            Set<FeatureKind> kinds = EnumSet.noneOf(FeatureKind.class);
            kinds.addAll(host.settings().get().nearestKinds(dimension));
            return kinds;
        });
    }

    /** Writes the Feature Kinds checked for the dimension shown to the settings. */
    private void kindsChanged() {
        ResourceKey<Level> dimension = host.dimension();
        Set<FeatureKind> kinds = nearestKinds();
        host.settings().update(settings -> settings.withNearestKinds(dimension, kinds));
        refreshButtons();
    }

    /** Checks exactly {@code kinds} in the Nearest tool for the dimension shown (tests and tooling). */
    void checkKinds(Set<FeatureKind> kinds) {
        Set<FeatureKind> checked = nearestKinds();
        checked.clear();
        checked.addAll(kinds);
        kindsChanged();
    }

    /** The Feature Kinds checked in the Nearest tool for the dimension shown. */
    Set<FeatureKind> checkedKinds() {
        Set<FeatureKind> kinds = nearestKinds();
        return kinds.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(kinds));
    }

    Optional<NearestResult> nearest() {
        return Optional.ofNullable(nearest);
    }

    /** The last biome search finished, if any. */
    Optional<BiomeResult> biomeResult() {
        return Optional.ofNullable(biomeResult);
    }

    boolean searchingBiome() {
        return biomeSearch != null && !biomeSearch.isDone();
    }

    /** The picker of the open tool, if it has one. */
    private @Nullable SearchablePicker<?> openPicker() {
        return open == Tool.BIOME ? biomePicker : open == Tool.NEAREST ? kindPicker : open == Tool.AREA ? areaTool.picker() : null;
    }

    /** The screen rectangle {x, y, width, height} of a biome's row in the open Biome picker, if in view (tests). */
    int @Nullable [] biomeRow(ResourceKey<Biome> biome) {
        return open == Tool.BIOME ? biomePicker.rowBounds(biome) : null;
    }

    /** The screen rectangle of a Feature Kind's row in the open Nearest or "Pin an area" picker, if in view (tests). */
    int @Nullable [] kindRow(FeatureKind kind) {
        return open == Tool.NEAREST ? kindPicker.rowBounds(kind) : open == Tool.AREA ? areaTool.picker().rowBounds(kind) : null;
    }

    /** The ids of the rows the open picker's filter shows (tests). */
    List<String> pickerRows() {
        SearchablePicker<?> picker = openPicker();
        return picker == null ? List.of() : picker.shown().stream().map(SearchablePicker.Entry::id).toList();
    }

    /** True if the open picker's filter field has the focus (tests). */
    boolean pickerFilterFocused() {
        SearchablePicker<?> picker = openPicker();
        return picker != null && picker.field() != null && picker.field().isFocused();
    }

    /** Scrolls the open picker's list when the mouse is over it; true if it was. */
    boolean mouseScrolled(double x, double y, double scrollY) {
        SearchablePicker<?> picker = openPicker();
        return picker != null && picker.mouseScrolled(x, y, scrollY);
    }

    /** True if ({@code x}, {@code y}) is over the open picker's panel or the Pins panel. */
    boolean overPanel(double x, double y) {
        SearchablePicker<?> picker = openPicker();
        return picker != null && picker.contains(x, y) || overPinsPanel(x, y) || overResult(x, y);
    }

    boolean searching() {
        return search != null && !search.isDone();
    }

    /** Centres the map on the typed block; false (and the fields turn red) if they are not whole numbers. */
    boolean goTo() {
        try {
            int x = Integer.parseInt(goToX.trim()), z = Integer.parseInt(goToZ.trim());
            host.centreOn(x + 0.5, z + 0.5);
            goToInvalid = false;
            return true;
        } catch (NumberFormatException e) {
            goToInvalid = true;
            if (xField != null && zField != null) {
                xField.setTextColor(ERROR);
                zField.setTextColor(ERROR);
            }
            return false;
        }
    }

    /** True if {@code widget} is the name field of a Pin (Enter there renames it). */
    boolean isPinNameField(@Nullable Object widget) {
        return open == Tool.PINS && pinsPanel.isNameField(widget);
    }

    /** Applies the Pin names being typed (Enter in a name field, the screen closing). */
    void commitPinNames() {
        pinsPanel.commitDrafts();
    }

    /** True if {@code widget} is one of the Go to fields (Enter there means "Go"). */
    boolean isGoToField(@Nullable Object widget) {
        return widget != null && (widget == xField || widget == zField);
    }

    /** Starts the nearest search for the chosen kind (the "Find" button, tests and tooling). */
    void findNearest() {
        SeedMap map = host.map();
        Set<FeatureKind> kinds = checkedKinds();
        if (map == null || kinds.isEmpty()) {
            return;
        }
        Optional<double[]> player = host.playerPosition();
        double[] from = player.orElseGet(() -> new double[] {host.camera().centreX(), host.camera().centreZ()});
        searchKinds = kinds;
        searchFromPlayer = player.isPresent();
        searchFailed = false;
        nearest = null;
        search = map.nearest(kinds, from[0], from[1], NEAREST_RADIUS, host.skippedInSearches());
    }

    /** Starts the search of the nearest block in a highlighted biome ("Find nearest", tests and tooling). */
    void findNearestBiome() {
        SeedMap map = host.map();
        Set<ResourceKey<Biome>> biomes = highlighted();
        if (map == null || biomes.isEmpty()) {
            return;
        }
        Optional<double[]> player = host.playerPosition();
        double[] from = player.orElseGet(() -> new double[] {host.camera().centreX(), host.camera().centreZ()});
        startBiomeSearch(map, new BiomeResult(biomes, null, 1, player.isPresent(), from[0], from[1]), NearestBiome.Exclusions.none());
    }

    /** True if "Next" can look for another patch: a patch was found for the biomes highlighted now. */
    private boolean canFindNextBiome() {
        return biomeResult != null && biomeResult.found().spot().isPresent() && biomeResult.biomes().equals(highlighted()) && !searchingBiome();
    }

    /** Looks for the next patch of the same biomes, further from the same block ("Next", tests and tooling). */
    void nextBiome() {
        SeedMap map = host.map();
        if (map == null || !canFindNextBiome()) {
            return;
        }
        BiomeResult last = biomeResult;
        startBiomeSearch(map, new BiomeResult(last.biomes(), null, last.index() + 1, last.fromPlayer(), last.fromX(), last.fromZ()),
            last.found().excluding());
    }

    private void startBiomeSearch(SeedMap map, BiomeResult start, NearestBiome.Exclusions excluded) {
        biomeSearchStart = start;
        biomeSearchFailed = false;
        biomeSearch = map.nearestBiome(start.biomes(), start.fromX(), start.fromZ(), NEAREST_RADIUS, excluded);
        refreshButtons();
    }

    /** Opens the dialog of a new Pin on the biome block found, named after its biome ("Pin it"). */
    void pinBiomeResult() {
        if (biomeResult != null) {
            biomeResult.found().spot().ifPresent(spot -> host.newPin(biomeName(spot.biome()), spot.blockX(), spot.blockZ(), Optional.empty()));
        }
    }

    /** Each frame: takes a finished search, centring the map on its Feature. */
    void tick() {
        if (open != null && resultLines().size() != resultRows) {
            // A search started or ended: room for its line next to the tool.
            host.relayout();
        }
        tickBiomeSearch();
        if (open == Tool.AREA && font != null) {
            areaTool.tick(font);
        }
        CompletableFuture<NearestFeature> running = search;
        if (running == null || !running.isDone()) {
            return;
        }
        search = null;
        try {
            NearestFeature found = running.join();
            nearest = new NearestResult(searchKinds, found, searchFromPlayer);
            if (open == Tool.NEAREST) {
                // Shows the Completed button for what was found.
                host.relayout();
            }
            found.feature().ifPresent(feature -> {
                host.centreOn(feature.blockX() + 0.5, feature.blockZ() + 0.5);
                // Close enough for the Feature icons to be drawn.
                MapCamera camera = host.camera();
                if (camera.blocksPerPixel() > 8) {
                    // Zooms about the centre (a map area of size 0 has its centre at 0, 0).
                    camera.zoomAt(4 / camera.blocksPerPixel(), 0, 0, 0, 0);
                }
                showBesidePanel(feature.blockX() + 0.5, feature.blockZ() + 0.5);
            });
        } catch (CancellationException | CompletionException e) {
            if (!(e instanceof CancellationException)) {
                Constants.LOG.error("Nearest Feature search failed", e);
                searchFailed = true;
            }
        }
    }

    /** Takes a finished biome search: the map centres on the block found. */
    private void tickBiomeSearch() {
        CompletableFuture<NearestBiome> running = biomeSearch;
        if (running == null || !running.isDone()) {
            return;
        }
        biomeSearch = null;
        BiomeResult start = biomeSearchStart;
        biomeSearchStart = null;
        try {
            NearestBiome found = running.join();
            if (start == null) {
                return;
            }
            biomeResult = new BiomeResult(start.biomes(), found, start.index(), start.fromPlayer(), start.fromX(), start.fromZ());
            found.spot().ifPresent(spot -> {
                host.centreOn(spot.blockX() + 0.5, spot.blockZ() + 0.5);
                showBesidePanel(spot.blockX() + 0.5, spot.blockZ() + 0.5);
            });
        } catch (CancellationException | CompletionException e) {
            if (!(e instanceof CancellationException)) {
                Constants.LOG.error("Nearest biome search failed", e);
                biomeSearchFailed = true;
            }
        }
        refreshButtons();
    }

    /** Forgets what belongs to the dimension shown (results, searches, measurement); the checked lists stay. */
    void dimensionChanged() {
        nearest = null;
        biomeResult = null;
        biomeSearchStart = null;
        if (biomeSearch != null) {
            biomeSearch.cancel(false);
            biomeSearch = null;
        }
        if (search != null) {
            search.cancel(false);
            search = null;
        }
        measure.clear();
        goToX = "";
        goToZ = "";
        areaTool.reset();
        if (open == Tool.AREA) {
            areaTool.opened();
        }
    }

    /** Esc: clears the measurement, then leaves the measure tool, then closes the open panel; false if nothing to do. */
    boolean escape() {
        if (open == Tool.MEASURE && measure.clear()) {
            return true;
        }
        SearchablePicker<?> picker = openPicker();
        if (picker != null && picker.escape()) {
            return true;
        }
        if (open == Tool.AREA && areaTool.escape()) {
            return true;
        }
        if (open != null) {
            toggle(open);
            return true;
        }
        return false;
    }

    /**
     * Lines for the status panel's details: the result of a closed tool (the open one's is written next to it) and the
     * highlighted biomes.
     */
    List<Component> statusLines() {
        List<Component> lines = new ArrayList<>();
        if (open != Tool.NEAREST) {
            lines.addAll(nearestLines());
        }
        if (open != Tool.BIOME) {
            lines.addAll(biomeLines());
        }
        Set<ResourceKey<Biome>> highlighted = highlighted();
        if (!highlighted.isEmpty()) {
            Component names = highlighted.size() <= 3
                ? Component.literal(String.join(", ", highlighted.stream().map(biome -> biomeName(biome).getString()).sorted().toList()))
                : Component.translatable("chunkbasemod.tool.biome.count", highlighted.size());
            lines.add(Component.translatable("chunkbasemod.tool.biome.highlighted", names));
        }
        return lines;
    }

    /** The open tool's result, written next to it: its search running, what it found, or the measurement. */
    List<Component> resultLines() {
        if (open == null) {
            return List.of();
        }
        return switch (open) {
            case NEAREST -> nearestLines();
            case BIOME -> biomeLines();
            case MEASURE -> List.of(measure.measurement().map(MapToolbar::distanceText).orElseGet(() -> Component.translatable(
                measure.start().isPresent() ? "chunkbasemod.tool.measure.end" : "chunkbasemod.tool.measure.start")));
            case AREA -> areaTool.resultLines();
            case GO_TO, PINS -> List.of();
        };
    }

    /** The open picker's panel, {x, y, width, height}, or null without one (tests and tooling). */
    int @Nullable [] pickerBounds() {
        SearchablePicker<?> picker = openPicker();
        return picker == null ? null : picker.bounds();
    }

    /** The result lines as last drawn next to the open tool, {x, y, width, height}, or null (tests and tooling). */
    int @Nullable [] resultBounds() {
        return resultBounds;
    }

    /** The nearest Feature search: running, failed, or what it found. */
    private List<Component> nearestLines() {
        List<Component> lines = new ArrayList<>();
        if (searching()) {
            lines.add(searchKinds.size() == 1
                ? Component.translatable("chunkbasemod.tool.nearest.searching", kindName(searchKinds.iterator().next()))
                : Component.translatable("chunkbasemod.tool.nearest.searching.many", searchKinds.size()));
        } else if (searchFailed) {
            lines.add(Component.translatable("chunkbasemod.tool.nearest.failed"));
        } else if (nearest != null) {
            NearestResult result = nearest;
            lines.add(result.nearest().feature().<Component>map(feature -> Component.translatable(
                    result.fromPlayer() ? "chunkbasemod.tool.nearest.found.player" : "chunkbasemod.tool.nearest.found.centre",
                    kindName(feature.kind()), feature.blockX(), feature.blockZ(), Math.round(result.nearest().distance())))
                .orElseGet(() -> result.kinds().size() == 1
                    ? Component.translatable("chunkbasemod.tool.nearest.none", kindName(result.kinds().iterator().next()), result.nearest().maxRadius())
                    : Component.translatable("chunkbasemod.tool.nearest.none.many", result.nearest().maxRadius())));
        }
        return lines;
    }

    /** The nearest biome search: running, failed, or what it found. */
    private List<Component> biomeLines() {
        if (searchingBiome()) {
            return List.of(Component.translatable("chunkbasemod.tool.biome.searching"));
        } else if (biomeSearchFailed) {
            return List.of(Component.translatable("chunkbasemod.tool.nearest.failed"));
        } else if (biomeResult != null) {
            return List.of(biomeResultText(biomeResult));
        }
        return List.of();
    }

    /** "Nearest Desert: X -524  Z -1052, 1019 blocks from you", "Next Desert (#2): ...", or that there is none (further). */
    static Component biomeResultText(BiomeResult result) {
        NearestBiome found = result.found();
        String place = result.fromPlayer() ? "player" : "centre";
        return found.spot().<Component>map(spot -> result.index() == 1
                ? Component.translatable("chunkbasemod.tool.biome.found." + place, biomeName(spot.biome()), spot.blockX(), spot.blockZ(),
                    Math.round(found.distance()))
                : Component.translatable("chunkbasemod.tool.biome.next_found." + place, biomeName(spot.biome()), result.index(), spot.blockX(),
                    spot.blockZ(), Math.round(found.distance())))
            .orElseGet(() -> Component.translatable(result.index() == 1 ? "chunkbasemod.tool.biome.none" : "chunkbasemod.tool.biome.no_more",
                found.maxRadius()));
    }

    /** "Distance: 345 blocks (X 300, Z 170)". */
    static Component distanceText(MeasureTool.Measurement measurement) {
        return Component.translatable("chunkbasemod.tool.measure.distance", Math.round(measurement.distance()), measurement.dx(), measurement.dz());
    }

    /**
     * Draws the tools' marks on the map: the found Feature (its icon, pulsing frame) and the measurement (a line to the
     * mouse until the second click, and its length).
     */
    void extract(GuiGraphicsExtractor graphics, Font font, int width, int height, int mouseX, int mouseY) {
        MapCamera camera = host.camera();
        if (open == Tool.PINS) {
            pinsPanel.extract(graphics, font);
        }
        if (nearest != null) {
            nearest.nearest().feature().ifPresent(feature -> drawFound(graphics, camera, feature, width, height));
        }
        if (biomeResult != null) {
            biomeResult.found().spot().ifPresent(spot -> drawBiomeSpot(graphics, camera, spot, width, height));
        }
        if (open == Tool.AREA) {
            areaTool.extract(graphics, font, width, height);
        }
        SearchablePicker<?> picker = openPicker();
        if (picker != null) {
            picker.extractBacking(graphics);
        }
        extractResult(graphics, font, mouseX, mouseY);
        if (open == Tool.MEASURE) {
            int blockX = (int) Math.floor(camera.blockX(mouseX, width)), blockZ = (int) Math.floor(camera.blockZ(mouseY, height));
            measure.preview(blockX, blockZ).ifPresent(m -> drawMeasurement(graphics, font, camera, m, width, height));
        }
    }

    /**
     * The open tool's result, on a dark backing above its action row, each line cut to the room left of the sidebar (in
     * full in a tooltip when cut).
     */
    private void extractResult(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        List<Component> lines = resultLines();
        resultBounds = null;
        if (lines.isEmpty() || lines.size() != resultRows) {
            return;
        }
        int maxWidth = Math.max(40, resultMaxRight - GAP - 8);
        int textWidth = lines.stream().mapToInt(font::width).max().orElse(0);
        int width = Math.min(maxWidth, textWidth) + 8;
        int height = resultRows * RESULT_LINE + 2;
        graphics.fill(GAP, resultTop - 1, GAP + width, resultTop - 1 + height, RESULT_BACKING);
        Component cut = null;
        for (int i = 0; i < lines.size(); i++) {
            Component line = lines.get(i);
            int y = resultTop + 1 + i * RESULT_LINE;
            if (font.width(line) > maxWidth) {
                graphics.text(font, font.plainSubstrByWidth(line.getString(), maxWidth - font.width("...")) + "...", GAP + 4, y, RESULT_TEXT);
                if (mouseX >= GAP && mouseX < GAP + width && mouseY >= y - 1 && mouseY < y + RESULT_LINE - 1) {
                    cut = line;
                }
            } else {
                graphics.text(font, line, GAP + 4, y, RESULT_TEXT);
            }
        }
        if (cut != null) {
            graphics.setComponentTooltipForNextFrame(font, List.of(cut), mouseX, mouseY);
        }
        resultBounds = new int[] {GAP, resultTop - 1, width, height};
    }

    /** True if ({@code x}, {@code y}) is over the open tool's result (no map tooltip or click there). */
    boolean overResult(double x, double y) {
        int[] box = resultBounds;
        return box != null && x >= box[0] && x < box[0] + box[2] && y >= box[1] && y < box[1] + box[3];
    }

    /** Draws what goes over the tools' widgets: the Pins panel's colours. */
    void extractOverWidgets(GuiGraphicsExtractor graphics) {
        if (open == Tool.PINS) {
            pinsPanel.extractSwatches(graphics);
        }
    }

    /** The Pins panel's backing, {x, y, width, height}, while it is open (tests and tooling). */
    int @Nullable [] pinsPanelBacking() {
        return open == Tool.PINS ? pinsPanel.backing() : null;
    }

    /** The Pins panel's empty message as wrapped, while it is open (tests and tooling). */
    List<String> pinsPanelEmptyMessage() {
        return open == Tool.PINS ? pinsPanel.emptyMessage() : List.of();
    }

    /** True if ({@code x}, {@code y}) is over the Pins panel's backing (no map tooltip or panning there). */
    private boolean overPinsPanel(double x, double y) {
        int[] box = pinsPanelBacking();
        return box != null && x >= box[0] && x < box[0] + box[2] && y >= box[1] && y < box[1] + box[3];
    }

    private static void drawFound(GuiGraphicsExtractor graphics, MapCamera camera, Feature feature, int width, int height) {
        int x = (int) Math.round(camera.screenX(feature.blockX() + 0.5, width));
        int y = (int) Math.round(camera.screenY(feature.blockZ() + 0.5, height));
        int half = FeatureIcons.TEXTURE_SIZE / 2;
        FeatureIcons.draw(graphics, feature.kind(), x - half, y - half, FeatureIcons.TEXTURE_SIZE, 0xFFFFFFFF);
        // A frame breathing between 12 and 18 pixels from the icon's centre, twice a second.
        int pulse = 12 + (int) Math.round(3 + 3 * Math.sin(Util.getMillis() / 1000.0 * 4 * Math.PI));
        graphics.outline(x - pulse - 1, y - pulse - 1, 2 * pulse + 3, 2 * pulse + 3, OUTLINE);
        graphics.outline(x - pulse, y - pulse, 2 * pulse + 1, 2 * pulse + 1, PULSE);
        graphics.outline(x - pulse + 1, y - pulse + 1, 2 * pulse - 1, 2 * pulse - 1, OUTLINE);
    }

    /** A cross on the block found, in a pulsing frame like a found Feature's. */
    private static void drawBiomeSpot(GuiGraphicsExtractor graphics, MapCamera camera, NearestBiome.Spot spot, int width, int height) {
        int x = (int) Math.round(camera.screenX(spot.blockX() + 0.5, width));
        int y = (int) Math.round(camera.screenY(spot.blockZ() + 0.5, height));
        graphics.fill(x - 6, y - 1, x + 7, y + 2, OUTLINE);
        graphics.fill(x - 1, y - 6, x + 2, y + 7, OUTLINE);
        graphics.fill(x - 5, y, x + 6, y + 1, PULSE);
        graphics.fill(x, y - 5, x + 1, y + 6, PULSE);
        int pulse = 9 + (int) Math.round(2 + 2 * Math.sin(Util.getMillis() / 1000.0 * 4 * Math.PI));
        graphics.outline(x - pulse - 1, y - pulse - 1, 2 * pulse + 3, 2 * pulse + 3, OUTLINE);
        graphics.outline(x - pulse, y - pulse, 2 * pulse + 1, 2 * pulse + 1, PULSE);
        graphics.outline(x - pulse + 1, y - pulse + 1, 2 * pulse - 1, 2 * pulse - 1, OUTLINE);
    }

    private static void drawMeasurement(GuiGraphicsExtractor graphics, Font font, MapCamera camera, MeasureTool.Measurement m, int width, int height) {
        int x1 = (int) Math.round(camera.screenX(m.x1() + 0.5, width)), y1 = (int) Math.round(camera.screenY(m.z1() + 0.5, height));
        int x2 = (int) Math.round(camera.screenX(m.x2() + 0.5, width)), y2 = (int) Math.round(camera.screenY(m.z2() + 0.5, height));
        line(graphics, x1, y1, x2, y2, OUTLINE, 1);
        line(graphics, x1, y1, x2, y2, MEASURE, 0);
        endpoint(graphics, x1, y1);
        endpoint(graphics, x2, y2);
        String text = I18n.get("chunkbasemod.tool.measure.length", Math.round(m.distance()));
        int textX = (x1 + x2) / 2 - font.width(text) / 2, textY = (y1 + y2) / 2 - 14;
        graphics.fill(textX - 2, textY - 2, textX + font.width(text) + 2, textY + 10, 0xC0101418);
        graphics.text(font, text, textX, textY, TEXT);
    }

    private static void endpoint(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.fill(x - 3, y - 3, x + 4, y + 4, OUTLINE);
        graphics.fill(x - 2, y - 2, x + 3, y + 3, MEASURE);
    }

    /** A line of square dots, {@code grow} pixels wider on each side (for an outline). */
    private static void line(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2, int colour, int grow) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        // At most one dot per pixel, and no more than a few thousand for a line far off screen.
        steps = Math.min(steps, 4096);
        for (int i = 0; i <= steps; i++) {
            double t = steps == 0 ? 0 : (double) i / steps;
            int x = (int) Math.round(x1 + (x2 - x1) * t), y = (int) Math.round(y1 + (y2 - y1) * t);
            graphics.fill(x - grow, y - grow, x + 1 + grow, y + 1 + grow, colour);
        }
    }
}
