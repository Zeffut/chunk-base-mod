package dev.zeffut.chunkbasemod.client.mixin;

import dev.zeffut.chunkbasemod.client.VersionedPackets;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands every received chunk to the structure scans of the Crack (ticket 16), once its blocks are in the client
 * level: at the end of the handler's client-thread run (its first, network-thread run stops at the hop). Likewise the
 * blocks set by block updates (single and of a section): a block the server hid until the player saw it gets its
 * chunk scanned again (ticket 40).
 *
 * <p>Reads the Hashed Seed from the Login and Respawn packets. The game only keeps it inside the level's private
 * {@code BiomeManager}, and a respawn in the same dimension keeps the old level, so the packets are the only
 * complete source. Injected right after the hop to the client thread, so the handler runs once, on that thread.
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {

    @Shadow
    private ClientLevel level;

    private static final String ENSURE_CLIENT_THREAD =
        "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V";

    @Inject(method = "handleLogin", at = @At(value = "INVOKE", target = ENSURE_CLIENT_THREAD, shift = At.Shift.AFTER))
    private void chunkbasemod$readLoginHashedSeed(ClientboundLoginPacket packet, CallbackInfo ci) {
        SeedSession.hashedSeedReceived(packet.commonPlayerSpawnInfo().seed());
    }

    @Inject(method = "handleRespawn", at = @At(value = "INVOKE", target = ENSURE_CLIENT_THREAD, shift = At.Shift.AFTER))
    private void chunkbasemod$readRespawnHashedSeed(ClientboundRespawnPacket packet, CallbackInfo ci) {
        SeedSession.hashedSeedReceived(packet.commonPlayerSpawnInfo().seed());
    }

    @Inject(method = "handleLevelChunkWithLight", at = @At("TAIL"))
    private void chunkbasemod$scanReceivedChunk(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
        SeedSession.chunkReceived(this.level, VersionedPackets.chunkX(packet), VersionedPackets.chunkZ(packet));
    }

    @Inject(method = "handleBlockUpdate", at = @At("TAIL"))
    private void chunkbasemod$scanRevealedBlock(ClientboundBlockUpdatePacket packet, CallbackInfo ci) {
        if (this.level != null) {
            SeedSession.blockChanged(this.level, packet.getPos(), packet.getBlockState());
        }
    }

    @Inject(method = "handleChunkBlocksUpdate", at = @At("TAIL"))
    private void chunkbasemod$scanRevealedBlocks(ClientboundSectionBlocksUpdatePacket packet, CallbackInfo ci) {
        if (this.level != null) {
            packet.runUpdates((pos, state) -> SeedSession.blockChanged(this.level, pos, state));
        }
    }
}
