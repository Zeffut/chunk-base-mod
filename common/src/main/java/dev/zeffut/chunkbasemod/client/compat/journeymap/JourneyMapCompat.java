package dev.zeffut.chunkbasemod.client.compat.journeymap;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.client.compat.WaypointCatchUps;
import dev.zeffut.chunkbasemod.pin.Pins;
import java.util.function.Predicate;

/**
 * The optional JourneyMap integration (ticket 11): registered at client start only when JourneyMap is loaded. Besides
 * the adapter, it catches up once whenever JourneyMap starts mapping a world whose Pins are open, or the player turns
 * the export to JourneyMap back on: every Pin is given again ({@link Pins#reexport}), so a Pin made while JourneyMap
 * was not ready, or while its export was off, gets its Waypoint ({@link WaypointCatchUps}).
 *
 * <p>JourneyMap keeps its Waypoints itself (unlike Xaero's), so catching up is mostly a no-op: a Pin whose Waypoint
 * JourneyMap still has is left as it is ({@link JourneyMapExporter#update} changes nothing when nothing differs), and a
 * Pin whose Waypoint JourneyMap no longer has keeps its handle and gets no new Waypoint. Only a Pin without a handle
 * gets a new one. Nothing is ever duplicated. A Waypoint the player deletes in JourneyMap's screens deletes its Pin
 * (ticket 38, {@link JourneyMapExporter#deletedByPlayer}).
 */
public final class JourneyMapCompat {

    /** JourneyMap's mod id. */
    public static final String MOD_ID = "journeymap";

    private JourneyMapCompat() {
    }

    /** Registers the adapter if {@code isModLoaded} says JourneyMap is loaded; does nothing otherwise. */
    public static void registerIfLoaded(Predicate<String> isModLoaded) {
        if (!isModLoaded.test(MOD_ID)) {
            return;
        }
        JourneyMapExporter adapter = new JourneyMapExporter();
        // JourneyMap's data path for Chunk Base Mod names the world it maps.
        WaypointCatchUps.register(adapter, adapter::mappedWorld,
            "Chunk Base Mod: could not reach JourneyMap; Pins made while it was not ready are exported no more");
        Constants.LOG.info("Chunk Base Mod: Pins are exported to JourneyMap");
    }
}
