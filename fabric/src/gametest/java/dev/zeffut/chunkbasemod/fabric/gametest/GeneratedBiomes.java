package dev.zeffut.chunkbasemod.fabric.gametest;

import java.util.concurrent.CompletableFuture;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

/** The server's own BIOMES chunk step on a chunk, run from a GameTest on the server thread. */
final class GeneratedBiomes {

    private GeneratedBiomes() {
    }

    /**
     * Fills the biomes of {@code chunk} as ChunkMap does. Minecraft 26.1.2 and 26.2 read the structure references of
     * the level's chunks there (Beardifier, on a worker thread), which only the server thread loads: it keeps running
     * its tasks while it waits, instead of blocking on the step.
     */
    static void fill(MinecraftServer server, NoiseBasedChunkGenerator generator, RandomState randomState,
                     StructureManager structures, ChunkAccess chunk) {
        CompletableFuture<ChunkAccess> step = generator.createBiomes(randomState, Blender.empty(), structures, chunk);
        server.managedBlock(step::isDone);
        step.join();
    }
}
