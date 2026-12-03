package dev.zeffut.chunkbasemod.world;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

/** The biomes of a biome source with one climate sampler, per quart (4 x 4 x 4 blocks): {@link VersionedWorldgen#biomes}. */
@FunctionalInterface
interface QuartBiomes {
    Holder<Biome> at(int quartX, int quartY, int quartZ);
}
