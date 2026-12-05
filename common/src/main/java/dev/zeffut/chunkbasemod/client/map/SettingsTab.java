package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import dev.zeffut.chunkbasemod.Setting;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.SettingsStore;
import dev.zeffut.chunkbasemod.client.ChunkBaseModClient;
import dev.zeffut.chunkbasemod.client.seed.ManualSeed;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.client.seed.SeedStatusText;
import dev.zeffut.chunkbasemod.map.BiomePalette;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.pin.WaypointExport;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import dev.zeffut.chunkbasemod.pin.WaypointExporter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The Settings tab of the Seed Map: every setting of the mod, in sections, made of vanilla widgets (so reachable
 * with Tab and Enter). Each change goes through the {@link SettingsStore}, which saves it at once and lets the game
 * apply it (the Crack collects by itself or not, the map is recoloured...). The panel scrolls with the mouse wheel when it is
 * taller than the screen.
 *
 * <p>Extension point: {@link #rows()} lists the rows in display order. A later setting (hide Completed, a Map Mod
 * receiving Pins: done, one EXPORT row per registered {@link WaypointExporter}) is one more {@link Row}, usually from {@link #toggle} or {@link #choice}; a new {@link Layer}
 * gets its row with no change here (half-width rows, two per line, in the Layers section).
 */
final class SettingsTab {

    /** Sections of the tab, in display order; their titles are {@code chunkbasemod.settings.section.<id>}. */
    enum Section {
        SEED, MAP, CONTROLS, EXPORT, LAYERS;

        Component title() {
            return Component.translatable("chunkbasemod.settings.section." + name().toLowerCase(Locale.ROOT));
        }
    }

    /** What a row needs to build its widget. */
    record Context(Minecraft minecraft, SettingsStore store, Screen screen, SeedEntry seedEntry) {
    }

    /**
     * One row: an optional label on the left (a text widget, read by the narrator), and its widget (the whole row width without a label, the right half
     * with one). A {@code half} row takes half the width, so two of them share a line.
     */
    record Row(Section section, @Nullable Supplier<Component> label, Function<Context, AbstractWidget> widget, boolean half) {
        Row(Section section, @Nullable Supplier<Component> label, Function<Context, AbstractWidget> widget) {
            this(section, label, widget, false);
        }
    }

    static final int ROW_HEIGHT = 20;
    private static final int HALF_ROW_HEIGHT = 16;
    private static final int ROW_GAP = 4;
    private static final int HALF_ROW_GAP = 2;
    private static final int SECTION_GAP = 14;
    private static final int MAX_WIDTH = 320;
    private static final int SCROLL_STEP = 20;
    private static final int PANEL = 0xD0101418;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int SECTION_TEXT = 0xFFE0C060;

    private final List<Placed> placed = new ArrayList<>();
    private int left, top, width, bottom, screenHeight;
    private int scroll;

    /** A widget (or a section title) at its unscrolled position. */
    private record Placed(@Nullable AbstractWidget widget, int x, int y, @Nullable Section header) {
    }

    /** The rows of the tab, in display order. */
    static List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        // In multiplayer, the World Seed: its status, a field to type another one (ticket 22) and a way to forget it.
        if (ManualSeed.available()) {
            SeedStatus status = SeedSession.status();
            rows.add(new Row(Section.SEED, null, context -> seedStatusText(context, status)));
            rows.add(new Row(Section.SEED, null, context -> context.seedEntry().field(context.minecraft().font, 0, 0, 0, 0), true));
            rows.add(new Row(Section.SEED, null, context -> context.seedEntry().submitButton(status.worldSeed().isPresent()
                ? "chunkbasemod.settings.seed.change" : "screen.chunkbasemod.seed_entry.use"), true));
            rows.add(new Row(Section.SEED, null, context -> context.seedEntry().forgetButton(status.worldSeed().isPresent())));
        }
        rows.add(toggle(Section.SEED, Settings.CRACK_AUTO_COLLECT, "chunkbasemod.settings.crack_auto"));
        rows.add(choice(Section.MAP, Settings.BIOME_PALETTE, List.of(BiomePalette.values()),
            palette -> Component.translatable("chunkbasemod.settings.palette." + palette.id()), "chunkbasemod.settings.palette"));
        rows.add(toggle(Section.MAP, Settings.HIDE_COMPLETED, "chunkbasemod.settings.hide_completed"));
        rows.add(new Row(Section.CONTROLS,
            () -> Component.translatable("chunkbasemod.settings.key", ChunkBaseModClient.openSeedMapKey().getTranslatedKeyMessage()),
            context -> Button.builder(Component.translatable("chunkbasemod.settings.key.change"),
                    button -> VersionedScreens.set(context.minecraft(), new KeyBindsScreen(context.screen(), context.minecraft().options)))
                .tooltip(Tooltip.create(Component.translatable("chunkbasemod.settings.key.change.tooltip")))
                .build()));
        rows.add(toggle(Section.CONTROLS, Settings.JOIN_MESSAGE, "chunkbasemod.settings.join_message"));
        // One row per registered Waypoint exporter (tickets 11 and 12); no section without any.
        WaypointExport export = SeedSession.waypointExport();
        if (export != null) {
            export.registered().forEach(exporter -> rows.add(receivesPins(export, exporter)));
        }
        for (Layer layer : Layer.values()) {
            rows.add(layerDefault(layer));
        }
        return rows;
    }

    /**
     * The World Seed row, under the section title: the seed and its status ("8675309 · Seed status: Confirmed (typed by you)"), or the
     * message of the last seed typed or forgotten until the status changes. Wraps on two lines when too long.
     */
    private static AbstractWidget seedStatusText(Context context, SeedStatus status) {
        Component text = context.seedEntry().feedback()
            .map(outcome -> (Component) outcome.message().copy().withColor(SeedEntry.colour(outcome)))
            .orElseGet(() -> status.worldSeed().isEmpty()
                ? Component.translatable("screen.chunkbasemod.seed_unknown").withColor(SeedStatusText.NEUTRAL_COLOUR)
                : Component.translatable("chunkbasemod.settings.seed.current", Long.toString(status.worldSeed().getAsLong()),
                    SeedStatusText.summary(status).copy().withColor(SeedStatusText.colour(status.state()))));
        MultiLineTextWidget widget = new MultiLineTextWidget(text, context.minecraft().font);
        widget.setMaxWidth(Math.min(MAX_WIDTH, context.screen().width - 20));
        widget.setMaxRows(2);
        return widget;
    }

    /**
     * An on/off row: does the Map Mod of {@code exporter} receive new Pins as Waypoints. Greyed out, with the reason in
     * its tooltip, while the export to it is off for the session after an error.
     */
    private static Row receivesPins(WaypointExport export, WaypointExporter exporter) {
        Setting<Boolean> setting = Settings.receivesPins(exporter.id());
        Component name = Component.translatable("chunkbasemod.settings.export.receives", exporter.displayName());
        return new Row(Section.EXPORT, null, context -> {
            boolean failed = export.disabled(exporter.id());
            CycleButton<Boolean> button = CycleButton.onOffBuilder(context.store().get().get(setting))
                .withTooltip(value -> Tooltip.create(Component.translatable(failed ? "chunkbasemod.settings.export.failed"
                    : "chunkbasemod.settings.export.receives.tooltip", exporter.displayName())))
                .create(name, (b, value) -> context.store().update(s -> s.with(setting, value)));
            button.active = !failed;
            return button;
        });
    }

    /** A half-width on/off row: is {@code layer} shown when the Seed Map opens. */
    private static Row layerDefault(Layer layer) {
        Setting<Boolean> setting = Settings.shownByDefaultSetting(layer);
        // A Layer named alike in two dimensions (ruined portals) gets a longer name here, where all dimensions are listed.
        String settingsKey = "chunkbasemod.settings.layer." + layer.id();
        Component name = Component.translatable(Language.getInstance().has(settingsKey) ? settingsKey : "chunkbasemod.layer." + layer.id());
        return new Row(Section.LAYERS, null, context -> CycleButton.onOffBuilder(context.store().get().get(setting))
            .withTooltip(value -> Tooltip.create(Component.translatable("chunkbasemod.settings.layer.tooltip", name)))
            .create(name, (button, value) -> context.store().update(s -> s.with(setting, value))), true);
    }

    /** An on/off row for {@code setting}, named {@code key}, explained by the tooltip {@code key + ".tooltip"}. */
    static Row toggle(Section section, Setting<Boolean> setting, String key) {
        return new Row(section, null, context -> CycleButton.onOffBuilder(context.store().get().get(setting))
            .withTooltip(value -> Tooltip.create(Component.translatable(key + ".tooltip")))
            .create(Component.translatable(key), (button, value) -> context.store().update(s -> s.with(setting, value))));
    }

    /** A row cycling through {@code values} of {@code setting}, named {@code key}, with the tooltip {@code key + ".tooltip"}. */
    static <T> Row choice(Section section, Setting<T> setting, List<T> values, Function<T, Component> name, String key) {
        return new Row(section, null, context -> CycleButton.builder(name, context.store().get().get(setting))
            .withValues(values)
            .withTooltip(value -> Tooltip.create(Component.translatable(key + ".tooltip")))
            .create(Component.translatable(key), (button, value) -> context.store().update(s -> s.with(setting, value))));
    }

    /**
     * Builds the widgets of every row below {@code top}, centred in {@code screenWidth}, and adds them with {@code add}.
     * Rows below {@code screenHeight} are reached by scrolling.
     */
    void init(Context context, int screenWidth, int screenHeight, int top, Consumer<AbstractWidget> add) {
        placed.clear();
        this.width = Math.min(MAX_WIDTH, screenWidth - 20);
        this.left = (screenWidth - width) / 2;
        this.top = top;
        this.screenHeight = screenHeight;
        int y = top + 16;
        Section current = null;
        boolean rightColumnFree = false;
        for (Row row : rows()) {
            if (row.section() != current) {
                if (rightColumnFree) {
                    y += HALF_ROW_HEIGHT + HALF_ROW_GAP;
                    rightColumnFree = false;
                }
                current = row.section();
                y += SECTION_GAP;
                placed.add(new Placed(null, left, y, current));
            }
            if (row.label() != null) {
                StringWidget label = new StringWidget(left, y + (ROW_HEIGHT - 9) / 2, width / 2 - 4, 9, row.label().get(), context.minecraft().font);
                add.accept(label);
                placed.add(new Placed(label, label.getX(), label.getY(), null));
            }
            AbstractWidget widget = row.widget().apply(context);
            if (row.half()) {
                int half = (width - 4) / 2;
                int x = rightColumnFree ? left + width - half : left;
                widget.setRectangle(half, HALF_ROW_HEIGHT, x, y);
                if (rightColumnFree) {
                    y += HALF_ROW_HEIGHT + HALF_ROW_GAP;
                }
                rightColumnFree = !rightColumnFree;
            } else {
                if (rightColumnFree) {
                    y += HALF_ROW_HEIGHT + HALF_ROW_GAP;
                    rightColumnFree = false;
                }
                int x = row.label() == null ? left : left + width / 2;
                widget.setRectangle(row.label() == null ? width : width / 2, ROW_HEIGHT, x, y);
                y += ROW_HEIGHT + ROW_GAP;
            }
            add.accept(widget);
            placed.add(new Placed(widget, widget.getX(), widget.getY(), null));
        }
        if (rightColumnFree) {
            y += HALF_ROW_HEIGHT + HALF_ROW_GAP;
        }
        this.bottom = y;
        scrollBy(0);
    }

    /** Scrolls the panel by {@code amount} wheel notches (positive goes up); returns true if over the panel. */
    boolean mouseScrolled(double mouseX, double scrollY) {
        if (mouseX < left - 6 || mouseX > left + width + 6) {
            return false;
        }
        scrollBy((int) Math.round(-scrollY * SCROLL_STEP));
        return true;
    }

    private void scrollBy(int delta) {
        int maxScroll = Math.max(0, bottom + 4 - screenHeight);
        scroll = Math.clamp(scroll + delta, 0, maxScroll);
        int visibleTop = top + 14;
        for (Placed row : placed) {
            if (row.widget() != null) {
                int y = row.y() - scroll;
                row.widget().setY(y);
                row.widget().visible = y >= visibleTop && y + row.widget().getHeight() <= screenHeight;
            }
        }
    }

    /** Draws the backing panel, the title and the section titles (the rows are widgets and draw themselves). */
    void extract(GuiGraphicsExtractor graphics, Font font) {
        graphics.fill(left - 6, top, left + width + 6, Math.min(bottom + 2 - scroll, screenHeight), PANEL);
        graphics.centeredText(font, Component.translatable("chunkbasemod.settings.title"), left + width / 2, top + 5, TEXT);
        for (Placed row : placed) {
            int y = row.y() - scroll - 11;
            if (row.header() != null && y >= top + 14 && y < screenHeight) {
                graphics.text(font, row.header().title(), row.x(), y, SECTION_TEXT);
            }
        }
    }
}
