package dev.zeffut.chunkbasemod.map;

import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BiomePaletteTest {

    private static List<String> vanillaBiomes;

    @BeforeAll
    static void vanillaBiomes() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        vanillaBiomes = VanillaRegistries.createWorldLookup().lookupOrThrow(Registries.BIOME).listElementIds()
            .map(key -> key.identifier().toString())
            .toList();
    }

    @Test
    void theInGamePaletteUsesColoursCloseToTheGame() {
        assertEquals(0xFF91BD59, BiomePalette.IN_GAME.argb("minecraft:plains"));
        assertEquals(0xFF2C5FC8, BiomePalette.IN_GAME.argb("minecraft:ocean"));
        assertEquals(0xFFDBD3A0, BiomePalette.IN_GAME.argb("minecraft:desert"));
    }

    @Test
    void theClassicMapPaletteGivesTheSameBiomesOtherColours() {
        assertEquals(0xFFA8D848, BiomePalette.CLASSIC.argb("minecraft:plains"));
        assertEquals(0xFF1A4FA0, BiomePalette.CLASSIC.argb("minecraft:ocean"));
        assertEquals(0xFFF0C850, BiomePalette.CLASSIC.argb("minecraft:desert"));
    }

    @Test
    void palettesAreFoundByTheIdWrittenInTheSettingsFile() {
        assertEquals(BiomePalette.CLASSIC, BiomePalette.byId("classic").orElseThrow());
        assertEquals(BiomePalette.IN_GAME, BiomePalette.byId("IN_GAME").orElseThrow());
        assertTrue(BiomePalette.byId("rainbow").isEmpty());
    }

    @ParameterizedTest
    @EnumSource(BiomePalette.class)
    void unknownBiomesGetAStableOpaqueColourDerivedFromTheirId(BiomePalette palette) {
        int modded = palette.argb("somemod:crystal_fields");

        assertEquals(0xFF, modded >>> 24);
        assertEquals(modded, palette.argb("somemod:crystal_fields"));
        assertNotEquals(modded, palette.argb("somemod:ash_dunes"));
    }

    @ParameterizedTest
    @EnumSource(BiomePalette.class)
    void everyVanillaBiomeHasAHandPickedColour(BiomePalette palette) {
        List<String> missing = vanillaBiomes.stream().filter(id -> !palette.isHandPicked(id)).toList();

        assertTrue(missing.isEmpty(), "biomes without a hand-picked colour: " + missing);
    }

    @Test
    void theClassicMapPaletteGivesEveryVanillaBiomeItsOwnColour() {
        Map<Integer, String> seen = new HashMap<>();
        for (String id : vanillaBiomes) {
            String other = seen.put(BiomePalette.CLASSIC.argb(id), id);
            assertTrue(other == null, id + " and " + other + " share a colour");
        }
    }
}
