package dev.zeffut.chunkbasemod.client.compat;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import dev.zeffut.chunkbasemod.client.seed.SeedCommands;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.client.seed.Wording;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.Pins;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import org.jspecify.annotations.Nullable;

/**
 * The Pins deleted with their Waypoint inside a Map Mod (ticket 38): the player is told at once, and can put them back.
 * The deletion happens in the Map Mod's own screen (Xaero's waypoint list or World Map, JourneyMap's), over which only
 * the game's toasts show: a toast says which Pin went, and a chat line says it again with an [Undo] that types
 * {@value #UNDO_COMMAND} (the command puts back the Pins of the last such deletion, with their Waypoints). Only the
 * client thread uses it.
 */
public final class MapModDeletions {

    /** The command that puts the Pins back. */
    public static final String UNDO_COMMAND = "/cbm pins undo";
    private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId(8000L);

    private static @Nullable Pins from;
    private static List<Pin> deleted = List.of();
    private static @Nullable Component notice;

    private MapModDeletions() {
    }

    /** {@code pins} deleted {@code gone} because the player deleted their Waypoints in a Map Mod: tells the player. */
    public static void deleted(Pins pins, List<Pin> gone) {
        from = pins;
        deleted = List.copyOf(gone);
        Component text = gone.size() == 1
            ? Component.translatable("chunkbasemod.toast.pin_deleted_with_waypoint", gone.getFirst().name())
            : Wording.counted("chunkbasemod.toast.pins_deleted_with_waypoints", gone.size());
        notice = text;
        Minecraft minecraft = Minecraft.getInstance();
        SystemToast.addOrUpdate(VersionedScreens.toasts(minecraft), TOAST, text,
            Component.translatable("chunkbasemod.toast.undo_with_command", UNDO_COMMAND));
        if (minecraft.player != null) {
            minecraft.player.sendSystemMessage(SeedCommands.prefixed(Component.empty().append(text).append(" ").append(undoLink())));
        }
    }

    /**
     * Puts back the Pins of the last deletion in a Map Mod, with new Waypoints, if they belong to the Pins open now;
     * returns how many came back (0 if none to put back). Only once.
     */
    public static int undo() {
        Pins pins = from;
        List<Pin> back = deleted;
        from = null;
        deleted = List.of();
        notice = null;
        if (pins == null || back.isEmpty() || SeedSession.pins().orElse(null) != pins) {
            return 0;
        }
        return pins.restoreAll(back);
    }

    /** The text of the last notice, while its Pins can be put back (tests and tooling). */
    public static Optional<String> notice() {
        return Optional.ofNullable(notice).map(Component::getString);
    }

    /** True while the game shows the toast of a deletion (tests and tooling). */
    public static boolean toastShown() {
        return VersionedScreens.toasts(Minecraft.getInstance()).getToast(SystemToast.class, TOAST) != null;
    }

    /** "[Undo]" in yellow: a click types the command, hovering says so. */
    private static Component undoLink() {
        return Component.literal("[").append(Component.translatable("chunkbasemod.toast.undo")).append("]").withStyle(style -> style
            .withColor(ChatFormatting.YELLOW)
            .withClickEvent(new ClickEvent.SuggestCommand(UNDO_COMMAND))
            .withHoverEvent(new HoverEvent.ShowText(Component.translatable("chunkbasemod.help.click", UNDO_COMMAND))));
    }
}
