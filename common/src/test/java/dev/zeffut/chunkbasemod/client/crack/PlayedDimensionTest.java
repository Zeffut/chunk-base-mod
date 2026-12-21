package dev.zeffut.chunkbasemod.client.crack;

import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Which vanilla dimension a level plays (ticket 40): servers with several worlds (Multiverse-Core on Paper) name every
 * world but the main one {@code minecraft:<world name>}, with the dimension type of the vanilla dimension it plays.
 */
class PlayedDimensionTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static ResourceKey<Level> level(String id) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.parse(id));
    }

    @Test
    void theVanillaDimensionsAreThemselves() {
        assertEquals(Optional.of(Level.OVERWORLD), PlayedDimension.of(Level.OVERWORLD, Optional.of(BuiltinDimensionTypes.OVERWORLD)));
        assertEquals(Optional.of(Level.NETHER), PlayedDimension.of(Level.NETHER, Optional.of(BuiltinDimensionTypes.NETHER)));
        assertEquals(Optional.of(Level.END), PlayedDimension.of(Level.END, Optional.of(BuiltinDimensionTypes.END)));
    }

    @Test
    void aWorldOfAMultiWorldServerPlaysTheVanillaDimensionOfItsType() {
        assertEquals(Optional.of(Level.OVERWORLD), PlayedDimension.of(level("minecraft:smp_season3"), Optional.of(BuiltinDimensionTypes.OVERWORLD)));
        assertEquals(Optional.of(Level.NETHER), PlayedDimension.of(level("minecraft:smp_season3_nether"), Optional.of(BuiltinDimensionTypes.NETHER)));
        assertEquals(Optional.of(Level.END), PlayedDimension.of(level("minecraft:smp_season3_the_end"), Optional.of(BuiltinDimensionTypes.END)));
    }

    @Test
    void aDimensionOfAnotherTypeIsNoVanillaDimension() {
        ResourceKey<DimensionType> custom = ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.parse("example:sky"));
        assertEquals(Optional.empty(), PlayedDimension.of(level("example:sky"), Optional.of(custom)));
        assertEquals(Optional.empty(), PlayedDimension.of(level("example:caves"), Optional.of(BuiltinDimensionTypes.OVERWORLD_CAVES)));
        assertEquals(Optional.empty(), PlayedDimension.of(level("example:unknown"), Optional.empty()));
    }
}
