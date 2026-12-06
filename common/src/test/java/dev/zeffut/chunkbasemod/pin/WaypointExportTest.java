package dev.zeffut.chunkbasemod.pin;

import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.world.VanillaDimensions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaypointExportTest {

    private static final PlayedWorld WORLD = PlayedWorld.server("play.example.net");

    @TempDir
    Path dir;

    private Settings settings = Settings.DEFAULTS;

    /** A Map Mod in memory: its Waypoints by handle, and every call made to it. */
    static final class FakeMapMod implements WaypointExporter {
        final String id;
        final Map<String, String> waypoints = new LinkedHashMap<>();
        final List<String> calls = new ArrayList<>();
        /** The handles of the Waypoints the player deleted in this Map Mod (ticket 38). */
        final java.util.Set<String> deletedByPlayer = new java.util.HashSet<>();
        boolean available = true;
        Throwable failure;
        int next;

        FakeMapMod(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String displayName() {
            return "Fake " + id;
        }

        @Override
        public boolean isAvailable() {
            return available;
        }

        @Override
        public String create(PlayedWorld world, Pin pin) {
            calls.add("create " + pin.name());
            fail();
            String handle = id + "-" + next++;
            waypoints.put(handle, pin.name());
            return handle;
        }

        @Override
        public String update(PlayedWorld world, Pin pin, String handle) {
            calls.add("update " + handle + " " + pin.name());
            fail();
            waypoints.put(handle, pin.name());
            return handle;
        }

        @Override
        public void delete(PlayedWorld world, Pin pin, String handle) {
            calls.add("delete " + handle);
            fail();
            waypoints.remove(handle);
        }

        @Override
        public boolean deletedByPlayer(PlayedWorld world, Pin pin, String handle) {
            fail();
            return deletedByPlayer.contains(handle);
        }

        private void fail() {
            if (failure instanceof Error error) {
                throw error;
            }
            if (failure != null) {
                throw (RuntimeException) failure;
            }
        }
    }

    private WaypointExport export(WaypointExporter... exporters) {
        WaypointExport export = new WaypointExport(() -> settings);
        for (WaypointExporter exporter : exporters) {
            export.register(exporter);
        }
        return export;
    }

    private Pin village(Pins pins) {
        return pins.create("Village", VanillaDimensions.OVERWORLD, -268, 64, 349, Optional.empty());
    }

    @Test
    void creatingRenamingAndDeletingAPinIsMirroredInTheMapMod() {
        FakeMapMod mapMod = new FakeMapMod("fake");
        Pins pins = Pins.open(WORLD, new SeedProfiles(dir), export(mapMod));

        Pin pin = village(pins);
        assertEquals(Map.of("fake-0", "Village"), mapMod.waypoints);
        pins.rename(pin.id(), "Home");
        assertEquals(Map.of("fake-0", "Home"), mapMod.waypoints);
        pins.delete(pin.id());
        assertEquals(Map.of(), mapMod.waypoints);
        assertEquals(List.of("create Village", "update fake-0 Home", "delete fake-0"), mapMod.calls);
    }

    @Test
    void aPinDeletedAfterARestartStillDeletesItsWaypoint() {
        FakeMapMod before = new FakeMapMod("fake");
        Pin pin = village(Pins.open(WORLD, new SeedProfiles(dir), export(before)));

        FakeMapMod after = new FakeMapMod("fake");
        Pins reopened = Pins.open(WORLD, new SeedProfiles(dir), export(after));
        reopened.rename(pin.id(), "Home");
        reopened.delete(pin.id());

        assertEquals(List.of("update fake-0 Home", "delete fake-0"), after.calls);
    }

    @Test
    void aMapModThatThrowsStopsNeitherThePinNorTheOtherMapModsAndIsLeftAloneForTheSession() {
        FakeMapMod broken = new FakeMapMod("broken"), working = new FakeMapMod("working");
        broken.failure = new NoSuchMethodError("api changed in an update");
        WaypointExport export = export(broken, working);
        Pins pins = Pins.open(WORLD, new SeedProfiles(dir), export);

        Pin first = village(pins);
        assertEquals(List.of(first), pins.all());
        assertEquals(Map.of("working-0", "Village"), working.waypoints);
        assertTrue(export.disabled("broken"));
        assertEquals(List.of(working), export.usable());

        broken.failure = null;
        Pin second = pins.create("Base", VanillaDimensions.OVERWORLD, 0, 64, 0, Optional.empty());
        pins.rename(first.id(), "Home");
        pins.delete(second.id());
        assertEquals(List.of("create Village"), broken.calls, "disabled for the rest of the session");
        assertEquals(Map.of("working-0", "Home"), working.waypoints);
        assertEquals(List.of(pins.get(first.id()).orElseThrow()), pins.all());
    }

    @Test
    void aMapModFailingOnRenameOrDeleteDoesNotStopThePinChange() {
        FakeMapMod broken = new FakeMapMod("broken"), working = new FakeMapMod("working");
        Pins pins = Pins.open(WORLD, new SeedProfiles(dir), export(broken, working));
        Pin pin = village(pins);
        broken.failure = new IllegalStateException("map not loaded");

        assertEquals("Home", pins.rename(pin.id(), "Home").orElseThrow().name());
        assertTrue(pins.delete(pin.id()));
        assertEquals(List.of(), pins.all());
        assertEquals(Map.of(), working.waypoints);
    }

    @Test
    void aMapModNotAvailableOrNotReceivingPinsGetsNoNewWaypointButStillLosesThoseOfDeletedPins() {
        FakeMapMod absent = new FakeMapMod("absent"), off = new FakeMapMod("off");
        absent.available = false;
        WaypointExport export = export(absent, off);
        Pins pins = Pins.open(WORLD, new SeedProfiles(dir), export);
        Pin before = village(pins);
        assertEquals(Map.of("off-0", "Village"), off.waypoints);

        settings = settings.with(Settings.receivesPins("off"), false);
        pins.create("Base", VanillaDimensions.OVERWORLD, 0, 64, 0, Optional.empty());
        assertEquals(List.of("create Village"), off.calls);
        assertEquals(List.of(), absent.calls);
        assertFalse(export.disabled("absent"), "not available is not an error");

        pins.delete(before.id());
        assertEquals(Map.of(), off.waypoints, "a Pin's Waypoints are deleted with it even once its Map Mod stopped receiving Pins");
    }
    @Test
    void reexportingGivesAMapModThatForgotItsWaypointsEveryPinAgainAndKeepsTheNewHandles() {
        FakeMapMod before = new FakeMapMod("fake");
        Pins pins = Pins.open(WORLD, new SeedProfiles(dir), export(before));
        Pin village = village(pins);
        before.available = false;
        Pin base = pins.create("Base", VanillaDimensions.OVERWORLD, 0, 64, 0, Optional.empty());

        // After a restart, a Map Mod keeping its Waypoints only in memory (Xaero's) has none: each Pin is given again,
        // under its handle if it has one, as a new Waypoint otherwise.
        FakeMapMod after = new FakeMapMod("fake");
        after.next = 10;
        Pins reopened = Pins.open(WORLD, new SeedProfiles(dir), export(after));
        reopened.reexport("fake");
        assertEquals(List.of("update fake-0 Village", "create Base"), after.calls);
        assertEquals(Map.of("fake-0", "Village", "fake-10", "Base"), after.waypoints);

        // The new handle is saved with its Pin: deleting the Pin after another restart deletes that Waypoint.
        FakeMapMod third = new FakeMapMod("fake");
        Pins again = Pins.open(WORLD, new SeedProfiles(dir), export(third));
        again.delete(base.id());
        again.delete(village.id());
        assertEquals(List.of("delete fake-10", "delete fake-0"), third.calls);
    }

    @Test
    void reexportingSkipsAMapModNotReceivingPinsAndSurvivesOneThatThrows() {
        FakeMapMod off = new FakeMapMod("off"), broken = new FakeMapMod("broken");
        WaypointExport export = export(off, broken);
        Pins pins = Pins.open(WORLD, new SeedProfiles(dir), export);
        Pin pin = village(pins);
        settings = settings.with(Settings.receivesPins("off"), false);
        broken.failure = new NoSuchMethodError("api changed in an update");

        pins.reexport("off");
        pins.reexport("broken");
        pins.reexport("not-registered");

        assertEquals(List.of("create Village"), off.calls);
        assertTrue(export.disabled("broken"));
        assertEquals(List.of(pin), pins.all());
        broken.failure = null;
        pins.reexport("broken");
        assertEquals(List.of("create Village", "update broken-0 Village"), broken.calls, "disabled for the rest of the session");
    }
}
