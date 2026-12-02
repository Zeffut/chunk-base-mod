package dev.zeffut.seedatlas.fabric.mixin;

import dev.zeffut.seedatlas.fabric.seed.SeedSession;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reads the Hashed Seed from the Login and Respawn packets. The game only keeps it inside the level's private
 * {@code BiomeManager}, and a respawn in the same dimension keeps the old level, so the packets are the only
 * complete source. Injected right after the hop to the client thread, so the handler runs once, on that thread.
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {

    private static final String ENSURE_CLIENT_THREAD =
        "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V";

    @Inject(method = "handleLogin", at = @At(value = "INVOKE", target = ENSURE_CLIENT_THREAD, shift = At.Shift.AFTER))
    private void seedatlas$readLoginHashedSeed(ClientboundLoginPacket packet, CallbackInfo ci) {
        SeedSession.hashedSeedReceived(packet.commonPlayerSpawnInfo().seed());
    }

    @Inject(method = "handleRespawn", at = @At(value = "INVOKE", target = ENSURE_CLIENT_THREAD, shift = At.Shift.AFTER))
    private void seedatlas$readRespawnHashedSeed(ClientboundRespawnPacket packet, CallbackInfo ci) {
        SeedSession.hashedSeedReceived(packet.commonPlayerSpawnInfo().seed());
    }
}
