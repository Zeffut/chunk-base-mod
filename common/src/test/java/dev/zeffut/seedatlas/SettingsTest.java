package dev.zeffut.seedatlas;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsTest {

    @TempDir
    Path dir;

    @Test
    void withoutAFileTheCrackIsEnabledAndADefaultFileIsWrittenForThePlayerToEdit() throws IOException {
        Path file = dir.resolve("seedatlas.properties");

        assertTrue(Settings.load(file).crackEnabled());
        assertTrue(Files.readString(file).contains("crack.enabled=true"));
    }

    @Test
    void thePlayerCanDisableTheCrackInThePlainFile() throws IOException {
        Path file = dir.resolve("seedatlas.properties");
        Files.writeString(file, "# edited\ncrack.enabled = false\n");

        assertFalse(Settings.load(file).crackEnabled());
    }

    @Test
    void anUnreadableValueKeepsTheDefault() throws IOException {
        Path file = dir.resolve("seedatlas.properties");
        Files.writeString(file, "crack.enabled=maybe\n");

        assertTrue(Settings.load(file).crackEnabled());
    }
}
