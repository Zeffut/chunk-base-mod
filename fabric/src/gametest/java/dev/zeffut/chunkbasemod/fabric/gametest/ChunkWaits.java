package dev.zeffut.chunkbasemod.fabric.gametest;

/**
 * Waits for the chunks of the client's level, whatever the Fabric client GameTest API calls the object that has them
 * ({@link VersionedClientTests}).
 */
interface ChunkWaits {
    int waitForChunksDownload();

    int waitForChunksRender();
}
