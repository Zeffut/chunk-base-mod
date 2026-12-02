package dev.zeffut.chunkbasemod.fabric.map;

import dev.zeffut.chunkbasemod.map.Layer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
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
 * then in the Overworld the slime chunks, the world spawn and each Feature Kind with its icon) that shows or hides it
 * for the session, with "All" and "None" for the Feature Kinds of the dimension ({@link Layer#featureKindsIn}: the
 * biomes, the slime chunks and the world spawn keep their state) and a button folding the sidebar away. The Settings
 * tab sets which Layers are on when the map opens; this changes only
 * the open map. Rows are widgets (Tab and Enter work, the narrator reads "Villages: ON"); the list scrolls with the
 * mouse wheel when taller than the screen.
 */
final class LayerSidebar {

    static final int WIDTH = 128;
    private static final int TOP = 26;
    private static final int HEADER_HEIGHT = 14;
    private static final int ROW_HEIGHT = 13;
    private static final int ICON = 12;
    private static final int PANEL = 0xC0101418;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int TEXT_OFF = 0xFF8A9096;
    private static final int TEXT_TOO_DENSE = 0xFF707880;

    /** Folded away or not, kept for the session. */
    private static boolean open = true;

    /** What the sidebar acts on: the Layers drawn now, owned by the screen. */
    interface Target {
        boolean shows(Layer layer);

        void setShown(Layer layer, boolean shown);

        /** True if {@code layer} is on but left out at this zoom (icons that would pile up, chunks too small to see). */
        boolean tooDenseAtThisZoom(Layer layer);
    }

    private final List<LayerToggle> toggles = new ArrayList<>();
    private List<Layer> featureKinds = List.of();
    private int left, bottom, screenHeight, scroll;

    /**
     * Builds the sidebar's widgets for a screen of this size and adds them with {@code add}: one row per Layer of
     * {@code layers}, "All" and "None" acting on {@code featureKinds}.
     */
    void init(Minecraft minecraft, Target target, List<Layer> layers, List<Layer> featureKinds, int screenWidth, int screenHeight, Consumer<AbstractWidget> add,
              Runnable relayout) {
        toggles.clear();
        this.featureKinds = featureKinds;
        this.screenHeight = screenHeight;
        if (!open) {
            int width = 60;
            this.left = screenWidth;
            add.accept(Button.builder(Component.translatable("chunkbasemod.sidebar.show"), button -> {
                    open = true;
                    relayout.run();
                })
                .tooltip(Tooltip.create(Component.translatable("chunkbasemod.sidebar.show.tooltip")))
                .bounds(screenWidth - width - 2, TOP, width, HEADER_HEIGHT).build());
            return;
        }
        this.left = screenWidth - WIDTH - 2;
        int fold = 16;
        int half = (WIDTH - fold - 2) / 2;
        add.accept(Button.builder(Component.translatable("chunkbasemod.sidebar.all"), button -> setAll(target, true))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.sidebar.all.tooltip")))
            .bounds(left, TOP, half, HEADER_HEIGHT).build());
        add.accept(Button.builder(Component.translatable("chunkbasemod.sidebar.none"), button -> setAll(target, false))
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.sidebar.none.tooltip")))
            .bounds(left + half + 1, TOP, half, HEADER_HEIGHT).build());
        add.accept(Button.builder(Component.literal("»"), button -> {
                open = false;
                relayout.run();
            })
            .tooltip(Tooltip.create(Component.translatable("chunkbasemod.sidebar.hide")))
            .bounds(left + WIDTH - fold, TOP, fold, HEADER_HEIGHT).build());
        int y = TOP + HEADER_HEIGHT + 2;
        for (Layer layer : layers) {
            LayerToggle toggle = new LayerToggle(layer, target, left, y);
            toggles.add(toggle);
            add.accept(toggle);
            y += ROW_HEIGHT;
        }
        this.bottom = y;
        scrollBy(0);
    }

    private void setAll(Target target, boolean shown) {
        for (Layer layer : featureKinds) {
            target.setShown(layer, shown);
        }
    }

    /** Left edge of the sidebar, or the screen width when folded (tests and tooling). */
    int left() {
        return left;
    }

    /** True if ({@code x}, {@code y}) is over the open sidebar. */
    boolean contains(double x, double y) {
        return open && x >= left && y >= TOP && y < Math.min(bottom - scroll, screenHeight);
    }

    /** Scrolls the rows when the mouse is over the sidebar; returns true if it was. */
    boolean mouseScrolled(double x, double y, double scrollY) {
        if (!contains(x, y)) {
            return false;
        }
        scrollBy((int) Math.round(-scrollY * ROW_HEIGHT));
        return true;
    }

    private void scrollBy(int delta) {
        int rowsTop = TOP + HEADER_HEIGHT + 2;
        int maxScroll = Math.max(0, bottom + 2 - screenHeight);
        scroll = Math.clamp(scroll + delta, 0, maxScroll);
        for (int i = 0; i < toggles.size(); i++) {
            LayerToggle toggle = toggles.get(i);
            int y = rowsTop + i * ROW_HEIGHT - scroll;
            toggle.setY(y);
            toggle.visible = y >= rowsTop && y + ROW_HEIGHT <= screenHeight;
        }
    }

    /** Draws the backing panel (the rows draw themselves). */
    void extract(GuiGraphicsExtractor graphics) {
        if (open) {
            graphics.fill(left - 2, TOP - 2, left + WIDTH + 2, Math.min(bottom - scroll, screenHeight) + 1, PANEL);
        }
    }

    /** Arrows at the right edge when rows are hidden above or below (drawn over the rows). */
    void extractScrollHints(GuiGraphicsExtractor graphics) {
        if (!open) {
            return;
        }
        int maxScroll = Math.max(0, bottom + 2 - screenHeight);
        int x = left + WIDTH - 8;
        Minecraft minecraft = Minecraft.getInstance();
        if (scroll > 0) {
            graphics.text(minecraft.font, "▲", x, TOP + HEADER_HEIGHT + 3, 0xFFE0C060);
        }
        if (scroll < maxScroll) {
            graphics.text(minecraft.font, "▼", x, screenHeight - 10, 0xFFE0C060);
        }
    }

    /** One Layer's row: check box, icon, name. */
    private static final class LayerToggle extends AbstractButton {
        private final Layer layer;
        private final Target target;

        LayerToggle(Layer layer, Target target, int x, int y) {
            super(x, y, WIDTH, ROW_HEIGHT, message(layer, target.shows(layer)));
            this.layer = layer;
            this.target = target;
        }

        private static Component name(Layer layer) {
            return Component.translatable("chunkbasemod.layer." + layer.id());
        }

        private static Component message(Layer layer, boolean shown) {
            return CommonComponents.optionStatus(name(layer), shown);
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
            boolean shown = target.shows(layer);
            int x = getX(), y = getY();
            if (isHoveredOrFocused()) {
                graphics.fill(x, y, x + width, y + height, 0x40FFFFFF);
            }
            graphics.outline(x + 2, y + 2, 9, 9, 0xFFD0D0D0);
            if (shown) {
                graphics.fill(x + 4, y + 4, x + 9, y + 9, 0xFF70D070);
            }
            int iconX = x + 14;
            if (FeatureIcons.has(layer)) {
                FeatureIcons.draw(graphics, layer, iconX, y, ICON, shown ? 0xFFFFFFFF : 0x90FFFFFF);
            } else {
                // The biome Layer: four biome-like colours.
                graphics.fill(iconX + 1, y + 1, iconX + 6, y + 6, 0xFF5E9D34);
                graphics.fill(iconX + 6, y + 1, iconX + 11, y + 6, 0xFFD9C98A);
                graphics.fill(iconX + 1, y + 6, iconX + 6, y + 11, 0xFF3F76E4);
                graphics.fill(iconX + 6, y + 6, iconX + 11, y + 11, 0xFFF0F0F0);
            }
            int colour = !shown ? TEXT_OFF : target.tooDenseAtThisZoom(layer) ? TEXT_TOO_DENSE : TEXT;
            Minecraft minecraft = Minecraft.getInstance();
            graphics.text(minecraft.font, minecraft.font.plainSubstrByWidth(name(layer).getString(), width - 30), iconX + ICON + 3, y + 3, colour);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
