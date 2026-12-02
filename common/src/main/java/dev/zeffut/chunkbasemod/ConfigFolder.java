package dev.zeffut.chunkbasemod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The mod's folder in the game's config folder ({@code config/chunkbasemod}): the settings file and the Seed Profiles.
 *
 * <p>The mod was called Seed Atlas before its first release (ticket 24): a {@code config/seedatlas} folder left by
 * that name is moved here once, when no {@code config/chunkbasemod} exists yet, so a player keeps their settings and
 * Seed Profiles. An existing new folder is never overwritten.
 */
public final class ConfigFolder {

    /** The settings file, edited by hand or in the Settings tab of the Seed Map. */
    public static final String SETTINGS_FILE = Constants.MOD_ID + ".properties";

    /** The mod's former id, only to take over its config folder (ticket 24). */
    private static final String FORMER_MOD_ID = "seedatlas";

    private final Path folder;

    private ConfigFolder(Path folder) {
        this.folder = folder;
    }

    /** The mod's folder in {@code gameConfig}, after taking over the folder of its former name if needed. */
    public static ConfigFolder in(Path gameConfig) {
        Path folder = gameConfig.resolve(Constants.MOD_ID);
        Path former = gameConfig.resolve(FORMER_MOD_ID);
        if (!Files.exists(folder) && Files.isDirectory(former)) {
            try {
                Files.move(former, folder);
                Path formerSettings = folder.resolve(FORMER_MOD_ID + ".properties");
                Path settings = folder.resolve(SETTINGS_FILE);
                if (Files.isRegularFile(formerSettings) && !Files.exists(settings)) {
                    Files.move(formerSettings, settings);
                }
                Constants.LOG.info("{}: moved the config folder {} to {}", Constants.MOD_NAME, former, folder);
            } catch (IOException e) {
                Constants.LOG.warn("{}: could not move the config folder {} to {}; starting from a new one",
                    Constants.MOD_NAME, former, folder, e);
            }
        }
        return new ConfigFolder(folder);
    }

    /** The settings file ({@code config/chunkbasemod/chunkbasemod.properties}). */
    public Path settingsFile() {
        return folder.resolve(SETTINGS_FILE);
    }

    /** The folder of the Seed Profiles ({@code config/chunkbasemod/profiles}). */
    public Path profiles() {
        return folder.resolve("profiles");
    }
}
