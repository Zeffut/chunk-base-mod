package dev.zeffut.chunkbasemod.fabric.crack;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.crack.PillarObservation;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Runs the {@link StructureFinders} on the Overworld and End chunks the client receives (end cities are only looked for
 * in the End, every other structure only in the Overworld), and the {@link EndPillarsFinder} on the End's chunks that
 * hold a pillar's top (the last of them to arrive completes the pillars), off the render thread: one daemon
 * thread of minimum priority with a bounded queue (a full queue drops the chunk, which is scanned again if it is
 * sent again). Each chunk of a dimension is scanned once per session; {@link #clear()} forgets them (new session, Crack reset).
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
    private final Set<Long> scanned = ConcurrentHashMap.newKeySet();
    /** Bumped by {@link #clear()}: scans queued before do not report. */
    private final AtomicLong generation = new AtomicLong();
    private final AtomicInteger chunksScanned = new AtomicInteger();
    private volatile @Nullable String lastScanThread;

    public StructureObserver() {
        pool.allowCoreThreadTimeOut(true);
    }

    /**
     * A chunk was received (on the client thread): queues its scan unless it was scanned already or the queue is
     * full; the structures recognised go to {@code observations}, the End's pillars to {@code pillars}, on the finder
     * thread.
     */
    public void chunkReceived(ClientLevel level, int chunkX, int chunkZ, Consumer<StructureObservation> observations,
                              Consumer<PillarObservation> pillars) {
        boolean end = Level.END.equals(level.dimension());
        if (!end && !Level.OVERWORLD.equals(level.dimension()) || pool.getQueue().remainingCapacity() == 0) {
            return;
        }
        // Bit 63 tells the End's chunks from the Overworld's (chunk coordinates fit in 26 bits).
        long key = ((long) chunkX << 32 & 0x7FFFFFFF_00000000L) | (chunkZ & 0xFFFFFFFFL) | (end ? Long.MIN_VALUE : 0);
        if (!scanned.add(key)) {
            return;
        }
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
                scanned.remove(key);
                Constants.LOG.debug("Structure scan of chunk {}, {} failed", chunkX, chunkZ, e);
            }
        });
    }

    /** Forgets the chunks scanned and drops the queued scans. */
    public void clear() {
        generation.incrementAndGet();
        pool.getQueue().clear();
        scanned.clear();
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
