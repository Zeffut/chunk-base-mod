package dev.zeffut.chunkbasemod.fabric.map;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.map.MapCamera;
import dev.zeffut.chunkbasemod.map.MeasureTool;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.Pins;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.NearestFeature;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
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
 *   <li><b>Nearest</b>: a Feature Kind of the dimension and "Find": the nearest checked Feature from the player (or
 *   from the map centre when the player is in another dimension), searched in the background; the map centres on it,
 *   which pulses, and the status panel gives its distance, or that there is none within {@link #NEAREST_RADIUS}. Once
 *   found, a button marks it Completed or unmarks it (the keyboard's way to the Shift + right-click on the map). While
 *   Completed Features are hidden, searches skip them.</li>
 *   <li><b>Biome</b>: a biome of the dimension, which keeps its colour while the others are dimmed (the tiles are
 *   recoloured, not sampled again). Stays on when the panel closes.</li>
 *   <li><b>Pins</b>: the {@link PinsPanel}, to rename, delete or show the Pins (made by right-clicking the map).</li>
 *   <li><b>Measure</b>: while open, a click on the map sets the start then the end of a measurement instead of marking
 *   a point; a line and its length in blocks are drawn. Esc clears it, a second Esc leaves the tool.</li>
 * </ul>
 * Dragging always pans the map. Everything is forgotten when the dimension shown changes.
 */
final class MapToolbar {

    /** Nearest searches look this far, in blocks. */
    static final int NEAREST_RADIUS = 10_000;
    static final int ROW_HEIGHT = 16;
    private static final int GAP = 2;
    private static final int MEASURE = 0xFFFF6060;
    private static final int OUTLINE = 0xFF000000;
    private static final int PULSE = 0xFFFFE040;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int ERROR = 0xFFFF7070;

    enum Tool {
        GO_TO("go_to"), NEAREST("nearest"), BIOME("biome"), MEASURE("measure"), PINS("pins");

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
    }

    /** A biome of the picker, or none (no highlight). */
    record BiomeChoice(@Nullable ResourceKey<Biome> biome) {
        Component name() {
            return biome == null ? Component.translatable("chunkbasemod.tool.biome.none")
                : Component.translatable(biome.identifier().toLanguageKey("biome"));
        }
    }

    /** A finished search, kept to draw and describe it. */
    record NearestResult(FeatureKind kind, NearestFeature nearest, boolean fromPlayer) {
    }

    private final Host host;
    private @Nullable Tool open;
    private String goToX = "", goToZ = "";
    private boolean goToInvalid;
    private @Nullable FeatureKind nearestKind;
    private @Nullable CompletableFuture<NearestFeature> search;
    private @Nullable FeatureKind searchKind;
    private boolean searchFromPlayer;
    private @Nullable NearestResult nearest;
    private boolean searchFailed;
    private @Nullable ResourceKey<Biome> highlighted;
    private final MeasureTool measure = new MeasureTool();
    private @Nullable EditBox xField, zField;
    private int top;
    private final PinsPanel pinsPanel;

    MapToolbar(Host host) {
        this.host = host;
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
            public void relayout() {
                host.relayout();
            }
        });
    }

    /**
     * Builds the tool buttons from {@code x} on the row at {@code rowY} if they fit before {@code maxRight}, on the
     * row above from the left edge otherwise, then the open tool's panel above them; adds them with {@code add}.
     */
    void init(Font font, int x, int rowY, int maxRight, Consumer<AbstractWidget> add) {
        int buttonsWidth = 0;
        for (Tool tool : Tool.values()) {
            buttonsWidth += font.width(tool.label()) + 12 + GAP;
        }
        if (x + buttonsWidth > maxRight) {
            x = GAP;
            rowY -= ROW_HEIGHT + GAP;
        }
        top = rowY;
        for (Tool tool : Tool.values()) {
            Component label = tool == open ? tool.label().copy().withStyle(ChatFormatting.YELLOW, ChatFormatting.UNDERLINE) : tool.label();
            Button button = Button.builder(label, pressed -> toggle(tool))
                .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool." + tool.id + ".tooltip")))
                .bounds(x, rowY, font.width(tool.label()) + 12, ROW_HEIGHT)
                .build();
            add.accept(button);
            x += button.getWidth() + GAP;
        }
        if (open == null) {
            return;
        }
        int panelY = rowY - ROW_HEIGHT - GAP;
        top = panelY;
        switch (open) {
            case GO_TO -> goToPanel(font, panelY, add);
            case NEAREST -> nearestPanel(font, panelY, add);
            case BIOME -> biomePanel(font, panelY, add);
            case PINS -> top = pinsPanel.init(font, panelY, add);
            case MEASURE -> add.accept(Button.builder(Component.translatable("chunkbasemod.tool.measure.clear"), pressed -> measure.clear())
                .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.measure.clear.tooltip")))
                .bounds(GAP, panelY, font.width(Component.translatable("chunkbasemod.tool.measure.clear")) + 12, ROW_HEIGHT).build());
        }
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

    private void nearestPanel(Font font, int y, Consumer<AbstractWidget> add) {
        List<FeatureKind> kinds = Arrays.stream(FeatureKind.values()).filter(kind -> kind.dimension().equals(host.dimension())).toList();
        if (kinds.isEmpty()) {
            return;
        }
        if (nearestKind == null || !kinds.contains(nearestKind)) {
            nearestKind = kinds.getFirst();
        }
        int width = kinds.stream().mapToInt(kind -> font.width(kindName(kind))).max().orElse(60) + 16;
        add.accept(CycleButton.builder(MapToolbar::kindName, nearestKind)
            .withValues(kinds)
            .displayOnlyValue()
            .withTooltip(value -> Tooltip.create(Component.translatable("chunkbasemod.tool.nearest.kind.tooltip")))
            .create(GAP, y, width, ROW_HEIGHT, Component.translatable("chunkbasemod.tool.nearest.kind"), (button, value) -> nearestKind = value));
        Component find = Component.translatable("chunkbasemod.tool.nearest.find");
        int findWidth = font.width(find) + 12;
        add.accept(Button.builder(find, pressed -> findNearest())
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.nearest.find.tooltip", NEAREST_RADIUS)))
            .bounds(GAP + width + GAP, y, findWidth, ROW_HEIGHT).build());
        Optional<Feature> found = nearest == null ? Optional.empty() : nearest.nearest().feature();
        if (found.isPresent()) {
            Feature feature = found.get();
            String key = host.isCompleted(feature) ? "chunkbasemod.tool.nearest.unmark" : "chunkbasemod.tool.nearest.mark";
            Component label = Component.translatable(key);
            add.accept(Button.builder(label, pressed -> host.toggleCompleted(feature))
                .tooltip(Tooltip.create(Component.translatable(key + ".tooltip")))
                .bounds(GAP + width + GAP + findWidth + GAP, y, font.width(label) + 12, ROW_HEIGHT).build());
        }
    }

    private void biomePanel(Font font, int y, Consumer<AbstractWidget> add) {
        SeedMap map = host.map();
        List<BiomeChoice> choices = new ArrayList<>();
        choices.add(new BiomeChoice(null));
        if (map != null) {
            map.biomes().stream().map(BiomeChoice::new)
                .sorted(Comparator.comparing(choice -> choice.name().getString().toLowerCase(Locale.ROOT)))
                .forEach(choices::add);
        }
        BiomeChoice current = new BiomeChoice(highlighted);
        if (!choices.contains(current)) {
            current = choices.getFirst();
        }
        int width = Math.min(170, choices.stream().mapToInt(choice -> font.width(choice.name())).max().orElse(60) + 16);
        add.accept(CycleButton.builder(BiomeChoice::name, current)
            .withValues(choices)
            .displayOnlyValue()
            .withTooltip(value -> Tooltip.create(Component.translatable("chunkbasemod.tool.biome.choice.tooltip")))
            .create(GAP, y, width, ROW_HEIGHT, Component.translatable("chunkbasemod.tool.biome.choice"), (button, value) -> highlighted = value.biome()));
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
        if (open == tool) {
            if (tool == Tool.MEASURE) {
                measure.clear();
            }
            open = null;
        } else {
            open = tool;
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

    /** True while the measure tool is open: clicks on the map measure instead of marking a point. */
    boolean measuring() {
        return open == Tool.MEASURE;
    }

    MeasureTool measureTool() {
        return measure;
    }

    /** The biome highlighted, if any. */
    Optional<ResourceKey<Biome>> highlighted() {
        return Optional.ofNullable(highlighted);
    }

    void setHighlighted(@Nullable ResourceKey<Biome> biome) {
        highlighted = biome;
    }

    Optional<NearestResult> nearest() {
        return Optional.ofNullable(nearest);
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
        if (map == null || nearestKind == null) {
            return;
        }
        Optional<double[]> player = host.playerPosition();
        double[] from = player.orElseGet(() -> new double[] {host.camera().centreX(), host.camera().centreZ()});
        searchKind = nearestKind;
        searchFromPlayer = player.isPresent();
        searchFailed = false;
        nearest = null;
        search = map.nearest(nearestKind, from[0], from[1], NEAREST_RADIUS, host.skippedInSearches());
    }

    /** Each frame: takes a finished search, centring the map on its Feature. */
    void tick() {
        CompletableFuture<NearestFeature> running = search;
        if (running == null || !running.isDone()) {
            return;
        }
        search = null;
        try {
            NearestFeature found = running.join();
            nearest = new NearestResult(searchKind, found, searchFromPlayer);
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
            });
        } catch (CancellationException | CompletionException e) {
            if (!(e instanceof CancellationException)) {
                Constants.LOG.error("Nearest Feature search failed", e);
                searchFailed = true;
            }
        }
    }

    /** Forgets everything that belongs to the dimension shown (highlight, search, measurement). */
    void dimensionChanged() {
        highlighted = null;
        nearest = null;
        if (search != null) {
            search.cancel(false);
            search = null;
        }
        measure.clear();
        goToX = "";
        goToZ = "";
    }

    /** Esc: clears the measurement, then leaves the measure tool, then closes the open panel; false if nothing to do. */
    boolean escape() {
        if (open == Tool.MEASURE && measure.clear()) {
            return true;
        }
        if (open != null) {
            toggle(open);
            return true;
        }
        return false;
    }

    /** Lines for the status panel: the tools' state and results. */
    List<Component> statusLines() {
        List<Component> lines = new ArrayList<>();
        if (searching()) {
            lines.add(Component.translatable("chunkbasemod.tool.nearest.searching", kindName(searchKind)));
        } else if (searchFailed) {
            lines.add(Component.translatable("chunkbasemod.tool.nearest.failed"));
        } else if (nearest != null) {
            Component kind = kindName(nearest.kind());
            lines.add(nearest.nearest().feature().<Component>map(feature -> Component.translatable(
                    nearest.fromPlayer() ? "chunkbasemod.tool.nearest.found.player" : "chunkbasemod.tool.nearest.found.centre",
                    kind, feature.blockX(), feature.blockZ(), Math.round(nearest.nearest().distance())))
                .orElseGet(() -> Component.translatable("chunkbasemod.tool.nearest.none", kind, nearest.nearest().maxRadius())));
        }
        if (highlighted != null) {
            lines.add(Component.translatable("chunkbasemod.tool.biome.highlighted", new BiomeChoice(highlighted).name()));
        }
        if (open == Tool.MEASURE) {
            Optional<MeasureTool.Measurement> done = measure.measurement();
            if (done.isPresent()) {
                lines.add(distanceText(done.get()));
            } else {
                lines.add(Component.translatable(measure.start().isPresent() ? "chunkbasemod.tool.measure.end" : "chunkbasemod.tool.measure.start"));
            }
        }
        return lines;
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
            pinsPanel.extract(graphics);
        }
        if (nearest != null) {
            nearest.nearest().feature().ifPresent(feature -> drawFound(graphics, camera, feature, width, height));
        }
        if (open == Tool.MEASURE) {
            int blockX = (int) Math.floor(camera.blockX(mouseX, width)), blockZ = (int) Math.floor(camera.blockZ(mouseY, height));
            measure.preview(blockX, blockZ).ifPresent(m -> drawMeasurement(graphics, font, camera, m, width, height));
        }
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
