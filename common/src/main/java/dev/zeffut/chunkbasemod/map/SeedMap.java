package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.world.BlockArea;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import dev.zeffut.chunkbasemod.world.NearestBiome;
import dev.zeffut.chunkbasemod.world.NearestFeature;
import dev.zeffut.chunkbasemod.world.SlimeChunks;
import dev.zeffut.chunkbasemod.world.WorldModel;
import dev.zeffut.chunkbasemod.world.WorldSpawn;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * What the Seed Map screen shows for one World Seed and dimension: the World Model, built in the background, the
 * biome tiles computed from it, and the Features of the shown Feature Kinds. Every call returns at once; nothing is
 * computed on the calling (render) thread.
 *
 * <p>Features come in two stages, both cached per Feature Kind and {@link FeatureRegion}: a fast estimate, shown as
 * soon as it is ready, then the game's exact generation, which replaces it (Features it rejects disappear). Only
 * the Feature Kinds asked for are computed, and work queued for kinds or regions no longer asked for is dropped.
 */
public final class SeedMap {

    /**
     * Height at which the biome Layer is sampled: surface level for most of the Overworld, and mid-height in the Nether
     * (whose biomes change with height: the map shows the layer between the lava sea at 31 and the roof at 128, where
     * players travel). The End's biomes do not depend on height.
     */
    public static final int SAMPLE_Y = 64;
    /**
     * Ready tiles kept in memory besides those on screen, about 130 KB each. The tiles on screen are always kept,
     * however many: up to about 960 for a 2060 x 1780 pixel map, 560 at 1920 x 1080, 2 140 at 3840 x 2160 (a tile is
     * 64 to 128 real pixels wide), so at most about 125, 73 and 280 MB.
     */
    static final int TILE_CAPACITY = 256;
    /**
     * Feature lists kept per stage (one per Feature Kind and region, a few Features each) besides those of the view,
     * always kept (up to 1 024 regions times the Feature Kinds shown).
     */
    static final int FEATURE_CAPACITY = 16384;

    /** Slime chunk regions kept in memory (a 128-byte bit set each). */
    static final int SLIME_CAPACITY = 4096;

    /**
     * Threads of each worker pool of the view (tiles and estimates; exact checks): a quarter of the processors, so both
     * busy together leave at least half of them to the game (ticket 41; 4 each from 16 processors up).
     */
    private static final int THREADS = Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, 4);
    /** Biome tiles, then Feature estimates: both fast, so the view fills quickly. */
    private static final ExecutorService WORKERS = TileCache.newWorkerPool(THREADS);
    /** Exact Feature checks: slower, kept apart so they never hold up tiles and estimates. */
    private static final ExecutorService CHECK_WORKERS = TileCache.newWorkerPool(THREADS, "Chunk Base Mod feature check");
    /** Runs nearest Feature searches, one ring at a time (two threads: a cancelled search may still be ending). */
    private static final ExecutorService SEARCHES = TileCache.newWorkerPool(2, "Chunk Base Mod nearest search");
    /** Computes the regions of a search's ring in parallel, apart from the view's work so neither holds the other up. */
    private static final ExecutorService SEARCH_WORKERS = TileCache.newWorkerPool(THREADS, "Chunk Base Mod nearest search worker");

    /** Where Features come from: the World Model, or a stand-in in tests. Called on worker threads. */
    interface FeatureSource {
        /** The fast estimate of the Features of {@code kind} in {@code region}. */
        List<Feature> estimate(FeatureKind kind, FeatureRegion region);

        /** The exact Features of {@code kind} in {@code region}. */
        List<Feature> check(FeatureKind kind, FeatureRegion region);
    }

    /** One Feature Kind in one region: the unit of Feature work and caching. */
    private record FeatureKey(FeatureKind kind, FeatureRegion region) {
    }

    /**
     * The Features to draw now for some regions and Feature Kinds.
     *
     * @param features  checked Features where the exact check is done, estimated ones elsewhere
     * @param waiting   (kind, region) pairs with nothing yet
     * @param unchecked (kind, region) pairs shown from their estimate, exact check pending
     */
    public record FeatureView(List<Feature> features, int waiting, int unchecked) {
        /** True once every Feature shown is checked. */
        public boolean settled() {
            return waiting == 0 && unchecked == 0;
        }
    }

    /**
     * The slime chunks to draw now.
     *
     * @param regions the asked regions whose slime chunks are computed
     * @param waiting asked regions still being computed
     */
    public record SlimeChunkView(List<SlimeChunks.Region> regions, int waiting) {
    }

    private final long worldSeed;
    private final ResourceKey<Level> dimension;
    private final CompletableFuture<WorldModel> model;
    private final TileCache<TileKey, BiomeTile> tiles;
    private final TileCache<FeatureKey, List<Feature>> estimates;
    private final TileCache<FeatureKey, List<Feature>> checks;
    private final TileCache<FeatureRegion, SlimeChunks.Region> slimeChunks;
    private final FeatureSource featureSource;
    /** Exact checks made for areas ({@link #featuresIn}), kept apart from the view's (whose queue they must not touch). */
    private final Map<FeatureKey, List<Feature>> areaChecks = new ConcurrentHashMap<>();
    /** The nearest Feature search running or last run, cancelled when a new one starts. */
    private @Nullable CompletableFuture<NearestFeature> search;
    /** The nearest biome search running or last run, cancelled when a new one starts. */
    private @Nullable CompletableFuture<NearestBiome> biomeSearch;
    /** The stronghold ring positions, started the first time strongholds are asked for. */
    private volatile @Nullable CompletableFuture<?> strongholdRings;

    private SeedMap(long worldSeed, ResourceKey<Level> dimension, @Nullable FeatureSource featureSource) {
        this.worldSeed = worldSeed;
        this.dimension = dimension;
        this.model = CompletableFuture.supplyAsync(() -> WorldModel.create(worldSeed, dimension), WORKERS);
        this.model.exceptionally(error -> {
            Constants.LOG.error("Could not build the World Model for {}", dimension.identifier(), error);
            return null;
        });
        this.tiles = new TileCache<>(this::render, TILE_CAPACITY, WORKERS);
        FeatureSource source = featureSource != null ? featureSource : new FeatureSource() {
            @Override
            public List<Feature> estimate(FeatureKind kind, FeatureRegion region) {
                return model.join().predictFeatures(kind, region);
            }

            @Override
            public List<Feature> check(FeatureKind kind, FeatureRegion region) {
                return model.join().features(kind, region);
            }
        };
        this.featureSource = source;
        this.estimates = new TileCache<>(key -> source.estimate(key.kind(), key.region()), FEATURE_CAPACITY, WORKERS);
        this.checks = new TileCache<>(key -> source.check(key.kind(), key.region()), FEATURE_CAPACITY, CHECK_WORKERS);
        this.slimeChunks = new TileCache<>(region -> SlimeChunks.inRegion(worldSeed, region), SLIME_CAPACITY, WORKERS);
    }

    /** Starts building the map of {@code dimension} for {@code worldSeed} in the background. */
    public static SeedMap open(long worldSeed, ResourceKey<Level> dimension) {
        return new SeedMap(worldSeed, dimension, null);
    }

    /** A map whose Features come from {@code source} instead of the World Model (tests). */
    static SeedMap withFeatureSource(long worldSeed, ResourceKey<Level> dimension, FeatureSource source) {
        return new SeedMap(worldSeed, dimension, source);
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

    /** The world spawn of the seed, once the World Model is built; never outside the Overworld. */
    public Optional<WorldSpawn> worldSpawn() {
        return isReady() && Level.OVERWORLD.equals(dimension) ? Optional.of(model.join().worldSpawn()) : Optional.empty();
    }

    /** The biomes of the dimension, sorted by id, once the World Model is built; empty before. */
    public List<ResourceKey<Biome>> biomes() {
        return isReady() ? model.join().biomes() : List.of();
    }

    /** The tile if it is ready; otherwise queues it (once the World Model is ready) and returns empty. */
    public Optional<BiomeTile> tile(TileKey key) {
        return isReady() ? tiles.get(key) : Optional.empty();
    }

    /**
     * Names the tiles on screen: they stay in memory until no longer named, however many, and queued tiles not
     * among them are dropped. Pass the tiles on screen each frame, and an empty list once none are.
     */
    public void retainOnly(Collection<TileKey> visible) {
        tiles.retainOnly(visible);
    }

    /**
     * The Features of the {@code shown} Feature Kinds in {@code regions}, as far as computed: checked where the exact
     * check is done, estimated elsewhere. Queues what is missing (estimates first, in the order of {@code regions},
     * then exact checks) and drops queued work for any other kind or region, so pass everything wanted each frame.
     */
    public FeatureView features(Collection<FeatureRegion> regions, Set<FeatureKind> shown) {
        List<FeatureKey> wanted = new ArrayList<>(regions.size() * shown.size());
        for (FeatureRegion region : regions) {
            for (FeatureKind kind : FeatureKind.values()) {
                if (shown.contains(kind)) {
                    wanted.add(new FeatureKey(kind, region));
                }
            }
        }
        estimates.retainOnly(wanted);
        checks.retainOnly(wanted);
        if (!isReady()) {
            return new FeatureView(List.of(), wanted.size(), 0);
        }
        List<Feature> features = new ArrayList<>();
        int waiting = 0, unchecked = 0;
        boolean ringsReady = !shown.contains(FeatureKind.STRONGHOLD) || strongholdRingsReady();
        for (FeatureKey key : wanted) {
            if (key.kind() == FeatureKind.STRONGHOLD && !ringsReady) {
                // The 128 ring positions come first (once per seed): until then, no stronghold work holds a worker.
                waiting++;
                continue;
            }
            Optional<List<Feature>> checked = checks.peek(key);
            if (checked.isPresent()) {
                features.addAll(checked.get());
                continue;
            }
            Optional<List<Feature>> estimated = estimates.get(key);
            if (estimated.isEmpty()) {
                waiting++;
                continue;
            }
            // Queues the exact check once the estimate is shown; it may have just finished.
            checked = checks.get(key);
            if (checked.isPresent()) {
                features.addAll(checked.get());
            } else {
                features.addAll(estimated.get());
                unchecked++;
            }
        }
        return new FeatureView(features, waiting, unchecked);
    }

    /**
     * Searches the nearest checked Feature of {@code kind} from block ({@code blockX}, {@code blockZ}) within
     * {@code maxRadius} blocks ({@link NearestFeature}), in the background: returns at once. Regions whose exact check
     * the map already holds are not computed again. Starting a search cancels the one before, if still running.
     */
    public CompletableFuture<NearestFeature> nearest(FeatureKind kind, double blockX, double blockZ, int maxRadius) {
        return nearest(kind, blockX, blockZ, maxRadius, feature -> false);
    }

    /**
     * Like {@link #nearest(FeatureKind, double, double, int)}, leaving out the Features {@code skipped} says yes to
     * (the Features marked Completed while they are hidden); asked on the search threads.
     */
    public CompletableFuture<NearestFeature> nearest(FeatureKind kind, double blockX, double blockZ, int maxRadius,
                                                     Predicate<Feature> skipped) {
        return nearest(Set.of(kind), blockX, blockZ, maxRadius, skipped);
    }

    /**
     * The nearest checked Feature of any of {@code kinds} (ticket 30), as {@link #nearest(FeatureKind, double, double, int,
     * Predicate)} does for one: each region's Features of every kind, ring by ring, the closest overall.
     */
    public synchronized CompletableFuture<NearestFeature> nearest(Set<FeatureKind> kinds, double blockX, double blockZ, int maxRadius,
                                                                  Predicate<Feature> skipped) {
        if (search != null) {
            search.cancel(false);
        }
        List<FeatureKind> wanted = List.copyOf(EnumSet.copyOf(kinds.isEmpty() ? EnumSet.noneOf(FeatureKind.class) : kinds));
        CompletableFuture<NearestFeature> result = new CompletableFuture<>();
        search = result;
        SEARCHES.execute(() -> {
            if (result.isDone()) {
                return;
            }
            try {
                result.complete(NearestFeature.search(region -> {
                        List<Feature> features = new ArrayList<>();
                        for (FeatureKind kind : wanted) {
                            if (result.isDone()) {
                                break;
                            }
                            checks.peek(new FeatureKey(kind, region)).orElseGet(() -> featureSource.check(kind, region)).stream()
                                .filter(skipped.negate()).forEach(features::add);
                        }
                        return features;
                    },
                    blockX, blockZ, maxRadius, SEARCH_WORKERS, result::isDone));
            } catch (Throwable error) {
                result.completeExceptionally(error);
            }
        });
        return result;
    }

    /**
     * The checked Features of {@code kinds} whose block is in {@code area} (ticket 37: "Pin an area"), sorted by Feature
     * Kind, then Z, then X; the same Features as the map's icons there. Computed in the background, the area's regions
     * in parallel: returns at once. Regions already checked (by the view or an area before) are not computed again.
     * Cancelling the future drops the regions not yet started.
     */
    public CompletableFuture<List<Feature>> featuresIn(Set<FeatureKind> kinds, BlockArea area) {
        List<FeatureKind> wanted = kinds.stream().filter(kind -> kind.dimension().equals(dimension)).sorted().toList();
        CompletableFuture<List<Feature>> result = new CompletableFuture<>();
        List<CompletableFuture<List<Feature>>> parts = new ArrayList<>();
        for (FeatureRegion region : area.regions()) {
            for (FeatureKind kind : wanted) {
                FeatureKey key = new FeatureKey(kind, region);
                parts.add(CompletableFuture.supplyAsync(() -> result.isDone() ? List.<Feature>of() : areaCheck(key), SEARCH_WORKERS));
            }
        }
        CompletableFuture.allOf(parts.toArray(CompletableFuture[]::new)).whenComplete((done, error) -> {
            if (error != null) {
                result.completeExceptionally(error);
                return;
            }
            List<Feature> features = new ArrayList<>();
            parts.forEach(part -> part.join().stream().filter(f -> area.contains(f.blockX(), f.blockZ())).forEach(features::add));
            features.sort(Comparator.comparing(Feature::kind).thenComparingInt(Feature::blockZ).thenComparingInt(Feature::blockX));
            result.complete(List.copyOf(features));
        });
        return result;
    }

    private List<Feature> areaCheck(FeatureKey key) {
        Optional<List<Feature>> viewed = checks.peek(key);
        if (viewed.isPresent()) {
            return viewed.get();
        }
        List<Feature> cached = areaChecks.get(key);
        if (cached != null) {
            return cached;
        }
        List<Feature> features = featureSource.check(key.kind(), key.region());
        if (areaChecks.size() >= FEATURE_CAPACITY) {
            areaChecks.clear();
        }
        areaChecks.put(key, features);
        return features;
    }

    /**
     * Searches the nearest block from ({@code blockX}, {@code blockZ}) whose biome, at the map's height
     * ({@link #SAMPLE_Y}), is one of {@code biomes}, within {@code maxRadius} blocks, leaving out {@code excluded}
     * ({@link NearestBiome}: pass the last answer's {@link NearestBiome#excluding()} for the next patch further away).
     * Runs in the background: returns at once. Starting a biome search cancels the one before, if still running.
     */
    public synchronized CompletableFuture<NearestBiome> nearestBiome(Set<ResourceKey<Biome>> biomes, double blockX, double blockZ, int maxRadius,
                                                                     NearestBiome.Exclusions excluded) {
        if (biomeSearch != null) {
            biomeSearch.cancel(false);
        }
        Set<ResourceKey<Biome>> wanted = Set.copyOf(biomes);
        CompletableFuture<NearestBiome> result = new CompletableFuture<>();
        biomeSearch = result;
        SEARCHES.execute(() -> {
            if (result.isDone()) {
                return;
            }
            try {
                WorldModel worldModel = model.join();
                result.complete(NearestBiome.search((minX, minZ, size, step) -> worldModel.sampleBiomes(minX, minZ, size, step, SAMPLE_Y),
                    wanted, blockX, blockZ, maxRadius, excluded, SEARCH_WORKERS, result::isDone));
            } catch (Throwable error) {
                result.completeExceptionally(error);
            }
        });
        return result;
    }

    private boolean strongholdRingsReady() {
        CompletableFuture<?> rings = strongholdRings;
        if (rings == null) {
            synchronized (this) {
                if (strongholdRings == null) {
                    strongholdRings = model.thenAcceptAsync(WorldModel::strongholdChunks, WORKERS);
                }
                rings = strongholdRings;
            }
        }
        return rings.isDone();
    }

    /**
     * The slime chunks of {@code regions}, as far as computed. Queues what is missing (in the order of
     * {@code regions}) and drops queued work for any other region, so pass everything wanted each frame (an empty
     * list when the Layer is hidden or the zoom too far). Slimes only spawn in slime chunks of the Overworld: none
     * anywhere else.
     */
    public SlimeChunkView slimeChunks(Collection<FeatureRegion> regions) {
        if (!Level.OVERWORLD.equals(dimension)) {
            return new SlimeChunkView(List.of(), 0);
        }
        slimeChunks.retainOnly(regions);
        List<SlimeChunks.Region> ready = new ArrayList<>(regions.size());
        int waiting = 0;
        for (FeatureRegion region : regions) {
            Optional<SlimeChunks.Region> chunks = slimeChunks.get(region);
            if (chunks.isPresent()) {
                ready.add(chunks.get());
            } else {
                waiting++;
            }
        }
        return new SlimeChunkView(ready, waiting);
    }

    private BiomeTile render(TileKey key) {
        WorldModel worldModel = model.join();
        return new BiomeTile(key,
            worldModel.sampleBiomes(key.minBlockX(), key.minBlockZ(), TileKey.SIZE, key.sampleStep(), SAMPLE_Y));
    }
}
