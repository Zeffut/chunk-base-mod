package dev.zeffut.seedatlas;

import dev.zeffut.seedatlas.map.BiomePalette;
import dev.zeffut.seedatlas.map.Layer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsTest {

    @TempDir
    Path dir;

    @Test
    void withoutAFileTheCrackIsEnabledAndADefaultFileIsWrittenForThePlayerToEdit() throws IOException {
        Path file = dir.resolve("seedatlas.properties");

        assertTrue(Settings.load(file).crackEnabled());
        String written = Files.readString(file);
        assertTrue(written.contains("crack.enabled=true"), written);
        assertTrue(written.contains("map.palette=in_game"), written);
        assertTrue(written.contains("layer.biomes.default=true"), written);
    }

    @Test
    void withoutAFileEveryLayerIsShownByDefaultWithTheInGamePalette() {
        Settings settings = Settings.load(dir.resolve("seedatlas.properties"));

        assertEquals(BiomePalette.IN_GAME, settings.palette());
        for (Layer layer : Layer.values()) {
            assertTrue(settings.shownByDefault(layer), layer.name());
        }
    }

    @Test
    void thePlayerCanDisableTheCrackInThePlainFile() throws IOException {
        Path file = dir.resolve("seedatlas.properties");
        Files.writeString(file, "# edited\ncrack.enabled = false\n");

        assertFalse(Settings.load(file).crackEnabled());
    }

    @Test
    void thePlayerCanPickThePaletteAndHideALayerInThePlainFile() throws IOException {
        Path file = dir.resolve("seedatlas.properties");
        Files.writeString(file, "map.palette = Classic\nlayer.biomes.default=false\n");

        Settings settings = Settings.load(file);

        assertEquals(BiomePalette.CLASSIC, settings.palette());
        assertFalse(settings.shownByDefault(Layer.BIOMES));
    }

    @Test
    void anUnreadableValueKeepsTheDefault() throws IOException {
        Path file = dir.resolve("seedatlas.properties");
        Files.writeString(file, "crack.enabled=maybe\nmap.palette=rainbow\n");

        Settings settings = Settings.load(file);

        assertTrue(settings.crackEnabled());
        assertEquals(BiomePalette.IN_GAME, settings.palette());
    }

    @Test
    void everySettingSurvivesASaveAndALoad() {
        Path file = dir.resolve("seedatlas.properties");
        Settings changed = Settings.load(file)
            .withCrackEnabled(false)
            .withPalette(BiomePalette.CLASSIC)
            .withShownByDefault(Layer.BIOMES, false);

        changed.save(file);
        Settings loaded = Settings.load(file);

        assertEquals(changed, loaded);
        assertFalse(loaded.crackEnabled());
        assertEquals(BiomePalette.CLASSIC, loaded.palette());
        assertFalse(loaded.shownByDefault(Layer.BIOMES));
    }

    @Test
    void keysThisVersionDoesNotKnowAreKeptWhenTheSettingsAreSaved() throws IOException {
        Path file = dir.resolve("seedatlas.properties");
        Files.writeString(file, "crack.enabled=true\nexport.journeymap=false\nfuture.option=some value\n");
        SettingsStore store = new SettingsStore(file);

        store.update(settings -> settings.withCrackEnabled(false));

        String written = Files.readString(file);
        assertTrue(written.contains("export.journeymap=false"), written);
        assertTrue(written.contains("future.option=some value"), written);
        assertTrue(written.contains("crack.enabled=false"), written);
    }

    @Test
    void aSettingsPanelChangesASettingThatIsSavedAndAnnounced() {
        Path file = dir.resolve("seedatlas.properties");
        SettingsStore store = new SettingsStore(file);
        List<Settings> seen = new ArrayList<>();
        store.onChange(seen::add);

        store.update(settings -> settings.withPalette(BiomePalette.CLASSIC));

        assertEquals(BiomePalette.CLASSIC, store.get().palette());
        assertEquals(BiomePalette.CLASSIC, new SettingsStore(file).get().palette(), "saved to the file");
        assertEquals(List.of(store.get()), seen);
    }

    @Test
    void aChangeThatChangesNothingIsNeitherSavedNorAnnounced() {
        SettingsStore store = new SettingsStore(dir.resolve("seedatlas.properties"));
        List<Settings> seen = new ArrayList<>();
        store.onChange(seen::add);

        store.update(settings -> settings.withPalette(BiomePalette.IN_GAME));

        assertTrue(seen.isEmpty());
    }
}
