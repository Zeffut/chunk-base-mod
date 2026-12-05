package dev.zeffut.chunkbasemod.client.seed;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Small helpers for the player's texts (ticket 33): real plurals instead of "structure(s)", and percentages that only
 * say 100 once done.
 *
 * <p>A counted text has two keys, {@code <base>.one} and {@code <base>.other}; the count is always its first argument.
 * One is singular, every other count plural: the texts never show a count of 0 (French would want the singular).
 */
public final class Wording {

    private Wording() {
    }

    /** {@code base.one} for a count of 1, {@code base.other} for any other. */
    public static String pluralKey(String base, long count) {
        return base + (count == 1 ? ".one" : ".other");
    }

    /** The singular or plural text of {@code base} for {@code count}, which is its first argument. */
    public static MutableComponent counted(String base, long count, Object... more) {
        Object[] args = new Object[more.length + 1];
        args[0] = count;
        System.arraycopy(more, 0, args, 1, more.length);
        return Component.translatable(pluralKey(base, count), args);
    }

    /** {@code fraction} (0 to 1) as a whole percentage, rounded down and kept between 0 and 100. */
    public static int percent(double fraction) {
        return (int) Math.max(0, Math.min(100, Math.floor(fraction * 100 + 1e-9)));
    }

    /** "72%" in English, "72 %" in French. */
    public static Component percentText(double fraction) {
        return Component.translatable("chunkbasemod.percent", percent(fraction));
    }
}
