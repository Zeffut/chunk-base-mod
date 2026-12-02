package dev.zeffut.chunkbasemod.world;

/**
 * The world spawn a World Seed gives a new world: the chunk the server picks when it creates the world
 * ({@code ChunkGenerator#getOrigin}, a search of the climate noise for the spawn target, then
 * {@code MinecraftServer#setInitialSpawn}). The server then takes the first block of that chunk, from its north-west
 * corner, where a player can stand; when the chunk has none (all water, say), a neighbouring chunk in a spiral. That
 * last step needs the generated terrain, trees included, so the Seed Map only knows the chunk and shows the spawn at
 * its north-west corner, where the server's search starts and usually ends.
 */
public record WorldSpawn(int chunkX, int chunkZ) {

    /** X of the block where the Seed Map shows the spawn: the chunk's north-west corner. */
    public int blockX() {
        return chunkX * 16;
    }

    /** Z of the block where the Seed Map shows the spawn: the chunk's north-west corner. */
    public int blockZ() {
        return chunkZ * 16;
    }
}
