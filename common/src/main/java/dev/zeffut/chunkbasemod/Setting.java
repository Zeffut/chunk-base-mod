package dev.zeffut.chunkbasemod;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * One entry of the settings file: its key, its default, how its value is read and written, and a short comment
 * written above it for the player who edits the file by hand. Values are stored as text in {@link Settings}; a value
 * that cannot be read falls back to the default.
 *
 * @param <T> the type of the value
 */
public final class Setting<T> {

    private final String key;
    private final T defaultValue;
    private final String comment;
    private final Function<String, Optional<T>> parser;
    private final Function<T, String> formatter;

    private Setting(String key, T defaultValue, String comment, Function<String, Optional<T>> parser, Function<T, String> formatter) {
        this.key = key;
        this.defaultValue = defaultValue;
        this.comment = comment;
        this.parser = parser;
        this.formatter = formatter;
    }

    /** An on/off setting written {@code true} or {@code false} (case and spaces ignored when read). */
    public static Setting<Boolean> bool(String key, boolean defaultValue, String comment) {
        return new Setting<>(key, defaultValue, comment, Setting::parseBoolean, value -> Boolean.toString(value));
    }

    /** A setting with a fixed set of values, each written as its {@code id}. */
    public static <T> Setting<T> choice(String key, T defaultValue, String comment,
                                        Function<String, Optional<T>> byId, Function<T, String> id) {
        return new Setting<>(key, defaultValue, comment, byId, id);
    }

    public String key() {
        return key;
    }

    public T defaultValue() {
        return defaultValue;
    }

    String comment() {
        return comment;
    }

    T parse(String text) {
        return text == null ? defaultValue : parser.apply(text.trim()).orElse(defaultValue);
    }

    String format(T value) {
        return formatter.apply(value);
    }

    private static Optional<Boolean> parseBoolean(String text) {
        return switch (text.toLowerCase(Locale.ROOT)) {
            case "true" -> Optional.of(true);
            case "false" -> Optional.of(false);
            default -> Optional.empty();
        };
    }

    @Override
    public String toString() {
        return key;
    }
}
