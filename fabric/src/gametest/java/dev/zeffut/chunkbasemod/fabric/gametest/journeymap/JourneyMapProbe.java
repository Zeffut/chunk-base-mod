package dev.zeffut.chunkbasemod.fabric.gametest.journeymap;

import java.util.List;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.common.JourneyMapPlugin;
import journeymap.api.v2.common.waypoint.Waypoint;
import journeymap.api.v2.common.waypoint.WaypointGroup;
import org.jspecify.annotations.Nullable;

/**
 * The GameTest mod's own JourneyMap plugin (entrypoint {@code journeymap} of the GameTest mod), to look at JourneyMap's
 * Waypoints from outside Chunk Base Mod, through JourneyMap's public client API. Only loaded by JourneyMap; the tests reach
 * it through {@link #waypoints} and {@link #isMapping}, which hand back plain values, so a test class never refers to
 * a JourneyMap type and still loads without JourneyMap.
 */
@JourneyMapPlugin(apiVersion = IClientAPI.API_VERSION)
public final class JourneyMapProbe implements IClientPlugin {

    private static final String MOD_ID = "chunkbasemod-gametest";
    private static volatile @Nullable IClientAPI api;

    /**
     * A JourneyMap Waypoint, as JourneyMap reports it: coordinates in its own dimension, {@code colour} RGB, {@code group}
     * the name of its group.
     */
    public record JmWaypoint(String guid, String name, int x, int y, int z, String dimension, List<String> dimensions, int colour,
                             @Nullable String group) {
    }

    @Override
    public String getModId() {
        return MOD_ID;
    }

    @Override
    public void initialize(IClientAPI jmClientApi) {
        api = jmClientApi;
    }

    /** True once JourneyMap was given its API and maps the world being played (it then stores Waypoints). */
    public static boolean isMapping() {
        IClientAPI client = api;
        return client != null && client.getDataPath(MOD_ID) != null;
    }

    /** The Waypoints JourneyMap holds for mod {@code modId}, in the world being played. */
    public static List<JmWaypoint> waypoints(String modId) {
        return api().getWaypoints(modId).stream().map(JourneyMapProbe::describe).toList();
    }

    /** The guids of all the Waypoints JourneyMap holds for {@code dimension} ({@code minecraft:the_nether}...). */
    public static List<String> guidsIn(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension) {
        return api().getAllWaypoints(dimension).stream().map(Waypoint::getGuid).toList();
    }

    /**
     * Deletes the Waypoint {@code guid} of mod {@code modId} in JourneyMap, as a player deleting it in JourneyMap's
     * Waypoint list would; false if JourneyMap has no such Waypoint.
     */
    public static boolean delete(String modId, String guid) {
        Waypoint waypoint = api().getWaypoint(modId, guid);
        if (waypoint == null) {
            return false;
        }
        api().removeWaypoint(modId, waypoint);
        return true;
    }

    /** JourneyMap's id of the world being played (its Waypoints are kept per world). */
    public static String worldId() {
        return api().getWorldId();
    }

    private static JmWaypoint describe(Waypoint waypoint) {
        WaypointGroup group = api().getWaypointGroup(waypoint.getGroupId());
        // getBlockPos: the stored coordinates, in the Waypoint's own dimension (getX/getZ are scaled by 8 for a Nether
        // Waypoint seen from another dimension).
        net.minecraft.core.BlockPos pos = waypoint.getBlockPos();
        return new JmWaypoint(waypoint.getGuid(), waypoint.getName(), pos.getX(), pos.getY(), pos.getZ(),
            waypoint.getPrimaryDimension(), List.copyOf(waypoint.getDimensions()), waypoint.getColor() & 0xFFFFFF,
            group == null ? null : group.getName());
    }

    private static IClientAPI api() {
        IClientAPI client = api;
        if (client == null) {
            throw new AssertionError("expected: JourneyMap initialized the GameTest mod's plugin");
        }
        return client;
    }
}
