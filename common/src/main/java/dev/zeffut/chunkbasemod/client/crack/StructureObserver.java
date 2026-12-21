package dev.zeffut.chunkbasemod.client.crack;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.crack.PillarObservation;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;

/**
 * Runs the {@link StructureFinders} on the Overworld and End chunks the client receives (end cities are only looked for
 * in the End, every other structure only in the Overworld), and the {@link EndPillarsFinder} on the End's chunks that
 * hold a pillar's top (the last of them to arrive completes the pillars), off the render thread: one daemon
 * thread of minimum priority with a bounded queue (a full queue drops the chunk, which is scanned again if it is
 * sent again). A level plays the Overworld or the End by its dimension type, whatever its name ({@link PlayedDimension}:
 * the worlds of a Multiverse server). A chunk is scanned on its first arrival, and again when it arrives again or a block
 * the server hid shows up in it, at most once per interval ({@link RescanSchedule}, ticket 40); {@link #clear()} forgets
 * them (new session, Crack reset).
 * Reading the client level from that thread is what SeedcrackerX does: chunk lookups go through an atomic array and
 * block reads through volatile palettes, and a scan that races a chunk update at worst misses a structure.
 */
public final class StructureObserver {

    private static final int QUEUE = 1024;
    public static final String THREAD_NAME = "Chunk Base Mod structure finder";

    private final StructureFinders finders = new StructureFinders();
    private final EndPillarsFinder pillarsFinder = new EndPillarsFinder();
    private final ThreadPoolExecutor pool = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(QUEUE),
        task -> {
            Thread thread = new Thread(task, THREAD_NAME);
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        }, new ThreadPoolExecutor.DiscardPolicy());
    private final RescanSchedule schedule = new RescanSchedule();
    /** Bumped by {@link #clear()}: scans queued before do not report. */
    private final AtomicLong generation = new AtomicLong();
    private final AtomicInteger chunksScanned = new AtomicInteger();
    private volatile @Nullable String lastScanThread;

    public StructureObserver() {
        pool.allowCoreThreadTimeOut(true);
    }

    /**
     * A chunk was received (on the client thread): queues its scan unless it was scanned too recently (it is then due
     * later, see {@link #tick}) or the queue is full; the structures recognised go to {@code observations}, the End's
     * pillars to {@code pillars}, on the finder thread.
     */
    public void chunkReceived(ClientLevel level, int chunkX, int chunkZ, Consumer<StructureObservation> observations,
                              Consumer<PillarObservation> pillars) {
        changed(level, chunkX, chunkZ, observations, pillars);
    }

    /**
     * A block the server may have hidden showed up in chunk ({@code chunkX}, {@code chunkZ}) (on the client thread): the
     * chunk is scanned again, now or once the interval since its last scan is over.
     */
    public void blockRevealed(ClientLevel level, int chunkX, int chunkZ, Consumer<StructureObservation> observations,
                              Consumer<PillarObservation> pillars) {
        changed(level, chunkX, chunkZ, observations, pillars);
    }

    /** Queues the scans of the chunks whose change waited long enough (on the client thread, every tick). */
    public void tick(ClientLevel level, Consumer<StructureObservation> observations, Consumer<PillarObservation> pillars) {
        Optional<Boolean> end = dimension(level);
        int room = pool.getQueue().remainingCapacity();
        if (end.isEmpty() || room == 0) {
            return;
        }
        for (long key : schedule.due(System.currentTimeMillis(), room)) {
            // A chunk of the other dimension waited for nothing: it is scanned on its next arrival there.
            if (RescanSchedule.end(key) == end.get()) {
                scan(level, RescanSchedule.chunkX(key), RescanSchedule.chunkZ(key), end.get(), key, observations, pillars);
            } else {
                schedule.forget(key);
            }
        }
    }

    /** True for a level that plays the End, false for one that plays the Overworld, empty for any other. */
    private static Optional<Boolean> dimension(ClientLevel level) {
        return PlayedDimension.end(level) ? Optional.of(true) : PlayedDimension.overworld(level) ? Optional.of(false) : Optional.empty();
    }

    private void changed(ClientLevel level, int chunkX, int chunkZ, Consumer<StructureObservation> observations,
                         Consumer<PillarObservation> pillars) {
        Optional<Boolean> end = dimension(level);
        if (end.isEmpty() || pool.getQueue().remainingCapacity() == 0) {
            return;
        }
        long key = RescanSchedule.key(chunkX, chunkZ, end.get());
        if (schedule.changed(key, System.currentTimeMillis())) {
            scan(level, chunkX, chunkZ, end.get(), key, observations, pillars);
        }
    }

    private void scan(ClientLevel level, int chunkX, int chunkZ, boolean end, long key, Consumer<StructureObservation> observations,
                      Consumer<PillarObservation> pillars) {
        long queuedIn = generation.get();
        pool.execute(() -> {
            if (generation.get() != queuedIn) {
                return;
            }
            try {
                lastScanThread = Thread.currentThread().getName();
                Set<StructureObservation> structures = end ? finders.findInEnd(level, level::getNoiseBiome, chunkX, chunkZ)
                    : finders.find(level, level::getNoiseBiome, chunkX, chunkZ);
                for (StructureObservation found : structures) {
                    if (generation.get() == queuedIn) {
                        observations.accept(found);
                    }
                }
                if (end && EndPillarsFinder.pillarChunk(chunkX, chunkZ)) {
                    pillarsFinder.find(level).filter(p -> generation.get() == queuedIn).ifPresent(pillars);
                }
                chunksScanned.incrementAndGet();
            } catch (RuntimeException e) {
                // A chunk replaced or unloaded mid-scan: drop it, it is scanned again if it comes back.
                schedule.forget(key);
                Constants.LOG.debug("Structure scan of chunk {}, {} failed", chunkX, chunkZ, e);
            }
        });
    }

    /** Forgets the chunks scanned and drops the queued scans. */
    public void clear() {
        generation.incrementAndGet();
        pool.getQueue().clear();
        schedule.clear();
        chunksScanned.set(0);
    }

    /** Chunks scanned since the last {@link #clear()}. */
    public int chunksScanned() {
        return chunksScanned.get();
    }

    /** The thread of the latest scan (the finders never run on the render thread). */
    public @Nullable String lastScanThread() {
        return lastScanThread;
    }
}
