package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.map.Layer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * The Layer sidebar of the Map tab, on the right under the tabs: one row per Layer of the dimension shown (the biomes,
 * then in the Overworld the slime chunks, the world spawn and each Feature Kind with its icon) that shows or hides it,
 * with "All" and "None" for the Feature Kinds of the dimension ({@link Layer#featureKindsIn}: the biomes, the slime
 * chunks and the world spawn keep their state) and a button folding the sidebar away. Since ticket 36 a Layer shown or
 * hidden here is shown or hidden whenever the map opens (its default in the Settings tab), and the sidebar stays folded
 * or not: both are kept in the settings file. Rows are widgets (Tab and Enter work, the narrator reads "Villages: ON").
 *
 * <p>Ticket 31: the sidebar is as wide as its longest name allows ({@link SidebarLayout}); a name that still does not
 * fit ends with "..." and every row has a tooltip with the full name and what its state means. A row tells three
 * states apart: on and drawn (green box, white name), on but left out at this zoom (green box, italic name and a
 * magnifier: zoom in) and off (empty box, grey name, dimmed icon). Rows get compact before the list scrolls; when it
 * does, a scrollbar in its own gutter on the right shows where it is, dragged or moved with the mouse wheel.
 */
final class LayerSidebar {

    private static final int TOP = SidebarLayout.TOP;
    private static final int HEADER_HEIGHT = SidebarLayout.HEADER_HEIGHT;
    private static final int ROWS_TOP = SidebarLayout.ROWS_TOP;
    private static final int PANEL = 0xC0101418;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int TEXT_OFF = 0xFF8A9096;
    private static final int CHECK = 0xFF70D070;
    private static final int ZOOM_MARK = 0xFFE0C060;
    private static final int TRACK = 0xFF2A323A;
    private static final int THUMB = 0xFFA0A8B0;
    private static final int THUMB_DRAGGED = 0xFFE0E0E0;

    /** What the sidebar acts on: the Layers drawn now, owned by the screen. */
    interface Target {
        boolean shows(Layer layer);

        void setShown(Layer layer, boolean shown);

        /** Shows or hides every Layer of {@code layers} at once ("All" and "None"). */
        void setAllShown(List<Layer> layers, boolean shown);

        /** True if the sidebar is folded away (kept in the settings). */
        boolean folded();

        void setFolded(boolean folded);

        /** True if {@code layer} is on but left out at this zoom (icons that would pile up, chunks too small to see). */
        boolean tooDenseAtThisZoom(Layer layer);
    }

    private final List<LayerToggle> toggles = new ArrayList<>();
    private List<Layer> featureKinds = List.of();
    private SidebarLayout layout = SidebarLayout.of(0, 0, List.of());
    /** The names the layout was made for: another language needs another layout. */
    private List<String> laidOutNames = List.of();
    private int left;
    private int firstRow;
    private boolean draggingBar;
    /** Whether the sidebar was laid out unfolded. */
    private boolean open = true;

    /**
     * Builds the sidebar's widgets for a screen of this size and adds them with {@code add}: one row per Layer of
     * {@code layers}, "All" and "None" acting on {@code featureKinds}.
     */
    void init(Minecraft minecraft, Target target, List<Layer> layers, List<Layer> featureKinds, int screenWidth, int screenHeight, Consumer<AbstractWidget> add,
              Runnable relayout) {
        toggles.clear();
        draggingBar = false;
        this.featureKinds = featureKinds;
        this.open = !target.folded();
        if (!open) {
            int width = 60;
            this.left = screenWidth;
            add.accept(Button.builder(Component.translatable("chunkbasemod.sidebar.show"), button -> {
                    target.setFolded(false);
                    relayout.run();
                })
                .tooltip(Tooltip.create(Component.translatable("chunkbasemod.sidebar.show.tooltip")))
                .bounds(screenWidth - width - 2, TOP, width, HEADER_HEIGHT).build());
            return;
        }
        Font font = minecraft.font;
        laidOutNames = names(layers);
        layout = SidebarLayout.of(screenWidth, screenHeight, laidOutNames.stream().map(font::width).toList());
        int width = layout.width();
        this.left = screenWidth - width - 2;
        int fold = 16;
        int half = (width - fold - 2) / 2;
        add.accept(Button.builder(Component.translatable("chunkbasemod.sidebar.all"), button -> setAll(target, true))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.sidebar.all.tooltip")))
            .bounds(left, TOP, half, HEADER_HEIGHT).build());
        add.accept(Button.builder(Component.translatable("chunkbasemod.sidebar.none"), button -> setAll(target, false))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.sidebar.none.tooltip")))
            .bounds(left + half + 1, TOP, half, HEADER_HEIGHT).build());
        add.accept(Button.builder(Component.literal("»"), button -> {
                target.setFolded(true);
                relayout.run();
            })
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.sidebar.hide")))
            .bounds(left + width - fold, TOP, fold, HEADER_HEIGHT).build());
        for (Layer layer : layers) {
            LayerToggle toggle = new LayerToggle(layer, target, left, layout);
            toggles.add(toggle);
            add.accept(toggle);
        }
        scrollBy(0);
    }

    private static List<String> names(List<Layer> layers) {
        return layers.stream().map(layer -> LayerToggle.name(layer).getString()).toList();
    }

    /** True if the names changed since the layout was made (the language did): the screen then lays out again. */
    boolean needsLayout() {
        return open && !toggles.isEmpty() && !names(toggles.stream().map(toggle -> toggle.layer).toList()).equals(laidOutNames);
    }

    private void setAll(Target target, boolean shown) {
        target.setAllShown(featureKinds, shown);
    }

    /** Left edge of the sidebar, or the screen width when folded (tests and tooling). */
    int left() {
        return left;
    }

    /** The rows as drawn now (tests and tooling). */
    List<LayerRow> rows() {
        return toggles.stream().map(LayerToggle::row).toList();
    }

    /** True if the rows do not all fit and the list scrolls (tests and tooling). */
    boolean scrolls() {
        return open && layout.scrolls();
    }

    private int rowsBottom() {
        return ROWS_TOP + layout.visibleRows() * layout.rowHeight();
    }

    /** True if ({@code x}, {@code y}) is over the open sidebar. */
    boolean contains(double x, double y) {
        return open && x >= left - 2 && y >= TOP - 2 && y < rowsBottom() + 1;
    }

    /** Scrolls the rows when the mouse is over the sidebar; returns true if it was. */
    boolean mouseScrolled(double x, double y, double scrollY) {
        if (!contains(x, y)) {
            return false;
        }
        if (scrollY != 0) {
            scrollBy((scrollY > 0 ? -1 : 1) * Math.max(1, (int) Math.round(Math.abs(scrollY))));
        }
        return true;
    }

    /** A press on the scrollbar starts dragging it; returns true if it was on the scrollbar. */
    boolean mouseClicked(double x, double y) {
        if (!scrolls() || x < left + layout.rowWidth() || x >= left + layout.width() + 2 || y < ROWS_TOP || y >= rowsBottom()) {
            return false;
        }
        draggingBar = true;
        scrollTo(y);
        return true;
    }

    /** Moves the scrollbar being dragged; returns true if one is. */
    boolean mouseDragged(double y) {
        if (draggingBar) {
            scrollTo(y);
        }
        return draggingBar;
    }

    void mouseReleased() {
        draggingBar = false;
    }

    private void scrollTo(double y) {
        double share = (y - ROWS_TOP) / Math.max(1, rowsBottom() - ROWS_TOP);
        scrollBy((int) Math.round(share * layout.maxFirstRow(toggles.size())) - firstRow);
    }

    private void scrollBy(int rows) {
        firstRow = Math.clamp(firstRow + rows, 0, layout.maxFirstRow(toggles.size()));
        for (int i = 0; i < toggles.size(); i++) {
            LayerToggle toggle = toggles.get(i);
            int row = i - firstRow;
            toggle.setY(ROWS_TOP + row * layout.rowHeight());
            toggle.visible = row >= 0 && row < layout.visibleRows();
        }
    }

    /** Draws the backing panel (the rows draw themselves). */
    void extract(GuiGraphicsExtractor graphics) {
        if (open) {
            graphics.fill(left - 2, TOP - 2, left + layout.width() + 2, rowsBottom() + 1, PANEL);
        }
    }

    /** Draws the scrollbar in its gutter, right of the rows, when the list scrolls. */
    void extractScrollbar(GuiGraphicsExtractor graphics) {
        if (!scrolls()) {
            return;
        }
        int x = left + layout.width() - SidebarLayout.SCROLLBAR;
        int top = ROWS_TOP, bottom = rowsBottom(), track = bottom - top;
        graphics.fill(x, top, x + SidebarLayout.SCROLLBAR, bottom, TRACK);
        int rows = toggles.size();
        int thumb = Math.max(8, track * layout.visibleRows() / Math.max(1, rows));
        int maxFirst = Math.max(1, layout.maxFirstRow(rows));
        int thumbY = top + (track - thumb) * firstRow / maxFirst;
        graphics.fill(x, thumbY, x + SidebarLayout.SCROLLBAR, thumbY + thumb, draggingBar ? THUMB_DRAGGED : THUMB);
    }

    /** One Layer's row: check box, icon, name, and the magnifier when on but hidden at this zoom. */
    private static final class LayerToggle extends AbstractButton {
        private final Layer layer;
        private final Target target;
        private final SidebarLayout layout;
        /** The tooltip set last, so it is rebuilt only when the state or the name changes. */
        private List<String> tooltipShown = List.of();

        LayerToggle(Layer layer, Target target, int x, SidebarLayout layout) {
            super(x, SidebarLayout.ROWS_TOP, layout.rowWidth(), layout.rowHeight(), message(layer, target.shows(layer)));
            this.layer = layer;
            this.target = target;
            this.layout = layout;
        }

        static Component name(Layer layer) {
            return Component.translatable("chunkbasemod.layer." + layer.id());
        }

        private static Component message(Layer layer, boolean shown) {
            return CommonComponents.optionStatus(name(layer), shown);
        }

        LayerRow.State state() {
            if (!target.shows(layer)) {
                return LayerRow.State.OFF;
            }
            return target.tooDenseAtThisZoom(layer) ? LayerRow.State.HIDDEN_AT_THIS_ZOOM : LayerRow.State.SHOWN;
        }

        private static String stateKey(LayerRow.State state) {
            return switch (state) {
                case SHOWN -> "chunkbasemod.sidebar.state.shown";
                case HIDDEN_AT_THIS_ZOOM -> "chunkbasemod.sidebar.state.hidden_at_this_zoom";
                case OFF -> "chunkbasemod.sidebar.state.off";
            };
        }

        LayerRow row() {
            LayerRow.State state = state();
            String name = name(layer).getString();
            return new LayerRow(layer, state, name, drawnName(name, state), tooltipLines(name, state), visible, getX(), getY(), width, height);
        }

        private String drawnName(String name, LayerRow.State state) {
            Font font = Minecraft.getInstance().font;
            return SidebarLayout.fit(name, layout.labelSpace(state == LayerRow.State.HIDDEN_AT_THIS_ZOOM), font::width);
        }

        private static List<String> tooltipLines(String name, LayerRow.State state) {
            return List.of(name, Component.translatable(stateKey(state)).getString());
        }

        @Override
        public Component getMessage() {
            return message(layer, target.shows(layer));
        }

        @Override
        public void onPress(InputWithModifiers input) {
            target.setShown(layer, !target.shows(layer));
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
            LayerRow.State state = state();
            boolean on = state != LayerRow.State.OFF;
            String name = name(layer).getString();
            List<String> tooltip = tooltipLines(name, state);
            if (!tooltip.equals(tooltipShown)) {
                tooltipShown = tooltip;
                setTooltip(Tooltip.create(Component.literal(name).append("\n")
                    .append(Component.translatable(stateKey(state)).withStyle(ChatFormatting.GRAY))));
            }
            int x = getX(), y = getY(), h = height;
            if (isHoveredOrFocused()) {
                graphics.fill(x, y, x + width, y + h, 0x40FFFFFF);
            }
            int box = Math.min(9, h - 2);
            int boxY = y + (h - box) / 2;
            graphics.outline(x + 2, boxY, box, box, 0xFFD0D0D0);
            if (on) {
                graphics.fill(x + 4, boxY + 2, x + box, boxY + box - 2, CHECK);
            }
            int icon = Math.min(12, h - 1);
            int iconX = x + 14, iconY = y + (h - icon) / 2;
            if (FeatureIcons.has(layer)) {
                FeatureIcons.draw(graphics, layer, iconX, iconY, icon, on ? 0xFFFFFFFF : 0x90FFFFFF);
            } else {
                // The biome Layer: four biome-like colours.
                int half = icon / 2;
                graphics.fill(iconX, iconY, iconX + half, iconY + half, 0xFF5E9D34);
                graphics.fill(iconX + half, iconY, iconX + icon - 1, iconY + half, 0xFFD9C98A);
                graphics.fill(iconX, iconY + half, iconX + half, iconY + icon - 1, 0xFF3F76E4);
                graphics.fill(iconX + half, iconY + half, iconX + icon - 1, iconY + icon - 1, 0xFFF0F0F0);
            }
            Font font = Minecraft.getInstance().font;
            int textX = x + SidebarLayout.TEXT_X, textY = y + (h - 8) / 2;
            Component text = Component.literal(drawnName(name, state));
            if (state == LayerRow.State.HIDDEN_AT_THIS_ZOOM) {
                text = text.copy().withStyle(ChatFormatting.ITALIC);
            }
            graphics.text(font, text, textX, textY, on ? TEXT : TEXT_OFF);
            if (state == LayerRow.State.HIDDEN_AT_THIS_ZOOM) {
                drawMagnifier(graphics, textX + font.width(text) + 2, y + (h - 7) / 2);
            }
        }

        /** A small magnifier, 7 x 7: "zoom in to see them". */
        private static void drawMagnifier(GuiGraphicsExtractor graphics, int x, int y) {
            graphics.fill(x + 1, y, x + 4, y + 1, ZOOM_MARK);
            graphics.fill(x + 1, y + 4, x + 4, y + 5, ZOOM_MARK);
            graphics.fill(x, y + 1, x + 1, y + 4, ZOOM_MARK);
            graphics.fill(x + 4, y + 1, x + 5, y + 4, ZOOM_MARK);
            graphics.fill(x + 4, y + 4, x + 6, y + 6, ZOOM_MARK);
            graphics.fill(x + 5, y + 5, x + 7, y + 7, ZOOM_MARK);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
