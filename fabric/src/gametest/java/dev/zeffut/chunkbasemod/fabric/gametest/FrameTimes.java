package dev.zeffut.chunkbasemod.fabric.gametest;

import java.util.ArrayList;
import java.util.List;

/**
 * Test only: how long each client frame takes (the client's ticks and its rendering: world and screen) and how long the Seed Map screen's own drawing takes in it, recorded by
 * {@code mixin.FrameTimesMixin} while {@link #start} is in effect (ticket 41). Client thread writes, test thread reads
 * between ticks (the client is then parked by the lockstep).
 */
public final class FrameTimes {

    private static final List<long[]> FRAMES = new ArrayList<>();
    private static volatile boolean recording;
    private static long workStart, frameNanos, screenStart, screenNanos;

    private FrameTimes() {
    }

    /** Clears and starts recording. */
    public static synchronized void start() {
        FRAMES.clear();
        recording = true;
    }

    /** Stops recording and returns {whole frame, Seed Map drawing} in nanoseconds, one pair per frame. */
    public static synchronized List<long[]> stop() {
        recording = false;
        return List.copyOf(FRAMES);
    }

    /** The frames recorded so far. */
    public static synchronized List<long[]> snapshot() {
        return List.copyOf(FRAMES);
    }

    public static void workStarted() {
        workStart = System.nanoTime();
    }

    public static void workEnded() {
        frameNanos += System.nanoTime() - workStart;
    }

    /** Ends a frame: its ticks and its rendering. */
    public static void frameEnded() {
        if (recording) {
            synchronized (FrameTimes.class) {
                FRAMES.add(new long[] {frameNanos, screenNanos});
            }
        }
        frameNanos = 0;
        screenNanos = 0;
    }

    public static void screenStarted() {
        screenStart = System.nanoTime();
    }

    public static void screenEnded() {
        screenNanos += System.nanoTime() - screenStart;
    }
}
