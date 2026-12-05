package dev.zeffut.chunkbasemod.client.map;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The menu a right-click opens on the Seed Map (ticket 34, review item F8): a title (what is under the mouse) and a
 * few entries, at the mouse and kept inside the screen. A click on an entry runs it and closes the menu; a click
 * anywhere else, Esc or a right-click elsewhere close it. Up and Down choose an entry, Enter runs it. Drawn over
 * everything, by plain fills (no widget: it never takes the keyboard focus from the map).
 */
final class ContextMenu {

    /** One entry: an id for tests, its text, whether it can be chosen now, and what it does. */
    record Entry(String id, Component label, boolean active, Runnable action) {
    }

    private static final int PANEL = 0xF0101418;
    private static final int BORDER = 0xFF606870;
    private static final int TITLE = 0xFFB0B8C0;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int INACTIVE = 0xFF707880;
    private static final int HOVER = 0xFF3A6EA5;
    private static final int ROW = 12;
    private static final int PADDING = 4;

    private @Nullable Component title;
    private int titleColour = TITLE;
    private List<Entry> entries = List.of();
    private int x, y, width, height;
    /** The entry chosen with the keyboard, or -1. */
    private int selected = -1;

    /** Opens the menu with its top left at the mouse, moved back inside the {@code screenWidth} × {@code screenHeight} screen. */
    void open(Component title, int titleColour, List<Entry> entries, double mouseX, double mouseY, Font font, int screenWidth, int screenHeight) {
        this.title = title;
        this.titleColour = 0xFF000000 | titleColour;
        this.entries = List.copyOf(entries);
        this.selected = -1;
        int widest = font.width(title);
        for (Entry entry : entries) {
            widest = Math.max(widest, font.width(entry.label()));
        }
        width = Math.min(widest + 2 * PADDING + 4, screenWidth - 4);
        height = ROW + 3 + entries.size() * ROW + PADDING;
        x = (int) Math.max(2, Math.min(mouseX, screenWidth - width - 2));
        y = (int) Math.max(2, Math.min(mouseY, screenHeight - height - 2));
    }

    boolean isOpen() {
        return title != null;
    }

    void close() {
        title = null;
        entries = List.of();
        selected = -1;
    }

    boolean contains(double mouseX, double mouseY) {
        return isOpen() && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    /** The entries shown, by id (tests and tooling). */
    List<Entry> entries() {
        return entries;
    }

    /** The screen rectangle {x, y, width, height} of the entry {@code id}, if shown (tests and tooling). */
    int @Nullable [] entryBounds(String id) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id().equals(id)) {
                return new int[] {x + 1, entryTop(i), width - 2, ROW};
            }
        }
        return null;
    }

    /** The menu as drawn, {x, y, width, height}, or null when closed (tests and tooling). */
    int @Nullable [] bounds() {
        return isOpen() ? new int[] {x, y, width, height} : null;
    }

    private int entryTop(int index) {
        return y + ROW + 3 + index * ROW;
    }

    private Optional<Integer> entryAt(double mouseX, double mouseY) {
        if (!contains(mouseX, mouseY)) {
            return Optional.empty();
        }
        for (int i = 0; i < entries.size(); i++) {
            if (mouseY >= entryTop(i) && mouseY < entryTop(i) + ROW) {
                return Optional.of(i);
            }
        }
        return Optional.empty();
    }

    /**
     * A left click while the menu is open: on an active entry it runs it, anywhere else outside the menu it closes it.
     * Always swallows the click (a click that closes the menu does nothing else).
     */
    boolean click(double mouseX, double mouseY) {
        Optional<Integer> index = entryAt(mouseX, mouseY);
        if (index.isPresent()) {
            run(index.get());
        } else if (!contains(mouseX, mouseY)) {
            close();
        }
        return true;
    }

    private void run(int index) {
        Entry entry = entries.get(index);
        if (entry.active()) {
            close();
            entry.action().run();
        }
    }

    /** Up and Down choose an entry, Enter or Space runs it, Esc closes the menu; true if the key was the menu's. */
    boolean keyPressed(KeyEvent event) {
        if (!isOpen()) {
            return false;
        }
        if (event.isEscape()) {
            close();
            return true;
        }
        if (event.isUp() || event.isDown()) {
            int step = event.isUp() ? -1 : 1;
            for (int i = 1; i <= entries.size(); i++) {
                int next = Math.floorMod((selected < 0 && step < 0 ? 0 : selected) + step * i, entries.size());
                if (entries.get(next).active()) {
                    selected = next;
                    break;
                }
            }
            return true;
        }
        if (event.isConfirmation() || event.isSelection()) {
            if (selected >= 0) {
                run(selected);
            }
            return true;
        }
        return false;
    }

    void extract(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        if (!isOpen()) {
            return;
        }
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, 0xFF000000);
        graphics.fill(x, y, x + width, y + height, BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, PANEL);
        graphics.text(font, font.substrByWidth(title, width - 2 * PADDING).getString(), x + PADDING, y + 3, titleColour);
        graphics.fill(x + 2, y + ROW + 1, x + width - 2, y + ROW + 2, BORDER);
        Optional<Integer> hovered = entryAt(mouseX, mouseY);
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            int top = entryTop(i);
            if (entry.active() && (hovered.isPresent() ? hovered.get() == i : selected == i)) {
                graphics.fill(x + 1, top, x + width - 1, top + ROW, HOVER);
            }
            graphics.text(font, entry.label(), x + PADDING, top + 2, entry.active() ? TEXT : INACTIVE);
        }
    }
}
