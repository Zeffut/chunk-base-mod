package dev.zeffut.chunkbasemod;

import dev.zeffut.chunkbasemod.map.BiomePalette;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.world.FeatureKind;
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
    void withoutAFileTheCrackCollectsNothingByItselfAndADefaultFileIsWrittenForThePlayerToEdit() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");

        assertFalse(Settings.load(file).crackAutoCollect());
        String written = Files.readString(file);
        assertTrue(written.contains("crack.auto_collect=false"), written);
        assertFalse(written.contains("crack.enabled"), written);
        assertTrue(written.contains("map.palette=in_game"), written);
        assertTrue(written.contains("layer.biomes.default=true"), written);
    }

    @Test
    void withoutAFileTheBiomesAndTheUsualHuntTargetsAreShownWithTheInGamePalette() {
        Settings settings = Settings.load(dir.resolve("chunkbasemod.properties"));

        assertEquals(BiomePalette.IN_GAME, settings.palette());
        for (Layer layer : List.of(Layer.BIOMES, Layer.VILLAGE, Layer.ANCIENT_CITY, Layer.TRIAL_CHAMBERS, Layer.OCEAN_MONUMENT,
            Layer.WOODLAND_MANSION, Layer.DESERT_PYRAMID, Layer.BURIED_TREASURE)) {
            assertTrue(settings.shownByDefault(layer), layer.name());
        }
        // The densest kinds would bury the others under icons: one click away in the sidebar.
        for (Layer layer : List.of(Layer.MINESHAFT, Layer.OCEAN_RUIN, Layer.RUINED_PORTAL)) {
            assertFalse(settings.shownByDefault(layer), layer.name());
        }
    }

    @Test
    void everyFeatureKindHasItsLayer_withItsDefaultInThePlainFile() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");
        Settings.load(file);
        String written = Files.readString(file);

        for (FeatureKind kind : FeatureKind.values()) {
            assertEquals(kind, Layer.of(kind).featureKind().orElseThrow());
            assertTrue(written.contains("layer." + kind.id() + ".default="), kind.id());
        }
        assertTrue(written.contains("layer.mineshaft.default=false"), written);
        assertTrue(Layer.BIOMES.featureKind().isEmpty());
    }

    @Test
    void strongholdsAndTheWorldSpawnAreShownByDefault_slimeChunksAreOneClickAway() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");
        Settings settings = Settings.load(file);
        String written = Files.readString(file);

        assertTrue(settings.shownByDefault(Layer.STRONGHOLD));
        assertTrue(settings.shownByDefault(Layer.WORLD_SPAWN));
        assertFalse(settings.shownByDefault(Layer.SLIME_CHUNKS), "a tint over the biomes, for farm planning");
        assertTrue(written.contains("layer.world_spawn.default=true"), written);
        assertTrue(written.contains("layer.slime_chunks.default=false"), written);
        assertTrue(Layer.WORLD_SPAWN.featureKind().isEmpty() && Layer.SLIME_CHUNKS.featureKind().isEmpty());
    }

    @Test
    void thePlayerCanTurnTheAutomaticCollectionOnInThePlainFile() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");
        Files.writeString(file, "# edited\ncrack.auto_collect = true\n");

        assertTrue(Settings.load(file).crackAutoCollect());
    }

    @Test
    void theOldCrackSwitchWrittenAsADefaultLeavesTheCrackOffAndIsDroppedFromTheFile() throws IOException {
        // Before ticket 25 every file got crack.enabled=true, the default of the always-on Crack: it says nothing of
        // the player's wish, so it neither turns the automatic collection on nor stays in the file.
        Path file = dir.resolve("chunkbasemod.properties");
        Files.writeString(file, "crack.enabled=true\nmap.palette=classic\n");
        SettingsStore store = new SettingsStore(file);

        assertFalse(store.get().crackAutoCollect());
        store.update(settings -> settings.withPalette(BiomePalette.IN_GAME));

        String written = Files.readString(file);
        assertFalse(written.contains("crack.enabled"), written);
        assertTrue(written.contains("crack.auto_collect=false"), written);
    }

    @Test
    void thePlayerCanPickThePaletteAndHideALayerInThePlainFile() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");
        Files.writeString(file, "map.palette = Classic\nlayer.biomes.default=false\n");

        Settings settings = Settings.load(file);

        assertEquals(BiomePalette.CLASSIC, settings.palette());
        assertFalse(settings.shownByDefault(Layer.BIOMES));
    }

    @Test
    void anUnreadableValueKeepsTheDefault() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");
        Files.writeString(file, "crack.auto_collect=maybe\nmap.palette=rainbow\n");

        Settings settings = Settings.load(file);

        assertFalse(settings.crackAutoCollect());
        assertEquals(BiomePalette.IN_GAME, settings.palette());
    }

    @Test
    void everySettingSurvivesASaveAndALoad() {
        Path file = dir.resolve("chunkbasemod.properties");
        Settings changed = Settings.load(file)
            .withCrackAutoCollect(true)
            .withPalette(BiomePalette.CLASSIC)
            .withShownByDefault(Layer.BIOMES, false);

        changed.save(file);
        Settings loaded = Settings.load(file);

        assertEquals(changed, loaded);
        assertTrue(loaded.crackAutoCollect());
        assertEquals(BiomePalette.CLASSIC, loaded.palette());
        assertFalse(loaded.shownByDefault(Layer.BIOMES));
    }

    @Test
    void keysThisVersionDoesNotKnowAreKeptWhenTheSettingsAreSaved() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");
        Files.writeString(file, "crack.auto_collect=false\nexport.journeymap=false\nfuture.option=some value\n");
        SettingsStore store = new SettingsStore(file);

        store.update(settings -> settings.withCrackAutoCollect(true));

        String written = Files.readString(file);
        assertTrue(written.contains("export.journeymap=false"), written);
        assertTrue(written.contains("future.option=some value"), written);
        assertTrue(written.contains("crack.auto_collect=true"), written);
    }

    @Test
    void aSettingsPanelChangesASettingThatIsSavedAndAnnounced() {
        Path file = dir.resolve("chunkbasemod.properties");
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
        SettingsStore store = new SettingsStore(dir.resolve("chunkbasemod.properties"));
        List<Settings> seen = new ArrayList<>();
        store.onChange(seen::add);

        store.update(settings -> settings.withPalette(BiomePalette.IN_GAME));

        assertTrue(seen.isEmpty());
    }

    @Test
    void everyMapModReceivesPinsByDefault_andTurningOneOffIsWrittenUnderItsOwnCommentAndReadBack() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");
        SettingsStore store = new SettingsStore(file);
        assertTrue(store.get().get(Settings.receivesPins("journeymap")));

        store.update(s -> s.with(Settings.receivesPins("journeymap"), false));

        String written = Files.readString(file);
        assertTrue(written.contains("# Map Mods receiving new Pins as Waypoints"), written);
        assertTrue(written.contains("export.journeymap.enabled=false"), written);
        assertFalse(written.contains("Not used by this version"), written);
        Settings reread = new SettingsStore(file).get();
        assertFalse(reread.get(Settings.receivesPins("journeymap")));
        assertTrue(reread.get(Settings.receivesPins("xaero")));
    }

    @Test
    void completedFeaturesAreShownDimmedByDefault_andHidingThemIsAPlainLineReadBack() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");
        assertFalse(Settings.load(file).hideCompleted());
        assertTrue(Files.readString(file).contains("map.hide_completed=false"));

        Settings.load(file).withHideCompleted(true).save(file);

        assertTrue(Files.readString(file).contains("map.hide_completed=true"));
        assertTrue(Settings.load(file).hideCompleted());
    }

    @Test
    void theJoinMessageIsOnByDefault_andThePlayerCanTurnItOffInThePlainFile() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");
        assertTrue(Settings.load(file).joinMessage());
        assertTrue(Files.readString(file).contains("chat.join_message=true"));

        Settings.load(file).withJoinMessage(false).save(file);

        assertTrue(Files.readString(file).contains("chat.join_message=false"));
        assertFalse(Settings.load(file).joinMessage());
    }

    @Test
    void theControlsHelpIsNotSeenYetInANewFile_andOnceSeenItStaysSeen() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");
        assertFalse(Settings.load(file).controlsHelpSeen());
        assertTrue(Files.readString(file).contains("map.controls_help_seen=false"));

        Settings.load(file).withControlsHelpSeen(true).save(file);

        assertTrue(Settings.load(file).controlsHelpSeen());
    }

    @Test
    void theStatusPanelDetailsAreFoldedInANewFile_andOnceUnfoldedTheyStayUnfolded() throws IOException {
        Path file = dir.resolve("chunkbasemod.properties");
        assertFalse(Settings.load(file).statusExpanded());
        assertTrue(Files.readString(file).contains("map.status_expanded=false"));

        Settings.load(file).withStatusExpanded(true).save(file);

        assertTrue(Settings.load(file).statusExpanded());
    }
}
