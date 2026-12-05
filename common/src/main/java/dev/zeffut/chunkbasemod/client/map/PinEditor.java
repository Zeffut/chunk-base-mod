package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.pin.Pin;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The dialog that names a new Pin or edits one (ticket 34, review item F8 and story 34 of the spec): the name, pre-filled
 * (the structure's or the biome's name, all of it selected so typing replaces it), the eight colours of
 * {@link Pin#COLOURS} as swatches, and "Add" (or "Save") and "Cancel". Enter in the name confirms, Esc cancels; Tab goes
 * through the swatches and buttons. Modal: while it is open the screen builds only its widgets over the dimmed map.
 */
final class PinEditor {

    static final int MAX_NAME = 48;
    private static final int WIDTH = 208;
    private static final int PADDING = 8;
    private static final int SWATCH = 16;
    private static final int GAP = 2;
    private static final int ROW = 16;
    private static final int PANEL = 0xF4101418;
    private static final int BORDER = 0xFF606870;
    private static final int TITLE = 0xFFFFE080;
    private static final int DIM = 0xFFB0B8C0;

    /**
     * What the dialog makes or edits: a new Pin at block ({@code x}, {@code z}) of {@code dimension} (on
     * {@code feature}, if any), or the Pin {@code pinId}; {@code name} and {@code colour} are those it starts with.
     */
    record Request(@Nullable String pinId, String name, int colour, ResourceKey<Level> dimension, int x, int z, Optional<Pin.FeatureRef> feature) {
        boolean creates() {
            return pinId == null;
        }
    }

    /** What was chosen, once confirmed. */
    record Result(Request request, String name, int colour) {
    }

    private final Request request;
    private final Consumer<Result> confirm;
    private final Runnable cancel;
    private String name;
    private int colour;
    private @Nullable EditBox field;
    private final List<Button> swatches = new ArrayList<>();
    private int x, y, height;
    private boolean selectAllNext = true;

    PinEditor(Request request, Consumer<Result> confirm, Runnable cancel) {
        this.request = request;
        this.confirm = confirm;
        this.cancel = cancel;
        this.name = request.name();
        this.colour = request.colour();
    }

    Request request() {
        return request;
    }

    /** The colour chosen now. */
    int colour() {
        return colour;
    }

    /** The name typed now. */
    String name() {
        return name;
    }

    /** The name field, once built. */
    Optional<EditBox> field() {
        return Optional.ofNullable(field);
    }

    /** The colour swatches as built, in the order of {@link Pin#COLOURS}. */
    List<Button> swatches() {
        return List.copyOf(swatches);
    }

    /** True if Enter on {@code widget} confirms the dialog: the name field, a swatch (a click chose the colour), or none. */
    boolean confirmsOnEnter(@Nullable Object widget) {
        return widget == null || widget == field || widget instanceof Button button && swatches.contains(button);
    }

    /** The dialog as drawn, {x, y, width, height}. */
    int[] bounds() {
        return new int[] {x, y, WIDTH, height};
    }

    /**
     * Builds the dialog centred in the area from {@code left} to {@code right} and {@code top} to {@code bottom}; adds
     * its widgets with {@code add} and returns the name field (to focus).
     */
    EditBox init(Font font, int left, int top, int right, int bottom, Consumer<AbstractWidget> add) {
        height = PADDING + 10 + 2 + 10 + 4 + ROW + 6 + 10 + SWATCH + 8 + ROW + PADDING;
        x = Math.max(2, left + (right - left - WIDTH) / 2);
        y = Math.max(top, top + (bottom - top - height) / 2);
        int rowX = x + PADDING, rowWidth = WIDTH - 2 * PADDING;
        int fieldY = y + PADDING + 24;
        EditBox box = new EditBox(font, rowX, fieldY, rowWidth, ROW, Component.translatable("chunkbasemod.pin_editor.name"));
        box.setMaxLength(MAX_NAME);
        box.setValue(name);
        if (selectAllNext) {
            // Typing replaces the suggested name at once; Home or a click keeps it.
            box.moveCursorToEnd(false);
            box.setHighlightPos(0);
            selectAllNext = false;
        }
        box.setResponder(text -> name = text);
        box.setTooltip(Tooltip.create(Component.translatable("chunkbasemod.pin_editor.name.tooltip")));
        add.accept(box);
        field = box;
        swatches.clear();
        int swatchY = fieldY + ROW + 6 + 10;
        for (int i = 0; i < Pin.COLOURS.size(); i++) {
            int rgb = Pin.COLOURS.get(i);
            Component colourName = Component.translatable("chunkbasemod.pin.colour." + i);
            Button swatch = Button.builder(colourName, pressed -> colour = rgb)
                .tooltip(Tooltip.create(colourName))
                .bounds(rowX + i * (SWATCH + GAP + 2), swatchY, SWATCH, SWATCH)
                .build();
            add.accept(swatch);
            swatches.add(swatch);
        }
        int buttonsY = swatchY + SWATCH + 8;
        int buttonWidth = (rowWidth - GAP) / 2;
        add.accept(Button.builder(Component.translatable(request.creates() ? "chunkbasemod.pin_editor.add" : "chunkbasemod.pin_editor.save"),
                pressed -> confirm())
            .bounds(rowX, buttonsY, buttonWidth, ROW).build());
        add.accept(Button.builder(Component.translatable("chunkbasemod.pin_editor.cancel"), pressed -> cancel.run())
            .bounds(rowX + buttonWidth + GAP, buttonsY, rowWidth - buttonWidth - GAP, ROW).build());
        return box;
    }

    /** Confirms with the name typed (the suggested one if left empty) and the colour chosen. */
    void confirm() {
        String chosen = name.strip().isEmpty() ? request.name() : name.strip();
        confirm.accept(new Result(request, chosen, colour));
    }

    void cancel() {
        cancel.run();
    }

    /** Draws the dim veil over the map and the dialog's panel, title, place and labels (under its widgets). */
    void extractBackground(GuiGraphicsExtractor graphics, Font font, int screenWidth, int screenHeight) {
        graphics.fill(0, 0, screenWidth, screenHeight, 0x90000000);
        graphics.fill(x - 1, y - 1, x + WIDTH + 1, y + height + 1, 0xFF000000);
        graphics.fill(x, y, x + WIDTH, y + height, BORDER);
        graphics.fill(x + 1, y + 1, x + WIDTH - 1, y + height - 1, PANEL);
        Component title = Component.translatable(request.creates() ? "chunkbasemod.pin_editor.title.new" : "chunkbasemod.pin_editor.title.edit");
        graphics.text(font, title, x + PADDING, y + PADDING, TITLE);
        Component place = Component.translatable("chunkbasemod.pin_editor.place", request.x(), request.z(),
            Component.translatable("chunkbasemod.dimension." + request.dimension().identifier().getPath()));
        graphics.text(font, font.substrByWidth(place, WIDTH - 2 * PADDING).getString(), x + PADDING, y + PADDING + 12, DIM);
        int fieldY = y + PADDING + 24;
        graphics.text(font, Component.translatable("chunkbasemod.pin_editor.colour"), x + PADDING, fieldY + ROW + 6, DIM);
        Component hint = Component.translatable("chunkbasemod.pin_editor.hint").withStyle(ChatFormatting.ITALIC);
        int hintX = x + WIDTH - PADDING - font.width(hint);
        if (hintX > x + PADDING + font.width(Component.translatable("chunkbasemod.pin_editor.colour")) + 6) {
            graphics.text(font, hint, hintX, fieldY + ROW + 6, DIM);
        }
    }

    /** Paints the swatches in their colours over their buttons, the colour chosen framed in white (above the widgets). */
    void extractSwatches(GuiGraphicsExtractor graphics) {
        for (int i = 0; i < swatches.size(); i++) {
            Button swatch = swatches.get(i);
            int rgb = Pin.COLOURS.get(i);
            int sx = swatch.getX(), sy = swatch.getY(), w = swatch.getWidth(), h = swatch.getHeight();
            boolean chosen = rgb == colour;
            graphics.fill(sx, sy, sx + w, sy + h, chosen ? 0xFFFFFFFF : swatch.isHoveredOrFocused() ? 0xFFC0C0C0 : 0xFF000000);
            graphics.fill(sx + 2, sy + 2, sx + w - 2, sy + h - 2, 0xFF000000);
            graphics.fill(sx + 3, sy + 3, sx + w - 3, sy + h - 3, 0xFF000000 | rgb);
        }
    }
}
