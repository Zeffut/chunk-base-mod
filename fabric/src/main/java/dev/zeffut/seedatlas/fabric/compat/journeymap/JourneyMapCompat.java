package dev.zeffut.seedatlas.fabric.compat.journeymap;

import dev.zeffut.seedatlas.Constants;
import dev.zeffut.seedatlas.Settings;
import dev.zeffut.seedatlas.fabric.seed.SeedSession;
import dev.zeffut.seedatlas.pin.Pins;
import java.util.Optional;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/**
 * The optional JourneyMap integration (ticket 11): registered at client start only when JourneyMap is loaded. Besides
 * the adapter, it catches up once whenever JourneyMap starts mapping a world whose Pins are open, or the player turns
 * the export to JourneyMap back on: every Pin is given again ({@link Pins#reexport}), so a Pin made while JourneyMap
 * was not ready, or while its export was off, gets its Waypoint.
 *
 * <p>JourneyMap keeps its Waypoints itself (unlike Xaero's), so catching up is mostly a no-op: a Pin whose Waypoint
 * JourneyMap still has is left as it is ({@link JourneyMapExporter#update} changes nothing when nothing differs), and a
 * Pin whose Waypoint the player deleted in JourneyMap keeps its handle and gets no new Waypoint. Only a Pin without a
 * handle gets a new one. Nothing is ever duplicated.
 */
public final class JourneyMapCompat {

    /** JourneyMap's mod id. */
    public static final String MOD_ID = "journeymap";

    private static @Nullable Pins lastPins;
    private static @Nullable Object lastWorld;
    private static volatile boolean receives;
    /** Set when the export to JourneyMap is turned back on: the Pins are given again at the next tick. */
    private static volatile boolean turnedOn;
    private static boolean broken;

    private JourneyMapCompat() {
    }

    /** Registers the adapter if JourneyMap is loaded; does nothing otherwise. */
    public static void registerIfLoaded() {
        if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
            return;
        }
        JourneyMapExporter adapter = new JourneyMapExporter();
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
        Constants.LOG.info("Seed Atlas: Pins are exported to JourneyMap");
    }

    private static boolean receives(Settings settings) {
        return settings.get(Settings.receivesPins(JourneyMapExporter.ID));
    }

    private static void tick(JourneyMapExporter adapter) {
        if (broken || SeedSession.waypointExport().disabled(JourneyMapExporter.ID)) {
            return;
        }
        Optional<Pins> pins = SeedSession.pins();
        Object world;
        try {
            world = pins.isPresent() ? adapter.mappedWorld() : null;
        } catch (Exception | LinkageError e) {
            broken = true;
            Constants.LOG.error("Seed Atlas: could not reach JourneyMap; Pins made while it was not ready are exported no more", e);
            return;
        }
        if (pins.isEmpty() || world == null) {
            lastPins = null;
            lastWorld = null;
            return;
        }
        if (pins.get() == lastPins && world.equals(lastWorld) && !turnedOn) {
            return;
        }
        lastPins = pins.get();
        lastWorld = world;
        turnedOn = false;
        // Errors here are the Waypoint Export's: logged once, adapter disabled.
        pins.get().reexport(JourneyMapExporter.ID);
    }
}
