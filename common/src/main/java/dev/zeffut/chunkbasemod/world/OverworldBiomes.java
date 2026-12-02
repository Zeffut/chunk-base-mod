package dev.zeffut.chunkbasemod.world;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/**
 * The Overworld's biomes of one World Seed, and nothing else: the game's {@link RandomState} with only its climate
 * sampler compiled, on the shared vanilla registries and biome source. The same biomes as
 * {@link WorldModel#biomeAt}, for about 0.1 ms per World Seed instead of the World Model's 1.5 ms (which also sets up
 * the structures), so that thousands of World Seeds can be checked against biome Observations (ticket 19).
 *
 * <p>Measured (ticket 19, one thread): {@code WorldModel.create} 1.4 ms per seed; this 95 µs; a hand-wired density
 * function compiler skipping the RandomState's surface noises 73 µs, not kept: it would copy the RandomState's private
 * wiring for a quarter less. One biome then costs about 5 µs.
 *
 * <p>An instance is meant for one thread; building them is safe from several threads at once.
 */
public final class OverworldBiomes {

    private final Climate.Sampler sampler;

    private OverworldBiomes(Climate.Sampler sampler) {
        this.sampler = sampler;
    }

    /** The Overworld's biomes for {@code worldSeed}. The first call in a session loads the vanilla registries. */
    public static OverworldBiomes of(long worldSeed) {
        RandomState randomState = RandomState.create(Shared.NOISES, worldSeed, Shared.SETTINGS);
        return new OverworldBiomes(randomState.createClimateSampler(SamplerContext.EMPTY_UNCACHED));
    }

    /** The biome generated at a block, per quart (4 x 4 x 4 blocks) like the game. */
    public ResourceKey<Biome> biomeAt(int blockX, int blockY, int blockZ) {
        Holder<Biome> biome = Shared.SOURCE.getNoiseBiome(sampler.sample(blockX >> 2, blockY >> 2, blockZ >> 2));
        return biome.unwrapKey().orElseThrow(() -> new IllegalStateException("Unregistered biome " + biome));
    }

    private static final class Shared {
        private static final RegistryAccess REGISTRIES = VanillaWorldgen.registries();
        private static final HolderGetter<NormalNoise> NOISES = REGISTRIES.lookupOrThrow(Registries.NOISE);
        private static final NoiseGeneratorSettings SETTINGS =
            REGISTRIES.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        private static final MultiNoiseBiomeSource SOURCE = MultiNoiseBiomeSource.createFromPreset(
            REGISTRIES.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
    }
}
