package dev.zeffut.seedatlas.map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class BiomePaletteTest {

    @Test
    void vanillaBiomesHaveHandPickedOpaqueColours() {
        assertEquals(0xFF91BD59, BiomePalette.argb("minecraft:plains"));
        assertEquals(0xFF2C5FC8, BiomePalette.argb("minecraft:ocean"));
        assertEquals(0xFFDBD3A0, BiomePalette.argb("minecraft:desert"));
    }

    @Test
    void unknownBiomesGetAStableOpaqueColourDerivedFromTheirId() {
        int modded = BiomePalette.argb("somemod:crystal_fields");

        assertEquals(0xFF, modded >>> 24);
        assertEquals(modded, BiomePalette.argb("somemod:crystal_fields"));
        assertNotEquals(modded, BiomePalette.argb("somemod:ash_dunes"));
    }
}
