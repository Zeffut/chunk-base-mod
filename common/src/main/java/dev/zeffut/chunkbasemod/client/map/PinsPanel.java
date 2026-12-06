package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.client.seed.Wording;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.Pins;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The Pins panel of the Map tab, opened by the "Pins" tool: the Pins of the dimension shown (or of every dimension),
 * newest first, one row each, going up from the tool row, on a dark backing (ticket 34, review item F9): the Pin's
 * colour (a click opens the edit dialog, for its colour and name), its name in a text field (Enter renames it; a name
 * left being edited is kept when the panel is rebuilt or closed), its place and distance from the player when there is
 * room, "Show" (centres the map on it, switching dimension if needed) and "×" (deletes it and the Waypoints made from
 * it; the map's toast offers to undo it for a few seconds). Below the rows, a scope button ("Show: this dimension /
 * all dimensions") and, when there are more Pins than rows, ▲ ▼ to scroll. Every control is a vanilla widget: Tab,
 * Enter and Esc work. Pins are made from the right-click menu of the map.
 *
 * <p>A Pin Group ("Pin an area", ticket 37) is one row, where its newest Pin would be: its colour, its name, how many
 * Pins it holds, "Show" (centres the map on them) and "×" (deletes them all, with an undo). Its Pins are edited one by
 * one from the map's right-click menu.
 */
final class PinsPanel {

    private static final int ROW_HEIGHT = MapToolbar.ROW_HEIGHT;
    private static final int GAP = 2;
    private static final int NAME_WIDTH = 76;
    private static final int SWATCH = 12;
    private static final int MAX_ROWS = 6;
    /** Narrowest the place and distance get before they are left to the tooltips. */
    private static final int MIN_INFO = 60;
    /** Rows never go above this (the tabs and the top of the status panel). */
    private static final int MIN_TOP = 40;
    private static final int BACKING = 0xD8101418;
    private static final int BACKING_EDGE = 0xFF404850;
    private static final int TEXT = 0xFFE0E0E0;
    private static final int DIM = 0xA0A8B0;

    /** What the panel acts on: the screen. */
    interface Host {
        Optional<Pins> pins();

        ResourceKey<Level> dimension();

        /** Centres the map on {@code pin}, in its dimension. */
        void show(Pin pin);

        /** Opens the edit dialog of {@code pin} (its colour and name). */
        void edit(Pin pin);

        /** Deletes {@code pin}, with an undo. */
        void delete(Pin pin);

        /** The player's position {x, z} if in {@code dimension}. */
        Optional<double[]> player(ResourceKey<Level> dimension);

        /** Rebuilds the screen's widgets (a Pin deleted, the list scrolled). */
        void relayout();

        /** Centres the map on the Pins of a group. */
        void showGroup(List<Pin> group);

        /** Deletes a Pin Group, with an undo. */
        void deleteGroup(Pin.Group group);
    }

    /** A row of the panel: one Pin, or a Pin Group. */
    sealed interface Row permits PinRow, GroupRow {
    }

    record PinRow(Pin pin) implements Row {
    }

    record GroupRow(Pin.Group group, List<Pin> pins) implements Row {
    }

    private final Host host;
    private boolean allDimensions;
    private int scroll;
    /** Names being typed, by Pin id, not yet applied. */
    private final Map<String, String> drafts = new HashMap<>();
    /** The name fields of the rows built last, by Pin id, and where each Pin's colour goes. */
    private final Map<EditBox, Pin> fields = new HashMap<>();
    private final List<Swatch> swatches = new ArrayList<>();
    /** The backing as built, {x, y, width, height}, or null. */
    private int @Nullable [] backing;
    /** The empty message, wrapped, and where it goes. */
    private List<FormattedCharSequence> emptyLines = List.of();
    private int emptyX, emptyY;

    private record Swatch(int x, int y, int colour) {
    }

    PinsPanel(Host host) {
        this.host = host;
    }

    /** The rows listed now, newest first: a Pin Group where its newest Pin is. */
    List<Row> listed() {
        List<Pin> pins = host.pins().map(all -> allDimensions ? all.all() : all.in(host.dimension())).orElse(List.of());
        Map<String, List<Pin>> groups = new HashMap<>();
        pins.forEach(pin -> pin.group().ifPresent(group -> groups.computeIfAbsent(group.id(), id -> new ArrayList<>()).add(pin)));
        List<Row> rows = new ArrayList<>();
        Set<String> placed = new HashSet<>();
        for (Pin pin : pins.reversed()) {
            if (pin.group().isEmpty()) {
                rows.add(new PinRow(pin));
            } else if (placed.add(pin.group().get().id())) {
                rows.add(new GroupRow(pin.group().get(), List.copyOf(groups.get(pin.group().get().id()))));
            }
        }
        return rows;
    }

    /** Builds the panel with its bottom row at {@code y}, no wider than {@code maxRight}; returns the panel's top. */
    int init(Font font, int y, int maxRight, Consumer<AbstractWidget> add) {
        commitDrafts();
        fields.clear();
        swatches.clear();
        backing = null;
        emptyLines = List.of();
        List<Row> pins = listed();
        int rows = Math.max(1, Math.min(MAX_ROWS, (y - MIN_TOP) / (ROW_HEIGHT + GAP)));
        scroll = Math.clamp(scroll, 0, Math.max(0, pins.size() - rows));

        int x = GAP;
        Component scope = Component.translatable("chunkbasemod.pins.scope");
        Component all = Component.translatable("chunkbasemod.pins.scope.all"), dimension = Component.translatable("chunkbasemod.pins.scope.dimension");
        int scopeWidth = Math.max(font.width(all), font.width(dimension)) + 12;
        add.accept(CycleButton.booleanBuilder(all, dimension, allDimensions)
            .displayOnlyValue()
            .withTooltip(value -> Tooltip.create(Component.translatable("chunkbasemod.pins.scope.tooltip")))
            .create(x, y, scopeWidth, ROW_HEIGHT, scope, (button, value) -> {
                allDimensions = value;
                scroll = 0;
                host.relayout();
            }));
        x += scopeWidth + GAP;
        int right = x;
        if (pins.size() > rows) {
            Button newer = Button.builder(Component.literal("▲"), pressed -> scrollBy(-1))
                .tooltip(Tooltip.create(Component.translatable("chunkbasemod.pins.newer")))
                .bounds(x, y, ROW_HEIGHT, ROW_HEIGHT).build();
            newer.active = scroll > 0;
            add.accept(newer);
            x += ROW_HEIGHT + GAP;
            Button older = Button.builder(Component.literal("▼"), pressed -> scrollBy(1))
                .tooltip(Tooltip.create(Component.translatable("chunkbasemod.pins.older")))
                .bounds(x, y, ROW_HEIGHT, ROW_HEIGHT).build();
            older.active = scroll + rows < pins.size();
            add.accept(older);
            x += ROW_HEIGHT + GAP;
            Component count = Component.translatable("chunkbasemod.pins.count", scroll + 1, Math.min(pins.size(), scroll + rows), pins.size());
            add.accept(new StringWidget(x, y + 4, font.width(count), 9, count, font));
            right = x + font.width(count);
        } else if (pins.isEmpty()) {
            // The empty message, wrapped in the room left beside the scope button, on the backing.
            emptyX = x + 2;
            int room = Math.max(80, maxRight - emptyX - 4);
            emptyLines = font.split(Component.translatable("chunkbasemod.pins.empty"), room);
            int width = emptyLines.stream().mapToInt(font::width).max().orElse(0);
            // One line beside the button, centred on it; more lines go up from its bottom.
            emptyY = emptyLines.size() == 1 ? y + 4 : y + ROW_HEIGHT - emptyLines.size() * 10;
            int top = Math.min(y - 2, emptyY - 3);
            backing = new int[] {0, top, emptyX + width + 4, y + ROW_HEIGHT + 2 - top};
            return top;
        }

        int infoWidth = maxRight - GAP - (SWATCH + GAP + NAME_WIDTH + GAP) - (font.width(Component.translatable("chunkbasemod.pins.show")) + 10 + GAP)
            - (ROW_HEIGHT + GAP) - GAP;
        boolean info = infoWidth >= MIN_INFO;
        infoWidth = Math.min(infoWidth, 150);
        int rowY = y;
        for (Row listed : pins.subList(scroll, Math.min(pins.size(), scroll + rows))) {
            rowY -= ROW_HEIGHT + GAP;
            int rowRight = switch (listed) {
                case PinRow pinRow -> row(font, pinRow.pin(), rowY, info ? infoWidth : 0, add);
                case GroupRow groupRow -> groupRow(font, groupRow, rowY, info ? infoWidth : 0, add);
            };
            right = Math.max(right, rowRight);
        }
        int top = rowY - 3;
        backing = new int[] {0, top, right + 3, y + ROW_HEIGHT + 2 - top};
        return top;
    }

    /** Builds the row of {@code pin} at {@code y}; returns its right edge. */
    private int row(Font font, Pin pin, int y, int infoWidth, Consumer<AbstractWidget> add) {
        int x = GAP;
        add.accept(Button.builder(Component.translatable("chunkbasemod.pins.colour", pin.name()), pressed -> host.edit(pin))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.pins.colour.tooltip", pin.name())))
            .bounds(x, y + (ROW_HEIGHT - SWATCH) / 2, SWATCH, SWATCH).build());
        swatches.add(new Swatch(x, y + (ROW_HEIGHT - SWATCH) / 2, pin.colour()));
        x += SWATCH + GAP;
        EditBox name = new EditBox(font, x, y, NAME_WIDTH, ROW_HEIGHT, Component.translatable("chunkbasemod.pins.name", pin.name()));
        name.setMaxLength(PinEditor.MAX_NAME);
        name.setValue(drafts.getOrDefault(pin.id(), pin.name()));
        name.moveCursorToStart(false);
        name.setResponder(text -> {
            if (text.equals(pin.name())) {
                drafts.remove(pin.id());
            } else {
                drafts.put(pin.id(), text);
            }
        });
        name.setTooltip(Tooltip.create(Component.translatable("chunkbasemod.pins.name.tooltip", place(pin))));
        add.accept(name);
        fields.put(name, pin);
        x += NAME_WIDTH + GAP;
        if (infoWidth > 0) {
            StringWidget text = new StringWidget(x + 2, y + 4, infoWidth - 2, 9, info(pin, font, infoWidth - 2).copy().withColor(DIM), font);
            text.setMaxWidth(infoWidth - 2);
            text.setTooltip(Tooltip.create(place(pin)));
            add.accept(text);
            x += infoWidth + GAP;
        }
        Component show = Component.translatable("chunkbasemod.pins.show");
        add.accept(Button.builder(show, pressed -> host.show(pin))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.pins.show.tooltip", place(pin))))
            .bounds(x, y, font.width(show) + 10, ROW_HEIGHT).build());
        x += font.width(show) + 10 + GAP;
        add.accept(Button.builder(Component.literal("×"), pressed -> delete(pin))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.pins.delete.tooltip", pin.name())))
            .bounds(x, y, ROW_HEIGHT, ROW_HEIGHT).build());
        return x + ROW_HEIGHT;
    }

    /** Builds the row of a Pin Group at {@code y}; returns its right edge. */
    private int groupRow(Font font, GroupRow group, int y, int infoWidth, Consumer<AbstractWidget> add) {
        int x = GAP;
        Pin first = group.pins().getFirst();
        swatches.add(new Swatch(x, y + (ROW_HEIGHT - SWATCH) / 2, first.colour()));
        x += SWATCH + GAP;
        Component tooltip = Component.translatable("chunkbasemod.pins.group.tooltip", group.group().name());
        StringWidget name = new StringWidget(x + 2, y + 4, NAME_WIDTH - 2, 9, Component.literal(group.group().name()).withColor(TEXT), font);
        name.setMaxWidth(NAME_WIDTH - 2);
        name.setTooltip(Tooltip.create(tooltip));
        add.accept(name);
        x += NAME_WIDTH + GAP;
        if (infoWidth > 0) {
            StringWidget text = new StringWidget(x + 2, y + 4, infoWidth - 2, 9,
                Wording.counted("chunkbasemod.pins.group.info", group.pins().size()).withColor(DIM), font);
            text.setMaxWidth(infoWidth - 2);
            text.setTooltip(Tooltip.create(tooltip));
            add.accept(text);
            x += infoWidth + GAP;
        }
        Component show = Component.translatable("chunkbasemod.pins.show");
        add.accept(Button.builder(show, pressed -> host.showGroup(group.pins()))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.pins.group.show.tooltip", group.group().name())))
            .bounds(x, y, font.width(show) + 10, ROW_HEIGHT).build());
        x += font.width(show) + 10 + GAP;
        add.accept(Button.builder(Component.literal("×"), pressed -> host.deleteGroup(group.group()))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.pins.group.delete.tooltip", group.group().name())))
            .bounds(x, y, ROW_HEIGHT, ROW_HEIGHT).build());
        return x + ROW_HEIGHT;
    }

    /**
     * "X 100 Z -25 · 391 blocks" if it fits in {@code width}; otherwise the distance alone, when there is one (the
     * coordinates stay in the row's tooltip).
     */
    private Component info(Pin pin, Font font, int width) {
        Component full = info(pin);
        if (font.width(full) <= width) {
            return full;
        }
        return distance(pin).<Component>map(distance -> Wording.counted("chunkbasemod.pins.distance", distance)).orElse(full);
    }

    private Optional<Long> distance(Pin pin) {
        return host.player(pin.dimension()).map(player -> Math.round(Math.hypot(pin.x() + 0.5 - player[0], pin.z() + 0.5 - player[1])));
    }

    /** "X 100 Z -25 · 391 blocks": the dimension when another one is shown, the distance when the player is there. */
    private Component info(Pin pin) {
        Component text = Component.translatable("chunkbasemod.pins.info", pin.x(), pin.z());
        if (!pin.dimension().equals(host.dimension())) {
            text = Component.translatable("chunkbasemod.pins.info.dimension", text,
                Component.translatable("chunkbasemod.dimension." + pin.dimension().identifier().getPath()));
        }
        Optional<Long> distance = distance(pin);
        if (distance.isPresent()) {
            text = Component.translatable("chunkbasemod.pins.info.distance", text, Wording.counted("chunkbasemod.pins.distance", distance.get()));
        }
        return text;
    }

    /** "X 100  Y 64  Z -25 (Nether)". */
    static Component place(Pin pin) {
        return Component.translatable("chunkbasemod.pins.place", pin.x(), pin.y(), pin.z(),
            Component.translatable("chunkbasemod.dimension." + pin.dimension().identifier().getPath()));
    }

    private void scrollBy(int rows) {
        scroll += rows;
        host.relayout();
    }

    private void delete(Pin pin) {
        drafts.remove(pin.id());
        host.delete(pin);
    }

    /** True if {@code widget} is the name field of a row (Enter there renames). */
    boolean isNameField(@Nullable Object widget) {
        return widget instanceof EditBox box && fields.containsKey(box);
    }

    /** Applies every name being typed (Enter in a field, the panel rebuilt or closed, the screen closed). */
    void commitDrafts() {
        if (drafts.isEmpty()) {
            return;
        }
        Map<String, String> pending = new HashMap<>(drafts);
        drafts.clear();
        host.pins().ifPresent(pins -> pending.forEach((id, name) -> {
            if (!name.isBlank()) {
                pins.rename(id, name.strip());
            }
        }));
    }

    /** The backing as built, {x, y, width, height}, or null (tests and tooling). */
    int @Nullable [] backing() {
        return backing;
    }

    /** The empty message as wrapped, one string per line (tests and tooling). */
    List<String> emptyMessage() {
        List<String> lines = new ArrayList<>();
        for (FormattedCharSequence line : emptyLines) {
            StringBuilder text = new StringBuilder();
            line.accept((index, style, codePoint) -> {
                text.appendCodePoint(codePoint);
                return true;
            });
            lines.add(text.toString());
        }
        return lines;
    }

    /** Draws the backing and the empty message (under the widgets). */
    void extract(GuiGraphicsExtractor graphics, Font font) {
        if (backing != null) {
            graphics.fill(backing[0], backing[1], backing[0] + backing[2], backing[1] + backing[3], BACKING);
            graphics.fill(backing[0], backing[1], backing[0] + backing[2], backing[1] + 1, BACKING_EDGE);
            graphics.fill(backing[0] + backing[2] - 1, backing[1], backing[0] + backing[2], backing[1] + backing[3], BACKING_EDGE);
        }
        int y = emptyY;
        for (FormattedCharSequence line : emptyLines) {
            graphics.text(font, line, emptyX, y, TEXT);
            y += 10;
        }
    }

    /** Paints each row's colour over its button (above the widgets). */
    void extractSwatches(GuiGraphicsExtractor graphics) {
        for (Swatch swatch : swatches) {
            graphics.fill(swatch.x() + 1, swatch.y() + 1, swatch.x() + SWATCH - 1, swatch.y() + SWATCH - 1, 0xFF000000);
            graphics.fill(swatch.x() + 2, swatch.y() + 2, swatch.x() + SWATCH - 2, swatch.y() + SWATCH - 2, 0xFF000000 | swatch.colour());
        }
    }
}
