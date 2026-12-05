package dev.zeffut.chunkbasemod.client.map;

import java.util.Optional;

/**
 * The scale bar of the Seed Map (ticket 32, review item F20): a round length ({@code blocks}: 1, 2 or 5 times a power
 * of ten) and how many GUI pixels it takes at the map's zoom.
 */
record ScaleBar(int blocks, int pixels) {

    /** Below this, a bar is too short to read. */
    static final int MIN_PIXELS = 8;

    /** The longest round length drawn at most {@code maxPixels} long at {@code blocksPerPixel}, if one is readable. */
    static Optional<ScaleBar> fitting(double blocksPerPixel, int maxPixels) {
        ScaleBar best = null;
        for (int power = 1; power <= 100_000_000; power *= 10) {
            for (int step : new int[] {1, 2, 5}) {
                int blocks = step * power;
                int pixels = (int) Math.round(blocks / blocksPerPixel);
                if (pixels > maxPixels) {
                    return Optional.ofNullable(best).filter(bar -> bar.pixels() >= MIN_PIXELS);
                }
                best = new ScaleBar(blocks, pixels);
            }
        }
        return Optional.ofNullable(best);
    }
}
