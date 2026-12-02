package dev.zeffut.chunkbasemod.map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Identifies one Seed Map tile: a square of {@link #SIZE} x {@link #SIZE} samples, one sample every
 * {@code sampleStep} blocks. Each zoom level of the Seed Map uses one sample step, so a tile key is
 * (zoom level, tile column, tile row).
 */
public record TileKey(int sampleStep, int tileX, int tileZ) {

    /** Samples (texture pixels) per tile side. */
    public static final int SIZE = 128;

    /** Finest sample step: biomes are stored per quart (4 x 4 x 4 blocks). */
    public static final int MIN_SAMPLE_STEP = 4;
    /** Coarsest sample step (most zoomed out). */
    public static final int MAX_SAMPLE_STEP = 256;

    public TileKey {
        if (sampleStep <= 0) {
            throw new IllegalArgumentException("sampleStep must be positive: " + sampleStep);
        }
    }

    public static TileKey containing(int blockX, int blockZ, int sampleStep) {
        int span = SIZE * sampleStep;
        return new TileKey(sampleStep, Math.floorDiv(blockX, span), Math.floorDiv(blockZ, span));
    }

    /**
     * Sample step for a zoom where one screen pixel shows {@code blocksPerPixel} blocks: the largest power of two
     * not above it, so a tile is never coarser than the screen, clamped to [MIN_SAMPLE_STEP, MAX_SAMPLE_STEP].
     */
    public static int sampleStepFor(double blocksPerPixel) {
        if (!(blocksPerPixel >= MIN_SAMPLE_STEP)) {
            return MIN_SAMPLE_STEP;
        }
        if (blocksPerPixel >= MAX_SAMPLE_STEP) {
            return MAX_SAMPLE_STEP;
        }
        return Integer.highestOneBit((int) blocksPerPixel);
    }

    /**
     * Tiles at {@code sampleStep} overlapping the block rectangle [minX, maxX) x [minZ, maxZ), sorted by distance
     * from the rectangle's centre so the middle of the screen fills first.
     */
    public static List<TileKey> covering(double minX, double minZ, double maxX, double maxZ, int sampleStep) {
        int span = SIZE * sampleStep;
        int minTx = (int) Math.floor(minX / span);
        int minTz = (int) Math.floor(minZ / span);
        int maxTx = (int) Math.ceil(maxX / span) - 1;
        int maxTz = (int) Math.ceil(maxZ / span) - 1;
        double centreX = (minX + maxX) / 2;
        double centreZ = (minZ + maxZ) / 2;
        List<TileKey> tiles = new ArrayList<>();
        for (int tz = minTz; tz <= maxTz; tz++) {
            for (int tx = minTx; tx <= maxTx; tx++) {
                tiles.add(new TileKey(sampleStep, tx, tz));
            }
        }
        tiles.sort(Comparator.comparingDouble(t -> t.distanceSquaredTo(centreX, centreZ)));
        return tiles;
    }

    private double distanceSquaredTo(double blockX, double blockZ) {
        double dx = minBlockX() + blockSpan() / 2.0 - blockX;
        double dz = minBlockZ() + blockSpan() / 2.0 - blockZ;
        return dx * dx + dz * dz;
    }

    /** Blocks covered by one tile side. */
    public int blockSpan() {
        return SIZE * sampleStep;
    }

    public int minBlockX() {
        return tileX * blockSpan();
    }

    public int minBlockZ() {
        return tileZ * blockSpan();
    }
}
