package dev.zeffut.seedatlas.map;

import dev.zeffut.seedatlas.Constants;
import dev.zeffut.seedatlas.world.WorldModel;
import java.util.Collection;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * What the Seed Map screen shows for one World Seed and dimension: the World Model, built in the background, and
 * the biome tiles computed from it by a {@link TileCache}. Every call returns at once; nothing is computed on the
 * calling (render) thread.
 */
public final class SeedMap {

    /** Height at which the biome Layer is sampled (surface level for most of the Overworld). */
    public static final int SAMPLE_Y = 64;
    /** Ready tiles kept in memory, about 130 KB each. */
    static final int TILE_CAPACITY = 256;

    private static final ExecutorService WORKERS =
        TileCache.newWorkerPool(Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 4));

    private final long worldSeed;
    private final ResourceKey<Level> dimension;
    private final CompletableFuture<WorldModel> model;
    private final TileCache<BiomeTile> tiles;

    private SeedMap(long worldSeed, ResourceKey<Level> dimension) {
        this.worldSeed = worldSeed;
        this.dimension = dimension;
        this.model = CompletableFuture.supplyAsync(() -> WorldModel.create(worldSeed, dimension), WORKERS);
        this.model.exceptionally(error -> {
            Constants.LOG.error("Could not build the World Model for {}", dimension.identifier(), error);
            return null;
        });
        this.tiles = new TileCache<>(this::render, TILE_CAPACITY, WORKERS);
    }

    /** Starts building the map of {@code dimension} for {@code worldSeed} in the background. */
    public static SeedMap open(long worldSeed, ResourceKey<Level> dimension) {
        return new SeedMap(worldSeed, dimension);
    }

    public long worldSeed() {
        return worldSeed;
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    /** True once the World Model is built and tiles can be computed. */
    public boolean isReady() {
        return model.isDone() && !model.isCompletedExceptionally();
    }

    /** True if the World Model could not be built (the map stays empty). */
    public boolean hasFailed() {
        return model.isCompletedExceptionally();
    }

    /** The tile if it is ready; otherwise queues it (once the World Model is ready) and returns empty. */
    public Optional<BiomeTile> tile(TileKey key) {
        return isReady() ? tiles.get(key) : Optional.empty();
    }

    /** Drops queued tiles that are no longer on screen. */
    public void retainOnly(Collection<TileKey> visible) {
        tiles.retainOnly(visible);
    }

    private BiomeTile render(TileKey key) {
        WorldModel worldModel = model.join();
        return BiomeTile.render(key,
            worldModel.sampleBiomes(key.minBlockX(), key.minBlockZ(), TileKey.SIZE, key.sampleStep(), SAMPLE_Y));
    }
}
