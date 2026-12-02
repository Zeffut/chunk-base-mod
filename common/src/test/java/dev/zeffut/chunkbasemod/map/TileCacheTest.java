package dev.zeffut.chunkbasemod.map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class TileCacheTest {

    private final ExecutorService workers = TileCache.newWorkerPool(2);

    @AfterEach
    void stopWorkers() {
        workers.shutdownNow();
    }

    /** What a tile "renders" to in these tests: the key and the thread that computed it. */
    record Rendered(TileKey key, Thread thread) {
    }

    @Test
    void aMissingTileIsComputedInTheBackground_andServedOnceReady() {
        TileCache<TileKey, Rendered> cache = new TileCache<>(key -> new Rendered(key, Thread.currentThread()), 16, workers);
        TileKey key = new TileKey(4, 2, -3);

        Rendered tile = awaitTile(cache, key);

        assertEquals(key, tile.key());
        assertNotEquals(Thread.currentThread(), tile.thread());
    }

    @Test
    void askingForATileNeverWaitsForItsComputation() throws InterruptedException {
        CountDownLatch release = new CountDownLatch(1);
        TileCache<TileKey, Rendered> cache = new TileCache<>(key -> {
            awaitQuietly(release);
            return new Rendered(key, Thread.currentThread());
        }, 16, workers);

        long start = System.nanoTime();
        Optional<Rendered> first = cache.get(new TileKey(4, 0, 0));
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        release.countDown();

        assertTrue(first.isEmpty());
        assertTrue(elapsedMs < 500, "get() blocked for " + elapsedMs + " ms");
    }

    @Test
    void theCacheNeverHoldsMoreTilesThanItsCapacity_andKeepsTheMostRecentlyUsed() {
        TileCache<TileKey, Rendered> cache = new TileCache<>(key -> new Rendered(key, Thread.currentThread()), 3, workers);
        TileKey a = new TileKey(4, 0, 0), b = new TileKey(4, 1, 0), c = new TileKey(4, 2, 0), d = new TileKey(4, 3, 0);
        awaitTile(cache, a);
        awaitTile(cache, b);
        awaitTile(cache, c);
        cache.get(a); // a is now more recent than b

        awaitTile(cache, d);

        assertEquals(3, cache.size());
        assertTrue(cache.get(a).isPresent(), "recently used tile was evicted");
        assertTrue(cache.get(b).isEmpty(), "least recently used tile was kept");
    }

    @Test
    void queuedTilesThatAreNoLongerWantedAreNotComputed() throws InterruptedException {
        CountDownLatch busy = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        TileKey blocker1 = new TileKey(4, 100, 0), blocker2 = new TileKey(4, 101, 0);
        TileKey stale = new TileKey(4, 0, 0), wanted = new TileKey(4, 1, 0);
        java.util.Set<TileKey> computed = java.util.concurrent.ConcurrentHashMap.newKeySet();
        TileCache<TileKey, Rendered> cache = new TileCache<>(key -> {
            computed.add(key);
            if (key.tileX() >= 100) {
                busy.countDown();
                awaitQuietly(release);
            }
            return new Rendered(key, Thread.currentThread());
        }, 16, workers);
        cache.get(blocker1);
        cache.get(blocker2); // both workers are now busy
        assertTrue(busy.await(5, TimeUnit.SECONDS));
        cache.get(stale);
        cache.get(wanted);

        cache.retainOnly(java.util.List.of(wanted, blocker1, blocker2));
        release.countDown();
        awaitTile(cache, wanted);

        assertTrue(!computed.contains(stale), "a tile dropped from the view was still computed");
    }

    @Test
    void tilesStillWantedAreNeverEvicted_evenWhenMoreAreWantedThanTheCapacity() {
        // A view wanting more tiles than the capacity (a large window zoomed out): once all are ready, polling them
        // frame after frame must keep every one of them ready instead of evicting the oldest and computing it again.
        java.util.concurrent.atomic.AtomicInteger computations = new java.util.concurrent.atomic.AtomicInteger();
        TileCache<TileKey, Rendered> cache = new TileCache<>(key -> {
            computations.incrementAndGet();
            return new Rendered(key, Thread.currentThread());
        }, 8, workers);
        java.util.List<TileKey> view = TileKey.covering(0, 0, 5 * 128 * 4, 4 * 128 * 4, 4); // 20 tiles
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        int ready;
        do {
            ready = frame(cache, view);
        } while (ready < view.size() && System.nanoTime() < deadline);
        assertEquals(view.size(), ready, "the view never filled");
        int computed = computations.get();

        for (int i = 0; i < 20; i++) {
            assertEquals(view.size(), frame(cache, view), "a tile of the view went missing at frame " + i);
        }
        assertEquals(computed, computations.get(), "tiles of the view were computed again");
    }

    @Test
    void tilesNoLongerWantedAreEvictedFirst_soTheCacheShrinksBackToItsCapacity() {
        TileCache<TileKey, Rendered> cache = new TileCache<>(key -> new Rendered(key, Thread.currentThread()), 3, workers);
        java.util.List<TileKey> wide = java.util.List.of(new TileKey(4, 0, 0), new TileKey(4, 1, 0), new TileKey(4, 2, 0),
            new TileKey(4, 3, 0), new TileKey(4, 4, 0));
        cache.retainOnly(wide);
        wide.forEach(key -> awaitTile(cache, key));
        assertEquals(5, cache.size(), "the tiles wanted are all kept");

        TileKey next = new TileKey(4, 9, 9);
        cache.retainOnly(java.util.List.of(next));
        awaitTile(cache, next);

        assertEquals(3, cache.size());
        assertTrue(cache.peek(next).isPresent());
    }

    /** One frame of a view: says which tiles are wanted, then asks for each; returns how many were ready. */
    private static int frame(TileCache<TileKey, Rendered> cache, java.util.List<TileKey> view) {
        cache.retainOnly(view);
        int ready = 0;
        for (TileKey key : view) {
            if (cache.get(key).isPresent()) {
                ready++;
            }
        }
        return ready;
    }

    private static <T> T awaitTile(TileCache<TileKey, T> cache, TileKey key) {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            Optional<T> tile = cache.get(key);
            if (tile.isPresent()) {
                return tile.get();
            }
            Thread.onSpinWait();
        }
        return fail("tile " + key + " never became ready");
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
