package dev.zeffut.chunkbasemod.client.crack;

import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;

/**
 * The vanilla dimension a level plays (ticket 40). Servers with several worlds (Multiverse-Core on Paper) name every
 * world but the main one {@code minecraft:<world name>}, so the client's level is then neither
 * {@link Level#OVERWORLD} nor {@link Level#END}; its dimension type still tells which vanilla dimension it plays, and so
 * which structures and biomes it generates. A level of another dimension type plays none.
 */
public final class PlayedDimension {

    private static final Map<ResourceKey<DimensionType>, ResourceKey<Level>> BY_TYPE = Map.of(
        BuiltinDimensionTypes.OVERWORLD, Level.OVERWORLD,
        BuiltinDimensionTypes.NETHER, Level.NETHER,
        BuiltinDimensionTypes.END, Level.END);

    private PlayedDimension() {
    }

    /** The vanilla dimension that {@code level} plays, if any. */
    public static Optional<ResourceKey<Level>> of(Level level) {
        return of(level.dimension(), level.dimensionTypeRegistration().unwrapKey());
    }

    /** The vanilla dimension that the level {@code dimension}, of dimension type {@code type}, plays, if any. */
    public static Optional<ResourceKey<Level>> of(ResourceKey<Level> dimension, Optional<ResourceKey<DimensionType>> type) {
        if (BY_TYPE.containsValue(dimension)) {
            return Optional.of(dimension);
        }
        return type.map(BY_TYPE::get);
    }

    /** Whether {@code level} plays the Overworld. */
    public static boolean overworld(Level level) {
        return of(level).filter(Level.OVERWORLD::equals).isPresent();
    }

    /** Whether {@code level} plays the End. */
    public static boolean end(Level level) {
        return of(level).filter(Level.END::equals).isPresent();
    }
}
