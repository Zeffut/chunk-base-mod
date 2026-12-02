package dev.zeffut.seedatlas.crack;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.zeffut.seedatlas.world.VanillaWorldgen;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * The SeedFinding libraries stop at 1.21.3 (ADR-0006): the placement the Crack assumes for each structure must be the
 * one of vanilla 26.3's structure_set registry, loaded from the game's own data pack (ADR-0002).
 */
class LiftingPlacementsTest {

    private static final Map<StructureObservation.Kind, ResourceKey<StructureSet>> VANILLA_SETS = Map.of(
        StructureObservation.Kind.DESERT_PYRAMID, BuiltinStructureSets.DESERT_PYRAMIDS,
        StructureObservation.Kind.JUNGLE_PYRAMID, BuiltinStructureSets.JUNGLE_TEMPLES,
        StructureObservation.Kind.SWAMP_HUT, BuiltinStructureSets.SWAMP_HUTS,
        StructureObservation.Kind.IGLOO, BuiltinStructureSets.IGLOOS,
        StructureObservation.Kind.SHIPWRECK, BuiltinStructureSets.SHIPWRECKS);

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @EnumSource(StructureObservation.Kind.class)
    void theCrackPlacesEachStructureLikeVanilla(StructureObservation.Kind kind) {
        StructurePlacement vanilla = VanillaWorldgen.registries().lookupOrThrow(Registries.STRUCTURE_SET)
            .getOrThrow(VANILLA_SETS.get(kind)).value().placement();
        // Through the codec: it is how the data pack states the placement, salt and frequency included.
        JsonObject json = StructurePlacement.CODEC.encodeStart(JsonOps.INSTANCE, vanilla).getOrThrow().getAsJsonObject();

        assertEquals("minecraft:random_spread", json.get("type").getAsString());
        assertEquals("linear", json.has("spread_type") ? json.get("spread_type").getAsString() : "linear");
        assertEquals(1.0f, json.has("frequency") ? json.get("frequency").getAsFloat() : 1.0f);
        assertFalse(json.has("exclusion_zone"));

        RegionPlacement expected = new RegionPlacement(
            json.get("spacing").getAsInt(), json.get("separation").getAsInt(), json.get("salt").getAsInt());
        assertEquals(expected, kind.placement());
    }
}
