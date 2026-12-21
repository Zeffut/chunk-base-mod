package dev.zeffut.chunkbasemod.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The unit in which the World Model answers "Features of a Feature Kind in a region": a square of
 * {@link #SIZE_CHUNKS} x {@link #SIZE_CHUNKS} chunks, aligned on chunk (0, 0). A Feature belongs to the region of
 * the chunk its structure starts in, so each Feature is in exactly one region.
 */
public record FeatureRegion(int regionX, int regionZ) {

    /** Chunks per region side: small enough to confirm one region in tens of milliseconds. */
    public static final int SIZE_CHUNKS = 32;
    /** Blocks per region side. */
    public static final int BLOCK_SPAN = SIZE_CHUNKS * 16;

    public static FeatureRegion ofChunk(int chunkX, int chunkZ) {
        return new FeatureRegion(Math.floorDiv(chunkX, SIZE_CHUNKS), Math.floorDiv(chunkZ, SIZE_CHUNKS));
    }

    /**
     * Regions overlapping the block rectangle [minX, maxX) x [minZ, maxZ), sorted by distance from the rectangle's
     * centre so the middle of the view is computed first.
     */
    /**
     * How many regions {@link #covering} would list for this block rectangle, counted without listing them: a view far
     * out holds millions (ticket 41).
     */
    public static long count(double minX, double minZ, double maxX, double maxZ) {
        long columns = (long) Math.ceil(maxX / BLOCK_SPAN) - (long) Math.floor(minX / BLOCK_SPAN);
        long rows = (long) Math.ceil(maxZ / BLOCK_SPAN) - (long) Math.floor(minZ / BLOCK_SPAN);
        return Math.max(0, columns) * Math.max(0, rows);
    }

    public static List<FeatureRegion> covering(double minX, double minZ, double maxX, double maxZ) {
        int minRx = (int) Math.floor(minX / BLOCK_SPAN);
        int minRz = (int) Math.floor(minZ / BLOCK_SPAN);
        int maxRx = (int) Math.ceil(maxX / BLOCK_SPAN) - 1;
        int maxRz = (int) Math.ceil(maxZ / BLOCK_SPAN) - 1;
        double centreX = (minX + maxX) / 2;
        double centreZ = (minZ + maxZ) / 2;
        List<FeatureRegion> regions = new ArrayList<>();
        for (int rz = minRz; rz <= maxRz; rz++) {
            for (int rx = minRx; rx <= maxRx; rx++) {
                regions.add(new FeatureRegion(rx, rz));
            }
        }
        regions.sort(Comparator.comparingDouble(r -> r.distanceSquaredTo(centreX, centreZ)));
        return regions;
    }

    public int minChunkX() {
        return regionX * SIZE_CHUNKS;
    }

    public int minChunkZ() {
        return regionZ * SIZE_CHUNKS;
    }

    public int minBlockX() {
        return regionX * BLOCK_SPAN;
    }

    public int minBlockZ() {
        return regionZ * BLOCK_SPAN;
    }

    public boolean containsChunk(int chunkX, int chunkZ) {
        return ofChunk(chunkX, chunkZ).equals(this);
    }

    private double distanceSquaredTo(double blockX, double blockZ) {
        double dx = minBlockX() + BLOCK_SPAN / 2.0 - blockX;
        double dz = minBlockZ() + BLOCK_SPAN / 2.0 - blockZ;
        return dx * dx + dz * dz;
    }
}
