package dev.zeffut.chunkbasemod.client.compat.journeymap;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.WaypointExporter;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import java.io.File;
import java.util.List;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.common.waypoint.Waypoint;
import journeymap.api.v2.common.waypoint.WaypointFactory;
import journeymap.api.v2.common.waypoint.WaypointGroup;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * Exports Pins as JourneyMap Waypoints through JourneyMap's official client API v2 (ADR-0004): each Pin gets a
 * persistent Waypoint of mod {@code chunkbasemod}, with its name, colour, position and dimension, in a "Chunk Base Mod" group;
 * its handle is the Waypoint's guid.
 *
 * <p>JourneyMap keeps Waypoints per world (per save, per server and its sub-worlds), like Chunk Base Mod keeps Pins per
 * Seed Profile: calls are made while that world is played, so they land in JourneyMap's store of the same world. A
 * handle of another world is simply not found there (JourneyMap's guids are random UUIDs), so it never touches a
 * Waypoint of another world. Every JourneyMap type stays in this package, loaded only when JourneyMap is.
 */
public final class JourneyMapExporter implements WaypointExporter {

    /** The id of the adapter: of its setting {@code export.journeymap.enabled} and of its handles in the Seed Profiles. */
    public static final String ID = "journeymap";

    /** Name of the JourneyMap group holding Chunk Base Mod's Waypoints. A proper name, as in the Map Mods' own lists. */
    static final String GROUP = "Chunk Base Mod";

    @Override
    public String id() {
        return ID;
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
        return mappedWorld() != null;
    }

    /**
     * The world JourneyMap maps now (its data folder for Chunk Base Mod), or null when it maps none yet or has not given
     * its API: a different value means a different world, for {@link JourneyMapCompat}'s catch-up.
     */
    @Nullable File mappedWorld() {
        IClientAPI api = ChunkBaseModJourneyMapPlugin.api();
        return api == null ? null : api.getDataPath(Constants.MOD_ID);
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
     * again, the same object with the same guid (the handle does not change). A Waypoint already up to date is left
     * alone, so catching up ({@link JourneyMapCompat}) rewrites nothing. A Waypoint the player deleted in JourneyMap is
     * not made again: the handle is kept, the Pin stays without a Waypoint.
     */
    @Override
    public String update(PlayedWorld world, Pin pin, String handle) {
        IClientAPI api = api();
        Waypoint waypoint = api.getWaypoint(Constants.MOD_ID, handle);
        if (waypoint == null || upToDate(waypoint, pin)) {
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

    private static boolean upToDate(Waypoint waypoint, Pin pin) {
        String dimension = pin.dimension().identifier().toString();
        return waypoint.getName().equals(pin.name())
            && (waypoint.getColor() & 0xFFFFFF) == (pin.colour() & 0xFFFFFF)
            && waypoint.getBlockPos().equals(new BlockPos(pin.x(), pin.y(), pin.z()))
            && dimension.equals(waypoint.getPrimaryDimension())
            && List.of(dimension).equals(List.copyOf(waypoint.getDimensions()));
    }

    /** The "Chunk Base Mod" group of the world being played, made the first time. */
    private static WaypointGroup group(IClientAPI api) {
        WaypointGroup group = api.getWaypointGroupByName(Constants.MOD_ID, GROUP);
        if (group == null) {
            group = WaypointFactory.createWaypointGroup(Constants.MOD_ID, GROUP);
            api.addWaypointGroup(group);
        }
        return group;
    }

    private static IClientAPI api() {
        IClientAPI api = ChunkBaseModJourneyMapPlugin.api();
        if (api == null) {
            throw new IllegalStateException("JourneyMap has not initialized Chunk Base Mod's plugin");
        }
        return api;
    }
}
