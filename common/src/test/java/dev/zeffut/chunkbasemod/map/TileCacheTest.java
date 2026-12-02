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
