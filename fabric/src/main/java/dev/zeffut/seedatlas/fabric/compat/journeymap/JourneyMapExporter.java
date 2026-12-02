package dev.zeffut.seedatlas.fabric.compat.journeymap;

import dev.zeffut.seedatlas.Constants;
import dev.zeffut.seedatlas.pin.Pin;
import dev.zeffut.seedatlas.pin.WaypointExporter;
import dev.zeffut.seedatlas.seed.PlayedWorld;
import java.util.List;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.common.waypoint.Waypoint;
import journeymap.api.v2.common.waypoint.WaypointFactory;
import journeymap.api.v2.common.waypoint.WaypointGroup;
import net.minecraft.core.BlockPos;

/**
 * Exports Pins as JourneyMap Waypoints through JourneyMap's official client API v2 (ADR-0004): each Pin gets a
 * persistent Waypoint of mod {@code seedatlas}, with its name, colour, position and dimension, in a "Seed Atlas" group;
 * its handle is the Waypoint's guid.
 *
 * <p>JourneyMap keeps Waypoints per world (per save, per server and its sub-worlds), like Seed Atlas keeps Pins per
 * Seed Profile: calls are made while that world is played, so they land in JourneyMap's store of the same world. A
 * handle of another world is simply not found there (JourneyMap's guids are random UUIDs), so it never touches a
 * Waypoint of another world. Every JourneyMap type stays in this package, loaded only when JourneyMap is.
 */
public final class JourneyMapExporter implements WaypointExporter {

    /** Name of the JourneyMap group holding Seed Atlas's Waypoints. A proper name, as in the Map Mods' own lists. */
    static final String GROUP = "Seed Atlas";

    @Override
    public String id() {
        return "journeymap";
    }

    @Override
    public String displayName() {
        return "JourneyMap";
    }

    /**
     * True once JourneyMap gave its API and maps the world being played: it has a data folder for it only then
     * ({@link IClientAPI#getDataPath}), and only then are Waypoints stored at once rather than queued.
     */
    @Override
    public boolean isAvailable() {
        IClientAPI api = SeedAtlasJourneyMapPlugin.api();
        return api != null && api.getDataPath(Constants.MOD_ID) != null;
    }

    @Override
    public String create(PlayedWorld world, Pin pin) {
        IClientAPI api = api();
        Waypoint waypoint = WaypointFactory.createWaypoint(Constants.MOD_ID, new BlockPos(pin.x(), pin.y(), pin.z()), pin.name(),
            pin.dimension(), true);
        waypoint.setColor(pin.colour());
        api.addWaypoint(Constants.MOD_ID, waypoint);
        // JourneyMap's factory puts a new Waypoint in its default group; it moves (and saves) it into ours.
        group(api).addWaypoint(waypoint);
        return waypoint.getGuid();
    }

    /**
     * Brings the Waypoint up to date: JourneyMap saves only new Waypoints through its API, so it is removed and added
     * again, the same object with the same guid (the handle does not change). A Waypoint the player deleted in
     * JourneyMap is not made again.
     */
    @Override
    public String update(PlayedWorld world, Pin pin, String handle) {
        IClientAPI api = api();
        Waypoint waypoint = api.getWaypoint(Constants.MOD_ID, handle);
        if (waypoint == null) {
            return handle;
        }
        api.removeWaypoint(Constants.MOD_ID, waypoint);
        waypoint.setName(pin.name());
        waypoint.setColor(pin.colour());
        waypoint.setPos(pin.x(), pin.y(), pin.z());
        waypoint.setPrimaryDimension(pin.dimension());
        waypoint.setDimensions(List.of(waypoint.getPrimaryDimension()));
        api.addWaypoint(Constants.MOD_ID, waypoint);
        return handle;
    }

    @Override
    public void delete(PlayedWorld world, Pin pin, String handle) {
        IClientAPI api = api();
        Waypoint waypoint = api.getWaypoint(Constants.MOD_ID, handle);
        if (waypoint != null) {
            api.removeWaypoint(Constants.MOD_ID, waypoint);
        }
    }

    /** The "Seed Atlas" group of the world being played, made the first time. */
    private static WaypointGroup group(IClientAPI api) {
        WaypointGroup group = api.getWaypointGroupByName(Constants.MOD_ID, GROUP);
        if (group == null) {
            group = WaypointFactory.createWaypointGroup(Constants.MOD_ID, GROUP);
            api.addWaypointGroup(group);
        }
        return group;
    }

    private static IClientAPI api() {
        IClientAPI api = SeedAtlasJourneyMapPlugin.api();
        if (api == null) {
            throw new IllegalStateException("JourneyMap has not initialized Seed Atlas's plugin");
        }
        return api;
    }
}
