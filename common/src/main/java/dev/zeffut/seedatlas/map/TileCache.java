package dev.zeffut.seedatlas.map;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * Seed Map tiles, computed on background workers and kept in a bounded LRU.
 *
 * <p>{@link #get} never computes: it returns the tile if ready, otherwise queues it and returns empty, so the
 * render thread can poll every frame. Safe to call from any thread.
 *
 * @param <T> what a tile renders to (pixels, biomes...)
 */
public final class TileCache<T> {

    private final Function<TileKey, T> renderer;
    private final int capacity;
    private final ExecutorService workers;
    private final Map<TileKey, T> ready;
    private final Map<TileKey, Future<?>> pending = new ConcurrentHashMap<>();

    public TileCache(Function<TileKey, T> renderer, int capacity, ExecutorService workers) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be positive: " + capacity);
        }
        this.renderer = renderer;
        this.capacity = capacity;
        this.workers = workers;
        this.ready = new LinkedHashMap<>(capacity * 2, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<TileKey, T> eldest) {
                return size() > TileCache.this.capacity;
            }
        };
    }

    /**
     * A pool of low-priority daemon threads for tile workers. Shared by caches; the caller owns its lifecycle.
     */
    public static ExecutorService newWorkerPool(int threads) {
        AtomicInteger counter = new AtomicInteger();
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "Seed Atlas tile worker " + counter.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        };
        return new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), factory);
    }

    /** The tile if it is ready; otherwise queues its computation (once) and returns empty. Never blocks. */
    public Optional<T> get(TileKey key) {
        synchronized (ready) {
            T tile = ready.get(key);
            if (tile != null) {
                return Optional.of(tile);
            }
        }
        // A finished future can linger if its task completed before compute() stored it: replace it.
        pending.compute(key, (k, queued) -> queued == null || queued.isDone() ? schedule(k) : queued);
        return Optional.empty();
    }

    private Future<?> schedule(TileKey key) {
        try {
            return workers.submit(() -> {
                try {
                    T tile = renderer.apply(key);
                    synchronized (ready) {
                        ready.put(key, tile);
                    }
                } finally {
                    pending.remove(key);
                }
            });
        } catch (RejectedExecutionException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    /** Cancels queued tiles that are not in {@code wanted} (for example tiles that scrolled out of view). */
    public void retainOnly(Collection<TileKey> wanted) {
        Set<TileKey> keep = new HashSet<>(wanted);
        pending.forEach((key, future) -> {
            if (!keep.contains(key) && future.cancel(false)) {
                pending.remove(key, future);
            }
        });
    }

    /** Number of ready tiles held. Never more than the capacity. */
    public int size() {
        synchronized (ready) {
            return ready.size();
        }
    }
}
