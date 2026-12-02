package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.FeatureKind;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayerTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theNetherMapOffersItsBiomesAndItsOwnStructuresOnly() {
        assertEquals(List.of(Layer.BIOMES, Layer.FORTRESS, Layer.BASTION_REMNANT, Layer.NETHER_RUINED_PORTAL), Layer.in(Level.NETHER));
    }

    @Test
    void theEndMapOffersItsBiomesAndEndCities() {
        assertEquals(List.of(Layer.BIOMES, Layer.END_CITY), Layer.in(Level.END));
    }

    @Test
    void theOverworldMapKeepsItsLayersAndNoneOfTheOtherDimensions() {
        List<Layer> overworld = Layer.in(Level.OVERWORLD);

        assertEquals(Layer.BIOMES, overworld.getFirst());
        assertTrue(overworld.containsAll(List.of(Layer.SLIME_CHUNKS, Layer.WORLD_SPAWN, Layer.STRONGHOLD, Layer.VILLAGE, Layer.RUINED_PORTAL)));
        assertFalse(overworld.contains(Layer.FORTRESS) || overworld.contains(Layer.BASTION_REMNANT)
            || overworld.contains(Layer.NETHER_RUINED_PORTAL) || overworld.contains(Layer.END_CITY));
    }

    @Test
    void everyFeatureKindIsMappedInItsOwnDimension() {
        for (FeatureKind kind : FeatureKind.values()) {
            assertTrue(Layer.of(kind).isIn(kind.dimension()), kind + " in " + kind.dimension());
        }
        assertEquals(Level.NETHER, FeatureKind.FORTRESS.dimension());
        assertEquals(Level.END, FeatureKind.END_CITY.dimension());
        assertEquals(Level.OVERWORLD, FeatureKind.VILLAGE.dimension());
    }

    @Test
    void aDimensionWithoutAMapHasNoLayers() {
        assertEquals(List.of(), Layer.in(ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("somemod", "moon"))));
    }

    @Test
    void theNetherAndEndStructuresAreShownByDefault() {
        for (Layer layer : List.of(Layer.FORTRESS, Layer.BASTION_REMNANT, Layer.NETHER_RUINED_PORTAL, Layer.END_CITY)) {
            assertTrue(layer.shownByDefault(), layer.id());
        }
    }

    @Test
    void selectAllActsOnTheFeatureKindsOfTheDimensionOnly() {
        List<Layer> overworld = Layer.featureKindsIn(Level.OVERWORLD);

        assertFalse(overworld.contains(Layer.BIOMES) || overworld.contains(Layer.SLIME_CHUNKS) || overworld.contains(Layer.WORLD_SPAWN),
            "not Feature Kinds: " + overworld);
        assertTrue(overworld.containsAll(List.of(Layer.STRONGHOLD, Layer.VILLAGE, Layer.MINESHAFT, Layer.TRIAL_CHAMBERS)));
        assertFalse(overworld.contains(Layer.FORTRESS));
        assertEquals(List.of(Layer.FORTRESS, Layer.BASTION_REMNANT, Layer.NETHER_RUINED_PORTAL), Layer.featureKindsIn(Level.NETHER));
        assertEquals(List.of(Layer.END_CITY), Layer.featureKindsIn(Level.END));
    }
}
