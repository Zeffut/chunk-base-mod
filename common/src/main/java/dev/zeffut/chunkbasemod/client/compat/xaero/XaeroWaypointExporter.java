package dev.zeffut.chunkbasemod.client.compat.xaero;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.WaypointExporter;
import dev.zeffut.chunkbasemod.pin.WaypointStyle;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import java.util.Arrays;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.hud.minimap.BuiltInHudModules;
import xaero.hud.minimap.module.MinimapSession;
import xaero.hud.minimap.waypoint.WaypointColor;
import xaero.hud.minimap.waypoint.WaypointPurpose;
import xaero.hud.minimap.waypoint.thirdparty.ThirdPartyWaypoints;
import xaero.hud.minimap.world.container.MinimapWorldRootContainer;
import xaero.hud.path.XaeroPath;

/**
 * Exports Pins as Waypoints of Xaero's Minimap, which Xaero's World Map shows too (ticket 12, ADR-0004).
 *
 * <p>Xaero's has no public API: this uses its "third-party waypoints" (the way its own Waystones support adds
 * waypoints), and only this package touches Xaero's classes. Each Pin is a waypoint of the origin
 * {@code chunkbasemod:pins}, under the Pin's id, in the container of the Pin's dimension in the root container of the
 * world being played. Such waypoints are listed and drawn like the player's own (minimap, World Map, in world), in a
 * group of their own, but Xaero's keeps them in memory only: {@link XaeroCompat} gives every Pin again once Xaero's has
 * a world ready ({@code Pins#reexport}). The player's own waypoint sets are never touched.
 *
 * <p>Xaero's lets the player delete such a waypoint in its waypoint list or in its World Map: it is not removed, only
 * marked deleted ({@code Waypoint#isThirdPartyDeleted}, kept in Xaero's config of that world) and hidden. That mark is
 * the clear sign {@link #deletedByPlayer} looks for (ticket 38): a waypoint merely missing (another world, a
 * dimension not loaded yet) is never one.
 *
 * <p>The handle is the Pin's id, the waypoint's id in that origin. Any error (an internal changed by an update of
 * Xaero's: {@link LinkageError}, a {@link ClassCastException}...) is thrown to the Waypoint Export, which disables the
 * adapter for the session.
 */
public final class XaeroWaypointExporter implements WaypointExporter {

    /** The id of the adapter: of its setting {@code export.xaero.enabled} and of its handles in the Seed Profiles. */
    public static final String ID = "xaero";
    /** The origin of Chunk Base Mod's third-party waypoints in Xaero's. */
    public static final Identifier ORIGIN = Identifier.fromNamespaceAndPath(Constants.MOD_ID, "pins");

    private @Nullable List<Integer> palette;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Xaero's Minimap";
    }

    @Override
    public boolean isAvailable() {
        return root() != null;
    }

    @Override
    public String create(PlayedWorld world, Pin pin) {
        waypoints(pin.dimension()).add(pin.id(), waypoint(pin));
        return pin.id();
    }

    @Override
    public String update(PlayedWorld world, Pin pin, String handle) {
        // Adding under the same id replaces the waypoint, or remakes it if Xaero's no longer has it (a new session).
        waypoints(pin.dimension()).add(handle, waypoint(pin));
        return handle;
    }

    @Override
    public void delete(PlayedWorld world, Pin pin, String handle) {
        waypoints(pin.dimension()).remove(handle);
    }

    /**
     * True if the player deleted the Pin's waypoint in Xaero's (its waypoint list, its World Map): Xaero's marks it
     * deleted and keeps it, hidden. False when Xaero's has no world ready, no container of that dimension in the world
     * it has, or no such waypoint: never a deletion by default. Nothing is made while looking.
     */
    @Override
    public boolean deletedByPlayer(PlayedWorld world, Pin pin, String handle) {
        MinimapWorldRootContainer root = root();
        if (root == null) {
            return false;
        }
        XaeroPath path = root.getPath().resolve(root.getSession().getDimensionHelper().getDimensionDirectoryName(pin.dimension()));
        if (!root.containsSubContainer(path)) {
            return false;
        }
        Waypoint waypoint = root.addSubContainer(path).getThirdPartyWaypointManager().get(ORIGIN).get(handle);
        return waypoint != null && waypoint.isThirdParty() && waypoint.isThirdPartyDeleted();
    }

    /**
     * Xaero's container of the waypoints of the world being played (its "auto" root container), or null while Xaero's
     * has no world ready. A new one means Xaero's forgot the third-party waypoints.
     */
    @Nullable Object worldContainer() {
        return root();
    }

    /** Chunk Base Mod's waypoint {@code id} in {@code dimension}, as Xaero's has it, if any (for the tests). */
    public @Nullable Waypoint find(ResourceKey<Level> dimension, String id) {
        return root() == null ? null : waypoints(dimension).get(id);
    }

    private static @Nullable MinimapWorldRootContainer root() {
        MinimapSession session = BuiltInHudModules.MINIMAP.getCurrentSession();
        return session == null ? null : session.getWorldManager().getAutoRootContainer();
    }

    /** Chunk Base Mod's third-party waypoints in the container of {@code dimension}, made if needed. */
    private static ThirdPartyWaypoints waypoints(ResourceKey<Level> dimension) {
        MinimapWorldRootContainer root = root();
        if (root == null) {
            throw new IllegalStateException("Xaero's Minimap has no world ready");
        }
        String directory = root.getSession().getDimensionHelper().getDimensionDirectoryName(dimension);
        return root.addSubContainer(root.getPath().resolve(directory)).getThirdPartyWaypointManager().get(ORIGIN);
    }

    private Waypoint waypoint(Pin pin) {
        WaypointColor[] colours = WaypointColor.values();
        if (palette == null) {
            palette = Arrays.stream(colours).map(colour -> colour.getHex() & 0xFFFFFF).toList();
        }
        WaypointColor colour = colours[WaypointStyle.closestColour(pin.colour(), palette)];
        return new Waypoint(pin.x(), pin.y(), pin.z(), pin.name(), WaypointStyle.initials(pin.name()), colour, WaypointPurpose.NORMAL);
    }
}
