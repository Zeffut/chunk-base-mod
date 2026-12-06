package dev.zeffut.chunkbasemod.pin;

import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.pin.WaypointExportTest.FakeMapMod;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.world.VanillaDimensions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ticket 38: a Pin whose Waypoint the player deleted inside a Map Mod is deleted too, through {@link Pins#followDeletions},
 * and only on a clear sign from a Map Mod that is usable and receives Pins; the Undo puts it back.
 */
class WaypointDeletedInMapModTest {

    private static final PlayedWorld WORLD = PlayedWorld.server("play.example.net");

    @TempDir
    Path dir;

    private final FakeMapMod xaero = new FakeMapMod("xaero");
    private final FakeMapMod journeyMap = new FakeMapMod("journeymap");
    private Settings settings = Settings.DEFAULTS;
    private final WaypointExport export = new WaypointExport(() -> settings);
    private Pins pins;
    private Pin village;
    private Pin base;

    @BeforeEach
    void openPins() {
        export.register(xaero);
        export.register(journeyMap);
        pins = Pins.open(WORLD, new SeedProfiles(dir), export);
        village = pins.create("Village", VanillaDimensions.OVERWORLD, -268, 64, 349, Optional.empty());
        base = pins.create("Base", VanillaDimensions.NETHER, 10, 70, 20, Optional.empty());
    }

    private String handle(FakeMapMod mapMod, Pin pin) {
        return mapMod.waypoints.entrySet().stream().filter(entry -> entry.getValue().equals(pin.name())).findFirst().orElseThrow().getKey();
    }

    @Test
    void thePinWhoseWaypointThePlayerDeletedIsDeletedAloneWithItsOtherWaypointsAndThatSurvivesARestart() {
        List<PinChange> heard = new ArrayList<>();
        pins.onChange(heard::add);
        String villageInXaero = handle(xaero, village);
        String villageInJourneyMap = handle(journeyMap, village);
        xaero.deletedByPlayer.add(villageInXaero);
        xaero.calls.clear();
        journeyMap.calls.clear();

        assertEquals(List.of(), pins.followDeletions("journeymap"), "JourneyMap's Waypoint of it is still there");
        assertEquals(List.of(village), pins.followDeletions("xaero"));

        assertEquals(List.of(base), pins.all());
        assertEquals(List.of(base), Pins.open(WORLD, new SeedProfiles(dir), export).all(), "saved");
        assertEquals(List.of(new PinChange.Deleted(village)), heard);
        assertEquals(List.of("delete " + villageInXaero), xaero.calls, "what is left of it in Xaero's is cleaned up");
        assertEquals(List.of("delete " + villageInJourneyMap), journeyMap.calls, "the Pin's Waypoint in the other Map Mod goes with it");
        assertEquals(List.of(), pins.followDeletions("xaero"), "once");
    }

    @Test
    void undoPutsThePinsBackAtTheirPlaceWithNewWaypoints() {
        Pin last = pins.create("Last", VanillaDimensions.OVERWORLD, 5, 64, 6, Optional.empty());
        xaero.deletedByPlayer.add(handle(xaero, village));
        xaero.deletedByPlayer.add(handle(xaero, last));
        List<Pin> deleted = pins.followDeletions("xaero");
        assertEquals(List.of(village, last), deleted, "in the order of the list, saved once");
        xaero.deletedByPlayer.clear();
        xaero.calls.clear();

        assertEquals(2, pins.restoreAll(deleted));
        assertEquals(List.of(village, base, last), pins.all(), "back at their places");
        assertEquals(List.of("create Village", "create Last"), xaero.calls, "made again in the Map Mod");
        assertEquals(List.of(), pins.followDeletions("xaero"));
    }

    @Test
    void onlyThePinOfTheGroupGoesTheGroupKeepsTheOthers() {
        Pins.GroupResult result = pins.createGroup(List.of(
            new Pins.Draft("Village 1", VanillaDimensions.OVERWORLD, 100, 64, 100, Optional.empty()),
            new Pins.Draft("Village 2", VanillaDimensions.OVERWORLD, 200, 64, 200, Optional.empty()),
            new Pins.Draft("Village 3", VanillaDimensions.OVERWORLD, 300, 64, 300, Optional.empty())), count -> count + " villages", 10);
        Pins.GroupResult.Created created = (Pins.GroupResult.Created) result;
        Pin second = created.pins().get(1);
        xaero.deletedByPlayer.add(handle(xaero, second));

        assertEquals(List.of(second), pins.followDeletions("xaero"));
        assertEquals(List.of(created.pins().get(0), created.pins().get(2)), pins.inGroup(created.group().id()));
        assertEquals(List.of(created.group()), pins.groups());
    }

    @Test
    void nothingIsDeletedWhileTheMapModIsNotReadyTurnedOffCutOrUnknown() {
        xaero.deletedByPlayer.add(handle(xaero, village));

        xaero.available = false;
        assertEquals(List.of(), pins.followDeletions("xaero"), "not ready (no world in it)");
        xaero.available = true;

        settings = Settings.DEFAULTS.with(Settings.receivesPins("xaero"), false);
        assertEquals(List.of(), pins.followDeletions("xaero"), "its export turned off in the settings");
        settings = Settings.DEFAULTS;

        assertEquals(List.of(), pins.followDeletions("voxelmap"), "a Map Mod not registered");

        xaero.failure = new NoSuchMethodError("internals changed in an update");
        assertEquals(List.of(), pins.followDeletions("xaero"), "failing: nothing deleted");
        assertTrue(export.disabled("xaero"), "and cut for the session");
        xaero.failure = null;
        assertEquals(List.of(), pins.followDeletions("xaero"), "cut after an error");

        assertEquals(List.of(village, base), pins.all());
    }

    @Test
    void aWaypointOfAnotherWorldNeverDeletesAPinOfThisOne() {
        Pins other = Pins.open(PlayedWorld.server("other.example.net"), new SeedProfiles(dir), export);
        Pin elsewhere = other.create("Elsewhere", VanillaDimensions.OVERWORLD, 0, 64, 0, Optional.empty());
        xaero.deletedByPlayer.add(handle(xaero, elsewhere));

        assertEquals(List.of(), pins.followDeletions("xaero"));
        assertEquals(List.of(village, base), pins.all());
        assertEquals(List.of(elsewhere), other.followDeletions("xaero"));
    }

    @Test
    void deletingThePinInChunkBaseModNeverComesBackAsADeletionInTheMapMod() {
        String villageInXaero = handle(xaero, village);
        assertTrue(pins.delete(village.id()));
        xaero.deletedByPlayer.add(villageInXaero);

        assertEquals(List.of(), pins.followDeletions("xaero"), "no Pin has that Waypoint any more: no loop");
        assertEquals(List.of(base), pins.all());
    }
}
