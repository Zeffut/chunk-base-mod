package dev.zeffut.chunkbasemod.crack;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

/** Counts the seeds a search of the Crack tried, from any worker thread, for its {@link CrackProgress.Search}. */
final class SearchMeter {

    private final AtomicLong done;
    private volatile long total;
    private final long startNanos = System.nanoTime();

    SearchMeter() {
        this(new AtomicLong(), 0);
    }

    /** A meter over a counter the search already keeps (the biome check's). */
    SearchMeter(AtomicLong done, long total) {
        this.done = done;
        this.total = total;
    }

    void total(long total) {
        this.total = total;
    }

    void add(long tried) {
        done.addAndGet(tried);
    }

    CrackProgress.Search snapshot() {
        long size = total;
        return new CrackProgress.Search(Math.min(done.get(), size), size, Duration.ofNanos(System.nanoTime() - startNanos));
    }
}
