package dev.zeffut.chunkbasemod.fabric.gametest.mixin;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Test only (gametest source set, never in the mod's jar): the client GameTests' game window is created hidden
 * (SDL_WINDOW_HIDDEN), so a run never shows on the owner's screens, takes the focus or wakes sleeping monitors. The
 * game still renders to its own framebuffer, so screenshots work. Gradle sets {@code chunkbasemod.gametest.hiddenWindow};
 * {@code -PshowTestWindow} leaves the window visible, to watch a run.
 */
@Mixin(value = Window.class, remap = false)
abstract class HiddenTestWindowMixin {

    private static final long SDL_WINDOW_HIDDEN = 0x8L;

    @ModifyArg(
            method = "createWindow",
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/api/device/GpuBackend;createWindow(Ljava/lang/String;IIJ)J"),
            index = 3)
    private long chunkbasemodGametest$hidden(long flags) {
        return Boolean.getBoolean("chunkbasemod.gametest.hiddenWindow") ? flags | SDL_WINDOW_HIDDEN : flags;
    }
}
