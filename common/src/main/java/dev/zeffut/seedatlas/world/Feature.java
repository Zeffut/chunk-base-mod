package dev.zeffut.seedatlas.world;

import net.minecraft.resources.Identifier;

/**
 * One Feature predicted by the World Seed: a structure of {@code kind} starting in chunk ({@code chunkX},
 * {@code chunkZ}), shown at block ({@code blockX}, {@code blockZ}).
 *
 * <p>A Feature is first estimated (placement and a biome check, {@code checked} false, shown at the chunk centre or
 * the game's locate offset), then checked by the game's exact generation ({@code checked} true, shown at the centre
 * of the generated structure). Estimated Features that the exact generation rejects disappear.
 *
 * @param structure the vanilla structure, e.g. {@code minecraft:village_desert}: the variant within the kind
 */
public record Feature(FeatureKind kind, Identifier structure, int chunkX, int chunkZ, int blockX, int blockZ, boolean checked) {

    /** The variant within the kind, e.g. {@code village_desert} or {@code ruined_portal_mountain}. */
    public String variant() {
        return structure.getPath();
    }
}
