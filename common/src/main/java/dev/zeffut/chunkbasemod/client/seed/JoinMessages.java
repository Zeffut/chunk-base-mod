package dev.zeffut.chunkbasemod.client.seed;

import dev.zeffut.chunkbasemod.seed.SeedState;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * When the line telling how to open the Seed Map is shown in chat on joining a world, and which one (ticket 32, review
 * item F1): once per world and game session, a moment after joining (after the game's and the server's own join
 * messages), once the seed of a server is checked (or after {@link #MAX_WAIT_TICKS} if the check takes longer).
 * Singleplayer, or a seed known for the server: the Seed Map key; a server whose seed is unknown (or rejected): that
 * the seed is unknown and how to get it. Nothing while the setting is off. Not thread-safe (client thread).
 */
public final class JoinMessages {

    /** What the line says. */
    public enum Kind {
        /** "Seed Map: press [²]". */
        MAP_KEY,
        /** "This server's seed is unknown: press [²] to open the Seed Map, then start the seed cracker or type the seed". */
        SEED_UNKNOWN
    }

    /** Two seconds after joining, so the line comes after the join messages of the game and the server. */
    static final int DELAY_TICKS = 40;
    /** Ten seconds after joining, a seed still being checked is told as it stands. */
    static final int MAX_WAIT_TICKS = 200;

    /** The worlds told about in this game session. */
    private final Set<String> told = new HashSet<>();
    /** The world joined, while its line is still to come. */
    private @Nullable String waiting;
    private int ticks;

    /** The player joined the world {@code world} (any stable key of it: kind and id). */
    public void joined(String world) {
        waiting = told.contains(world) ? null : world;
        ticks = 0;
    }

    /** The player left the world: its line, if still to come, is dropped (told on the next join). */
    public void left() {
        waiting = null;
    }

    /**
     * Called at every client tick while in a world, with whether the setting is on and where the World Seed stands:
     * the line to show now, at most once per world.
     */
    public Optional<Kind> tick(boolean enabled, boolean singleplayer, SeedState state, boolean settled) {
        if (waiting == null || ++ticks < DELAY_TICKS) {
            return Optional.empty();
        }
        if (!enabled) {
            waiting = null;
            return Optional.empty();
        }
        if (!singleplayer && !settled && ticks < MAX_WAIT_TICKS) {
            return Optional.empty();
        }
        told.add(waiting);
        waiting = null;
        boolean known = singleplayer || state == SeedState.CONFIRMED || state == SeedState.CANDIDATE;
        return Optional.of(known ? Kind.MAP_KEY : Kind.SEED_UNKNOWN);
    }
}
