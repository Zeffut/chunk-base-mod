package dev.zeffut.chunkbasemod.client.map;

import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Where the {@link LayerSidebar} goes on a screen of a given size (ticket 31), in GUI pixels: as wide as its longest
 * name with the "zoom in" mark (at least {@link #MIN_WIDTH}, at most {@link #MAX_SHARE} of the screen and
 * {@link #MAX_WIDTH}); rows of {@link #MAX_ROW} that get as compact as {@link #MIN_ROW} before the list scrolls; and,
 * only when it scrolls, a scrollbar in its own gutter on the right, never over a name.
 *
 * @param width        the sidebar's width, scrollbar gutter included
 * @param rowHeight    the height of a row
 * @param visibleRows  how many rows show at once
 * @param scrolls      true if some rows do not fit and the list scrolls
 */
record SidebarLayout(int width, int rowHeight, int visibleRows, boolean scrolls) {

    static final int TOP = 26;
    static final int HEADER_HEIGHT = 14;
    /** The top of the first row, under the "All / None / »" header. */
    static final int ROWS_TOP = TOP + HEADER_HEIGHT + 2;
    static final int BOTTOM_MARGIN = 2;
    static final int MIN_WIDTH = 128;
    static final int MAX_WIDTH = 200;
    static final double MAX_SHARE = 0.4;
    static final int MAX_ROW = 13;
    static final int MIN_ROW = 10;
    /** Where a row's name starts: after the check box and the icon. */
    static final int TEXT_X = 29;
    static final int RIGHT_PADDING = 2;
    /** Room for the "zoom in" mark after a name (a Layer on but hidden at this zoom). */
    static final int ZOOM_MARK = 9;
    static final int SCROLLBAR = 5;
    static final int SCROLLBAR_GUTTER = SCROLLBAR + 1;
    static final String ELLIPSIS = "...";

    /** The layout of a sidebar listing names of {@code labelWidths} on a screen of this size. */
    static SidebarLayout of(int screenWidth, int screenHeight, List<Integer> labelWidths) {
        int rows = labelWidths.size();
        int room = Math.max(0, screenHeight - ROWS_TOP - BOTTOM_MARGIN);
        int rowHeight = rows == 0 ? MAX_ROW : Math.clamp(room / rows, MIN_ROW, MAX_ROW);
        int visibleRows = Math.min(rows, room / rowHeight);
        boolean scrolls = visibleRows < rows;
        int longest = labelWidths.stream().mapToInt(Integer::intValue).max().orElse(0);
        int needed = TEXT_X + longest + ZOOM_MARK + RIGHT_PADDING + (scrolls ? SCROLLBAR_GUTTER : 0);
        int maxWidth = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, (int) (screenWidth * MAX_SHARE)));
        return new SidebarLayout(Math.clamp(needed, MIN_WIDTH, maxWidth), rowHeight, visibleRows, scrolls);
    }

    /** The width of a row: the sidebar less the scrollbar's gutter when it scrolls. */
    int rowWidth() {
        return width - (scrolls ? SCROLLBAR_GUTTER : 0);
    }

    /** The width left for a row's name, with or without the "zoom in" mark after it. */
    int labelSpace(boolean zoomMark) {
        return rowWidth() - TEXT_X - RIGHT_PADDING - (zoomMark ? ZOOM_MARK : 0);
    }

    /** The highest first row shown when scrolled to the end, for a list of {@code rows}. */
    int maxFirstRow(int rows) {
        return Math.max(0, rows - visibleRows);
    }

    /** {@code name} if it fits in {@code maxWidth}, else as much of it as fits followed by {@link #ELLIPSIS}. */
    static String fit(String name, int maxWidth, ToIntFunction<String> width) {
        if (width.applyAsInt(name) <= maxWidth) {
            return name;
        }
        int room = maxWidth - width.applyAsInt(ELLIPSIS);
        int end = name.length();
        while (end > 0 && width.applyAsInt(name.substring(0, end)) > room) {
            end--;
        }
        return name.substring(0, end).stripTrailing() + ELLIPSIS;
    }
}
