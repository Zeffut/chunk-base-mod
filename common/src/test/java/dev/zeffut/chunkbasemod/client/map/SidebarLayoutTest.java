package dev.zeffut.chunkbasemod.client.map;

import java.util.Collections;
import java.util.List;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Layer sidebar's layout (ticket 31): width from the longest name, row height from the room, scrolling, "…". */
class SidebarLayoutTest {

    /** Six GUI pixels per character, like most of Minecraft's font. */
    private static final ToIntFunction<String> SIX_PER_CHAR = text -> 6 * text.length();

    private static List<Integer> labels(int count, int width) {
        return Collections.nCopies(count, width);
    }

    @Test
    void shortNamesKeepTheMinimumWidth() {
        SidebarLayout layout = SidebarLayout.of(427, 400, labels(5, 30));
        assertEquals(SidebarLayout.MIN_WIDTH, layout.width());
    }

    @Test
    void theSidebarGrowsToTheLongestName_soItFitsWithItsZoomMark() {
        SidebarLayout layout = SidebarLayout.of(960, 540, List.of(40, 120, 60));
        assertFalse(layout.scrolls());
        assertEquals(120, layout.labelSpace(true), "the longest name fits even with the zoom mark");
        assertTrue(layout.width() > SidebarLayout.MIN_WIDTH);
    }

    @Test
    void theWidthIsCappedToAShareOfTheScreen() {
        SidebarLayout layout = SidebarLayout.of(427, 400, List.of(400));
        assertEquals((int) (427 * SidebarLayout.MAX_SHARE), layout.width());
        assertTrue(layout.labelSpace(false) < 400);
        SidebarLayout wide = SidebarLayout.of(3000, 400, List.of(400));
        assertEquals(SidebarLayout.MAX_WIDTH, wide.width());
    }

    @Test
    void aNarrowScreenStillGetsTheMinimumWidth() {
        assertEquals(SidebarLayout.MIN_WIDTH, SidebarLayout.of(200, 400, List.of(400)).width());
    }

    @Test
    void roomyScreensKeepFullRows() {
        SidebarLayout layout = SidebarLayout.of(960, 540, labels(21, 80));
        assertEquals(SidebarLayout.MAX_ROW, layout.rowHeight());
        assertEquals(21, layout.visibleRows());
        assertFalse(layout.scrolls());
    }

    @Test
    void rowsGetCompactBeforeTheListScrolls_1920x1080AtGuiScale4() {
        // 1920 x 1080 at the automatic GUI scale (4): 480 x 270 GUI pixels, 21 Overworld Layers.
        SidebarLayout layout = SidebarLayout.of(480, 270, labels(21, 80));
        assertFalse(layout.scrolls(), "every row fits once compact");
        assertEquals(21, layout.visibleRows());
        assertTrue(layout.rowHeight() < SidebarLayout.MAX_ROW && layout.rowHeight() >= SidebarLayout.MIN_ROW);
        assertTrue(SidebarLayout.ROWS_TOP + 21 * layout.rowHeight() <= 270, "the last row is on the screen");
    }

    @Test
    void theListScrollsOnlyWhenEvenCompactRowsDoNotFit_854x480AtGuiScale2() {
        SidebarLayout layout = SidebarLayout.of(427, 240, labels(21, 80));
        assertTrue(layout.scrolls());
        assertEquals(SidebarLayout.MIN_ROW, layout.rowHeight());
        assertTrue(SidebarLayout.ROWS_TOP + layout.visibleRows() * layout.rowHeight() <= 240);
        assertTrue(SidebarLayout.ROWS_TOP + (layout.visibleRows() + 1) * layout.rowHeight() > 240 - SidebarLayout.BOTTOM_MARGIN,
            "as many rows as fit");
        assertEquals(21 - layout.visibleRows(), layout.maxFirstRow(21));
    }

    @Test
    void theScrollbarTakesItsOwnGutter_notTheNamesRoom() {
        SidebarLayout roomy = SidebarLayout.of(427, 600, labels(21, 110));
        SidebarLayout scrolling = SidebarLayout.of(427, 240, labels(21, 110));
        assertEquals(110, roomy.labelSpace(true));
        assertEquals(110, scrolling.labelSpace(true), "the sidebar widens by the gutter rather than cutting names");
        assertEquals(roomy.width() + SidebarLayout.SCROLLBAR_GUTTER, scrolling.width());
    }

    @Test
    void aNameThatFitsIsDrawnWhole() {
        assertEquals("Villages", SidebarLayout.fit("Villages", 48, SIX_PER_CHAR));
    }

    @Test
    void aNameThatDoesNotFitEndsWithAnEllipsis() {
        String fitted = SidebarLayout.fit("Monuments océaniques", 78, SIX_PER_CHAR);
        assertTrue(fitted.endsWith(SidebarLayout.ELLIPSIS), fitted);
        assertTrue(SIX_PER_CHAR.applyAsInt(fitted) <= 78, fitted);
        assertEquals("Monuments" + SidebarLayout.ELLIPSIS, fitted, "as much of the name as fits, without a trailing space");
    }

    @Test
    void noRoomAtAllLeavesTheEllipsisOnly() {
        assertEquals(SidebarLayout.ELLIPSIS, SidebarLayout.fit("Monuments", 3, SIX_PER_CHAR));
    }
}
