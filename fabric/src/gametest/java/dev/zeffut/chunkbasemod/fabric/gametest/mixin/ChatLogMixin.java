package dev.zeffut.chunkbasemod.fabric.gametest.mixin;

import dev.zeffut.chunkbasemod.fabric.gametest.ChatLog;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Test only (gametest source set, never in the mod's jar): keeps every line added to the chat in {@link ChatLog}, so
 * the client GameTests can read what the mod told the player (ticket 32).
 */
@Mixin(value = ChatComponent.class, remap = false)
abstract class ChatLogMixin {

    @Inject(method = "addMessage", at = @At("HEAD"))
    private void chunkbasemodGametest$log(Component message, MessageSignature signature, GuiMessageSource source, GuiMessageTag tag,
                                         CallbackInfo info) {
        ChatLog.add(message);
    }
}
