package dev.zeffut.chunkbasemod.fabric.seed;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * Client-side commands (never sent to the server): {@code /chunkbasemod seed <number>}, {@code /chunkbasemod seed set
 * <seed>} (a number or a text), {@code /chunkbasemod seed forget}, {@code /chunkbasemod status}, and for the built-in
 * Crack (ticket 25, as the Seed Map's buttons) {@code /chunkbasemod crack start|stop|compute|cancel|status|reset};
 * {@code pause} and {@code resume}, from before ticket 25, are kept as other names of {@code stop} and {@code start}.
 * {@code /cbm} is a short alias of {@code /chunkbasemod}, with the same tree.
 *
 * <p>No two siblings accept the same input, so Brigadier finds no ambiguity: under {@code seed}, the literals
 * {@code forget} and {@code set} sit next to a number argument (which "forget" is not), and a text seed goes after
 * {@code set} (ticket 25: a text argument next to {@code forget} was flagged at every join).
 */
public final class SeedCommands {

    /** The full name and its short alias, each with the whole tree (no redirect: Brigadier's are fragile on clients). */
    public static final List<String> NAMES = List.of("chunkbasemod", "cbm");

    private SeedCommands() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> register(dispatcher));
    }

    /** Registers both trees on {@code dispatcher} (the game's, or a test's). */
    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        NAMES.forEach(name -> dispatcher.register(tree(name)));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> tree(String name) {
        return literal(name)
            .then(literal("seed")
                .then(literal("forget").executes(SeedCommands::forget))
                .then(literal("set").then(argument("seed", StringArgumentType.greedyString()).executes(SeedCommands::setSeed)))
                .then(argument("number", LongArgumentType.longArg()).executes(SeedCommands::setNumber)))
            .then(literal("status").executes(SeedCommands::status))
            .then(literal("crack")
                .then(literal("status").executes(SeedCommands::crackStatus))
                .then(literal("start").executes(SeedCommands::start))
                .then(literal("resume").executes(SeedCommands::start))
                .then(literal("stop").executes(context -> crack(context, CrackSession::stop, "chunkbasemod.command.crack.stopped")))
                .then(literal("pause").executes(context -> crack(context, CrackSession::stop, "chunkbasemod.command.crack.stopped")))
                .then(literal("compute").executes(SeedCommands::compute))
                .then(literal("cancel").executes(context -> crack(context, CrackSession::cancel, "chunkbasemod.command.crack.cancelled")))
                .then(literal("reset").executes(context -> {
                    int result = crack(context, CrackSession::reset, "chunkbasemod.command.crack.reset");
                    SeedSession.rescanLoadedChunks(Minecraft.getInstance());
                    return result;
                })));
    }

    private static int crackStatus(CommandContext<FabricClientCommandSource> context) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            context.getSource().sendFeedback(Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        CrackStatusText.lines(crack.get().status()).forEach(line -> context.getSource().sendFeedback(line.text()));
        context.getSource().sendFeedback(Component.translatable("chunkbasemod.command.crack.chunks", SeedSession.structures().chunksScanned()));
        return 1;
    }

    private static int start(CommandContext<FabricClientCommandSource> context) {
        if (!SeedSession.startCrack()) {
            context.getSource().sendError(Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        context.getSource().sendFeedback(Component.translatable("chunkbasemod.command.crack.started"));
        return 1;
    }

    private static int compute(CommandContext<FabricClientCommandSource> context) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            context.getSource().sendError(Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        CrackSession.Compute result = crack.get().compute();
        Component message = CrackStatusText.compute(result, crack.get().status());
        if (result == CrackSession.Compute.STARTED || result == CrackSession.Compute.ALREADY_COMPUTING) {
            context.getSource().sendFeedback(message);
            return 1;
        }
        context.getSource().sendError(message);
        return 0;
    }

    private static int crack(CommandContext<FabricClientCommandSource> context, Consumer<CrackSession> action, String done) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            context.getSource().sendError(Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        action.accept(crack.get());
        context.getSource().sendFeedback(Component.translatable(done));
        return 1;
    }

    private static int setSeed(CommandContext<FabricClientCommandSource> context) {
        return tell(context, ManualSeed.type(StringArgumentType.getString(context, "seed")));
    }

    private static int setNumber(CommandContext<FabricClientCommandSource> context) {
        return tell(context, ManualSeed.type(Long.toString(LongArgumentType.getLong(context, "number"))));
    }

    private static int forget(CommandContext<FabricClientCommandSource> context) {
        return tell(context, ManualSeed.forget());
    }

    /** The outcome of a typed seed, as the Seed Map's seed entry gets it, in chat. */
    private static int tell(CommandContext<FabricClientCommandSource> context, ManualSeed.Outcome outcome) {
        if (outcome.done()) {
            context.getSource().sendFeedback(outcome.message());
            return 1;
        }
        context.getSource().sendError(outcome.message());
        return 0;
    }

    private static int status(CommandContext<FabricClientCommandSource> context) {
        SeedStatusText.details(SeedSession.status()).forEach(context.getSource()::sendFeedback);
        return 1;
    }
}
