package dev.zeffut.chunkbasemod.client.compat;

import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.pin.WaypointCatchUp;
import dev.zeffut.chunkbasemod.pin.WaypointExporter;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Wires a Map Mod adapter into the game: registered with the Waypoint Export, and caught up ({@link WaypointCatchUp})
 * at the end of every client tick ({@link #tick}) and on every settings change. The Pins it deletes because the player
 * deleted their Waypoints in the Map Mod are told to the player, with an Undo ({@link MapModDeletions}, ticket 38). Each Map Mod integration (Xaero's, JourneyMap) only
 * says what the world it maps is.
 */
public final class WaypointCatchUps {

    private static final List<WaypointCatchUp> CATCH_UPS = new CopyOnWriteArrayList<>();

    private WaypointCatchUps() {
    }

    /**
     * Registers {@code adapter} and its catch-up; {@code unreachable} is logged once if {@code mappedWorld} throws.
     */
    public static WaypointCatchUp register(WaypointExporter adapter, WaypointCatchUp.MappedWorld mappedWorld, String unreachable) {
        SeedSession.waypointExport().register(adapter);
        WaypointCatchUp catchUp = new WaypointCatchUp(adapter.id(), SeedSession.waypointExport(), SeedSession.settings().get(),
            mappedWorld, unreachable);
        SeedSession.settings().onChange(catchUp::settingsChanged);
        catchUp.onDeletedInMapMod(MapModDeletions::deleted);
        CATCH_UPS.add(catchUp);
        return catchUp;
    }

    /** At the end of every client tick: each registered catch-up, in registration order. */
    public static void tick() {
        CATCH_UPS.forEach(catchUp -> catchUp.tick(SeedSession.pins()));
    }
}
