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

        assertEquals(List.of(new PinChange.Created(pin), new PinChange.Renamed(pin, renamed), new PinChange.Deleted(renamed)), heard);
    }
}
