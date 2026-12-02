package dev.zeffut.chunkbasemod.neoforge.smoketest.mixin;

import net.neoforged.neoforge.client.loading.earlydisplay.EarlyWindowHandoff;
import org.lwjgl.sdl.SDLVideo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Smoke test only (smoketest source set, never in the mod's jar): the game window stays hidden, so a run never shows
 * on the owner's screens, takes the focus or wakes sleeping monitors. NeoForge already creates the window hidden and
 * shows it at the end of the early-window handoff; this skips that one call. The game still renders to its own
 * framebuffer, so screenshots work. Gradle sets {@code chunkbasemod.gametest.hiddenWindow} (as for Fabric's client
 * GameTests) and turns NeoForge's early loading window off; {@code -PshowTestWindow} leaves the window visible.
 */
@Mixin(value = EarlyWindowHandoff.class, remap = false)
abstract class HiddenWindowMixin {

    @Redirect(method = "completeWindowHandoff",
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDLVideo;SDL_ShowWindow(J)Z"))
    private static boolean chunkbasemodSmoketest$keepHidden(long window) {
        return Boolean.getBoolean("chunkbasemod.gametest.hiddenWindow") || SDLVideo.SDL_ShowWindow(window);
    }
}
