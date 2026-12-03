package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.EndSpikeConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * The vanilla calls of the GameTests whose signatures change between Minecraft versions (ADR-0008), here for 26.1.2
 * and 26.2. They build the reference the tests compare Chunk Base Mod with: the game's own worldgen, as the server
 * runs it.
 */
final class VersionedVanilla {

    private VersionedVanilla() {
    }

    /** The RandomState of {@code generator} for {@code seed}, as ChunkMap's constructor builds it. */
    static RandomState randomState(RegistryAccess registries, NoiseBasedChunkGenerator generator, long seed) {
        return RandomState.create(generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), seed);
    }

    static StructureTemplateManager templates(MinecraftServer server) {
        return server.getStructureManager();
    }

    /** The biome the source generates at a quart, with the RandomState's sampler (it keeps no cache). */
    static Holder<Biome> noiseBiome(BiomeSource source, RandomState randomState, int quartX, int quartY, int quartZ) {
        return source.getNoiseBiome(quartX, quartY, quartZ, randomState.sampler());
    }

    /** The chunk the server spawns a new world's players around: MinecraftServer#setInitialSpawn's first guess. */
    static ChunkPos worldSpawnChunk(NoiseBasedChunkGenerator generator, RandomState randomState) {
        return ChunkPos.containing(randomState.sampler().findSpawnPosition());
    }

    /** A key of the keyboard, by its key code. */
    static InputConstants.Key keyboardKey(int keyCode) {
        return InputConstants.Type.KEYSYM.getOrCreate(keyCode);
    }

    /** Builds the vanilla end spikes {@code spikes} (obsidian, cages) in {@code level}, for the chunk at {@code origin}. */
    static void placeEndSpikes(List<EndSpikeFeature.EndSpike> spikes, ServerLevel level, RandomSource random, BlockPos origin) {
        Feature.END_SPIKE.place(new EndSpikeConfiguration(false, spikes, (BlockPos) null), level, level.getChunkSource().getGenerator(),
            random, origin);
    }
}
