package dev.zeffut.chunkbasemod.crack;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.zeffut.chunkbasemod.world.VanillaWorldgen;
import java.util.Map;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The SeedFinding libraries stop at 1.21.3 (ADR-0006): the placement the Crack assumes for each structure must be the
 * one of vanilla 26.3's structure_set registry, loaded from the game's own data pack (ADR-0002). Checked twice: the
 * parameters as the data pack states them, and the start chunks vanilla's own placement code picks.
 */
class StructurePlacementsTest {

    /** The salt vanilla's legacy_type_2 frequency reduction draws with, whatever the set's own salt (buried treasure). */
    private static final int LEGACY_TYPE_2_SALT = 10387320;

    static final Map<StructureObservation.Kind, ResourceKey<StructureSet>> VANILLA_SETS = Map.of(
        StructureObservation.Kind.DESERT_PYRAMID, BuiltinStructureSets.DESERT_PYRAMIDS,
        StructureObservation.Kind.JUNGLE_PYRAMID, BuiltinStructureSets.JUNGLE_TEMPLES,
        StructureObservation.Kind.SWAMP_HUT, BuiltinStructureSets.SWAMP_HUTS,
        StructureObservation.Kind.IGLOO, BuiltinStructureSets.IGLOOS,
        StructureObservation.Kind.SHIPWRECK, BuiltinStructureSets.SHIPWRECKS,
        StructureObservation.Kind.BURIED_TREASURE, BuiltinStructureSets.BURIED_TREASURES,
        StructureObservation.Kind.OCEAN_MONUMENT, BuiltinStructureSets.OCEAN_MONUMENTS,
        StructureObservation.Kind.TRIAL_CHAMBERS, BuiltinStructureSets.TRIAL_CHAMBERS,
        StructureObservation.Kind.END_CITY, BuiltinStructureSets.END_CITIES);

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    static RandomSpreadStructurePlacement vanilla(StructureObservation.Kind kind) {
        return (RandomSpreadStructurePlacement) VanillaWorldgen.registries().lookupOrThrow(Registries.STRUCTURE_SET)
            .getOrThrow(VANILLA_SETS.get(kind)).value().placement();
    }

    @ParameterizedTest
    @EnumSource(StructureObservation.Kind.class)
    void theCrackPlacesEachStructureLikeVanilla(StructureObservation.Kind kind) {
        // Through the codec: it is how the data pack states the placement, salt and frequency included.
        JsonObject json = StructurePlacement.CODEC.encodeStart(JsonOps.INSTANCE, vanilla(kind)).getOrThrow().getAsJsonObject();

        assertEquals("minecraft:random_spread", json.get("type").getAsString());
        assertFalse(json.has("exclusion_zone"));
        String method = json.has("frequency_reduction_method") ? json.get("frequency_reduction_method").getAsString() : "default";
        float frequency = json.has("frequency") ? json.get("frequency").getAsFloat() : 1.0f;
        if (frequency < 1.0f) {
            // The only reduced set the Crack uses: buried treasure, which draws with an arbitrary salt.
            assertEquals("legacy_type_2", method);
        }
        String spreadType = json.has("spread_type") ? json.get("spread_type").getAsString() : "linear";
        RegionPlacement.Spread spread = "triangular".equals(spreadType) ? RegionPlacement.Spread.TRIANGULAR : RegionPlacement.Spread.LINEAR;
        int salt = frequency < 1.0f ? LEGACY_TYPE_2_SALT : json.get("salt").getAsInt();

        RegionPlacement expected = new RegionPlacement(
            json.get("spacing").getAsInt(), json.get("separation").getAsInt(), salt, spread, frequency);
        assertEquals(expected, kind.placement());
    }

    @ParameterizedTest
    @EnumSource(StructureObservation.Kind.class)
    void theCrackAcceptsExactlyTheStartChunksVanillaPicks(StructureObservation.Kind kind) {
        RandomSpreadStructurePlacement placement = vanilla(kind);
        Random random = new Random(kind.ordinal());
        int starts = 0;
        for (int i = 0; i < 2000; i++) {
            long seed = random.nextLong();
            int regionX = random.nextInt(400) - 200, regionZ = random.nextInt(400) - 200;
            ChunkPos potential = placement.getPotentialStructureChunk(seed, regionX * placement.spacing(), regionZ * placement.spacing());
            // The chunk vanilla picks in the region, and chunks next to it.
            ChunkPos[] chunks = {potential, new ChunkPos(potential.x() + 1, potential.z()), new ChunkPos(potential.x(), potential.z() - 1)};
            for (ChunkPos chunk : chunks) {
                boolean vanillaStarts = placement.getPotentialStructureChunk(seed, chunk.x(), chunk.z()).equals(chunk)
                    && placement.applyAdditionalChunkRestrictions(chunk.x(), chunk.z(), seed);
                starts += vanillaStarts ? 1 : 0;
                StructureObservation observation = new StructureObservation(kind, chunk.x(), chunk.z());
                assertEquals(vanillaStarts, observation.fits(seed & ((1L << 48) - 1)), kind + " at " + chunk + ", seed " + seed);
            }
        }
        assertTrue(starts > 0, "no start of " + kind + " drawn");
    }
}
