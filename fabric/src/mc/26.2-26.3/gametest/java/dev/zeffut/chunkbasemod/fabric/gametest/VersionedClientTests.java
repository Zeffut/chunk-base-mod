package dev.zeffut.chunkbasemod.fabric.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * The Fabric client GameTest calls that change between Minecraft versions (ADR-0008), here for 26.2 and 26.3 (Fabric
 * client GameTest API 6): a connection waits for its chunks itself.
 */
final class VersionedClientTests {

    private VersionedClientTests() {
    }

    /** The chunk waits of a connection to a dedicated server. */
    static ChunkWaits chunks(TestServerConnection connection) {
        return new ChunkWaits() {
            @Override
            public int waitForChunksDownload() {
                return connection.waitForChunksDownload();
            }

            @Override
            public int waitForChunksRender() {
                return connection.waitForChunksRender();
            }
        };
    }

    /** The chunk waits of a singleplayer world. */
    static ChunkWaits chunks(TestSingleplayerContext world) {
        return chunks(world.getConnection());
    }
}
