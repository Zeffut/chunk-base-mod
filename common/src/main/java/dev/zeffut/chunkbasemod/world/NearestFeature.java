package dev.zeffut.chunkbasemod.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The answer to "nearest Feature of a Feature Kind from a block": the closest checked Feature within
 * {@link #maxRadius} blocks (horizontal distance), if any, and the {@link FeatureRegion}s looked at to find it.
 *
 * <p>The search goes outwards ring by ring of regions around the region of the starting block, and stops as soon as
 * no region further out can hold a closer Feature: a Feature belongs to the region of its start chunk, and its shown
 * block (the centre of the generated structure) is at most {@link #SLACK} blocks from that chunk. It also stops once
 * the next ring is wholly beyond the radius.
 *
 * @param feature   the nearest Feature, if one is within the radius
 * @param distance  its horizontal distance in blocks from the starting block (infinite when none)
 * @param maxRadius the radius searched, in blocks
 * @param searched  the regions whose Features were computed
 */
public record NearestFeature(Optional<Feature> feature, double distance, int maxRadius, List<FeatureRegion> searched) {

    /**
     * How far, at most, a Feature's shown block lies outside its start chunk: the centre of the structure's bounding
     * box. Jigsaw structures stay within 128 blocks of their start (ancient cities and trial chambers 116, villages
     * 80), strongholds within 112, the others are smaller; 192 leaves room for the end cities' towers.
     */
    public static final int SLACK = 192;

    /**
     * Searches ring by ring from ({@code x}, {@code z}), with {@code featuresOf} giving the Features of a region. Each ring's regions are computed on {@code parallel} when
     * given (in the calling thread otherwise); {@code cancelled} is asked between regions and rings.
     *
     * @throws CancellationException once {@code cancelled} says so
     */
    public static NearestFeature search(Function<FeatureRegion, List<Feature>> featuresOf, double x, double z, int maxRadius,
                                        @Nullable Executor parallel, BooleanSupplier cancelled) {
        if (maxRadius < 0) {
            throw new IllegalArgumentException("negative radius " + maxRadius);
        }
        int centreX = Math.floorDiv((int) Math.floor(x), FeatureRegion.BLOCK_SPAN);
        int centreZ = Math.floorDiv((int) Math.floor(z), FeatureRegion.BLOCK_SPAN);
        List<FeatureRegion> searched = new ArrayList<>();
        Feature best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int ring = 0; ; ring++) {
            // Closest a Feature of this ring (or further) can be: the edge of the square of the rings inside it.
            double ringEdge = ring == 0 ? 0 : edgeDistance(x, z, centreX, centreZ, ring - 1);
            if (ringEdge - SLACK > maxRadius || ringEdge - SLACK >= bestDistance) {
                break;
            }
            List<FeatureRegion> regions = new ArrayList<>();
            for (FeatureRegion region : ring(centreX, centreZ, ring)) {
                if (distanceToRegion(x, z, region) - SLACK <= Math.min(maxRadius, bestDistance)) {
                    regions.add(region);
                }
            }
            for (List<Feature> features : compute(featuresOf, regions, parallel, cancelled)) {
                for (Feature feature : features) {
                    double distance = Math.hypot(feature.blockX() - x, feature.blockZ() - z);
                    if (distance <= maxRadius && (distance < bestDistance || distance == bestDistance && before(feature, best))) {
                        best = feature;
                        bestDistance = distance;
                    }
                }
            }
            searched.addAll(regions);
        }
        return new NearestFeature(Optional.ofNullable(best), bestDistance, maxRadius, List.copyOf(searched));
    }

    private static List<List<Feature>> compute(Function<FeatureRegion, List<Feature>> featuresOf, List<FeatureRegion> regions,
                                               @Nullable Executor parallel, BooleanSupplier cancelled) {
        List<List<Feature>> results = new ArrayList<>(regions.size());
        if (parallel == null) {
            for (FeatureRegion region : regions) {
                checkCancelled(cancelled);
                results.add(featuresOf.apply(region));
            }
            return results;
        }
        List<CompletableFuture<List<Feature>>> futures = new ArrayList<>(regions.size());
        for (FeatureRegion region : regions) {
            futures.add(CompletableFuture.supplyAsync(() -> cancelled.getAsBoolean() ? List.<Feature>of() : featuresOf.apply(region), parallel));
        }
        for (CompletableFuture<List<Feature>> future : futures) {
            results.add(future.join());
        }
        checkCancelled(cancelled);
        return results;
    }

    private static void checkCancelled(BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) {
            throw new CancellationException("nearest Feature search cancelled");
        }
    }

    /** A fixed order between Features at the same distance, so the answer never depends on computing order. */
    private static boolean before(Feature feature, @Nullable Feature other) {
        return other == null || feature.blockX() < other.blockX() || feature.blockX() == other.blockX() && feature.blockZ() < other.blockZ();
    }

    /** The regions at Chebyshev distance {@code ring} from region ({@code cx}, {@code cz}). */
    private static List<FeatureRegion> ring(int cx, int cz, int ring) {
        if (ring == 0) {
            return List.of(new FeatureRegion(cx, cz));
        }
        List<FeatureRegion> regions = new ArrayList<>(8 * ring);
        for (int dx = -ring; dx <= ring; dx++) {
            regions.add(new FeatureRegion(cx + dx, cz - ring));
            regions.add(new FeatureRegion(cx + dx, cz + ring));
        }
        for (int dz = -ring + 1; dz <= ring - 1; dz++) {
            regions.add(new FeatureRegion(cx - ring, cz + dz));
            regions.add(new FeatureRegion(cx + ring, cz + dz));
        }
        return regions;
    }

    /** Distance from (x, z) to the edge of the square made of the rings 0 to {@code ring} around (cx, cz). */
    private static double edgeDistance(double x, double z, int cx, int cz, int ring) {
        double minX = (double) (cx - ring) * FeatureRegion.BLOCK_SPAN, maxX = (double) (cx + ring + 1) * FeatureRegion.BLOCK_SPAN;
        double minZ = (double) (cz - ring) * FeatureRegion.BLOCK_SPAN, maxZ = (double) (cz + ring + 1) * FeatureRegion.BLOCK_SPAN;
        return Math.min(Math.min(x - minX, maxX - x), Math.min(z - minZ, maxZ - z));
    }

    /** Distance from (x, z) to the closest block of {@code region} (0 inside it). */
    private static double distanceToRegion(double x, double z, FeatureRegion region) {
        double dx = Math.max(0, Math.max(region.minBlockX() - x, x - (region.minBlockX() + FeatureRegion.BLOCK_SPAN)));
        double dz = Math.max(0, Math.max(region.minBlockZ() - z, z - (region.minBlockZ() + FeatureRegion.BLOCK_SPAN)));
        return Math.hypot(dx, dz);
    }
}
