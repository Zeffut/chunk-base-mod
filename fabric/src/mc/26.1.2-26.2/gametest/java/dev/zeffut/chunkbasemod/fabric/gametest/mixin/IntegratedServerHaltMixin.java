package dev.zeffut.chunkbasemod.fabric.gametest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Test only (gametest source set, never in the mod's jar): leaving a singleplayer world in a client GameTest could
 * hang forever on 26.1.2 and 26.2. {@code IntegratedServer#halt} waits on the render thread for a task of the server
 * thread, while the client GameTest API holds the server thread until the render thread's tick ends. Fabric API fixed
 * it for 26.3 only (fabric-client-gametest-api-v1 6.0.12, {@code threading.IntegratedServerMixin}, Apache-2.0): the
 * guest removal is queued instead of awaited, which is what this does for the older versions.
 */
@Mixin(value = IntegratedServer.class, remap = false)
abstract class IntegratedServerHaltMixin {

    @WrapOperation(method = "halt", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/server/IntegratedServer;executeBlocking(Ljava/lang/Runnable;)V"))
    private void chunkbasemodGametest$queueGuestRemoval(IntegratedServer server, Runnable task, Operation<Void> original) {
        if (server.isSameThread()) {
            original.call(server, task);
        } else if (!server.isStopped()) {
            server.execute(task);
        }
    }
}
