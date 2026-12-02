package dev.zeffut.chunkbasemod.crack;

/**
 * How the Crack assumes a structure is placed: one attempt per region of {@code spacing} chunks, at an offset drawn
 * in [0, spacing - separation) from the region seed with {@code salt} (vanilla's random spread), kept with probability
 * {@code frequency}.
 *
 * @param spread    how the offset is drawn
 * @param frequency chance that the attempt of a region starts a structure (1 for every structure but buried
 *                  treasure, whose chance is drawn from the region seed with {@code salt})
 */
public record RegionPlacement(int spacing, int separation, int salt, Spread spread, float frequency) {

    /** Vanilla's {@code RandomSpreadType}. */
    public enum Spread {
        /** One draw per axis. */
        LINEAR,
        /** The mean of two draws per axis (monuments, end cities). */
        TRIANGULAR
    }
}
