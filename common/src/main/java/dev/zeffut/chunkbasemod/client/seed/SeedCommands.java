package dev.zeffut.chunkbasemod.client.seed;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Client-side commands (never sent to the server): {@code /chunkbasemod seed <number>}, {@code /chunkbasemod seed set
 * <seed>} (a number or a text), {@code /chunkbasemod seed forget}, {@code /chunkbasemod status}, and for the built-in
 * Crack (ticket 25, as the Seed Map's buttons) {@code /chunkbasemod crack start|stop|compute|cancel|status|reset};
 * {@code pause} and {@code resume}, from before ticket 25, are kept as other names of {@code stop} and {@code start}.
 * {@code /cbm} is a short alias of {@code /chunkbasemod}, with the same tree. Each loader has its own client command
 * source {@code S}: it registers the tree with its dispatcher and says how to send feedback and errors to that source.
 *
 * <p>No two siblings accept the same input, so Brigadier finds no ambiguity: under {@code seed}, the literals
 * {@code forget} and {@code set} sit next to a number argument (which "forget" is not), and a text seed goes after
 * {@code set} (ticket 25: a text argument next to {@code forget} was flagged at every join).
 */
public final class SeedCommands<S> {

    /** The full name and its short alias, each with the whole tree (no redirect: Brigadier's are fragile on clients). */
    public static final List<String> NAMES = List.of("chunkbasemod", "cbm");

    private final BiConsumer<S, Component> feedback;
    private final BiConsumer<S, Component> error;

    /** Commands answering through the loader's {@code feedback} and {@code error} of its command source. */
    public SeedCommands(BiConsumer<S, Component> feedback, BiConsumer<S, Component> error) {
        this.feedback = feedback;
        this.error = error;
    }

    /** Registers both trees on {@code dispatcher} (the game's, or a test's). */
    public void register(CommandDispatcher<S> dispatcher) {
        NAMES.forEach(name -> dispatcher.register(tree(name)));
    }

    private LiteralArgumentBuilder<S> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    private <T> RequiredArgumentBuilder<S, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    private LiteralArgumentBuilder<S> tree(String name) {
        return literal(name)
            .then(literal("seed")
                .then(literal("forget").executes(this::forget))
                .then(literal("set").then(argument("seed", StringArgumentType.greedyString()).executes(this::setSeed)))
                .then(argument("number", LongArgumentType.longArg()).executes(this::setNumber)))
            .then(literal("status").executes(this::status))
            .then(literal("crack")
                .then(literal("status").executes(this::crackStatus))
                .then(literal("start").executes(this::start))
                .then(literal("resume").executes(this::start))
                .then(literal("stop").executes(context -> crack(context, CrackSession::stop, "chunkbasemod.command.crack.stopped")))
                .then(literal("pause").executes(context -> crack(context, CrackSession::stop, "chunkbasemod.command.crack.stopped")))
                .then(literal("compute").executes(this::compute))
                .then(literal("cancel").executes(context -> crack(context, CrackSession::cancel, "chunkbasemod.command.crack.cancelled")))
                .then(literal("reset").executes(context -> {
                    int result = crack(context, CrackSession::reset, "chunkbasemod.command.crack.reset");
                    SeedSession.rescanLoadedChunks(Minecraft.getInstance());
                    return result;
                })));
    }

    private int crackStatus(CommandContext<S> context) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            feedback.accept(context.getSource(), Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        CrackStatusText.lines(crack.get().status()).forEach(line -> feedback.accept(context.getSource(), line.text()));
        feedback.accept(context.getSource(), Component.translatable("chunkbasemod.command.crack.chunks", SeedSession.structures().chunksScanned()));
        return 1;
    }

    private int start(CommandContext<S> context) {
        if (!SeedSession.startCrack()) {
            error.accept(context.getSource(), Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        feedback.accept(context.getSource(), Component.translatable("chunkbasemod.command.crack.started"));
        return 1;
    }

    private int compute(CommandContext<S> context) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            error.accept(context.getSource(), Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        CrackSession.Compute result = crack.get().compute();
        Component message = CrackStatusText.compute(result, crack.get().status());
        if (result == CrackSession.Compute.STARTED || result == CrackSession.Compute.ALREADY_COMPUTING) {
            feedback.accept(context.getSource(), message);
            return 1;
        }
        error.accept(context.getSource(), message);
        return 0;
    }

    private int crack(CommandContext<S> context, Consumer<CrackSession> action, String done) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            error.accept(context.getSource(), Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        action.accept(crack.get());
        feedback.accept(context.getSource(), Component.translatable(done));
        return 1;
    }

    private int setSeed(CommandContext<S> context) {
        return tell(context, ManualSeed.type(StringArgumentType.getString(context, "seed")));
    }

    private int setNumber(CommandContext<S> context) {
        return tell(context, ManualSeed.type(Long.toString(LongArgumentType.getLong(context, "number"))));
    }

    private int forget(CommandContext<S> context) {
        return tell(context, ManualSeed.forget());
    }

    /** The outcome of a typed seed, as the Seed Map's seed entry gets it, in chat. */
    private int tell(CommandContext<S> context, ManualSeed.Outcome outcome) {
        if (outcome.done()) {
            feedback.accept(context.getSource(), outcome.message());
            return 1;
        }
        error.accept(context.getSource(), outcome.message());
        return 0;
    }

    private int status(CommandContext<S> context) {
        SeedStatusText.details(SeedSession.status()).forEach(line -> feedback.accept(context.getSource(), line));
        return 1;
    }
}
