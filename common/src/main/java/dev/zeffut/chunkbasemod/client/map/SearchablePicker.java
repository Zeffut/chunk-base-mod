package dev.zeffut.chunkbasemod.client.map;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A searchable multi-select list (ticket 30), shared by the Biome and Nearest tools of the {@link MapToolbar}: a filter
 * field on top with "All" and "None" (acting on the rows the filter shows), then a checklist that scrolls (mouse wheel,
 * scrollbar) with an icon per row (a biome's map colour, a Feature Kind's icon), and the count checked at the bottom.
 * The filter keeps the rows whose translated name or id holds every word typed, whatever the case and accents
 * ({@link PickerFilter}). Keyboard: the filter takes the focus when the panel opens; Tab goes on to "All", "None" and
 * the list, where the arrows move and Space or Enter checks. Esc first empties the filter ({@link #escape()}).
 *
 * <p>The picker holds only its view state (filter, scroll), kept while the screen rebuilds its widgets; what is checked
 * belongs to the {@link Selection} given.
 *
 * @param <T> what is picked
 */
final class SearchablePicker<T> {

    static final int HEADER_HEIGHT = 16;
    static final int ROW = 12;
    private static final int FOOTER = 11;
    private static final int SCROLLBAR = 5;
    private static final int PANEL = 0xE0101418;
    private static final int LIST = 0xFF181E24;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int TEXT_DIM = 0xFFA8B0B8;
    private static final int CHECK = 0xFF70D070;

    /** One row: a value, its name, its id (also searched) and how to draw its icon. */
    record Entry<T>(T value, Component name, String id, Icon icon) {
    }

    /** Draws a row's 10 x 10 icon with its top left at ({@code x}, {@code y}). */
    @FunctionalInterface
    interface Icon {
        void draw(GuiGraphicsExtractor graphics, int x, int y);

        /** A square of a colour (a biome's map colour), outlined in black. */
        static Icon swatch(int argb) {
            return (graphics, x, y) -> {
                graphics.fill(x, y, x + 10, y + 10, 0xFF000000);
                graphics.fill(x + 1, y + 1, x + 9, y + 9, argb | 0xFF000000);
            };
        }
    }

    /** What is checked: owned by the tool. */
    interface Selection<T> {
        boolean contains(T value);

        void set(T value, boolean checked);
    }

    private final Supplier<List<Entry<T>>> entries;
    private final Selection<T> selection;
    private final Component listName;
    private String filter = "";
    private int scroll;
    private boolean focusFilterNext;
    private @Nullable EditBox field;
    private @Nullable Rows rows;
    private int left, top, width, bottom;

    /** A picker of the rows {@code entries} gives (asked again at each rebuild), checked in {@code selection}. */
    SearchablePicker(Supplier<List<Entry<T>>> entries, Selection<T> selection, Component listName) {
        this.entries = entries;
        this.selection = selection;
        this.listName = listName;
    }

    /** The filter field takes the focus at the next {@link #init} (the panel opens). */
    void focusFilterNext() {
        focusFilterNext = true;
    }

    /**
     * Builds the picker's widgets in the box from ({@code x}, {@code top}) to ({@code x + width}, {@code bottom}) and
     * adds them with {@code add}; gives the filter field to {@code focus} when it should take the focus (the panel
     * opened, or the field had it before the rebuild).
     */
    void init(Font font, int x, int top, int width, int bottom, Consumer<AbstractWidget> add, Consumer<GuiEventListener> focus) {
        boolean hadFocus = field != null && field.isFocused();
        this.left = x;
        this.top = top;
        this.width = width;
        this.bottom = bottom;
        Component all = Component.translatable("chunkbasemod.picker.all"), none = Component.translatable("chunkbasemod.picker.none");
        int allWidth = font.width(all) + 10, noneWidth = font.width(none) + 10;
        int fieldWidth = width - allWidth - noneWidth - 4;
        EditBox box = new EditBox(font, x, top, fieldWidth, HEADER_HEIGHT, Component.translatable("chunkbasemod.picker.filter", listName));
        box.setMaxLength(48);
        box.setValue(filter);
        box.setHint(Component.translatable("chunkbasemod.picker.filter.hint").withColor(TEXT_DIM));
        box.setTooltip(Tooltip.create(Component.translatable("chunkbasemod.picker.filter.tooltip")));
        box.setResponder(text -> {
            filter = text;
            scroll = 0;
            if (rows != null) {
                rows.filterChanged();
            }
        });
        field = box;
        add.accept(box);
        add.accept(Button.builder(all, pressed -> setAllShown(true))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.picker.all.tooltip")))
            .bounds(x + fieldWidth + 2, top, allWidth, HEADER_HEIGHT).build());
        add.accept(Button.builder(none, pressed -> setAllShown(false))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.picker.none.tooltip")))
            .bounds(x + fieldWidth + 2 + allWidth + 2, top, noneWidth, HEADER_HEIGHT).build());
        rows = new Rows(x, top + HEADER_HEIGHT + 2, width, bottom - top - HEADER_HEIGHT - 2);
        add.accept(rows);
        if (focusFilterNext || hadFocus) {
            focusFilterNext = false;
            focus.accept(box);
        }
    }

    /** The preferred height of the picker for {@code rowsShown} rows. */
    static int height(int rowsShown) {
        return HEADER_HEIGHT + 2 + rowsShown * ROW + FOOTER + 2;
    }

    /** Draws the backing panel of the picker (before the widgets). */
    void extractBacking(GuiGraphicsExtractor graphics) {
        graphics.fill(left - 2, top - 2, left + width + 2, bottom + 2, PANEL);
    }

    /** Esc: empties the filter if it holds anything; false otherwise. */
    boolean escape() {
        if (filter.isEmpty()) {
            return false;
        }
        filter = "";
        scroll = 0;
        if (field != null) {
            field.setValue("");
        }
        return true;
    }

    /** Scrolls the list when the mouse is over it; true if it was. */
    boolean mouseScrolled(double x, double y, double scrollY) {
        if (rows == null || !rows.visible || !rows.isMouseOver(x, y)) {
            return false;
        }
        rows.scrollBy((int) Math.round(-scrollY * ROW * 2));
        return true;
    }

    /** True if ({@code x}, {@code y}) is over the picker (its panel, between and around the widgets). */
    boolean contains(double x, double y) {
        return rows != null && x >= left - 2 && x < left + width + 2 && y >= top - 2 && y < bottom + 2;
    }

    /** The picker's panel with its backing, {x, y, width, height}, or null before it is laid out (tests and tooling). */
    int @Nullable [] bounds() {
        return rows == null ? null : new int[] {left - 2, top - 2, width + 4, bottom - top + 4};
    }

    /** The right edge of the picker's panel, in GUI pixels. */
    int right() {
        return left + width + 2;
    }

    /** The filter typed. */
    String filter() {
        return filter;
    }

    /** The filter field, if built (tests and tooling). */
    @Nullable EditBox field() {
        return field;
    }

    /** The rows the filter shows now, in order. */
    List<Entry<T>> shown() {
        List<Entry<T>> shown = new ArrayList<>();
        for (Entry<T> entry : entries.get()) {
            if (PickerFilter.matches(filter, entry.name().getString(), entry.id())) {
                shown.add(entry);
            }
        }
        return shown;
    }

    /** The screen rectangle of the row of {@code value}, {x, y, width, height}, if shown and scrolled into view (tests). */
    int @Nullable [] rowBounds(T value) {
        return rows == null ? null : rows.bounds(value);
    }

    private void setAllShown(boolean checked) {
        for (Entry<T> entry : shown()) {
            selection.set(entry.value(), checked);
        }
    }

    /** The checklist: rows, scrollbar, and the count checked under them. */
    private final class Rows extends AbstractWidget {
        private List<Entry<T>> shown;
        private int cursor;
        private boolean draggingBar;

        Rows(int x, int y, int width, int height) {
            super(x, y, width, height, listName);
            this.shown = shown();
            scrollBy(0);
        }

        void filterChanged() {
            shown = shown();
            cursor = 0;
            scrollBy(0);
        }

        private int listHeight() {
            return getHeight() - FOOTER;
        }

        private int maxScroll() {
            return Math.max(0, shown.size() * ROW - listHeight());
        }

        void scrollBy(int delta) {
            scroll = Math.clamp(scroll + delta, 0, maxScroll());
        }

        private boolean hasBar() {
            return maxScroll() > 0;
        }

        private int rowWidth() {
            return getWidth() - (hasBar() ? SCROLLBAR + 1 : 0);
        }

        int @Nullable [] bounds(T value) {
            for (int i = 0; i < shown.size(); i++) {
                if (shown.get(i).value().equals(value)) {
                    int y = getY() + i * ROW - scroll;
                    return y >= getY() && y + ROW <= getY() + listHeight() ? new int[] {getX(), y, rowWidth(), ROW} : null;
                }
            }
            return null;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = getX(), y = getY(), listBottom = y + listHeight();
            graphics.fill(x, y, x + getWidth(), listBottom, LIST);
            graphics.enableScissor(x, y, x + getWidth(), listBottom);
            int rowWidth = rowWidth();
            for (int i = scroll / ROW; i < shown.size(); i++) {
                int rowY = y + i * ROW - scroll;
                if (rowY >= listBottom) {
                    break;
                }
                Entry<T> entry = shown.get(i);
                boolean checked = selection.contains(entry.value());
                boolean hovered = mouseX >= x && mouseX < x + rowWidth && mouseY >= Math.max(y, rowY) && mouseY < Math.min(listBottom, rowY + ROW);
                if (hovered || isFocused() && i == cursor) {
                    graphics.fill(x, rowY, x + rowWidth, rowY + ROW, 0x40FFFFFF);
                }
                graphics.outline(x + 2, rowY + 1, 10, 10, 0xFFD0D0D0);
                if (checked) {
                    graphics.fill(x + 4, rowY + 3, x + 10, rowY + 9, CHECK);
                }
                entry.icon().draw(graphics, x + 15, rowY + 1);
                int textX = x + 29;
                graphics.text(font, font.plainSubstrByWidth(entry.name().getString(), rowWidth - 31), textX, rowY + 2, checked ? TEXT : TEXT_DIM);
            }
            graphics.disableScissor();
            if (hasBar()) {
                int barX = x + getWidth() - SCROLLBAR;
                graphics.fill(barX, y, barX + SCROLLBAR, listBottom, 0xFF2A323A);
                int thumb = Math.max(8, listHeight() * listHeight() / (shown.size() * ROW));
                int thumbY = y + (int) Math.round((double) (listHeight() - thumb) * scroll / maxScroll());
                graphics.fill(barX, thumbY, barX + SCROLLBAR, thumbY + thumb, draggingBar ? 0xFFE0E0E0 : 0xFFA0A8B0);
            }
            long checkedCount = entries.get().stream().filter(entry -> selection.contains(entry.value())).count();
            Component count = shown.isEmpty()
                ? Component.translatable("chunkbasemod.picker.no_match")
                : Component.translatable("chunkbasemod.picker.count", checkedCount, entries.get().size());
            graphics.text(font, font.plainSubstrByWidth(count.getString(), getWidth() - 4), x + 2, listBottom + 2, TEXT_DIM);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            int listBottom = getY() + listHeight();
            if (hasBar() && event.x() >= getX() + getWidth() - SCROLLBAR - 1) {
                draggingBar = true;
                scrollTo(event.y());
                return;
            }
            if (event.y() >= listBottom) {
                return;
            }
            int index = (int) ((event.y() - getY() + scroll) / ROW);
            if (index >= 0 && index < shown.size()) {
                cursor = index;
                toggle(shown.get(index));
            }
        }

        @Override
        protected void onDrag(MouseButtonEvent event, double dx, double dy) {
            if (draggingBar) {
                scrollTo(event.y());
            }
        }

        @Override
        public void onRelease(MouseButtonEvent event) {
            draggingBar = false;
        }

        private void scrollTo(double mouseY) {
            double share = (mouseY - getY()) / Math.max(1, listHeight());
            scroll = Math.clamp((int) Math.round(share * maxScroll()), 0, maxScroll());
        }

        private void toggle(Entry<T> entry) {
            selection.set(entry.value(), !selection.contains(entry.value()));
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (shown.isEmpty()) {
                return false;
            }
            switch (event.key()) {
                case InputConstants.KEY_DOWN -> moveCursor(1);
                case InputConstants.KEY_UP -> moveCursor(-1);
                case InputConstants.KEY_PAGEDOWN -> moveCursor(listHeight() / ROW);
                case InputConstants.KEY_PAGEUP -> moveCursor(-listHeight() / ROW);
                case InputConstants.KEY_SPACE, InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> toggle(shown.get(cursor));
                default -> {
                    return false;
                }
            }
            return true;
        }

        private void moveCursor(int delta) {
            cursor = Math.clamp(cursor + delta, 0, shown.size() - 1);
            int rowTop = cursor * ROW;
            if (rowTop < scroll) {
                scroll = rowTop;
            } else if (rowTop + ROW > scroll + listHeight()) {
                scroll = rowTop + ROW - listHeight();
            }
            scrollBy(0);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            long checkedCount = entries.get().stream().filter(entry -> selection.contains(entry.value())).count();
            output.add(NarratedElementType.TITLE, Component.translatable("chunkbasemod.picker.count", checkedCount, entries.get().size()));
            if (!shown.isEmpty() && isFocused()) {
                Entry<T> entry = shown.get(Math.min(cursor, shown.size() - 1));
                output.add(NarratedElementType.HINT, Component.translatable(selection.contains(entry.value())
                    ? "chunkbasemod.picker.row.checked" : "chunkbasemod.picker.row.unchecked", entry.name()));
            }
        }
    }
}
