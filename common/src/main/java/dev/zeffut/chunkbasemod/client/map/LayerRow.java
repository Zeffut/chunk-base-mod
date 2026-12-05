package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.map.Layer;
import java.util.List;

/**
 * A row of the Layer sidebar as it is drawn now (tests and tooling, ticket 31).
 *
 * @param layer     the Layer the row shows or hides
 * @param state     shown, on but hidden at this zoom, or off
 * @param name      the Layer's full translated name
 * @param drawnName the name as drawn: {@code name}, or its start followed by "..." when it does not fit
 * @param tooltip   the lines of the row's tooltip (the full name, then what the state means)
 * @param visible   false while scrolled out of view
 * @param x         left edge, GUI pixels
 * @param y         top edge, GUI pixels
 * @param width     width without the scrollbar's gutter, GUI pixels
 * @param height    height, GUI pixels
 */
public record LayerRow(Layer layer, State state, String name, String drawnName, List<String> tooltip, boolean visible, int x, int y, int width,
                       int height) {

    /** What a row says about its Layer. */
    public enum State {
        /** On and drawn at this zoom. */
        SHOWN,
        /** On, but left out at this zoom (icons that would pile up, chunks too small to see): zoom in to see it. */
        HIDDEN_AT_THIS_ZOOM,
        /** Off. */
        OFF
    }

    /** True if the name is cut short ("..."). */
    public boolean ellipsized() {
        return !drawnName.equals(name);
    }
}
