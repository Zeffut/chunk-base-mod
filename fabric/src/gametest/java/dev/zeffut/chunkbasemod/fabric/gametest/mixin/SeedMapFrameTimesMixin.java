package dev.zeffut.chunkbasemod.fabric.gametest.mixin;

import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.fabric.gametest.FrameTimes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test only: times the Seed Map screen's drawing for {@link FrameTimes} (ticket 41). */
@Mixin(value = SeedMapScreen.class, remap = false)
abstract class SeedMapFrameTimesMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void chunkbasemodGametest$screenStarted(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo info) {
        FrameTimes.screenStarted();
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void chunkbasemodGametest$screenEnded(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo info) {
        FrameTimes.screenEnded();
    }
}
