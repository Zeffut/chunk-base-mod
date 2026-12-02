package dev.zeffut.seedatlas.fabric.seed;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.zeffut.seedatlas.seed.SeedResolution;
import java.util.Optional;
import java.util.OptionalLong;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.WorldOptions;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * Client-side commands (never sent to the server): {@code /seedatlas seed <seed>}, {@code /seedatlas seed forget},
 * {@code /seedatlas status}.
 */
public final class SeedCommands {

    private SeedCommands() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(literal("seedatlas")
            .then(literal("seed")
                // Brigadier prefers a literal over an argument, so "forget" is never read as a text seed.
                .then(literal("forget").executes(SeedCommands::forget))
                .then(argument("seed", StringArgumentType.greedyString()).executes(SeedCommands::setSeed)))
            .then(literal("status").executes(SeedCommands::status)));
    }

    private static int setSeed(CommandContext<FabricClientCommandSource> context) {
        Optional<SeedResolution> resolution = resolution(context);
        if (resolution.isEmpty()) {
            return 0;
        }
        if (SeedSession.isSingleplayer()) {
            context.getSource().sendError(Component.translatable("seedatlas.command.singleplayer"));
            return 0;
        }
        // Numbers as numbers, any other text hashed the way the world creation screen does.
        OptionalLong seed = WorldOptions.parseSeed(StringArgumentType.getString(context, "seed"));
        if (seed.isEmpty()) {
            context.getSource().sendError(Component.translatable("seedatlas.command.empty_seed"));
            return 0;
        }
        resolution.get().manualSeed(seed.getAsLong());
        context.getSource().sendFeedback(Component.translatable("seedatlas.command.seed_set", Long.toString(seed.getAsLong())));
        return 1;
    }

    private static int forget(CommandContext<FabricClientCommandSource> context) {
        Optional<SeedResolution> resolution = resolution(context);
        if (resolution.isEmpty()) {
            return 0;
        }
        resolution.get().forget();
        context.getSource().sendFeedback(Component.translatable("seedatlas.command.forgotten"));
        return 1;
    }

    private static int status(CommandContext<FabricClientCommandSource> context) {
        SeedStatusText.details(SeedSession.status()).forEach(context.getSource()::sendFeedback);
        return 1;
    }

    private static Optional<SeedResolution> resolution(CommandContext<FabricClientCommandSource> context) {
        Optional<SeedResolution> resolution = SeedSession.current();
        if (resolution.isEmpty()) {
            context.getSource().sendError(Component.translatable("seedatlas.command.no_world"));
        }
        return resolution;
    }
}
