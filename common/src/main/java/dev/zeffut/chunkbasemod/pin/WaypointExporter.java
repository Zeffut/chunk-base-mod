package dev.zeffut.chunkbasemod.pin;

import dev.zeffut.chunkbasemod.seed.PlayedWorld;

/**
 * The adapter between Chunk Base Mod and one Map Mod (ADR-0004): it turns a {@link Pin} into a Waypoint of that Map Mod
 * and back out. One implementation per Map Mod, compiled against it {@code compileOnly} and registered with
 * {@link WaypointExport#register} only when the Map Mod is loaded (ticket 11: JourneyMap, ticket 12: Xaero's).
 *
 * <p>Every call happens on the game's client thread. Any exception (an API changed by a Map Mod update, a missing
 * class...) is caught by {@link WaypointExport}: it is logged once and the adapter is disabled for the rest of the
 * session; neither the Pin operation nor the other adapters are affected. So an adapter may simply throw.
 *
 * <p>The handle returned by {@link #create} is whatever lets the adapter find its Waypoint again (an id, a name...),
 * as text: it is stored with the Pin in the Seed Profile, so a Pin deleted after a restart still deletes its Waypoint.
 */
public interface WaypointExporter {

    /**
     * Stable identifier, lower case ({@code journeymap}, {@code xaero}): the key of the Pin-to-Waypoint mapping in the
     * Seed Profiles and of the setting {@code export.<id>.enabled}. Never change it once released.
     */
    String id();

    /** The Map Mod's name, shown in the Settings tab (a proper name, not translated): "JourneyMap". */
    String displayName();

    /**
     * True if Waypoints can be made now: the Map Mod is loaded and its integration usable (e.g. its API answered, a
     * world is open in it). Asked before each export; false skips this adapter without disabling it.
     */
    boolean isAvailable() throws Exception;

    /** Creates the Waypoint of {@code pin} in the Map Mod, for the world being played; returns its handle. */
    String create(PlayedWorld world, Pin pin) throws Exception;

    /**
     * Brings the Waypoint {@code handle} up to date with {@code pin} (renamed); returns its handle, the same or a new
     * one if the Map Mod had to replace it.
     */
    String update(PlayedWorld world, Pin pin, String handle) throws Exception;

    /** Deletes the Waypoint {@code handle} made for {@code pin}; a Waypoint already gone is not an error. */
    void delete(PlayedWorld world, Pin pin, String handle) throws Exception;

    /**
     * True if the player deleted, inside the Map Mod, the Waypoint {@code handle} made for {@code pin} (ticket 38): the
     * Pin then follows ({@link Pins#followDeletions}). Only on a clear sign of it from the Map Mod, never because the
     * Waypoint is merely missing (another world, dimension or sub-world loaded, the Map Mod not ready...): in doubt,
     * false. Asked often (each client tick, for each Pin with a Waypoint here), so cheap; only while the adapter is usable
     * and receives Pins. By default never: a Map Mod whose deletions are not followed.
     */
    default boolean deletedByPlayer(PlayedWorld world, Pin pin, String handle) throws Exception {
        return false;
    }
}
