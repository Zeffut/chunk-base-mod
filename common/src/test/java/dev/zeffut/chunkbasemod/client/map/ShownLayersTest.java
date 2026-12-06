package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.SettingsStore;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.world.VanillaDimensions;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ticket 36: a Layer shown or hidden in the sidebar of the map is one state, its default, kept in the settings file. */
class ShownLayersTest {

    @TempDir
    Path dir;

    @Test
    void theLayersShownAreThoseShownByDefault() {
        SettingsStore store = new SettingsStore(dir.resolve("chunkbasemod.properties"));
        ShownLayers shown = new ShownLayers(store);

        for (Layer layer : Layer.values()) {
            assertEquals(layer.shownByDefault(), shown.contains(layer), layer.name());
        }
    }

    @Test
    void aLayerToggledInTheSidebarChangesItsDefault_readBackAfterARestart() {
        Path file = dir.resolve("chunkbasemod.properties");
        ShownLayers shown = new ShownLayers(new SettingsStore(file));

        shown.set(Layer.VILLAGE, false);
        shown.set(Layer.SLIME_CHUNKS, true);

        assertFalse(shown.contains(Layer.VILLAGE));
        assertTrue(shown.contains(Layer.SLIME_CHUNKS));
        SettingsStore afterRestart = new SettingsStore(file);
        assertFalse(afterRestart.get().shownByDefault(Layer.VILLAGE));
        assertTrue(afterRestart.get().shownByDefault(Layer.SLIME_CHUNKS));
        assertFalse(new ShownLayers(afterRestart).contains(Layer.VILLAGE), "the map opens with the village Layer hidden");
    }

    @Test
    void aDefaultChangedInTheSettingsTabIsWhatTheOpenMapShows() {
        SettingsStore store = new SettingsStore(dir.resolve("chunkbasemod.properties"));
        ShownLayers shown = new ShownLayers(store);
        assertTrue(shown.contains(Layer.BIOMES));

        store.update(settings -> settings.withShownByDefault(Layer.BIOMES, false));

        assertFalse(shown.contains(Layer.BIOMES));
        assertFalse(shown.all().contains(Layer.BIOMES));
    }

    @Test
    void allOrNoneIsOneChangeSavedOnce() {
        SettingsStore store = new SettingsStore(dir.resolve("chunkbasemod.properties"));
        List<Object> changes = new ArrayList<>();
        store.onChange(changes::add);
        ShownLayers shown = new ShownLayers(store);

        shown.setAll(Layer.featureKindsIn(VanillaDimensions.OVERWORLD), false);

        assertEquals(1, changes.size());
        for (Layer layer : Layer.featureKindsIn(VanillaDimensions.OVERWORLD)) {
            assertFalse(shown.contains(layer), layer.name());
        }
        assertTrue(shown.contains(Layer.BIOMES), "All and None leave the biomes as they are");
    }
}
