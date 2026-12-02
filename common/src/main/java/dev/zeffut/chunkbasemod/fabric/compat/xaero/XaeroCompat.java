package dev.zeffut.chunkbasemod.fabric.compat.xaero;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.fabric.compat.WaypointCatchUps;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * The optional Xaero's Minimap integration (ticket 12): registered at client start only when Xaero's Minimap (or its
 * Fair-Play edition, same classes) is loaded. Besides the adapter, it gives every Pin again to Xaero's whenever Xaero's
 * has a new world container ready (third-party waypoints live in memory only) or the player turns the export back on
 * ({@link WaypointCatchUps}).
 */
public final class XaeroCompat {

    /** The mod ids of Xaero's Minimap and of its Fair-Play edition. */
    public static final List<String> MOD_IDS = List.of("xaerominimap", "xaerominimapfair");

    private static @Nullable XaeroWaypointExporter exporter;

    private XaeroCompat() {
    }

    /** Registers the adapter if {@code isModLoaded} says Xaero's Minimap is loaded; does nothing otherwise. */
    public static void registerIfLoaded(Predicate<String> isModLoaded) {
        if (MOD_IDS.stream().noneMatch(isModLoaded)) {
            return;
        }
        XaeroWaypointExporter adapter = new XaeroWaypointExporter();
        exporter = adapter;
        // A new world container is a new Xaero's session or world: it has none of the Waypoints of the last one.
        WaypointCatchUps.register(adapter, adapter::worldContainer,
            "Chunk Base Mod: could not reach Xaero's Minimap; its Waypoints get the Pins again no more");
        Constants.LOG.info("Chunk Base Mod: Pins are exported to Xaero's Minimap");
    }

    /** The adapter, when Xaero's Minimap is loaded. */
    public static Optional<XaeroWaypointExporter> exporter() {
        return Optional.ofNullable(exporter);
    }
}
