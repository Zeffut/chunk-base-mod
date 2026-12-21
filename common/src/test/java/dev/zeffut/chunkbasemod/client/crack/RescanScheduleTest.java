package dev.zeffut.chunkbasemod.client.crack;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When a chunk's structures are looked for again (ticket 40): on its first arrival at once; when it arrives again or
 * a hidden block shows up in it, at most once per {@link RescanSchedule#INTERVAL_MILLIS}, the latest change never lost.
 */
class RescanScheduleTest {

    private static final long I = RescanSchedule.INTERVAL_MILLIS;
    private final RescanSchedule schedule = new RescanSchedule();

    @Test
    void aChunkIsScannedOnItsFirstArrival() {
        assertTrue(schedule.changed(7L, 1000));
        assertEquals(List.of(), schedule.due(1000 + 10 * I, 10));
    }

    @Test
    void aChangeSoonAfterAScanWaitsForTheInterval_thenItsChunkIsScannedOnce() {
        schedule.changed(7L, 1000);

        assertFalse(schedule.changed(7L, 1000 + 1), "a reveal right after the scan waits");
        assertFalse(schedule.changed(7L, 1000 + 2), "a burst of reveals waits too");
        assertEquals(List.of(), schedule.due(1000 + I - 1, 10));
        assertEquals(List.of(7L), schedule.due(1000 + I, 10));
        assertEquals(List.of(), schedule.due(1000 + 3 * I, 10), "once");
    }

    @Test
    void aChangeLongAfterTheLastScanIsScannedAtOnce() {
        schedule.changed(7L, 1000);

        assertTrue(schedule.changed(7L, 1000 + I));
        assertFalse(schedule.changed(7L, 1000 + I + 1));
    }

    @Test
    void theChunksDueComeAtMostSoManyAtATime_theOthersStayDue() {
        schedule.changed(1L, 0);
        schedule.changed(2L, 0);
        schedule.changed(3L, 0);
        schedule.changed(1L, 1);
        schedule.changed(2L, 1);
        schedule.changed(3L, 1);

        assertEquals(2, schedule.due(I, 2).size());
        assertEquals(1, schedule.due(I, 2).size());
        assertEquals(List.of(), schedule.due(I, 2));
    }

    @Test
    void aForgottenChunkIsScannedAgainOnItsNextArrival_andClearForgetsEverything() {
        schedule.changed(7L, 1000);
        schedule.forget(7L);
        assertTrue(schedule.changed(7L, 1001));

        schedule.changed(8L, 1000);
        schedule.changed(8L, 1001);
        schedule.clear();
        assertEquals(List.of(), schedule.due(1000 + I, 10));
        assertTrue(schedule.changed(7L, 1002));
    }

    @Test
    void theKeyOfAChunkGivesBackItsCoordinatesAndDimension() {
        for (int x : new int[] {0, 1, -1, 1_875_000, -1_875_000}) {
            for (int z : new int[] {0, 5, -5, 1_875_000, -1_875_000}) {
                for (boolean end : new boolean[] {false, true}) {
                    long key = RescanSchedule.key(x, z, end);
                    assertEquals(x, RescanSchedule.chunkX(key));
                    assertEquals(z, RescanSchedule.chunkZ(key));
                    assertEquals(end, RescanSchedule.end(key));
                }
            }
        }
    }
}
