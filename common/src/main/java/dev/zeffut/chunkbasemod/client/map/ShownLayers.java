package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.SettingsStore;
import dev.zeffut.chunkbasemod.map.Layer;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * The Layers drawn on the Seed Map: one state per Layer, its default in the settings ({@code layer.<id>.default},
 * ticket 36). Showing or hiding a Layer in the sidebar changes that default, saved at once, so the map opens again as
 * it was left and the Settings tab shows the same; a default changed in the Settings tab applies to the open map.
 */
final class ShownLayers {

    private final SettingsStore store;
    /** The settings {@link #shown} was read from: read again only when they change, not at every frame. */
    private Settings readFrom;
    private Set<Layer> shown = Set.of();

    ShownLayers(SettingsStore store) {
        this.store = store;
    }

    boolean contains(Layer layer) {
        return all().contains(layer);
    }

    /** The Layers shown now (a snapshot). */
    Set<Layer> all() {
        Settings settings = store.get();
        if (settings != readFrom) {
            EnumSet<Layer> layers = EnumSet.noneOf(Layer.class);
            for (Layer layer : Layer.values()) {
                if (settings.shownByDefault(layer)) {
                    layers.add(layer);
                }
            }
            shown = Collections.unmodifiableSet(layers);
            readFrom = settings;
        }
        return shown;
    }

    /** Shows or hides {@code layer}, here and whenever the map opens. */
    void set(Layer layer, boolean shownNow) {
        setAll(Set.of(layer), shownNow);
    }

    /** Shows or hides every Layer of {@code layers} ("All" and "None" of the sidebar), in one change of the settings. */
    void setAll(Collection<Layer> layers, boolean shownNow) {
        store.update(settings -> {
            Settings changed = settings;
            for (Layer layer : layers) {
                changed = changed.withShownByDefault(layer, shownNow);
            }
            return changed;
        });
    }
}
