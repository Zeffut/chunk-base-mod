package dev.zeffut.chunkbasemod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * The current screen and the toasts, which Minecraft 26.1.2 keeps in Minecraft itself (ADR-0008; 26.2 and later:
 * src/mc/26.2-26.3).
 */
public final class VersionedScreens {

    private VersionedScreens() {
    }

    public static @Nullable Screen current(Minecraft minecraft) {
        return minecraft.screen;
    }

    public static void set(Minecraft minecraft, @Nullable Screen screen) {
        minecraft.setScreen(screen);
    }

    public static ToastManager toasts(Minecraft minecraft) {
        return minecraft.getToastManager();
    }
}
