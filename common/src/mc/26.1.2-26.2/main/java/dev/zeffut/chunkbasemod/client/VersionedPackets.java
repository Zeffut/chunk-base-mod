package dev.zeffut.chunkbasemod.client;

import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;

/** Packet fields whose accessors change between Minecraft versions (ADR-0008), here for 26.1.2 and 26.2 (getters). */
public final class VersionedPackets {

    private VersionedPackets() {
    }

    public static int chunkX(ClientboundLevelChunkWithLightPacket packet) {
        return packet.getX();
    }

    public static int chunkZ(ClientboundLevelChunkWithLightPacket packet) {
        return packet.getZ();
    }
}
