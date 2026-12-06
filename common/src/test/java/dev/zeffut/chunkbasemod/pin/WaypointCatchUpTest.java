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
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaypointCatchUpTest {

    private static final PlayedWorld WORLD = PlayedWorld.server("play.example.net");

    @TempDir
    Path dir;

    private final FakeMapMod mapMod = new FakeMapMod("fake");
    private final WaypointExport export = new WaypointExport(() -> Settings.DEFAULTS);
    /** What the Map Mod maps now, as its integration would tell; null while it maps nothing. */
    private Object mapped;
    private RuntimeException unreachable;
    private WaypointCatchUp catchUp;
    private Pins pins;

    @BeforeEach
    void openPins() {
        export.register(mapMod);
        pins = Pins.open(WORLD, new SeedProfiles(dir), export);
        pins.create("Village", VanillaDimensions.OVERWORLD, -268, 64, 349, Optional.empty());
        mapMod.calls.clear();
        catchUp = new WaypointCatchUp("fake", export, Settings.DEFAULTS, () -> {
            if (unreachable != null) {
                throw unreachable;
            }
            return mapped;
        }, "Chunk Base Mod: could not reach the fake Map Mod");
    }

    @Test
    void everyPinIsGivenAgainOnceEachTimeTheMapModMapsAnotherWorld() {
        assertFalse(catchUp.tick(Optional.of(pins)), "nothing while the Map Mod maps no world");

        mapped = "world A";
        assertTrue(catchUp.tick(Optional.of(pins)));
        assertFalse(catchUp.tick(Optional.of(pins)), "once per world");
        assertEquals(List.of("update fake-0 Village"), mapMod.calls);

        mapped = new String("world A");
        assertFalse(catchUp.tick(Optional.of(pins)), "an equal value is the same world");
        mapped = "world B";
        assertTrue(catchUp.tick(Optional.of(pins)));
        mapped = null;
        assertFalse(catchUp.tick(Optional.of(pins)));
        mapped = "world B";
        assertTrue(catchUp.tick(Optional.of(pins)), "the same world mapped again after none");
        assertEquals(3, mapMod.calls.size());
    }

    @Test
    void thePinsOfAnotherPlayedWorldAreGivenAtOnceAndNoPinsGiveNothing() {
        mapped = "world A";
        catchUp.tick(Optional.of(pins));

        assertFalse(catchUp.tick(Optional.empty()));
        Pins other = Pins.open(PlayedWorld.server("other.example.net"), new SeedProfiles(dir), export);
        assertTrue(catchUp.tick(Optional.of(other)));
        assertTrue(catchUp.tick(Optional.of(pins)), "back to the first Pins");
    }

    @Test
    void turningTheExportBackOnGivesEveryPinAgainAtTheNextTick() {
        mapped = "world A";
        catchUp.tick(Optional.of(pins));
        Settings off = Settings.DEFAULTS.with(Settings.receivesPins("fake"), false);

        catchUp.settingsChanged(off);
        assertFalse(catchUp.tick(Optional.of(pins)));
        catchUp.settingsChanged(off.with(Settings.receivesPins("fake"), true));
        assertTrue(catchUp.tick(Optional.of(pins)));
        assertFalse(catchUp.tick(Optional.of(pins)), "once");
        catchUp.settingsChanged(Settings.DEFAULTS);
        assertFalse(catchUp.tick(Optional.of(pins)), "a settings change that leaves the export on gives nothing");
    }

    @Test
    void aMapModThatCannotBeReachedIsNeverAskedAgain() {
        unreachable = new IllegalStateException("api changed in an update");
        assertFalse(catchUp.tick(Optional.of(pins)));

        unreachable = null;
        mapped = "world A";
        assertFalse(catchUp.tick(Optional.of(pins)), "stopped for the session");
        assertEquals(List.of(), mapMod.calls);
    }

    @Test
    void aMapModDisabledForTheSessionGetsNoCatchUp() {
        mapMod.failure = new NoSuchMethodError("api changed in an update");
        pins.create("Base", VanillaDimensions.OVERWORLD, 0, 64, 0, Optional.empty());
        assertTrue(export.disabled("fake"));
        mapMod.failure = null;
        mapMod.calls.clear();

        mapped = "world A";
        assertFalse(catchUp.tick(Optional.of(pins)));
        assertEquals(List.of(), mapMod.calls);
    }

    @Test
    void deletionsInTheMapModAreFollowedOnlyOnceItMapsTheWorldOfThePinsAndNotTheTickItCatchesUp() {
        List<List<Pin>> told = new java.util.ArrayList<>();
        catchUp.onDeletedInMapMod((deletedFrom, deleted) -> {
            assertTrue(deletedFrom == pins);
            told.add(deleted);
        });
        Pin village = pins.all().getFirst();
        mapMod.deletedByPlayer.add("fake-0");

        assertFalse(catchUp.tick(Optional.of(pins)));
        assertEquals(List.of(village), pins.all(), "nothing while the Map Mod maps no world");
        mapped = "world A";
        assertTrue(catchUp.tick(Optional.of(pins)));
        assertEquals(List.of(village), pins.all(), "not the tick it catches up (a new world, its Waypoints given again)");

        assertFalse(catchUp.tick(Optional.of(pins)));
        assertEquals(List.of(), pins.all(), "the next tick");
        assertEquals(List.of(List.of(village)), told);
        assertFalse(catchUp.tick(Optional.of(pins)));
        assertEquals(1, told.size(), "told once");
    }

    @Test
    void noDeletionIsFollowedWhenTheWorldChangesOrTheExportIsTurnedBackOn() {
        mapped = "world A";
        catchUp.tick(Optional.of(pins));
        mapMod.deletedByPlayer.add("fake-0");

        mapped = "world B";
        assertTrue(catchUp.tick(Optional.of(pins)));
        assertEquals(1, pins.all().size(), "another world: caught up, nothing deleted");
        Settings off = Settings.DEFAULTS.with(Settings.receivesPins("fake"), false);
        catchUp.settingsChanged(off);
        assertFalse(catchUp.tick(Optional.of(pins)));
        assertEquals(1, pins.all().size(), "export turned off");
        catchUp.settingsChanged(Settings.DEFAULTS);
        assertTrue(catchUp.tick(Optional.of(pins)));
        assertEquals(1, pins.all().size(), "turned back on: caught up, nothing deleted");
    }
}
