package dev.zeffut.seedatlas.fabric.compat.xaero;

import dev.zeffut.seedatlas.Constants;
import dev.zeffut.seedatlas.Settings;
import dev.zeffut.seedatlas.fabric.seed.SeedSession;
import dev.zeffut.seedatlas.pin.Pins;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/**
 * The optional Xaero's Minimap integration (ticket 12): registered at client start only when Xaero's Minimap (or its
 * Fair-Play edition, same classes) is loaded. Besides the adapter, it gives every Pin again to Xaero's whenever Xaero's
 * has a new world ready (third-party waypoints live in memory only) or the player turns the export back on.
 */
public final class XaeroCompat {

    /** The mod ids of Xaero's Minimap and of its Fair-Play edition. */
    public static final List<String> MOD_IDS = List.of("xaerominimap", "xaerominimapfair");

    private static @Nullable XaeroWaypointExporter exporter;
    private static @Nullable Pins lastPins;
    private static @Nullable Object lastContainer;
    private static volatile boolean receives;
    /** Set when the export to Xaero's is turned back on: the Pins are given again at the next tick. */
    private static volatile boolean turnedOn;
    private static boolean broken;

    private XaeroCompat() {
    }

    /** Registers the adapter if Xaero's Minimap is loaded; does nothing otherwise. */
    public static void registerIfLoaded() {
        if (MOD_IDS.stream().noneMatch(FabricLoader.getInstance()::isModLoaded)) {
            return;
        }
        XaeroWaypointExporter adapter = new XaeroWaypointExporter();
        exporter = adapter;
        SeedSession.waypointExport().register(adapter);
        receives = receives(SeedSession.settings().get());
        SeedSession.settings().onChange(settings -> {
            boolean now = receives(settings);
            if (now && !receives) {
                turnedOn = true;
            }
            receives = now;
        });
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> tick(adapter));
        Constants.LOG.info("Seed Atlas: Pins are exported to Xaero's Minimap");
    }

    /** The adapter, when Xaero's Minimap is loaded. */
    public static Optional<XaeroWaypointExporter> exporter() {
        return Optional.ofNullable(exporter);
    }

    private static boolean receives(Settings settings) {
        return settings.get(Settings.receivesPins(XaeroWaypointExporter.ID));
    }

    private static void tick(XaeroWaypointExporter adapter) {
        if (broken || SeedSession.waypointExport().disabled(XaeroWaypointExporter.ID)) {
            return;
        }
        Optional<Pins> pins = SeedSession.pins();
        Object container;
        try {
            container = pins.isPresent() ? adapter.worldContainer() : null;
        } catch (Exception | LinkageError e) {
            broken = true;
            Constants.LOG.error("Seed Atlas: could not reach Xaero's Minimap; its Waypoints get the Pins again no more", e);
            return;
        }
        if (pins.isEmpty() || container == null) {
            lastPins = null;
            lastContainer = null;
            return;
        }
        if (pins.get() == lastPins && container == lastContainer && !turnedOn) {
            return;
        }
        lastPins = pins.get();
        lastContainer = container;
        turnedOn = false;
        // Errors here are the Waypoint Export's: logged once, adapter disabled.
        pins.get().reexport(XaeroWaypointExporter.ID);
    }
}
