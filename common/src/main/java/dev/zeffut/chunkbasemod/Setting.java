package dev.zeffut.chunkbasemod;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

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

    /**
     * A number written as a decimal, kept within [{@code min}, {@code max}]: a value beyond is brought back to the
     * nearest limit, one that is not a number keeps the default.
     */
    public static Setting<Double> number(String key, double defaultValue, double min, double max, String comment) {
        return new Setting<>(key, defaultValue, comment, text -> parseNumber(text, min, max), value -> Double.toString(Math.clamp(value, min, max)));
    }

    /**
     * A list of values written as their {@code id}s separated by commas (empty for none): an entry that cannot be read
     * is left out, the others are kept, in order and without repeats.
     */
    public static <T> Setting<List<T>> list(String key, List<T> defaultValue, String comment,
                                           Function<String, Optional<T>> byId, Function<T, String> id) {
        return new Setting<>(key, List.copyOf(defaultValue), comment,
            text -> Optional.of(parseList(text, byId)),
            values -> values.stream().map(id).distinct().collect(Collectors.joining(",")));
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

    private static Optional<Double> parseNumber(String text, double min, double max) {
        try {
            double value = Double.parseDouble(text);
            return Double.isFinite(value) ? Optional.of(Math.clamp(value, min, max)) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static <T> List<T> parseList(String text, Function<String, Optional<T>> byId) {
        Set<T> values = new LinkedHashSet<>();
        Arrays.stream(text.split(",")).map(String::trim).filter(entry -> !entry.isEmpty())
            .forEach(entry -> byId.apply(entry).ifPresent(values::add));
        return List.copyOf(values);
    }

    @Override
    public String toString() {
        return key;
    }
}
