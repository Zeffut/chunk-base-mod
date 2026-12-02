package dev.zeffut.seedatlas;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * The player's settings, a value: {@link SettingsStore} reads and changes them. Kept in a plain properties file in
 * the game's config folder ({@code config/seedatlas/seedatlas.properties}) that can also be edited by hand. Written
 * with its defaults when missing; an unreadable value keeps its default. The settings panel of the Seed Map screen
 * comes with ticket 14.
 *
 * @param crackEnabled whether the built-in Crack records structures and computes in multiplayer
 */
public record Settings(boolean crackEnabled) {

    public static final Settings DEFAULTS = new Settings(true);
    private static final String CRACK_ENABLED = "crack.enabled";

    public static Settings load(Path file) {
        Properties properties = new Properties();
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                properties.load(reader);
            } catch (IOException | IllegalArgumentException e) {
                Constants.LOG.warn("Ignoring unreadable settings {}", file, e);
            }
        } else {
            DEFAULTS.save(file);
        }
        return new Settings(bool(properties.getProperty(CRACK_ENABLED), DEFAULTS.crackEnabled));
    }

    public Settings withCrackEnabled(boolean crackEnabled) {
        return new Settings(crackEnabled);
    }

    public void save(Path file) {
        Properties properties = new Properties();
        properties.setProperty(CRACK_ENABLED, Boolean.toString(crackEnabled));
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                properties.store(writer, "Seed Atlas settings. crack.enabled: record structures in multiplayer and crack the World Seed");
            }
        } catch (IOException e) {
            Constants.LOG.error("Could not save settings {}", file, e);
        }
    }

    private static boolean bool(String value, boolean fallback) {
        if (value == null) {
            return fallback;
        }
        return switch (value.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "true" -> true;
            case "false" -> false;
            default -> fallback;
        };
    }
}
