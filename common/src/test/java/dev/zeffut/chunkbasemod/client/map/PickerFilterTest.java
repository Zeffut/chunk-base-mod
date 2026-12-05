package dev.zeffut.chunkbasemod.client.map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The filter of the searchable pickers (ticket 30): by translated name or id, ignoring case and accents. */
class PickerFilterTest {

    @Test
    void anEmptyOrBlankFilterKeepsEverything() {
        assertTrue(PickerFilter.matches("", "Plaine", "minecraft:plains"));
        assertTrue(PickerFilter.matches("   ", "Plaine", "minecraft:plains"));
    }

    @Test
    void thePartTypedMatchesAnywhereInTheName_whateverItsCaseAndAccents() {
        assertTrue(PickerFilter.matches("foret", "Forêt de bouleaux", "minecraft:birch_forest"));
        assertTrue(PickerFilter.matches("FORÊT", "forêt de bouleaux", "minecraft:birch_forest"));
        assertTrue(PickerFilter.matches("bouleau", "Forêt de bouleaux", "minecraft:birch_forest"));
        assertTrue(PickerFilter.matches("  mushroom ", "Mushroom Fields", "minecraft:mushroom_fields"));
        assertFalse(PickerFilter.matches("desert", "Forêt de bouleaux", "minecraft:birch_forest"));
    }

    @Test
    void theIdMatchesToo_withSpacesForUnderscores() {
        assertTrue(PickerFilter.matches("birch", "Forêt de bouleaux", "minecraft:birch_forest"));
        assertTrue(PickerFilter.matches("birch_for", "Forêt de bouleaux", "minecraft:birch_forest"));
        assertTrue(PickerFilter.matches("birch for", "Forêt de bouleaux", "minecraft:birch_forest"));
        assertFalse(PickerFilter.matches("minecraft", "Forêt de bouleaux", "minecraft:birch_forest"), "not the namespace");
    }

    @Test
    void everyWordTypedMustMatch_inAnyOrder() {
        assertTrue(PickerFilter.matches("bouleaux foret", "Forêt de bouleaux", "minecraft:birch_forest"));
        assertTrue(PickerFilter.matches("old growth birch", "Old Growth Birch Forest", "minecraft:old_growth_birch_forest"));
        assertFalse(PickerFilter.matches("old taiga birch", "Old Growth Birch Forest", "minecraft:old_growth_birch_forest"));
    }
}
