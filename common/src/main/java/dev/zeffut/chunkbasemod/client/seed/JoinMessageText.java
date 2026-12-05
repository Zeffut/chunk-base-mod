package dev.zeffut.chunkbasemod.client.seed;

import dev.zeffut.chunkbasemod.client.ChunkBaseModClient;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/**
 * The line {@link JoinMessages} shows on joining a world, with the real name of the Seed Map key ("[²]"): hovering the
 * key says where to change it, a click on it types {@code /cbm map} in the chat field; the commands it names are typed
 * in the chat field by a click too. Without a key bound, it names {@code /cbm map} instead.
 */
public final class JoinMessageText {

    private JoinMessageText() {
    }

    /** The whole line, prefixed "[Chunk Base Mod]": discreet (grey) for the map key, plain when the seed is unknown. */
    public static Component of(JoinMessages.Kind kind) {
        Optional<Component> key = ChunkBaseModClient.openSeedMapKeyName();
        String suffix = key.isPresent() ? "" : ".no_key";
        Component open = key.<Component>map(JoinMessageText::key).orElseGet(() -> SeedCommands.clickToType("/cbm map", "/cbm map"));
        return switch (kind) {
            case MAP_KEY -> SeedCommands.prefixed(Component.translatable("chunkbasemod.join.map" + suffix, open,
                SeedCommands.clickToType("/cbm help", "/cbm help"))).withStyle(ChatFormatting.GRAY);
            case SEED_UNKNOWN -> SeedCommands.prefixed(Component.translatable("chunkbasemod.join.seed_unknown" + suffix, open,
                SeedCommands.clickToType("/cbm seed set <seed>", "/cbm seed set ")));
        };
    }

    /** "[²]" in yellow; hovering tells where to change the key, a click types {@code /cbm map}. */
    private static MutableComponent key(Component name) {
        return Component.literal("[").append(name).append("]").withStyle(style -> style
            .withColor(ChatFormatting.YELLOW)
            .withClickEvent(new ClickEvent.SuggestCommand("/cbm map"))
            .withHoverEvent(new HoverEvent.ShowText(Component.translatable("chunkbasemod.join.key.tooltip"))));
    }
}
