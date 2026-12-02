package dev.zeffut.chunkbasemod;

import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigFolderTest {

    private static final PlayedWorld SERVER = PlayedWorld.server("play.example.net:25565");
    private static final long SEED = 123456789L;

    @TempDir
    Path gameConfig;

    @Test
    void theModKeepsItsSettingsAndSeedProfilesInAFolderNamedAfterTheModId() {
        ConfigFolder folder = ConfigFolder.in(gameConfig);

        assertEquals(gameConfig.resolve("chunkbasemod").resolve("chunkbasemod.properties"), folder.settingsFile());
        assertEquals(gameConfig.resolve("chunkbasemod").resolve("profiles"), folder.profiles());
        assertFalse(Files.exists(gameConfig.resolve("seedatlas")), "nothing made under the old name");
    }

    @Test
    void theFolderOfTheModsFormerNameSeedAtlasIsTakenOverOnce() throws IOException {
        Path old = gameConfig.resolve("seedatlas");
        new SeedProfiles(old.resolve("profiles")).saveSeed(SERVER, new SeedProfiles.StoredSeed(SEED, SeedSource.MANUAL, SeedState.CONFIRMED));
        Settings.DEFAULTS.withCrackAutoCollect(true).save(old.resolve("seedatlas.properties"));

        ConfigFolder folder = ConfigFolder.in(gameConfig);

        assertFalse(Files.exists(old), "the old folder is moved, not copied");
        assertTrue(Settings.load(folder.settingsFile()).crackAutoCollect(), "the player's settings are kept");
        assertFalse(Files.exists(folder.settingsFile().resolveSibling("seedatlas.properties")));
        assertEquals(SEED, new SeedProfiles(folder.profiles()).seed(SERVER).orElseThrow().worldSeed(),
            "the Seed Profiles are kept");
    }

    @Test
    void anExistingFolderUnderTheNewNameIsNeverOverwrittenByTheOldOne() throws IOException {
        Settings.DEFAULTS.save(gameConfig.resolve("seedatlas").resolve("seedatlas.properties"));
        Settings.DEFAULTS.withCrackAutoCollect(true).save(gameConfig.resolve("chunkbasemod").resolve("chunkbasemod.properties"));

        ConfigFolder folder = ConfigFolder.in(gameConfig);

        assertTrue(Settings.load(folder.settingsFile()).crackAutoCollect(), "the new settings win");
        assertTrue(Files.exists(gameConfig.resolve("seedatlas").resolve("seedatlas.properties")), "the old folder is left alone");
    }
}
