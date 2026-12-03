package dev.zeffut.chunkbasemod.fabric.gametest.mixin;

import com.mojang.blaze3d.platform.Window;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Test only (gametest source set, never in the mod's jar): the client GameTests' game window is created hidden
 * (GLFW_VISIBLE false, Minecraft 26.1.2 and 26.2 open it with GLFW), so a run never shows on the owner's screens, takes
 * the focus or wakes sleeping monitors. The game still renders to its own framebuffer, so screenshots work. Minecraft
 * 26.2 shows the window itself once loaded: {@code HiddenTestWindowShowMixin} keeps it hidden. Gradle sets
 * {@code chunkbasemod.gametest.hiddenWindow}; {@code -PshowTestWindow} leaves the window visible, to watch a run.
 */
@Mixin(value = Window.class, remap = false)
abstract class HiddenTestWindowMixin {

    @Inject(
            method = "createGlfwWindow",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwCreateWindow(IILjava/lang/CharSequence;JJ)J"))
    private static void chunkbasemodGametest$hidden(CallbackInfoReturnable<Long> cir) {
        if (Boolean.getBoolean("chunkbasemod.gametest.hiddenWindow")) {
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        }
    }
}
