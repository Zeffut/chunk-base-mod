package dev.zeffut.chunkbasemod.client.crack;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * When the structures of a chunk are looked for (ticket 40): at once on its first arrival; when it arrives again (a
 * plugin such as AntiPie sends it again once the player sees what it hid, the player comes back) or when a block
 * hidden by the server shows up in it, again, but at most once per {@link #INTERVAL_MILLIS} per chunk: a change too
 * soon after a scan makes the chunk due once the interval is over, so the latest one is never lost. A structure found
 * again is not recorded twice (the Crack and the Observed Features keep each once).
 *
 * <p>Chunks are named by {@link #key(int, int, boolean)}. Used on the client thread, but {@link #forget(long)} may be
 * called from the finder thread.
 */
final class RescanSchedule {

    /** At most one scan of a chunk per interval. */
    static final long INTERVAL_MILLIS = 5_000;

    /** When each chunk was last scanned. */
    private final Map<Long, Long> lastScan = new ConcurrentHashMap<>();
    /** The chunks changed too soon after their last scan, oldest first. */
    private final Set<Long> pending = new LinkedHashSet<>();

    /**
     * Chunk {@code key} arrived or changed at {@code now} (milliseconds): true if it is to be scanned now, else it is
     * due later (see {@link #due(long, int)}).
     */
    boolean changed(long key, long now) {
        Long last = lastScan.get(key);
        if (last == null || now - last >= INTERVAL_MILLIS) {
            lastScan.put(key, now);
            pending.remove(key);
            return true;
        }
        pending.add(key);
        return false;
    }

    /** At most {@code max} chunks whose change waited long enough, to scan now: they count as scanned at {@code now}. */
    List<Long> due(long now, int max) {
        List<Long> due = new ArrayList<>();
        for (Iterator<Long> keys = pending.iterator(); keys.hasNext() && due.size() < max; ) {
            long key = keys.next();
            Long last = lastScan.get(key);
            if (last == null || now - last >= INTERVAL_MILLIS) {
                keys.remove();
                lastScan.put(key, now);
                due.add(key);
            }
        }
        return due;
    }

    /** Chunk {@code key} was not scanned after all (its scan failed): its next arrival scans it. */
    void forget(long key) {
        lastScan.remove(key);
    }

    /** Forgets every chunk. */
    void clear() {
        lastScan.clear();
        pending.clear();
    }

    /** The key of chunk ({@code chunkX}, {@code chunkZ}) of the Overworld, or of the End if {@code end}. */
    static long key(int chunkX, int chunkZ, boolean end) {
        // Bit 63 tells the End's chunks from the Overworld's (chunk coordinates fit in 26 bits).
        return ((long) chunkX << 32 & 0x7FFFFFFF_00000000L) | (chunkZ & 0xFFFFFFFFL) | (end ? Long.MIN_VALUE : 0);
    }

    static int chunkX(long key) {
        return (int) (key << 1 >> 33);
    }

    static int chunkZ(long key) {
        return (int) key;
    }

    static boolean end(long key) {
        return key < 0;
    }
}
