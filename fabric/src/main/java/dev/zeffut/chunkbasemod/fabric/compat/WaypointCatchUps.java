package dev.zeffut.chunkbasemod.fabric.compat;

import dev.zeffut.chunkbasemod.fabric.seed.SeedSession;
import dev.zeffut.chunkbasemod.pin.WaypointCatchUp;
import dev.zeffut.chunkbasemod.pin.WaypointExporter;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/**
 * Wires a Map Mod adapter into the game: registered with the Waypoint Export, and caught up ({@link WaypointCatchUp})
 * at the end of every client tick and on every settings change. Each Map Mod integration (Xaero's, JourneyMap) only
 * says what the world it maps is.
 */
public final class WaypointCatchUps {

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
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> catchUp.tick(SeedSession.pins()));
        return catchUp;
    }
}
