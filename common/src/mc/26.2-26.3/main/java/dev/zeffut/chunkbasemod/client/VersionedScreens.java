package dev.zeffut.chunkbasemod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * The current screen and the toasts, which the game keeps in its Gui from Minecraft 26.2 on (ADR-0008; 26.1.2:
 * src/mc/26.1.2).
 */
public final class VersionedScreens {

    private VersionedScreens() {
    }

    public static @Nullable Screen current(Minecraft minecraft) {
        return minecraft.gui.screen();
    }

    public static void set(Minecraft minecraft, @Nullable Screen screen) {
        minecraft.gui.setScreen(screen);
    }

    public static ToastManager toasts(Minecraft minecraft) {
        return minecraft.gui.toastManager();
    }
}
