package dev.zeffut.chunkbasemod.client.map;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * The toast of the Seed Map (ticket 34, review items F8, F9 and F21): one short message at the bottom of the map for a
 * few seconds, after a Pin is added, deleted or its coordinates copied, with an optional action ("Undo") clicked in the
 * toast or run by Ctrl + Z while it shows. A new message replaces the one shown. Drawn over the map, above the tools.
 */
final class MapToast {

    /** How long a toast shows, in milliseconds. */
    static final long DURATION = 6000;
    private static final int PANEL = 0xE8101418;
    private static final int BORDER = 0xFF505860;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int ACTION = 0xFFFFE080;
    private static final int ACTION_HOVER = 0xFFFFFFFF;
    private static final int ACTION_BACK = 0xFF303840;
    private static final int ACTION_BACK_HOVER = 0xFF4A5560;
    private static final int PADDING = 4;

    private @Nullable Component message;
    private @Nullable Component actionLabel;
    private @Nullable Runnable action;
    private long until;
    /** As last drawn, {x, y, width, height}: the toast and its action. */
    private int @Nullable [] bounds, actionBounds;

    /** Shows {@code message} alone. */
    void show(Component message) {
        show(message, null, null);
    }

    /** Shows {@code message} with an action button {@code label} running {@code onAction} (then the toast hides). */
    void show(Component message, @Nullable Component label, @Nullable Runnable onAction) {
        this.message = message;
        this.actionLabel = label;
        this.action = onAction;
        this.until = Util.getMillis() + DURATION;
    }

    void hide() {
        message = null;
        action = null;
        actionLabel = null;
        bounds = null;
        actionBounds = null;
    }

    boolean shown() {
        if (message != null && Util.getMillis() >= until) {
            hide();
        }
        return message != null;
    }

    /** The text shown, if any (tests and tooling). */
    Optional<String> text() {
        return shown() ? Optional.of(message.getString()) : Optional.empty();
    }

    /** The action button as last drawn, {x, y, width, height}, if any (tests and tooling). */
    int @Nullable [] actionBounds() {
        return shown() ? actionBounds : null;
    }

    /** Runs the action, if one shows (the button, Ctrl + Z); false if none. */
    boolean act() {
        if (!shown() || action == null) {
            return false;
        }
        Runnable run = action;
        hide();
        run.run();
        return true;
    }

    /**
     * A click: on the action button it runs it and is swallowed; anywhere else, even on the toast, it goes on to the map
     * (the toast never blocks the map under it). False if not on the action.
     */
    boolean mouseClicked(double x, double y) {
        if (!shown() || actionBounds == null || !inside(actionBounds, x, y)) {
            return false;
        }
        act();
        return true;
    }

    boolean contains(double x, double y) {
        return shown() && bounds != null && inside(bounds, x, y);
    }

    /**
     * Draws the toast centred between {@code left} and {@code right}, its bottom at {@code bottom}: the message wrapped
     * on up to two lines, then the action button on the right.
     */
    void extract(GuiGraphicsExtractor graphics, Font font, int left, int right, int bottom, int mouseX, int mouseY) {
        if (!shown()) {
            return;
        }
        int actionWidth = actionLabel == null ? 0 : font.width(actionLabel) + 10;
        int room = Math.max(60, right - left - 8 - 2 * PADDING - (actionWidth > 0 ? actionWidth + PADDING : 0));
        List<FormattedCharSequence> lines = font.split(message, room);
        if (lines.size() > 2) {
            lines = lines.subList(0, 2);
        }
        int textWidth = lines.stream().mapToInt(font::width).max().orElse(0);
        int textHeight = lines.size() * 10;
        int height = Math.max(textHeight, actionWidth > 0 ? 12 : 0) + 2 * PADDING;
        int width = textWidth + 2 * PADDING + (actionWidth > 0 ? actionWidth + PADDING : 0);
        int x = left + (right - left - width) / 2;
        int y = bottom - height;
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, BORDER);
        graphics.fill(x, y, x + width, y + height, PANEL);
        int textY = y + (height - textHeight) / 2 + 1;
        for (FormattedCharSequence line : lines) {
            graphics.text(font, line, x + PADDING, textY, TEXT);
            textY += 10;
        }
        bounds = new int[] {x - 1, y - 1, width + 2, height + 2};
        actionBounds = null;
        if (actionLabel != null) {
            int ax = x + width - PADDING - actionWidth, ay = y + (height - 12) / 2;
            boolean hover = mouseX >= ax && mouseX < ax + actionWidth && mouseY >= ay && mouseY < ay + 12;
            graphics.fill(ax, ay, ax + actionWidth, ay + 12, hover ? ACTION_BACK_HOVER : ACTION_BACK);
            graphics.text(font, actionLabel, ax + 5, ay + 2, hover ? ACTION_HOVER : ACTION);
            graphics.fill(ax + 5, ay + 11, ax + actionWidth - 5, ay + 12, hover ? ACTION_HOVER : ACTION);
            actionBounds = new int[] {ax, ay, actionWidth, 12};
        }
    }

    private static boolean inside(int[] box, double x, double y) {
        return x >= box[0] && x < box[0] + box[2] && y >= box[1] && y < box[1] + box[3];
    }
}
