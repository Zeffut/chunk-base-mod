package dev.zeffut.chunkbasemod.world;

import net.minecraft.resources.Identifier;

/**
 * One Feature predicted by the World Seed: a structure of {@code kind} starting in chunk ({@code chunkX},
 * {@code chunkZ}), shown at block ({@code blockX}, {@code blockZ}).
 *
 * <p>A Feature is first estimated (placement and a biome check, {@code checked} false, shown at the chunk centre or
 * the game's locate offset), then checked by the game's exact generation ({@code checked} true, shown at the centre
 * of the generated structure). Estimated Features that the exact generation rejects disappear.
 *
 * @param structure the vanilla structure, e.g. {@code minecraft:village_desert}
 * @param variant   the variant within the kind: the structure's name ({@code village_desert},
 *                  {@code ruined_portal_mountain}...), or what the exact generation tells apart within one structure
 *                  ({@code end_city_ship} for an end city with its ship)
 */
public record Feature(FeatureKind kind, Identifier structure, int chunkX, int chunkZ, int blockX, int blockZ, boolean checked, String variant) {

    /** A Feature whose variant is its structure's name. */
    public Feature(FeatureKind kind, Identifier structure, int chunkX, int chunkZ, int blockX, int blockZ, boolean checked) {
        this(kind, structure, chunkX, chunkZ, blockX, blockZ, checked, structure.getPath());
    }
}
