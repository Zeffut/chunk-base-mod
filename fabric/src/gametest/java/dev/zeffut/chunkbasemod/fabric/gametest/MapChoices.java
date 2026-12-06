package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.map.Layer;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.level.Level;

/**
 * Since ticket 36 the map's choices (Layers shown, folded sidebar, zoom, highlighted biomes, Nearest kinds) are kept in
 * the settings file, from one test to the next and from one run to the next: every client GameTest starts from their
 * defaults.
 */
final class MapChoices {

    private MapChoices() {
    }

    /** Puts the map's choices back to the defaults of a new settings file. */
    static void reset(ClientGameTestContext context) {
        context.runOnClient(mc -> SeedSession.settings().update(MapChoices::defaults));
    }

    static Settings defaults(Settings settings) {
        Settings reset = settings.withZoom(Settings.DEFAULTS.zoom()).withSidebarFolded(false);
        for (Layer layer : Layer.values()) {
            reset = reset.withShownByDefault(layer, layer.shownByDefault());
        }
        for (var dimension : List.of(Level.OVERWORLD, Level.NETHER, Level.END)) {
            reset = reset.withHighlightedBiomes(dimension, Set.of()).withNearestKinds(dimension, Settings.DEFAULTS.nearestKinds(dimension));
        }
        return reset;
    }
}
