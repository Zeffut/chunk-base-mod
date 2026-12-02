package dev.zeffut.chunkbasemod.fabric.map;

import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.Pins;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The Pins panel of the Map tab, opened by the "Pins" tool: the Pins of the dimension shown (or of every dimension),
 * newest first, one row each, going up from the tool row: the Pin's colour, its name in a text field (Enter renames
 * it; a name left being edited is kept when the panel is rebuilt or closed), "Show" (centres the map on it, switching
 * dimension if needed) and "×" (deletes it, and the Waypoints made from it). Below the rows, a scope button (this
 * dimension / all) and, when there are more Pins than rows, ▲ ▼ to scroll. Every control is a vanilla widget: Tab,
 * Enter and Esc work. Pins are made by right-clicking the map.
 */
final class PinsPanel {

    private static final int ROW_HEIGHT = MapToolbar.ROW_HEIGHT;
    private static final int GAP = 2;
    private static final int NAME_WIDTH = 110;
    private static final int SWATCH = 6;
    private static final int MAX_ROWS = 6;
    /** Rows never go above this (the tabs and the top of the status panel). */
    private static final int MIN_TOP = 40;

    /** What the panel acts on: the screen. */
    interface Host {
        Optional<Pins> pins();

        ResourceKey<Level> dimension();

        /** Centres the map on {@code pin}, in its dimension. */
        void show(Pin pin);

        /** Rebuilds the screen's widgets (a Pin deleted, the list scrolled). */
        void relayout();
    }

    private final Host host;
    private boolean allDimensions;
    private int scroll;
    /** Names being typed, by Pin id, not yet applied. */
    private final Map<String, String> drafts = new HashMap<>();
    /** The name fields of the rows built last, by Pin id, and where each Pin's colour goes. */
    private final Map<EditBox, Pin> fields = new HashMap<>();
    private final List<Swatch> swatches = new ArrayList<>();

    private record Swatch(int x, int y, int colour) {
    }

    PinsPanel(Host host) {
        this.host = host;
    }

    /** The Pins listed now, newest first. */
    List<Pin> listed() {
        List<Pin> pins = host.pins().map(all -> allDimensions ? all.all() : all.in(host.dimension())).orElse(List.of());
        return pins.reversed();
    }

    /** Builds the panel with its bottom row at {@code y}; returns the panel's top. */
    int init(Font font, int y, Consumer<AbstractWidget> add) {
        commitDrafts();
        fields.clear();
        swatches.clear();
        List<Pin> pins = listed();
        int rows = Math.max(1, Math.min(MAX_ROWS, (y - MIN_TOP) / (ROW_HEIGHT + GAP)));
        scroll = Math.clamp(scroll, 0, Math.max(0, pins.size() - rows));

        int x = GAP;
        Component scope = Component.translatable("chunkbasemod.pins.scope");
        add.accept(CycleButton.booleanBuilder(Component.translatable("chunkbasemod.pins.scope.all"), Component.translatable("chunkbasemod.pins.scope.dimension"), allDimensions)
            .displayOnlyValue()
            .withTooltip(value -> Tooltip.create(Component.translatable("chunkbasemod.pins.scope.tooltip")))
            .create(x, y, 96, ROW_HEIGHT, scope, (button, value) -> {
                allDimensions = value;
                scroll = 0;
                host.relayout();
            }));
        x += 96 + GAP;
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
            add.accept(new StringWidget(x, y + 4, 60, 9, Component.translatable("chunkbasemod.pins.count",
                scroll + 1, Math.min(pins.size(), scroll + rows), pins.size()), font));
        } else if (pins.isEmpty()) {
            add.accept(new StringWidget(x, y + 4, 220, 9, Component.translatable("chunkbasemod.pins.empty"), font));
        }

        int rowY = y;
        for (Pin pin : pins.subList(scroll, Math.min(pins.size(), scroll + rows))) {
            rowY -= ROW_HEIGHT + GAP;
            row(font, pin, rowY, add);
        }
        return rowY;
    }

    private void row(Font font, Pin pin, int y, Consumer<AbstractWidget> add) {
        int x = GAP;
        swatches.add(new Swatch(x, y + (ROW_HEIGHT - SWATCH) / 2, pin.colour()));
        x += SWATCH + 3;
        EditBox name = new EditBox(font, x, y, NAME_WIDTH, ROW_HEIGHT, Component.translatable("chunkbasemod.pins.name", pin.name()));
        name.setMaxLength(48);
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
        Component show = Component.translatable("chunkbasemod.pins.show");
        add.accept(Button.builder(show, pressed -> host.show(pin))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.pins.show.tooltip", place(pin))))
            .bounds(x, y, font.width(show) + 10, ROW_HEIGHT).build());
        x += font.width(show) + 10 + GAP;
        add.accept(Button.builder(Component.literal("×"), pressed -> delete(pin))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.pins.delete.tooltip", pin.name())))
            .bounds(x, y, ROW_HEIGHT, ROW_HEIGHT).build());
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
        host.pins().ifPresent(pins -> pins.delete(pin.id()));
        host.relayout();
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

    /** Draws each row's colour. */
    void extract(GuiGraphicsExtractor graphics) {
        for (Swatch swatch : swatches) {
            graphics.fill(swatch.x() - 1, swatch.y() - 1, swatch.x() + SWATCH + 1, swatch.y() + SWATCH + 1, 0xFF000000);
            graphics.fill(swatch.x(), swatch.y(), swatch.x() + SWATCH, swatch.y() + SWATCH, 0xFF000000 | swatch.colour());
        }
    }
}
