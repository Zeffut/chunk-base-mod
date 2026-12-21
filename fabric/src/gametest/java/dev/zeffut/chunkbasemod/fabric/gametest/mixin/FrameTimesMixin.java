package dev.zeffut.chunkbasemod.fabric.gametest.mixin;

import dev.zeffut.chunkbasemod.fabric.gametest.FrameTimes;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Test only: times the client's tick and frame rendering for {@link FrameTimes} (ticket 41). Not the whole
 * {@code runTick}: the client GameTest lockstep parks the client thread inside it while the test runs.
 */
@Mixin(value = Minecraft.class, remap = false)
abstract class FrameTimesMixin {

    @Inject(method = "tick", at = @At("HEAD"))
    private void chunkbasemodGametest$tickStarted(CallbackInfo info) {
        FrameTimes.workStarted();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void chunkbasemodGametest$tickEnded(CallbackInfo info) {
        FrameTimes.workEnded();
    }

    @Inject(method = "renderFrame", at = @At("HEAD"))
    private void chunkbasemodGametest$renderStarted(boolean advanceGameTime, CallbackInfo info) {
        FrameTimes.workStarted();
    }

    @Inject(method = "renderFrame", at = @At("RETURN"))
    private void chunkbasemodGametest$renderEnded(boolean advanceGameTime, CallbackInfo info) {
        FrameTimes.workEnded();
        FrameTimes.frameEnded();
    }
}
