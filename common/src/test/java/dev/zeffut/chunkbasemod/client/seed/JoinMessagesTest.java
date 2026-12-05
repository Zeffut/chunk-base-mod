package dev.zeffut.chunkbasemod.client.seed;

import dev.zeffut.chunkbasemod.client.seed.JoinMessages.Kind;
import dev.zeffut.chunkbasemod.seed.SeedState;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the line telling how to open the Seed Map is shown on joining a world, and which one (ticket 32, F1). */
class JoinMessagesTest {

    private final JoinMessages messages = new JoinMessages();

    /** Ticks until a message comes, or empty after {@code ticks} ticks; the world's seed stays as given. */
    private Optional<Kind> tickUntilShown(int ticks, boolean enabled, boolean singleplayer, SeedState state, boolean settled) {
        for (int i = 0; i < ticks; i++) {
            Optional<Kind> shown = messages.tick(enabled, singleplayer, state, settled);
            if (shown.isPresent()) {
                return shown;
            }
        }
        return Optional.empty();
    }

    @Test
    void inSingleplayerTheMapKeyIsToldOnce_aMomentAfterJoining_soItComesAfterTheJoinMessagesOfTheGame() {
        messages.joined("singleplayer:New World");

        assertEquals(Optional.empty(), tickUntilShown(JoinMessages.DELAY_TICKS - 1, true, true, SeedState.CONFIRMED, true));
        assertEquals(Optional.of(Kind.MAP_KEY), tickUntilShown(1, true, true, SeedState.CONFIRMED, true));
        assertEquals(Optional.empty(), tickUntilShown(1000, true, true, SeedState.CONFIRMED, true));
    }

    @Test
    void onAServerWhoseSeedIsUnknownTheMessageSaysSo() {
        messages.joined("server:play.example.net");

        assertEquals(Optional.of(Kind.SEED_UNKNOWN), tickUntilShown(1000, true, false, SeedState.UNKNOWN, true));
    }

    @Test
    void aRejectedSeedIsNoSeed_soItIsToldUnknown() {
        messages.joined("server:play.example.net");

        assertEquals(Optional.of(Kind.SEED_UNKNOWN), tickUntilShown(1000, true, false, SeedState.REJECTED, true));
    }

    @Test
    void aSeedRememberedForAServerIsWaitedForUntilItsCheckSettles_thenTheMapKeyIsTold() {
        messages.joined("server:play.example.net");

        assertEquals(Optional.empty(), tickUntilShown(JoinMessages.MAX_WAIT_TICKS - 1, true, false, SeedState.UNKNOWN, false));
        // Checked against the server: confirmed (or a candidate with a warning, still a map).
        assertEquals(Optional.of(Kind.MAP_KEY), tickUntilShown(1, true, false, SeedState.CANDIDATE, true));
    }

    @Test
    void aCheckThatNeverSettlesIsToldAsItStandsAfterAWhile() {
        messages.joined("server:play.example.net");

        Optional<Kind> shown = tickUntilShown(JoinMessages.MAX_WAIT_TICKS, true, false, SeedState.UNKNOWN, false);

        assertEquals(Optional.of(Kind.SEED_UNKNOWN), shown);
    }

    @Test
    void rejoiningTheSameWorldInTheSameGameSessionTellsNothing_anotherWorldIsTold() {
        messages.joined("server:play.example.net");
        assertTrue(tickUntilShown(1000, true, false, SeedState.UNKNOWN, true).isPresent());
        messages.left();

        messages.joined("server:play.example.net");
        assertEquals(Optional.empty(), tickUntilShown(1000, true, false, SeedState.UNKNOWN, true));

        messages.joined("singleplayer:New World");
        assertEquals(Optional.of(Kind.MAP_KEY), tickUntilShown(1000, true, true, SeedState.CONFIRMED, true));
    }

    @Test
    void leavingBeforeTheMessageTellsNothing_andTheNextJoinStillTellsIt() {
        messages.joined("singleplayer:New World");
        tickUntilShown(JoinMessages.DELAY_TICKS / 2, true, true, SeedState.CONFIRMED, true);
        messages.left();

        assertEquals(Optional.empty(), tickUntilShown(1000, true, true, SeedState.CONFIRMED, true));

        messages.joined("singleplayer:New World");
        assertEquals(Optional.of(Kind.MAP_KEY), tickUntilShown(1000, true, true, SeedState.CONFIRMED, true));
    }

    @Test
    void turnedOffInTheSettingsNothingIsTold() {
        messages.joined("singleplayer:New World");

        assertEquals(Optional.empty(), tickUntilShown(1000, false, true, SeedState.CONFIRMED, true));
    }
}
