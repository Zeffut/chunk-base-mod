package dev.zeffut.chunkbasemod.world;

import java.util.List;

/**
 * A rectangle of blocks, both corners included: the area of "Pin an area" (ticket 37). {@link #of} takes two opposite
 * corners in any order.
 */
public record BlockArea(int minX, int minZ, int maxX, int maxZ) {

    public BlockArea {
        if (minX > maxX || minZ > maxZ) {
            throw new IllegalArgumentException("min after max: " + minX + ", " + minZ + " to " + maxX + ", " + maxZ);
        }
    }

    /** The area between corners ({@code x1}, {@code z1}) and ({@code x2}, {@code z2}), whichever they are. */
    public static BlockArea of(int x1, int z1, int x2, int z2) {
        return new BlockArea(Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2));
    }

    /** Blocks along X. */
    public long width() {
        return (long) maxX - minX + 1;
    }

    /** Blocks along Z. */
    public long depth() {
        return (long) maxZ - minZ + 1;
    }

    /** True if neither side is longer than {@code blocks}. */
    public boolean sideAtMost(int blocks) {
        return width() <= blocks && depth() <= blocks;
    }

    public boolean contains(int x, int z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    /**
     * Blocks around the area whose regions are searched too: a Feature belongs to the region of its start chunk, but
     * its block (the middle of the generated structure) may be a few chunks away, inside the area.
     */
    public static final int MARGIN = 256;

    /**
     * The Feature regions that may hold a Feature whose block is in the area (those overlapping it, and around it by
     * {@link #MARGIN}), its middle first.
     */
    public List<FeatureRegion> regions() {
        return FeatureRegion.covering((double) minX - MARGIN, (double) minZ - MARGIN, maxX + 1.0 + MARGIN, maxZ + 1.0 + MARGIN);
    }
}
