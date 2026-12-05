package dev.zeffut.chunkbasemod.client.map;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The filter of the {@link SearchablePicker}s (ticket 30): each word typed must appear in the entry's translated name
 * or in its id's path ({@code birch_forest}, also read with spaces), whatever the case and accents.
 */
final class PickerFilter {

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    private PickerFilter() {
    }

    /** True if every word of {@code filter} is in {@code name} or in the path of {@code id}. */
    static boolean matches(String filter, String name, String id) {
        String path = id.substring(id.indexOf(':') + 1);
        String haystack = fold(name) + "\n" + fold(path) + "\n" + fold(path.replace('_', ' '));
        for (String word : fold(filter).trim().split("\\s+")) {
            if (!word.isEmpty() && !haystack.contains(word)) {
                return false;
            }
        }
        return true;
    }

    /** Lower case without accents: "Forêt" and "FORET" read the same. */
    static String fold(String text) {
        return MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
