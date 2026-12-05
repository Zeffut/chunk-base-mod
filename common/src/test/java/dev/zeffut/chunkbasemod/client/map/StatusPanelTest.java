package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.client.map.StatusPanel.Kind;
import dev.zeffut.chunkbasemod.client.map.StatusPanel.Line;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the status panel of the Seed Map shows (ticket 35, review item F6): folded, the seed and its status on one line,
 * and the marked point while there is one; unfolded, the details too; never more lines than fit above the tools.
 */
class StatusPanelTest {

    private static final Line<String> HEADER = new Line<>(Kind.HEADER, "Seed 8675309 · confirmed");
    private static final Line<String> POINT = new Line<>(Kind.POINT, "Point: X 12  Z 34");
    private static final Line<String> PORTAL = new Line<>(Kind.POINT, "Nether portal: X 1  Z 4");
    private static final Line<String> NOT_VANILLA = new Line<>(Kind.WARNING, "Not the default generation here");
    private static final Line<String> STATE = new Line<>(Kind.DETAIL, "Seed status: confirmed (singleplayer world)");
    private static final Line<String> CHECKING = new Line<>(Kind.DETAIL, "Structures: checking 12…");

    private static final List<Line<String>> ALL = List.of(HEADER, POINT, PORTAL, NOT_VANILLA, STATE, CHECKING);

    @Test
    void foldedItShowsTheSeedLineAndTheMarkedPointOnly() {
        StatusPanel.Shown<String> shown = StatusPanel.shown(ALL, false, 10);

        assertEquals(List.of(HEADER, POINT, PORTAL), shown.lines());
        assertEquals(1, shown.foldedWarnings(), "the warning is counted on the seed line");
        assertEquals(2, shown.foldedDetails());
        assertEquals(0, shown.clipped());
    }

    @Test
    void foldedWithoutAMarkedPointItIsOneLine() {
        StatusPanel.Shown<String> shown = StatusPanel.shown(List.of(HEADER, STATE, CHECKING), false, 10);

        assertEquals(List.of(HEADER), shown.lines());
        assertEquals(0, shown.foldedWarnings());
        assertTrue(shown.foldable(), "there are details to unfold");
    }

    @Test
    void unfoldedItShowsEverything_warningsBeforeTheOtherDetails() {
        List<Line<String>> mixed = List.of(HEADER, STATE, NOT_VANILLA, POINT, CHECKING);

        StatusPanel.Shown<String> shown = StatusPanel.shown(mixed, true, 10);

        assertEquals(List.of(HEADER, POINT, NOT_VANILLA, STATE, CHECKING), shown.lines());
        assertEquals(0, shown.foldedWarnings());
        assertEquals(0, shown.foldedDetails());
    }

    @Test
    void itNeverTakesMoreLinesThanFitAboveTheTools_keepingTheSeedLineAndThePointFirst() {
        StatusPanel.Shown<String> shown = StatusPanel.shown(ALL, true, 4);

        assertEquals(List.of(HEADER, POINT, PORTAL, NOT_VANILLA), shown.lines());
        assertEquals(2, shown.clipped());
    }

    @Test
    void theSeedLineStaysEvenWithoutRoom() {
        StatusPanel.Shown<String> shown = StatusPanel.shown(ALL, false, 0);

        assertEquals(List.of(HEADER), shown.lines());
        assertEquals(2, shown.clipped());
    }

    @Test
    void withNothingButTheSeedLineThereIsNothingToUnfold() {
        assertFalse(StatusPanel.shown(List.of(HEADER, POINT), false, 10).foldable());
    }
}
