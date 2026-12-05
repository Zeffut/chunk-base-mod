package dev.zeffut.chunkbasemod.client.seed;

import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.map.ObservedFeatures;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The language files hold to the player lexicon of ticket 33 (F15, F16): English and French have the same keys, French
 * has none of the English or developer words it replaced, and a structure has one name, the map's.
 */
class LanguageFilesTest {

    private static final Map<String, String> ENGLISH = Languages.load("en_us");
    private static final Map<String, String> FRENCH = Languages.load("fr_fr");

    /** Words a French player must not meet: English leftovers, developer words, and plurals in brackets. */
    private static final List<String> NOT_IN_FRENCH = List.of("World Seed", "world seed", "lifting", "Lifting", "pillar seed",
        "Hashed Seed", "Structure Seed", "Seed Profile", "slime chunk", "Layer", "(s)", "(x)");

    @Test
    void englishAndFrenchHaveTheSameKeys() {
        Set<String> onlyEnglish = new TreeSet<>(ENGLISH.keySet());
        onlyEnglish.removeAll(FRENCH.keySet());
        Set<String> onlyFrench = new TreeSet<>(FRENCH.keySet());
        onlyFrench.removeAll(ENGLISH.keySet());
        assertEquals(Set.of(), onlyEnglish, "keys missing in French");
        assertEquals(Set.of(), onlyFrench, "keys missing in English");
    }

    @Test
    void frenchHasNoneOfTheWordsItReplaced() {
        List<String> found = new ArrayList<>();
        FRENCH.forEach((key, text) -> NOT_IN_FRENCH.stream().filter(text::contains).forEach(word -> found.add(key + ": " + word)));
        assertEquals(List.of(), found);
    }

    @Test
    void neitherLanguageWritesAPluralInBrackets() {
        List<String> found = new ArrayList<>();
        ENGLISH.forEach((key, text) -> {
            if (text.contains("(s)") || text.contains("(ies)") || text.contains("(es)")) {
                found.add(key + ": " + text);
            }
        });
        assertEquals(List.of(), found);
    }

    @Test
    void frenchElidesBeforeAVowel() {
        // "de Overworld", "la End", "que il"...: the article or preposition loses its vowel.
        Pattern missing = Pattern.compile("(?<![\\p{L}'])(de|le|la|que|ne|se|je) (?=[aeiouéèêAEIOUÉÈÊ])");
        List<String> found = new ArrayList<>();
        FRENCH.forEach((key, text) -> {
            Matcher matcher = missing.matcher(text);
            if (matcher.find()) {
                found.add(key + ": " + text);
            }
        });
        assertEquals(List.of(), found);
    }

    @Test
    void frenchPutsASpaceBeforeColonsAndSemicolons() {
        Pattern tight = Pattern.compile("\\S[:;?!](?=\\s|$)");
        List<String> found = new ArrayList<>();
        FRENCH.forEach((key, text) -> {
            if (tight.matcher(text).find()) {
                found.add(key + ": " + text);
            }
        });
        assertEquals(List.of(), found);
    }

    @Test
    void theCrackerNamesAStructureAsTheMapDoes() {
        for (StructureObservation.Kind kind : StructureObservation.Kind.values()) {
            FeatureKind feature = ObservedFeatures.featureKind(kind);
            for (Map<String, String> language : List.of(ENGLISH, FRENCH)) {
                assertTrue(language.containsKey("chunkbasemod.feature." + feature.id()), kind + ": one name");
                assertTrue(language.containsKey("chunkbasemod.layer." + feature.id()), kind + ": several");
            }
        }
        List<String> ownNames = ENGLISH.keySet().stream().filter(key -> key.startsWith("chunkbasemod.crack.kind.")).toList();
        assertEquals(List.of(), ownNames, "the cracker has no structure names of its own");
    }
}
