package dev.zeffut.chunkbasemod.client;

import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;

/** Packet fields whose accessors change between Minecraft versions (ADR-0008), here for 26.3 (a record). */
public final class VersionedPackets {

    private VersionedPackets() {
    }

    public static int chunkX(ClientboundLevelChunkWithLightPacket packet) {
        return packet.x();
    }

    public static int chunkZ(ClientboundLevelChunkWithLightPacket packet) {
        return packet.z();
    }
}
