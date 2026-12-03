package dev.zeffut.chunkbasemod.fabric.gametest.mixin;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Test only (gametest source set, never in the mod's jar): Minecraft 26.2 creates its GLFW window hidden and shows it
 * once loaded; the client GameTests' window stays hidden ({@link HiddenTestWindowMixin}).
 */
@Mixin(value = Minecraft.class, remap = false)
abstract class HiddenTestWindowShowMixin {

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwShowWindow(J)V"))
    private void chunkbasemodGametest$keepHidden(long window) {
        if (!Boolean.getBoolean("chunkbasemod.gametest.hiddenWindow")) {
            GLFW.glfwShowWindow(window);
        }
    }
}
