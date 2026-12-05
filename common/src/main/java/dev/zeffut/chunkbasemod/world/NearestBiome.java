package dev.zeffut.chunkbasemod.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * The answer to "nearest block of any of these biomes from a block" (ticket 30): the closest such block within
 * {@link #maxRadius} blocks (horizontal distance), if any, and the patch it belongs to, to leave out of the next search.
 *
 * <p>The biomes are sampled on a grid {@link #STEP} blocks apart (whole multiples of {@code STEP}), in square cells of
 * {@link #CELL} blocks, ring by ring of cells around the starting block; the search stops once no cell further out can
 * hold a closer sample. The closest sample found is then refined on the game's own 4-block grid (a quart) in the
 * {@code STEP} square around it. A biome patch narrower than {@code STEP} blocks can be missed.
 *
 * <p>A <b>patch</b> is the set of grid samples in any of the searched biomes joined to the found sample by steps of
 * {@code STEP} along X or Z, at most {@link #PATCH_RADIUS} blocks from it (a huge biome counts as several patches).
 * "Next" passes {@link #excluding()} to the following search, which then skips every patch found so far.
 *
 * @param spot      the nearest block in one of the biomes, if one is within the radius
 * @param distance  its horizontal distance in blocks from the starting block (infinite when none)
 * @param maxRadius the radius searched, in blocks
 * @param excluding the samples left out by this search plus the patch of its answer: give it to the next search
 */
public record NearestBiome(Optional<Spot> spot, double distance, int maxRadius, Exclusions excluding) {

    /** Blocks between two samples of the search grid. */
    public static final int STEP = 16;
    /** Side of a cell of the search, in blocks: the unit of work, sampled in one batch. */
    public static final int CELL = 256;
    /** How far from the found sample its patch is followed, in blocks (Chebyshev distance). */
    public static final int PATCH_RADIUS = 1024;
    private static final int SAMPLES = CELL / STEP;

    /** A block found in one of the biomes searched for. */
    public record Spot(ResourceKey<Biome> biome, int blockX, int blockZ) {
    }

    /** Samples biomes on a grid: {@code size} x {@code size} samples {@code step} blocks apart from a quart-aligned corner. */
    @FunctionalInterface
    public interface Sampler {
        BiomeGrid sample(int minBlockX, int minBlockZ, int size, int step);
    }

    /** Grid samples a search leaves out: the patches found before. Immutable. */
    public static final class Exclusions {
        private static final Exclusions NONE = new Exclusions(Set.of());
        private final Set<Long> samples;

        private Exclusions(Set<Long> samples) {
            this.samples = samples;
        }

        /** Nothing left out: a first search. */
        public static Exclusions none() {
            return NONE;
        }

        /** True if the grid sample nearest to block ({@code blockX}, {@code blockZ}) is left out. */
        public boolean contains(int blockX, int blockZ) {
            return samples.contains(key(Math.round(blockX / (double) STEP), Math.round(blockZ / (double) STEP)));
        }

        /** How many grid samples are left out. */
        public int size() {
            return samples.size();
        }

        private boolean containsSample(long gx, long gz) {
            return samples.contains(key(gx, gz));
        }

        private Exclusions plus(Set<Long> more) {
            Set<Long> all = new HashSet<>(samples);
            all.addAll(more);
            return new Exclusions(Set.copyOf(all));
        }
    }

    /**
     * Searches ring by ring from ({@code x}, {@code z}), sampling at height {@code blockY} with {@code sampler}. Each
     * ring's cells are sampled on {@code parallel} when given (in the calling thread otherwise); {@code cancelled} is
     * asked between cells and rings.
     *
     * @throws CancellationException once {@code cancelled} says so
     */
    public static NearestBiome search(Sampler sampler, Set<ResourceKey<Biome>> biomes, double x, double z, int maxRadius,
                                      Exclusions excluded, @Nullable Executor parallel, BooleanSupplier cancelled) {
        if (maxRadius < 0) {
            throw new IllegalArgumentException("negative radius " + maxRadius);
        }
        Map<Long, BiomeGrid> cells = new ConcurrentHashMap<>();
        if (biomes.isEmpty()) {
            return new NearestBiome(Optional.empty(), Double.POSITIVE_INFINITY, maxRadius, excluded);
        }
        int centreX = Math.floorDiv((int) Math.floor(x), CELL), centreZ = Math.floorDiv((int) Math.floor(z), CELL);
        long bestX = 0, bestZ = 0;
        double best = Double.POSITIVE_INFINITY;
        for (int ring = 0; ; ring++) {
            double ringEdge = ring == 0 ? 0 : edgeDistance(x, z, centreX, centreZ, ring - 1);
            if (ringEdge > maxRadius || ringEdge >= best) {
                break;
            }
            List<long[]> ringCells = new ArrayList<>();
            for (long[] cell : ring(centreX, centreZ, ring)) {
                if (distanceToCell(x, z, cell[0], cell[1]) <= Math.min(maxRadius, best)) {
                    ringCells.add(cell);
                }
            }
            sample(sampler, cells, ringCells, parallel, cancelled);
            for (long[] cell : ringCells) {
                BiomeGrid grid = cells.get(key(cell[0], cell[1]));
                for (int sz = 0; sz < SAMPLES; sz++) {
                    for (int sx = 0; sx < SAMPLES; sx++) {
                        long gx = cell[0] * SAMPLES + sx, gz = cell[1] * SAMPLES + sz;
                        double distance = Math.hypot(gx * STEP - x, gz * STEP - z);
                        if (distance > maxRadius || distance > best || !biomes.contains(grid.biomeAt(sx, sz)) || excluded.containsSample(gx, gz)) {
                            continue;
                        }
                        if (distance < best || gx < bestX || gx == bestX && gz < bestZ) {
                            best = distance;
                            bestX = gx;
                            bestZ = gz;
                        }
                    }
                }
            }
        }
        if (best == Double.POSITIVE_INFINITY) {
            return new NearestBiome(Optional.empty(), best, maxRadius, excluded);
        }
        checkCancelled(cancelled);
        Spot spot = refine(sampler, biomes, x, z, maxRadius, bestX, bestZ);
        Set<Long> patch = patch(sampler, cells, biomes, bestX, bestZ, cancelled);
        return new NearestBiome(Optional.of(spot), Math.hypot(spot.blockX() - x, spot.blockZ() - z), maxRadius, excluded.plus(patch));
    }

    /** The closest block to ({@code x}, {@code z}) in the biomes, on the quart grid of the {@code STEP} square around the sample. */
    private static Spot refine(Sampler sampler, Set<ResourceKey<Biome>> biomes, double x, double z, int maxRadius, long gx, long gz) {
        int half = STEP / 2, quarts = STEP / 4;
        int minX = (int) gx * STEP - half, minZ = (int) gz * STEP - half;
        BiomeGrid fine = sampler.sample(minX, minZ, quarts, 4);
        Spot best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int sz = 0; sz < quarts; sz++) {
            for (int sx = 0; sx < quarts; sx++) {
                int bx = minX + sx * 4, bz = minZ + sz * 4;
                double distance = Math.hypot(bx - x, bz - z);
                ResourceKey<Biome> biome = fine.biomeAt(sx, sz);
                if (distance <= maxRadius && biomes.contains(biome) && distance < bestDistance) {
                    best = new Spot(biome, bx, bz);
                    bestDistance = distance;
                }
            }
        }
        if (best == null) {
            // The sample itself, in case the fine grid disagrees (it never should: the sample is a point of it).
            int bx = (int) gx * STEP, bz = (int) gz * STEP;
            best = new Spot(sampler.sample(bx, bz, 1, 4).biomeAt(0, 0), bx, bz);
        }
        return best;
    }

    /** The grid samples in the biomes joined to ({@code gx}, {@code gz}), within {@link #PATCH_RADIUS} blocks of it. */
    private static Set<Long> patch(Sampler sampler, Map<Long, BiomeGrid> cells, Set<ResourceKey<Biome>> biomes, long gx, long gz,
                                   BooleanSupplier cancelled) {
        long limit = PATCH_RADIUS / STEP;
        Set<Long> patch = new HashSet<>();
        ArrayDeque<long[]> queue = new ArrayDeque<>();
        patch.add(key(gx, gz));
        queue.add(new long[] {gx, gz});
        Set<Long> outside = new HashSet<>();
        int visited = 0;
        while (!queue.isEmpty()) {
            if (++visited % 4096 == 0) {
                checkCancelled(cancelled);
            }
            long[] at = queue.poll();
            for (int i = 0; i < 4; i++) {
                long x = at[0] + (i == 0 ? 1 : i == 1 ? -1 : 0), z = at[1] + (i == 2 ? 1 : i == 3 ? -1 : 0);
                long key = key(x, z);
                if (Math.abs(x - gx) > limit || Math.abs(z - gz) > limit || patch.contains(key) || outside.contains(key)) {
                    continue;
                }
                long cx = Math.floorDiv(x, SAMPLES), cz = Math.floorDiv(z, SAMPLES);
                BiomeGrid grid = cells.computeIfAbsent(key(cx, cz), k -> sampler.sample((int) cx * CELL, (int) cz * CELL, SAMPLES, STEP));
                if (biomes.contains(grid.biomeAt((int) (x - cx * SAMPLES), (int) (z - cz * SAMPLES)))) {
                    patch.add(key);
                    queue.add(new long[] {x, z});
                } else {
                    outside.add(key);
                }
            }
        }
        return patch;
    }

    private static void sample(Sampler sampler, Map<Long, BiomeGrid> cells, List<long[]> ringCells, @Nullable Executor parallel,
                               BooleanSupplier cancelled) {
        if (parallel == null) {
            for (long[] cell : ringCells) {
                checkCancelled(cancelled);
                cells.put(key(cell[0], cell[1]), sampler.sample((int) cell[0] * CELL, (int) cell[1] * CELL, SAMPLES, STEP));
            }
            return;
        }
        List<CompletableFuture<Void>> futures = new ArrayList<>(ringCells.size());
        for (long[] cell : ringCells) {
            futures.add(CompletableFuture.runAsync(() -> {
                if (!cancelled.getAsBoolean()) {
                    cells.put(key(cell[0], cell[1]), sampler.sample((int) cell[0] * CELL, (int) cell[1] * CELL, SAMPLES, STEP));
                }
            }, parallel));
        }
        futures.forEach(CompletableFuture::join);
        checkCancelled(cancelled);
    }

    private static void checkCancelled(BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) {
            throw new CancellationException("nearest biome search cancelled");
        }
    }

    private static long key(long a, long b) {
        return a << 32 ^ (b & 0xFFFFFFFFL);
    }

    /** The cells at Chebyshev distance {@code ring} from cell ({@code cx}, {@code cz}). */
    private static List<long[]> ring(int cx, int cz, int ring) {
        if (ring == 0) {
            return List.of(new long[] {cx, cz});
        }
        List<long[]> cells = new ArrayList<>(8 * ring);
        for (int dx = -ring; dx <= ring; dx++) {
            cells.add(new long[] {cx + dx, cz - ring});
            cells.add(new long[] {cx + dx, cz + ring});
        }
        for (int dz = -ring + 1; dz <= ring - 1; dz++) {
            cells.add(new long[] {cx - ring, cz + dz});
            cells.add(new long[] {cx + ring, cz + dz});
        }
        return cells;
    }

    /** Distance from (x, z) to the edge of the square made of the rings 0 to {@code ring} around (cx, cz). */
    private static double edgeDistance(double x, double z, int cx, int cz, int ring) {
        double minX = (double) (cx - ring) * CELL, maxX = (double) (cx + ring + 1) * CELL;
        double minZ = (double) (cz - ring) * CELL, maxZ = (double) (cz + ring + 1) * CELL;
        return Math.min(Math.min(x - minX, maxX - x), Math.min(z - minZ, maxZ - z));
    }

    /** Distance from (x, z) to the closest sample position of cell ({@code cx}, {@code cz}) (0 inside it). */
    private static double distanceToCell(double x, double z, long cx, long cz) {
        double minX = cx * CELL, minZ = cz * CELL, max = CELL - STEP;
        double dx = Math.max(0, Math.max(minX - x, x - (minX + max)));
        double dz = Math.max(0, Math.max(minZ - z, z - (minZ + max)));
        return Math.hypot(dx, dz);
    }
}
