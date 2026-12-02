package dev.zeffut.seedatlas.map;

import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void everyVanillaBiomeHasAHandPickedColour() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        List<String> missing = VanillaRegistries.createWorldLookup().lookupOrThrow(Registries.BIOME).listElementIds()
            .map(key -> key.identifier().toString())
            .filter(id -> !BiomePalette.isHandPicked(id))
            .toList();

        assertTrue(missing.isEmpty(), "biomes without a hand-picked colour: " + missing);
    }
}
