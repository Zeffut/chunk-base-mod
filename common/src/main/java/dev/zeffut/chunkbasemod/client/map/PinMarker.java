package dev.zeffut.chunkbasemod.client.map;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The marker of a Pin on the Seed Map, Chunk Base Mod's own: a square head of the Pin's colour with a white dot, on a stem
 * whose tip is on the Pin's block, outlined in black so it reads on any biome colour. Drawn with plain fills (crisp at
 * any GUI scale), never an icon of another map tool (ADR-0005).
 */
final class PinMarker {

    /** How far above the tip the centre of the head is, in GUI pixels. */
    static final int HEAD_CENTRE = 9;
    private static final int OUTLINE = 0xFF000000;
    private static final int DOT = 0xFFFFFFFF;

    private PinMarker() {
    }

    /** Draws a marker of {@code colour} (RGB) with its tip at ({@code x}, {@code y}). */
    static void draw(GuiGraphicsExtractor graphics, int x, int y, int colour) {
        int fill = 0xFF000000 | colour;
        // Outline: head with cut corners, then the stem down to the tip.
        graphics.fill(x - 4, y - 15, x + 5, y - 4, OUTLINE);
        graphics.fill(x - 5, y - 14, x + 6, y - 5, OUTLINE);
        graphics.fill(x - 1, y - 4, x + 2, y + 1, OUTLINE);
        // Head and stem in the Pin's colour.
        graphics.fill(x - 3, y - 14, x + 4, y - 5, fill);
        graphics.fill(x - 4, y - 13, x + 5, y - 6, fill);
        graphics.fill(x, y - 5, x + 1, y, fill);
        // White dot in the head.
        graphics.fill(x - 1, y - 11, x + 2, y - 8, DOT);
    }
}
