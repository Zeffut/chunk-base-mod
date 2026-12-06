package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.client.seed.AreaPinText;
import dev.zeffut.chunkbasemod.client.seed.Wording;
import dev.zeffut.chunkbasemod.map.MapCamera;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.pin.AreaPins;
import dev.zeffut.chunkbasemod.pin.Pins;
import dev.zeffut.chunkbasemod.world.BlockArea;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The "Pin an area" tool of the {@link MapToolbar} (ticket 37): pins every checked Feature of the chosen Feature Kinds in
 * a rectangle, as one Pin Group.
 * <ul>
 *   <li>The area is drawn by dragging on the map (the map no longer pans with the mouse while the tool is open: the
 *   arrows, the movement keys and the wheel still move it); its outline, its size and how many Features it holds are
 *   drawn live, the Features found ringed. Its corners can also be typed (X1 Z1 X2 Z2, prefilled with the view), or
 *   "Whole view" takes the part of the map in sight.</li>
 *   <li>The Feature Kinds come from a {@link SearchablePicker} (All, None, icons), checked with the kinds shown on the map
 *   each time the tool opens.</li>
 *   <li>The area is surveyed in the background ({@link AreaPins#survey}) each time it or the kinds change (at most every
 *   {@link #RESURVEY_MS} ms while dragging); the result line says how many of each kind, how many already have a Pin,
 *   or that there are too many. The confirm button says what it does ("Pin 12 Ancient cities"); then the screen makes
 *   the group, says so in chat and in its toast, with an Undo.</li>
 *   <li>Esc empties the picker's filter, then forgets the area, then closes the tool; "Cancel" closes it at once.</li>
 * </ul>
 */
final class AreaTool {

    /** Least time between two surveys while the area or the kinds keep changing. */
    static final long RESURVEY_MS = 120;
    private static final int GAP = 2;
    private static final int ROW_HEIGHT = MapToolbar.ROW_HEIGHT;
    private static final int FIELD_WIDTH = 46;
    private static final int OUTLINE = 0xFF000000;
    private static final int EDGE = 0xFFFFE040;
    private static final int EDGE_INVALID = 0xFFFF6060;
    private static final int FILL = 0x28FFE040;
    private static final int LABEL_BACKING = 0xD0101418;
    private static final int LABEL = 0xFFFFFFFF;
    /** Rings drawn on the Features found, up to this many. */
    private static final int MAX_RINGS = 1024;

    /** What the tool acts on: the screen. */
    interface Host {
        MapCamera camera();

        ResourceKey<Level> dimension();

        @Nullable SeedMap map();

        Optional<Pins> pins();

        /** The Feature Kinds of the dimension shown whose Layer is shown on the map. */
        Set<FeatureKind> shownKinds();

        /** Pins the Features of {@code survey} as one group (the confirm button). */
        void pin(AreaPins.Survey survey);

        /** Closes the tool. */
        void close();

        void focus(GuiEventListener widget);
    }

    /** A survey asked for: these kinds in this area. */
    private record Ask(Set<FeatureKind> kinds, BlockArea area) {
    }

    private final Host host;
    private final SearchablePicker<FeatureKind> picker;
    private final Set<FeatureKind> kinds = EnumSet.noneOf(FeatureKind.class);
    private @Nullable BlockArea area;
    /** The block where the drag drawing the area started, or null. */
    private int @Nullable [] dragStart;
    private @Nullable CompletableFuture<AreaPins.Survey> running;
    private @Nullable Ask runningAsk;
    private long runningSince;
    private AreaPins.@Nullable Survey survey;
    private boolean failed;
    private final String[] corners = {"", "", "", ""};
    private final EditBox[] fields = new EditBox[4];
    /** True while the fields are being set from the area (their responders then leave the area alone). */
    private boolean syncing;
    private @Nullable Button confirm;
    private int screenWidth, screenHeight, mapRight;
    private int @Nullable [] labelBounds;

    AreaTool(Host host, Supplier<List<SearchablePicker.Entry<FeatureKind>>> entries) {
        this.host = host;
        this.picker = new SearchablePicker<>(entries, new SearchablePicker.Selection<>() {
            @Override
            public boolean contains(FeatureKind kind) {
                return kinds.contains(kind);
            }

            @Override
            public void set(FeatureKind kind, boolean checked) {
                if (checked) {
                    kinds.add(kind);
                } else {
                    kinds.remove(kind);
                }
            }
        }, Component.translatable("chunkbasemod.tool.area.list"));
    }

    SearchablePicker<FeatureKind> picker() {
        return picker;
    }

    /** The tool opens: the kinds shown on the map are checked (the first kind of the dimension if none), the filter focused. */
    void opened() {
        kinds.clear();
        Set<FeatureKind> shown = host.shownKinds();
        if (shown.isEmpty()) {
            Arrays.stream(FeatureKind.values()).filter(kind -> kind.dimension().equals(host.dimension())).findFirst().ifPresent(kinds::add);
        } else {
            kinds.addAll(shown);
        }
        picker.focusFilterNext();
    }

    /** The tool closes, or the dimension shown changes: the area and its survey are forgotten. */
    void reset() {
        clearArea();
        kinds.clear();
        Arrays.fill(corners, "");
    }

    /** Forgets the area, its survey and a drag under way; false if there was none. */
    boolean clearArea() {
        boolean had = area != null || dragStart != null;
        area = null;
        dragStart = null;
        survey = null;
        failed = false;
        if (running != null) {
            running.cancel(false);
            running = null;
            runningAsk = null;
        }
        return had;
    }

    /**
     * Builds the corner fields on the row at {@code fieldsY} and the actions ("Whole view", "Cancel", the confirm button)
     * on the row at {@code actionsY}; {@code mapRight} is the right edge of the map area.
     */
    void init(Font font, int fieldsY, int actionsY, int mapRight, int screenWidth, int screenHeight, Consumer<AbstractWidget> add) {
        this.mapRight = mapRight;
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
        if (area == null && corners[0].isEmpty()) {
            BlockArea view = view();
            setCorners(view);
        }
        int x = GAP;
        String[] names = {"X1", "Z1", "X2", "Z2"};
        for (int i = 0; i < 4; i++) {
            int index = i;
            add.accept(new StringWidget(x, fieldsY + 4, 12, 9, Component.literal(names[i]), font));
            x += 13;
            String axis = names[i].substring(0, 1);
            EditBox field = new EditBox(font, x, fieldsY, FIELD_WIDTH, ROW_HEIGHT, Component.translatable("chunkbasemod.tool.area.field", axis));
            field.setMaxLength(9);
            field.setValue(corners[i]);
            field.setTooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.area.field.tooltip", axis)));
            field.setResponder(text -> typed(index, text));
            add.accept(field);
            fields[i] = field;
            x += FIELD_WIDTH + 4;
        }
        x = GAP;
        Component view = Component.translatable("chunkbasemod.tool.area.view");
        add.accept(Button.builder(view, pressed -> useView())
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.area.view.tooltip")))
            .bounds(x, actionsY, font.width(view) + 12, ROW_HEIGHT).build());
        x += font.width(view) + 12 + GAP;
        Component cancel = Component.translatable("chunkbasemod.tool.area.cancel");
        add.accept(Button.builder(cancel, pressed -> host.close())
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.area.cancel.tooltip")))
            .bounds(x, actionsY, font.width(cancel) + 12, ROW_HEIGHT).build());
        x += font.width(cancel) + 12 + GAP;
        confirm = Button.builder(Component.translatable("chunkbasemod.tool.area.confirm.idle"), pressed -> confirm())
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.tool.area.confirm.tooltip")))
            .bounds(x, actionsY, font.width(Component.translatable("chunkbasemod.tool.area.confirm.idle")) + 12, ROW_HEIGHT).build();
        refreshConfirm(font);
        add.accept(confirm);
    }

    /** The part of the map in sight, as an area (left of the sidebar). */
    private BlockArea view() {
        MapCamera camera = host.camera();
        int right = mapRight > 0 ? mapRight : screenWidth;
        return BlockArea.of((int) Math.floor(camera.blockX(0, screenWidth)), (int) Math.floor(camera.blockZ(0, screenHeight)),
            (int) Math.floor(camera.blockX(right, screenWidth)), (int) Math.floor(camera.blockZ(screenHeight, screenHeight)));
    }

    /** "Whole view": the part of the map in sight becomes the area. */
    void useView() {
        setArea(view());
    }

    private void typed(int index, String text) {
        corners[index] = text;
        if (syncing) {
            return;
        }
        try {
            int[] values = new int[4];
            for (int i = 0; i < 4; i++) {
                values[i] = Integer.parseInt(corners[i].trim());
            }
            area = BlockArea.of(values[0], values[1], values[2], values[3]);
            for (EditBox field : fields) {
                if (field != null) {
                    field.setTextColor(EditBox.DEFAULT_TEXT_COLOR);
                }
            }
        } catch (NumberFormatException e) {
            if (fields[index] != null) {
                fields[index].setTextColor(0xFFFF7070);
            }
        }
    }

    /** Sets the area (a drag, "Whole view", tests and tooling), its corners shown in the fields. */
    void setArea(BlockArea newArea) {
        area = newArea;
        setCorners(newArea);
    }

    private void setCorners(BlockArea of) {
        String[] values = {Integer.toString(of.minX()), Integer.toString(of.minZ()), Integer.toString(of.maxX()), Integer.toString(of.maxZ())};
        syncing = true;
        try {
            for (int i = 0; i < 4; i++) {
                corners[i] = values[i];
                if (fields[i] != null && !fields[i].getValue().equals(values[i])) {
                    fields[i].setValue(values[i]);
                    fields[i].setTextColor(EditBox.DEFAULT_TEXT_COLOR);
                }
            }
        } finally {
            syncing = false;
        }
    }

    /** A drag on the map starts drawing the area at block ({@code x}, {@code z}). */
    void dragFrom(int x, int z) {
        dragStart = new int[] {x, z};
        setArea(BlockArea.of(x, z, x, z));
    }

    /** The drag goes on: the area runs from where it started to block ({@code x}, {@code z}). */
    void dragTo(int x, int z) {
        if (dragStart != null) {
            setArea(BlockArea.of(dragStart[0], dragStart[1], x, z));
        }
    }

    /** The drag ends. */
    void dragEnd() {
        dragStart = null;
    }

    boolean dragging() {
        return dragStart != null;
    }

    /** Each frame: starts the survey of the area and kinds asked for when they changed, and follows it. */
    void tick(Font font) {
        Ask wanted = area == null || kinds.isEmpty() ? null : new Ask(Set.copyOf(kinds), area);
        if (wanted != null && !wanted.area().sideAtMost(AreaPins.MAX_SIDE)) {
            wanted = null;
        }
        if (!Objects.equals(wanted, runningAsk) && (running == null || running.isDone() || Util.getMillis() - runningSince >= RESURVEY_MS)) {
            if (running != null) {
                running.cancel(false);
            }
            running = null;
            runningAsk = wanted;
            SeedMap map = host.map();
            if (wanted != null && map != null) {
                runningSince = Util.getMillis();
                failed = false;
                running = AreaPins.survey(map, wanted.kinds(), wanted.area());
            }
        }
        CompletableFuture<AreaPins.Survey> done = running;
        if (done != null && done.isDone()) {
            running = null;
            try {
                survey = done.join();
            } catch (CancellationException | CompletionException e) {
                if (!(e instanceof CancellationException)) {
                    Constants.LOG.error("Area survey failed", e);
                    failed = true;
                }
            }
        }
        refreshConfirm(font);
    }

    /** The survey of the area and kinds shown now, if finished. */
    Optional<AreaPins.Survey> current() {
        AreaPins.Survey last = survey;
        return last != null && area != null && last.area().equals(area) && last.kinds().equals(Set.copyOf(kinds)) && running == null
            ? Optional.of(last) : Optional.empty();
    }

    /** True while the area is being counted (or about to be). */
    boolean counting() {
        return area != null && !kinds.isEmpty() && area.sideAtMost(AreaPins.MAX_SIDE) && current().isEmpty() && !failed;
    }

    /** How many Pins the confirm button makes: the Features found without a Pin at their place. */
    private int toPin(AreaPins.Survey found) {
        return host.pins().map(pins -> found.features().size() - found.alreadyPinned(pins)).orElse(0);
    }

    /** The kinds to name in texts: those found, or those checked when none were. */
    private static Set<FeatureKind> named(AreaPins.Survey found) {
        Set<FeatureKind> counted = found.counts().keySet();
        return counted.isEmpty() ? found.kinds() : counted;
    }

    private void refreshConfirm(Font font) {
        if (confirm == null) {
            return;
        }
        Optional<AreaPins.Survey> found = current();
        Component label = Component.translatable("chunkbasemod.tool.area.confirm.idle");
        boolean active = false;
        if (found.isPresent()) {
            int count = toPin(found.get());
            if (count > 0) {
                label = Component.translatable("chunkbasemod.tool.area.confirm", AreaPinText.counted(named(found.get()), count));
                if (mapRight > 0 && confirm.getX() + font.width(label) + 12 > mapRight - 4) {
                    // Not enough room before the sidebar (a long name at 854 x 480): the number alone.
                    label = Component.translatable("chunkbasemod.tool.area.confirm", count);
                }
                active = count <= AreaPins.LIMIT && host.pins().isPresent();
            }
        }
        if (!confirm.getMessage().getString().equals(label.getString())) {
            confirm.setMessage(label);
            confirm.setWidth(font.width(label) + 12);
        }
        confirm.active = active;
    }

    /** The confirm button: pins the area's Features. */
    void confirm() {
        Optional<AreaPins.Survey> found = current();
        if (found.isPresent() && toPin(found.get()) > 0 && toPin(found.get()) <= AreaPins.LIMIT) {
            host.pin(found.get());
        }
    }

    /** The tool's result, written next to it: what to do, the count running, what the area holds. */
    List<Component> resultLines() {
        List<Component> lines = new ArrayList<>();
        if (kinds.isEmpty()) {
            lines.add(Component.translatable("chunkbasemod.tool.area.no_kind"));
        } else if (area == null) {
            lines.add(Component.translatable("chunkbasemod.tool.area.draw"));
        } else if (!area.sideAtMost(AreaPins.MAX_SIDE)) {
            lines.add(AreaPinText.tooLarge());
        } else if (failed) {
            lines.add(Component.translatable("chunkbasemod.tool.nearest.failed"));
        } else if (current().isEmpty()) {
            lines.add(Component.translatable("chunkbasemod.tool.area.counting"));
        } else {
            AreaPins.Survey found = current().get();
            lines.add(found.features().isEmpty() ? Component.translatable("chunkbasemod.tool.area.found.none")
                : Component.translatable("chunkbasemod.tool.area.found", perKind(found)));
            int already = host.pins().map(found::alreadyPinned).orElse(0);
            if (already > 0) {
                lines.add(Wording.counted("chunkbasemod.tool.area.already", already));
            }
            if (toPin(found) > AreaPins.LIMIT) {
                lines.add(Component.translatable("chunkbasemod.tool.area.over_limit", AreaPins.LIMIT));
            }
        }
        return lines;
    }

    /** "12 Ancient cities, 3 Villages". */
    private static Component perKind(AreaPins.Survey found) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<FeatureKind, Integer> entry : found.counts().entrySet()) {
            parts.add(AreaPinText.counted(Set.of(entry.getKey()), entry.getValue()).getString());
        }
        return Component.literal(String.join(", ", parts));
    }

    /** Esc: forgets the area (or the drag under way); false if there was none. */
    boolean escape() {
        return clearArea();
    }

    /** Draws the area on the map: a translucent rectangle, its outline, rings on the Features found, and a label. */
    void extract(GuiGraphicsExtractor graphics, Font font, int width, int height) {
        labelBounds = null;
        BlockArea shown = area;
        if (shown == null) {
            return;
        }
        MapCamera camera = host.camera();
        int x1 = (int) Math.round(camera.screenX(shown.minX(), width)), y1 = (int) Math.round(camera.screenY(shown.minZ(), height));
        int x2 = (int) Math.round(camera.screenX(shown.maxX() + 1.0, width)), y2 = (int) Math.round(camera.screenY(shown.maxZ() + 1.0, height));
        x2 = Math.max(x2, x1 + 1);
        y2 = Math.max(y2, y1 + 1);
        boolean valid = shown.sideAtMost(AreaPins.MAX_SIDE);
        // Clipped to a little beyond the screen, so a huge area does not overflow the integers of the fill.
        int cx1 = Math.max(x1, -4), cy1 = Math.max(y1, -4), cx2 = Math.min(x2, width + 4), cy2 = Math.min(y2, height + 4);
        if (cx1 < cx2 && cy1 < cy2) {
            graphics.fill(cx1, cy1, cx2, cy2, valid ? FILL : 0x28FF6060);
        }
        graphics.outline(x1 - 1, y1 - 1, x2 - x1 + 2, y2 - y1 + 2, OUTLINE);
        graphics.outline(x1, y1, x2 - x1, y2 - y1, valid ? EDGE : EDGE_INVALID);
        graphics.outline(x1 + 1, y1 + 1, Math.max(1, x2 - x1 - 2), Math.max(1, y2 - y1 - 2), OUTLINE);
        Optional<AreaPins.Survey> found = current();
        if (found.isPresent() && found.get().features().size() <= MAX_RINGS) {
            for (Feature feature : found.get().features()) {
                int fx = (int) Math.round(camera.screenX(feature.blockX() + 0.5, width));
                int fy = (int) Math.round(camera.screenY(feature.blockZ() + 0.5, height));
                if (fx >= -8 && fx <= width + 8 && fy >= -8 && fy <= height + 8) {
                    graphics.outline(fx - 6, fy - 6, 13, 13, OUTLINE);
                    graphics.outline(fx - 5, fy - 5, 11, 11, EDGE);
                }
            }
        }
        // The size and the count, or the count alone when both do not fit on the map, cut short at worst.
        int room = (mapRight > 0 ? mapRight : width) - 10;
        Component count = count(shown, found);
        Component full = Component.translatable("chunkbasemod.pins.info.distance",
            Component.translatable("chunkbasemod.tool.area.label", shown.width(), shown.depth()), count);
        String label = (font.width(full) <= room ? full : count).getString();
        if (font.width(label) > room) {
            label = font.plainSubstrByWidth(label, Math.max(0, room - font.width("..."))) + "...";
        }
        int labelWidth = font.width(label) + 6;
        int lx = Math.clamp((x1 + x2) / 2 - labelWidth / 2, 2, Math.max(2, (mapRight > 0 ? mapRight : width) - labelWidth - 2));
        int ly = Math.clamp(y1 - 14, 28, Math.max(28, height - 40));
        graphics.fill(lx, ly, lx + labelWidth, ly + 12, LABEL_BACKING);
        graphics.text(font, label, lx + 3, ly + 2, valid ? LABEL : EDGE_INVALID);
        labelBounds = new int[] {lx, ly, labelWidth, 12};
    }

    /** "12 Ancient cities", "0 Villages", "Counting…", or that it is too large: what the label says after the size. */
    private Component count(BlockArea shown, Optional<AreaPins.Survey> found) {
        if (!shown.sideAtMost(AreaPins.MAX_SIDE)) {
            return AreaPinText.tooLarge();
        } else if (kinds.isEmpty()) {
            return Component.translatable("chunkbasemod.tool.area.no_kind");
        } else if (found.isPresent()) {
            return AreaPinText.counted(named(found.get()), found.get().features().size());
        }
        return Component.translatable("chunkbasemod.tool.area.counting");
    }

    /** The area drawn or typed, if any (tests and tooling). */
    Optional<BlockArea> area() {
        return Optional.ofNullable(area);
    }

    /** The Feature Kinds checked (tests and tooling). */
    Set<FeatureKind> kinds() {
        return kinds.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(kinds));
    }

    /** Checks exactly {@code checked} (tests and tooling). */
    void setKinds(Set<FeatureKind> checked) {
        kinds.clear();
        kinds.addAll(checked);
    }

    /** The confirm button, if built (tests and tooling). */
    @Nullable Button confirmButton() {
        return confirm;
    }

    /** The label over the area as last drawn, {x, y, width, height}, or null (tests and tooling). */
    int @Nullable [] labelBounds() {
        return labelBounds;
    }
}
