package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import dev.zeffut.chunkbasemod.world.NearestFeature;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class SeedMapFeaturesTest {

    private static final FeatureRegion HERE = new FeatureRegion(0, 0), THERE = new FeatureRegion(1, 0);

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** A fake World Model: two villages estimated per region, only the first survives the exact check. */
    static final class FakeSource implements SeedMap.FeatureSource {
        final Map<String, AtomicInteger> calls = new ConcurrentHashMap<>();
        final CountDownLatch releaseChecks;

        FakeSource(CountDownLatch releaseChecks) {
            this.releaseChecks = releaseChecks;
        }

        @Override
        public List<Feature> estimate(FeatureKind kind, FeatureRegion region) {
            count("estimate", kind, region);
            return List.of(feature(kind, region, 1, false), feature(kind, region, 2, false));
        }

        @Override
        public List<Feature> check(FeatureKind kind, FeatureRegion region) {
            count("check", kind, region);
            try {
                releaseChecks.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return List.of(feature(kind, region, 1, true));
        }

        int calls(String stage, FeatureKind kind, FeatureRegion region) {
            AtomicInteger n = calls.get(stage + kind + region);
            return n == null ? 0 : n.get();
        }

        int calls(FeatureKind kind) {
            return calls.entrySet().stream().filter(e -> e.getKey().contains(kind.toString())).mapToInt(e -> e.getValue().get()).sum();
        }

        private void count(String stage, FeatureKind kind, FeatureRegion region) {
            calls.computeIfAbsent(stage + kind + region, k -> new AtomicInteger()).incrementAndGet();
        }

        private static Feature feature(FeatureKind kind, FeatureRegion region, int n, boolean checked) {
            return new Feature(kind, Identifier.withDefaultNamespace(kind.id()), region.minChunkX() + n, region.minChunkZ(),
                region.minBlockX() + n * 16 + 8, region.minBlockZ() + 8, checked);
        }
    }

    @Test
    void onlyTheShownFeatureKindsAreComputed() {
        FakeSource source = new FakeSource(new CountDownLatch(0));
        SeedMap map = SeedMap.withFeatureSource(1L, Level.OVERWORLD, source);

        SeedMap.FeatureView view = await(map, List.of(HERE, THERE), Set.of(FeatureKind.VILLAGE), SeedMap.FeatureView::settled);

        assertEquals(2, view.features().size(), "one checked village per region");
        for (FeatureKind kind : FeatureKind.values()) {
            if (kind != FeatureKind.VILLAGE) {
                assertEquals(0, source.calls(kind), kind + " is hidden but was computed");
            }
        }
    }

    @Test
    void estimatesAreShownAtOnce_thenOnlyTheFeaturesThatPassTheExactCheckStay() {
        CountDownLatch releaseChecks = new CountDownLatch(1);
        FakeSource source = new FakeSource(releaseChecks);
        SeedMap map = SeedMap.withFeatureSource(1L, Level.OVERWORLD, source);
        Set<FeatureKind> shown = Set.of(FeatureKind.ANCIENT_CITY);

        SeedMap.FeatureView estimated = await(map, List.of(HERE), shown, view -> view.waiting() == 0);
        assertEquals(2, estimated.features().size());
        assertTrue(estimated.features().stream().noneMatch(Feature::checked));
        assertEquals(1, estimated.unchecked());

        releaseChecks.countDown();
        SeedMap.FeatureView checked = await(map, List.of(HERE), shown, SeedMap.FeatureView::settled);
        assertEquals(1, checked.features().size(), "the Feature that failed the exact check is gone");
        assertTrue(checked.features().getFirst().checked());
    }

    @Test
    void aRegionIsComputedOnce_andServedFromTheCacheAfterwards() {
        FakeSource source = new FakeSource(new CountDownLatch(0));
        SeedMap map = SeedMap.withFeatureSource(1L, Level.OVERWORLD, source);
        Set<FeatureKind> shown = Set.of(FeatureKind.TRIAL_CHAMBERS);
        await(map, List.of(HERE), shown, SeedMap.FeatureView::settled);

        for (int i = 0; i < 50; i++) {
            map.features(List.of(HERE), shown);
        }

        assertEquals(1, source.calls("estimate", FeatureKind.TRIAL_CHAMBERS, HERE));
        assertEquals(1, source.calls("check", FeatureKind.TRIAL_CHAMBERS, HERE));
    }

    @Test
    void hidingALayerDropsItsQueuedWork() throws InterruptedException {
        CountDownLatch releaseChecks = new CountDownLatch(1);
        FakeSource source = new FakeSource(releaseChecks);
        SeedMap map = SeedMap.withFeatureSource(1L, Level.OVERWORLD, source);
        // Many regions, so most exact checks are still queued behind the blocked ones.
        List<FeatureRegion> many = FeatureRegion.covering(0, 0, 16 * FeatureRegion.BLOCK_SPAN, 16 * FeatureRegion.BLOCK_SPAN);
        await(map, many, Set.of(FeatureKind.VILLAGE), view -> view.waiting() == 0);

        map.features(many, Set.of());
        releaseChecks.countDown();
        Thread.sleep(300);

        long checked = many.stream().filter(region -> source.calls("check", FeatureKind.VILLAGE, region) > 0).count();
        assertTrue(checked < many.size() / 2, checked + " of " + many.size() + " hidden regions were still checked");
    }

    @Test
    void theNearestFeatureIsSearchedInTheBackground_amongCheckedFeatures() throws Exception {
        CountDownLatch releaseChecks = new CountDownLatch(1);
        FakeSource source = new FakeSource(releaseChecks);
        SeedMap map = SeedMap.withFeatureSource(1L, Level.OVERWORLD, source);
        // The fake's checked village of region (1, 0) is at block (536, 8).
        CompletableFuture<NearestFeature> search = map.nearest(FeatureKind.VILLAGE, 600, 8, 2000);

        assertFalse(search.isDone(), "the caller does not wait for the exact checks");
        releaseChecks.countDown();
        NearestFeature nearest = search.get(30, TimeUnit.SECONDS);

        Feature found = nearest.feature().orElseThrow();
        assertEquals(new FeatureRegion(1, 0), FeatureRegion.ofChunk(found.chunkX(), found.chunkZ()));
        assertTrue(found.checked());
        assertEquals(64, nearest.distance(), 1e-9);
        assertEquals(0, source.calls("estimate", FeatureKind.VILLAGE, THERE), "no estimate needed");
    }

    @Test
    void aSearchCanSkipTheFeaturesMarkedCompleted(@TempDir Path dir) throws Exception {
        FakeSource source = new FakeSource(new CountDownLatch(0));
        SeedMap map = SeedMap.withFeatureSource(1L, Level.OVERWORLD, source);
        Feature nearest = map.nearest(FeatureKind.VILLAGE, 600, 8, 2000).get(30, TimeUnit.SECONDS).feature().orElseThrow();
        CompletedFeatures completed = CompletedFeatures.open(PlayedWorld.server("play.example.net"), new SeedProfiles(dir));
        completed.setCompleted(nearest, true);

        NearestFeature skipping = map.nearest(FeatureKind.VILLAGE, 600, 8, 2000, completed::isCompleted).get(30, TimeUnit.SECONDS);

        // The fake's checked villages: (536, 8) in region (1, 0), now Completed, then (1048, 8) and (24, 8).
        Feature found = skipping.feature().orElseThrow();
        assertEquals(new FeatureRegion(2, 0), FeatureRegion.ofChunk(found.chunkX(), found.chunkZ()));
        assertEquals(448, skipping.distance(), 1e-9);
        assertEquals(Optional.of(nearest), map.nearest(FeatureKind.VILLAGE, 600, 8, 2000).get(30, TimeUnit.SECONDS).feature(),
            "without skipping, the Completed one is still found (the map's own Features are untouched)");
    }

    @Test
    void aNewSearchCancelsThePreviousOne() throws Exception {
        CountDownLatch releaseChecks = new CountDownLatch(1);
        FakeSource source = new FakeSource(releaseChecks);
        SeedMap map = SeedMap.withFeatureSource(1L, Level.OVERWORLD, source);
        CompletableFuture<NearestFeature> first = map.nearest(FeatureKind.VILLAGE, 0, 0, 20000);

        CompletableFuture<NearestFeature> second = map.nearest(FeatureKind.MINESHAFT, 0, 0, 2000);
        releaseChecks.countDown();

        assertTrue(second.get(30, TimeUnit.SECONDS).feature().isPresent());
        assertTrue(first.isCancelled(), "the first search was dropped");
    }

    @Test
    void theFeaturesOfAViewWantingMoreThanTheCapacityStayOnceComputed() {
        // Zoomed out on a large window, the view asks for up to 1 024 regions times every Feature Kind shown: more
        // (kind, region) pairs than the cache's base capacity. Once settled, none may be evicted and computed again.
        FakeSource source = new FakeSource(new CountDownLatch(0));
        SeedMap map = SeedMap.withFeatureSource(1L, Level.OVERWORLD, source);
        Set<FeatureKind> shown = java.util.EnumSet.noneOf(FeatureKind.class);
        for (FeatureKind kind : FeatureKind.values()) {
            if (kind.dimension().equals(Level.OVERWORLD) && kind != FeatureKind.STRONGHOLD) {
                shown.add(kind);
            }
        }
        List<FeatureRegion> regions = new java.util.ArrayList<>();
        for (int i = 0; regions.size() * shown.size() <= SeedMap.FEATURE_CAPACITY + 1000; i++) {
            regions.add(new FeatureRegion(i % 64, i / 64));
        }

        await(map, regions, shown, SeedMap.FeatureView::settled);
        int calls = source.calls.values().stream().mapToInt(AtomicInteger::get).sum();

        for (int i = 0; i < 5; i++) {
            assertTrue(map.features(regions, shown).settled(), "Features of the view went missing at frame " + i);
        }
        assertEquals(calls, source.calls.values().stream().mapToInt(AtomicInteger::get).sum(), "Features of the view were computed again");
    }

    private static SeedMap.FeatureView await(SeedMap map, List<FeatureRegion> regions, Set<FeatureKind> shown,
                                             Predicate<SeedMap.FeatureView> done) {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (System.nanoTime() < deadline) {
            SeedMap.FeatureView view = map.features(regions, shown);
            if (done.test(view)) {
                return view;
            }
            Thread.onSpinWait();
        }
        return fail("features never reached the expected state");
    }
}
