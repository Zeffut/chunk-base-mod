package dev.zeffut.chunkbasemod.client.map;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The controls help of the Seed Map (ticket 32, review item F2): a compact panel listing the gestures and keys of the
 * map, each with what it does, drawn over the map. The "?" button and the H key show or hide it; it shows by itself the
 * first time the map is opened. The keys are named as bound (the movement keys, the Seed Map key).
 */
final class ControlsHelp {

    private static final int PANEL = 0xF0101418;
    private static final int BORDER = 0xFF505860;
    private static final int TITLE = 0xFFE0C060;
    private static final int GESTURE = 0xFFFFE080;
    private static final int ACTION = 0xFFE0E0E0;
    private static final int HINT = 0xFF909890;
    private static final int PADDING = 6;
    private static final int COLUMN_GAP = 8;
    private static final int LINE = 10;

    /** One line of the help: a gesture or key, and what it does. */
    record Row(Component gesture, Component action) {
    }

    /** Where the panel was last drawn, {x, y, width, height}, or null (clicks on it close it). */
    private int[] bounds;

    /** The lines of the help, with the keys as bound now. */
    static List<Row> rows(Minecraft minecraft, Component seedMapKey) {
        List<Row> rows = new ArrayList<>();
        Component movement = Component.empty().append(name(minecraft.options.keyUp)).append(name(minecraft.options.keyLeft))
            .append(name(minecraft.options.keyDown)).append(name(minecraft.options.keyRight));
        rows.add(row(Component.translatable("chunkbasemod.help.controls.pan", movement), "pan.action"));
        rows.add(row(Component.translatable("chunkbasemod.help.controls.zoom"), "zoom.action"));
        rows.add(row(Component.translatable("chunkbasemod.help.controls.click"), "click.action"));
        rows.add(row(Component.translatable("chunkbasemod.help.controls.right_click"), "right_click.action"));
        rows.add(row(Component.translatable("chunkbasemod.help.controls.shift_right_click"), "shift_right_click.action"));
        rows.add(row(Component.translatable("chunkbasemod.help.controls.shift_click"), "shift_click.action"));
        rows.add(row(Component.translatable("chunkbasemod.help.controls.me"), "me.action"));
        rows.add(row(Component.translatable("chunkbasemod.help.controls.help"), "help.action"));
        rows.add(row(Component.translatable("chunkbasemod.help.controls.status"), "status.action"));
        rows.add(row(Component.translatable("chunkbasemod.help.controls.escape"), "escape.action"));
        rows.add(row(Component.translatable("chunkbasemod.help.controls.close", seedMapKey), "close.action"));
        return rows;
    }

    private static Component name(KeyMapping key) {
        return key.getTranslatedKeyMessage();
    }

    private static Row row(Component gesture, String action) {
        return new Row(gesture, Component.translatable("chunkbasemod.help.controls." + action));
    }

    /**
     * Draws the panel centred in the map area from {@code left} to {@code right} and {@code top} to {@code bottom}
     * (above the controls at the bottom left), the actions wrapped when the area is narrow; down to {@code lowest} over
     * those controls when it is too low for the panel.
     */
    void extract(GuiGraphicsExtractor graphics, Font font, List<Row> rows, int left, int top, int right, int bottom, int lowest) {
        Component title = Component.translatable("chunkbasemod.help.controls.title");
        Component hint = Component.translatable("chunkbasemod.help.controls.hint");
        int gestureWidth = rows.stream().mapToInt(row -> font.width(row.gesture())).max().orElse(0);
        int actionWidth = rows.stream().mapToInt(row -> font.width(row.action())).max().orElse(0);
        int maxWidth = Math.max(80, right - left - 8);
        actionWidth = Math.min(actionWidth, Math.max(40, maxWidth - 2 * PADDING - gestureWidth - COLUMN_GAP));
        int width = Math.max(Math.max(font.width(title), font.width(hint)), gestureWidth + COLUMN_GAP + actionWidth) + 2 * PADDING;
        List<List<FormattedCharSequence>> actions = new ArrayList<>();
        int lines = 0;
        for (Row row : rows) {
            List<FormattedCharSequence> wrapped = font.split(row.action(), actionWidth);
            actions.add(wrapped);
            lines += Math.max(1, wrapped.size());
        }
        int pad = PADDING;
        int line = LINE;
        int gap = 4;
        int height = 2 * pad + line + gap + lines * line + gap + line;
        if (height > lowest - top) {
            // Compact spacing when even the room over the bottom controls is too low (French at 854 x 480).
            pad = 4;
            line = font.lineHeight;
            gap = 2;
            height = 2 * pad + line + gap + lines * line + gap + line;
        }
        int x = left + Math.max(0, (right - left - width) / 2);
        int y = top + Math.max(0, ((height <= bottom - top ? bottom : lowest) - top - height) / 2);
        bounds = new int[] {x, y, width, height};
        graphics.fill(x, y, x + width, y + height, PANEL);
        graphics.outline(x, y, width, height, BORDER);
        graphics.centeredText(font, title, x + width / 2, y + pad, TITLE);
        int lineY = y + pad + line + gap;
        for (int i = 0; i < rows.size(); i++) {
            graphics.text(font, rows.get(i).gesture(), x + pad, lineY, GESTURE);
            for (FormattedCharSequence part : actions.get(i)) {
                graphics.text(font, part, x + pad + gestureWidth + COLUMN_GAP, lineY, ACTION);
                lineY += line;
            }
            if (actions.get(i).isEmpty()) {
                lineY += line;
            }
        }
        graphics.centeredText(font, hint, x + width / 2, lineY + gap, HINT);
    }

    /** True if ({@code x}, {@code y}) is on the panel as last drawn. */
    boolean contains(double x, double y) {
        return bounds != null && x >= bounds[0] && x < bounds[0] + bounds[2] && y >= bounds[1] && y < bounds[1] + bounds[3];
    }

    /** The panel as last drawn, {x, y, width, height}, or null (tests and tooling). */
    int[] bounds() {
        return bounds == null ? null : bounds.clone();
    }

    void hidden() {
        bounds = null;
    }
}
