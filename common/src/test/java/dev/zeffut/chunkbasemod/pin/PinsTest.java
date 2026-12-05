package dev.zeffut.chunkbasemod.pin;

import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.world.VanillaDimensions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PinsTest {

    private static final PlayedWorld WORLD = PlayedWorld.server("play.example.net");

    @TempDir
    Path dir;

    private Pins open() {
        return Pins.open(WORLD, new SeedProfiles(dir), new WaypointExport(() -> Settings.DEFAULTS));
    }

    @Test
    void createdPinsAreListedWithTheirPlaceAndReadBackAfterARestart() {
        Pins pins = open();
        Pin village = pins.create("Village", VanillaDimensions.OVERWORLD, -268, 64, 349,
            Optional.of(new Pin.FeatureRef("village", -268, 349)));
        Pin base = pins.create("Base", VanillaDimensions.NETHER, 10, 70, -20, Optional.empty());

        assertEquals(List.of(village, base), pins.all());
        assertEquals(List.of(base), pins.in(VanillaDimensions.NETHER));
        assertNotEquals(village.id(), base.id());
        assertNotEquals(village.colour(), base.colour(), "colours cycle");

        assertEquals(List.of(village, base), open().all());
        assertEquals(List.of(), Pins.open(PlayedWorld.server("other.example.net"), new SeedProfiles(dir),
            new WaypointExport(() -> Settings.DEFAULTS)).all());
    }

    @Test
    void aPinIsRenamedAndDeletedAndThatSurvivesARestart() {
        Pins pins = open();
        Pin village = pins.create("Village", VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        Pin keep = pins.create("Keep", VanillaDimensions.OVERWORLD, 3, 64, 4, Optional.empty());

        Pin renamed = pins.rename(village.id(), "Home").orElseThrow();
        assertEquals("Home", renamed.name());
        assertEquals(village.id(), renamed.id());
        assertEquals(List.of(renamed, keep), open().all());

        assertTrue(pins.delete(keep.id()));
        assertEquals(List.of(renamed), open().all());
        assertEquals(Optional.empty(), pins.rename(keep.id(), "Gone"));
    }

    @Test
    void listenersHearOfEachChange() {
        Pins pins = open();
        List<PinChange> heard = new java.util.ArrayList<>();
        pins.onChange(heard::add);

        Pin pin = pins.create("Village", VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        Pin renamed = pins.rename(pin.id(), "Home").orElseThrow();
        pins.rename("missing", "Nothing");
        pins.delete(pin.id());

        assertEquals(List.of(new PinChange.Created(pin), new PinChange.Edited(pin, renamed), new PinChange.Deleted(renamed)), heard);
    }

    @Test
    void aPinKeepsTheColourChosenAndAnEditedColourSurvivesARestart() {
        Pins pins = open();
        int teal = Pin.COLOURS.get(6);
        Pin base = pins.create("Base", teal, VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        assertEquals(teal, base.colour());
        assertEquals(List.of(base), open().all());

        int pink = Pin.COLOURS.get(7);
        Pin edited = pins.edit(base.id(), "Home", pink).orElseThrow();
        assertEquals(new Pin(base.id(), "Home", pink, VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty()), edited);
        assertEquals(List.of(edited), open().all());
        assertEquals(Optional.empty(), pins.edit("missing", "Gone", pink));
    }

    @Test
    void theColourSuggestedForANewPinFollowsTheLastPins() {
        Pins pins = open();
        assertEquals(Pin.COLOURS.getFirst(), pins.suggestedColour());
        pins.create("A", Pin.COLOURS.get(3), VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        assertEquals(Pin.COLOURS.get(4), pins.suggestedColour());
        pins.create("B", Pin.COLOURS.getLast(), VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        assertEquals(Pin.COLOURS.getFirst(), pins.suggestedColour(), "after the last colour, the first");
        pins.create("C", 0x123456, VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        assertEquals(Pin.COLOURS.getFirst(), pins.suggestedColour(), "after a colour outside the palette, the first");
    }

    @Test
    void aDeletedPinIsRestoredAtItsPlaceWithItsWaypointsAndThatSurvivesARestart() {
        WaypointExportTest.FakeMapMod mapMod = new WaypointExportTest.FakeMapMod("fake");
        WaypointExport export = new WaypointExport(() -> Settings.DEFAULTS);
        export.register(mapMod);
        Pins pins = Pins.open(WORLD, new SeedProfiles(dir), export);
        Pin first = pins.create("First", VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        Pin middle = pins.create("Middle", Pin.COLOURS.get(5), VanillaDimensions.NETHER, 3, 70, 4, Optional.of(new Pin.FeatureRef("fortress", 3, 4)));
        Pin last = pins.create("Last", VanillaDimensions.OVERWORLD, 5, 64, 6, Optional.empty());
        List<PinChange> heard = new java.util.ArrayList<>();
        pins.onChange(heard::add);

        assertTrue(pins.delete(middle.id()));
        assertEquals(List.of(first, last), pins.all());
        assertEquals(2, mapMod.waypoints.size());

        assertTrue(pins.restore(middle));
        assertEquals(List.of(first, middle, last), pins.all(), "back at its place, the same Pin");
        assertEquals(List.of(first, middle, last), open().all());
        assertEquals(3, mapMod.waypoints.size(), "its Waypoint made again: " + mapMod.calls);
        assertTrue(pins.exportReport(middle.id()).orElseThrow().sentTo().contains("Fake fake"));
        assertEquals(List.of(new PinChange.Deleted(middle), new PinChange.Created(middle)), heard);

        assertFalse(pins.restore(middle), "a Pin that exists is not restored twice");
        assertEquals(3, pins.all().size());
    }

    @Test
    void aPinNeverDeletedIsRestoredAtTheEnd() {
        Pins pins = open();
        Pin first = pins.create("First", VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        Pin other = new Pin("elsewhere", "Elsewhere", 0x40A0F0, VanillaDimensions.END, 0, 64, 0, Optional.empty());
        assertTrue(pins.restore(other));
        assertEquals(List.of(first, other), pins.all());
    }

    @Test
    void theExportReportNamesTheMapModsReachedOrWhyNone() {
        Pins alone = open();
        Pin pin = alone.create("Alone", VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        assertEquals(new WaypointExport.Report(List.of(), Optional.of(WaypointExport.NotSent.NO_MAP_MOD)), alone.exportReport(pin.id()).orElseThrow());
        assertEquals(Optional.empty(), alone.exportReport("missing"));

        WaypointExportTest.FakeMapMod journeyMap = new WaypointExportTest.FakeMapMod("journeymap");
        WaypointExportTest.FakeMapMod xaero = new WaypointExportTest.FakeMapMod("xaero");
        Settings[] settings = {Settings.DEFAULTS};
        WaypointExport export = new WaypointExport(() -> settings[0]);
        export.register(journeyMap);
        export.register(xaero);
        Pins pins = Pins.open(PlayedWorld.server("maps.example.net"), new SeedProfiles(dir), export);

        Pin both = pins.create("Both", VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        assertEquals(new WaypointExport.Report(List.of("Fake journeymap", "Fake xaero"), Optional.empty()), pins.exportReport(both.id()).orElseThrow());

        xaero.available = false;
        Pin one = pins.create("One", VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        assertEquals(new WaypointExport.Report(List.of("Fake journeymap"), Optional.empty()), pins.exportReport(one.id()).orElseThrow());

        journeyMap.available = false;
        Pin none = pins.create("None", VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        assertEquals(new WaypointExport.Report(List.of(), Optional.of(WaypointExport.NotSent.NOT_READY)), pins.exportReport(none.id()).orElseThrow());

        settings[0] = Settings.DEFAULTS.with(Settings.receivesPins("journeymap"), false).with(Settings.receivesPins("xaero"), false);
        journeyMap.available = true;
        xaero.available = true;
        Pin off = pins.create("Off", VanillaDimensions.OVERWORLD, 1, 64, 2, Optional.empty());
        assertEquals(new WaypointExport.Report(List.of(), Optional.of(WaypointExport.NotSent.TURNED_OFF)), pins.exportReport(off.id()).orElseThrow());
    }
}
