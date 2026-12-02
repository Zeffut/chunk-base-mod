package dev.zeffut.chunkbasemod.fabric.gametest;

import java.time.Duration;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;

/**
 * Wall-clock deadlines for GameTests that wait on work running off the server thread (the Crack). The GameTest server
 * ticks unthrottled: a tick budget ({@code maxTicks}) lasts a few seconds when the server is idle and says nothing of
 * how long background work may take under load, so such tests declare {@link #NO_TICK_LIMIT} and wait with
 * {@link #succeedWithin}.
 */
final class WallClock {

    /** {@code maxTicks} of a test whose only budget is a wall-clock deadline. */
    static final int NO_TICK_LIMIT = Integer.MAX_VALUE;

    private WallClock() {
    }

    /**
     * Checks {@code ready} every tick until it passes, then runs {@code verify} once: the test succeeds if it passes too,
     * and fails on its first failed assertion. If {@code ready} still fails {@code timeout} after this call, the test
     * fails with that last failure; {@link #stop} from {@code ready} fails it at once.
     */
    static void succeedWithin(GameTestHelper helper, Duration timeout, Runnable ready, Runnable verify) {
        long deadline = System.nanoTime() + timeout.toNanos();
        GameTestAssertException[] failure = {null};
        helper.startSequence()
            .thenWaitUntil(() -> {
                try {
                    ready.run();
                } catch (Stop e) {
                    failure[0] = e;
                } catch (GameTestAssertException e) {
                    if (System.nanoTime() - deadline < 0) {
                        throw e;
                    }
                    String last = e.getDescription().getString();
                    failure[0] = new GameTestAssertException(Component.literal("after " + timeout.toSeconds() + " s: " + last),
                        (int) helper.getTick());
                }
            })
            .thenExecute(() -> {
                if (failure[0] != null) {
                    throw failure[0];
                }
                verify.run();
            })
            .thenSucceed();
    }

    /** A failure that ends the wait of {@link #succeedWithin} at once, without waiting for its deadline. */
    static Stop stop(GameTestHelper helper, String message) {
        return new Stop(message, (int) helper.getTick());
    }

    static final class Stop extends GameTestAssertException {
        private Stop(String message, int tick) {
            super(Component.literal(message), tick);
        }
    }
}
