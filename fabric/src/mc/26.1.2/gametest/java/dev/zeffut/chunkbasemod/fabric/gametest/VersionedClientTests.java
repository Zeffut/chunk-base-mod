package dev.zeffut.chunkbasemod.fabric.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.context.TestClientLevelContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * The Fabric client GameTest calls that change between Minecraft versions (ADR-0008), here for 26.1.2 (Fabric client
 * GameTest API 5): the chunk waits belong to the client level of a connection or world.
 */
final class VersionedClientTests {

    private VersionedClientTests() {
    }

    /** The chunk waits of a connection to a dedicated server. */
    static ChunkWaits chunks(TestServerConnection connection) {
        return chunks(connection.getClientLevel());
    }

    /** The chunk waits of a singleplayer world. */
    static ChunkWaits chunks(TestSingleplayerContext world) {
        return chunks(world.getClientLevel());
    }

    private static ChunkWaits chunks(TestClientLevelContext level) {
        return new ChunkWaits() {
            @Override
            public int waitForChunksDownload() {
                return level.waitForChunksDownload();
            }

            @Override
            public int waitForChunksRender() {
                return level.waitForChunksRender();
            }
        };
    }
}
