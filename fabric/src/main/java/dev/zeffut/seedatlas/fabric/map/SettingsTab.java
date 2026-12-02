package dev.zeffut.seedatlas.fabric.map;

import dev.zeffut.seedatlas.Setting;
import dev.zeffut.seedatlas.Settings;
import dev.zeffut.seedatlas.SettingsStore;
import dev.zeffut.seedatlas.fabric.SeedAtlasFabricClient;
import dev.zeffut.seedatlas.map.BiomePalette;
import dev.zeffut.seedatlas.map.Layer;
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
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The Settings tab of the Seed Map: every setting of the mod, in sections, made of vanilla widgets (so reachable
 * with Tab and Enter). Each change goes through the {@link SettingsStore}, which saves it at once and lets the game
 * apply it (the Crack starts or stops, the map is recoloured...).
 *
 * <p>Extension point: {@link #rows()} lists the rows in display order. A later setting (hide Completed, a Map Mod
 * receiving Pins, a new Layer...) is one more {@link Row}, usually from {@link #toggle} or {@link #choice}; a new
 * {@link Layer} gets its row with no change here.
 */
final class SettingsTab {

    /** Sections of the tab, in display order; their titles are {@code seedatlas.settings.section.<id>}. */
    enum Section {
        SEED, MAP, CONTROLS;

        Component title() {
            return Component.translatable("seedatlas.settings.section." + name().toLowerCase(Locale.ROOT));
        }
    }

    /** What a row needs to build its widget. */
    record Context(Minecraft minecraft, SettingsStore store, Screen screen) {
    }

    /**
     * One row: an optional label on the left (a text widget, read by the narrator), and its widget (the whole row width without a label, the right half
     * with one).
     */
    record Row(Section section, @Nullable Supplier<Component> label, Function<Context, AbstractWidget> widget) {
    }

    static final int ROW_HEIGHT = 20;
    private static final int ROW_GAP = 4;
    private static final int SECTION_GAP = 14;
    private static final int MAX_WIDTH = 320;
    private static final int PANEL = 0xD0101418;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int SECTION_TEXT = 0xFFE0C060;

    private final List<Placed> placed = new ArrayList<>();
    private int left, top, width, bottom;

    private record Placed(int x, int y, @Nullable Section header) {
    }

    /** The rows of the tab, in display order. */
    static List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        rows.add(toggle(Section.SEED, Settings.CRACK_ENABLED, "seedatlas.settings.crack"));
        rows.add(choice(Section.MAP, Settings.BIOME_PALETTE, List.of(BiomePalette.values()),
            palette -> Component.translatable("seedatlas.settings.palette." + palette.id()), "seedatlas.settings.palette"));
        for (Layer layer : Layer.values()) {
            rows.add(toggle(Section.MAP, Settings.shownByDefaultSetting(layer), "seedatlas.settings.layer." + layer.id()));
        }
        rows.add(new Row(Section.CONTROLS,
            () -> Component.translatable("seedatlas.settings.key", SeedAtlasFabricClient.openSeedMapKey().getTranslatedKeyMessage()),
            context -> Button.builder(Component.translatable("seedatlas.settings.key.change"),
                    button -> context.minecraft().gui.setScreen(new KeyBindsScreen(context.screen(), context.minecraft().options)))
                .tooltip(Tooltip.create(Component.translatable("seedatlas.settings.key.change.tooltip")))
                .build()));
        return rows;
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

    /** Builds the widgets of every row below {@code top}, centred in {@code screenWidth}, and adds them with {@code add}. */
    void init(Context context, int screenWidth, int top, Consumer<AbstractWidget> add) {
        placed.clear();
        this.width = Math.min(MAX_WIDTH, screenWidth - 20);
        this.left = (screenWidth - width) / 2;
        this.top = top;
        int y = top + 16;
        Section current = null;
        for (Row row : rows()) {
            Section header = null;
            if (row.section() != current) {
                current = row.section();
                header = current;
                y += SECTION_GAP;
            }
            if (row.label() != null) {
                add.accept(new StringWidget(left, y + (ROW_HEIGHT - 9) / 2, width / 2 - 4, 9, row.label().get(), context.minecraft().font));
            }
            AbstractWidget widget = row.widget().apply(context);
            int x = row.label() == null ? left : left + width / 2;
            widget.setRectangle(row.label() == null ? width : width / 2, ROW_HEIGHT, x, y);
            add.accept(widget);
            placed.add(new Placed(left, y, header));
            y += ROW_HEIGHT + ROW_GAP;
        }
        this.bottom = y;
    }

    /** Draws the backing panel, the title and the section titles (the rows are widgets and draw themselves). */
    void extract(GuiGraphicsExtractor graphics, Font font) {
        graphics.fill(left - 6, top, left + width + 6, bottom + 2, PANEL);
        graphics.centeredText(font, Component.translatable("seedatlas.settings.title"), left + width / 2, top + 5, TEXT);
        for (Placed row : placed) {
            if (row.header() != null) {
                graphics.text(font, row.header().title(), row.x(), row.y() - 11, SECTION_TEXT);
            }
        }
    }
}
