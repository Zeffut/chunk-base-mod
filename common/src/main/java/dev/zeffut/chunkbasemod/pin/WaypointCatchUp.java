package dev.zeffut.chunkbasemod.pin;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.Settings;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import org.jspecify.annotations.Nullable;

/**
 * Gives every Pin again to one Map Mod ({@link Pins#reexport}) when it needs them: once it maps a new world while Pins
 * are open, once the Pins of another world open, and once the player turns the export to it back on. Shared by the
 * Map Mod integrations (Xaero's, JourneyMap), which call {@link #tick} every client tick and
 * {@link #settingsChanged} on each settings change; what "the world it maps" is stays theirs ({@link MappedWorld}).
 *
 * <p>At every other tick, once settled on a world, it follows the player's deletions in the Map Mod
 * ({@link Pins#followDeletions}, ticket 38) and tells {@link #onDeletedInMapMod} of the Pins deleted. Never the tick it
 * catches up (new world, new Pins, export turned back on: the Map Mod is given the Pins again), nor while the Map Mod
 * maps no world, its export is off or it is cut for the session. Not thread-safe beyond the settings flag: ticks come
 * from one thread.
 */
public final class WaypointCatchUp {

    /** The world the Map Mod maps now. */
    @FunctionalInterface
    public interface MappedWorld {
        /**
         * A value that differs ({@link Object#equals}) when the Map Mod maps another world, or null while it maps
         * none. Throwing means the Map Mod cannot be reached: the catch-up stops for the session.
         */
        @Nullable Object now() throws Exception;
    }

    private final String exporterId;
    private final WaypointExport export;
    private final MappedWorld mappedWorld;
    private final String unreachable;

    private @Nullable Pins lastPins;
    private @Nullable Object lastWorld;
    private volatile boolean receives;
    /** Set when the export to this Map Mod is turned back on: the Pins are given again at the next tick. */
    private volatile boolean turnedOn;
    private boolean broken;
    private BiConsumer<Pins, List<Pin>> deletedInMapMod = (pins, deleted) -> {
    };

    /**
     * @param unreachable the error logged, once, when {@code mappedWorld} throws
     */
    public WaypointCatchUp(String exporterId, WaypointExport export, Settings settings, MappedWorld mappedWorld, String unreachable) {
        this.exporterId = exporterId;
        this.export = export;
        this.mappedWorld = mappedWorld;
        this.unreachable = unreachable;
        this.receives = receives(settings);
    }

    /** {@code listener} is told, on the ticking thread, of the Pins deleted with their Waypoint in the Map Mod. */
    public void onDeletedInMapMod(BiConsumer<Pins, List<Pin>> listener) {
        this.deletedInMapMod = listener;
    }

    /** The settings changed: turning the export to this Map Mod back on makes the next tick catch up. */
    public void settingsChanged(Settings settings) {
        boolean now = receives(settings);
        if (now && !receives) {
            turnedOn = true;
        }
        receives = now;
    }

    /**
     * Catches up if the Map Mod maps a new world, {@code pins} are new, or the export was turned back on; returns
     * whether it did. Otherwise follows the player's deletions in the Map Mod. Nothing while the Map Mod is disabled for
     * the session or unreachable.
     */
    public boolean tick(Optional<Pins> pins) {
        if (broken || export.disabled(exporterId)) {
            return false;
        }
        Object world;
        try {
            world = pins.isPresent() ? mappedWorld.now() : null;
        } catch (Exception | LinkageError e) {
            broken = true;
            Constants.LOG.error(unreachable, e);
            return false;
        }
        if (pins.isEmpty() || world == null) {
            lastPins = null;
            lastWorld = null;
            return false;
        }
        if (pins.get() == lastPins && Objects.equals(world, lastWorld) && !turnedOn) {
            if (receives) {
                List<Pin> deleted = pins.get().followDeletions(exporterId);
                if (!deleted.isEmpty()) {
                    deletedInMapMod.accept(pins.get(), deleted);
                }
            }
            return false;
        }
        lastPins = pins.get();
        lastWorld = world;
        turnedOn = false;
        // Errors here are the Waypoint Export's: logged once, adapter disabled.
        pins.get().reexport(exporterId);
        return true;
    }

    private boolean receives(Settings settings) {
        return settings.get(Settings.receivesPins(exporterId));
    }
}
