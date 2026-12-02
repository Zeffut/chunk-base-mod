package dev.zeffut.seedatlas.crack;

/**
 * How the Crack assumes a structure is placed: one attempt per region of {@code spacing} chunks, at an offset drawn
 * in [0, spacing - separation) from the region seed with {@code salt} (vanilla's linear random spread).
 */
public record RegionPlacement(int spacing, int separation, int salt) {
}
