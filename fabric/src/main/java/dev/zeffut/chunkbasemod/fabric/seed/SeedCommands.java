package dev.zeffut.chunkbasemod.fabric.seed;

import com.mojang.brigadier.CommandDispatcher;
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
 * Client-side commands (never sent to the server): {@code /chunkbasemod seed <seed>}, {@code /chunkbasemod seed forget},
 * {@code /chunkbasemod status}, and for the built-in Crack {@code /chunkbasemod crack status|pause|resume|reset|enable|disable}
 * (enable and disable change the same setting as the Settings tab of the Seed Map). {@code /cbm} is a short alias of
 * {@code /chunkbasemod}, with the same tree.
 */
public final class SeedCommands {

    /** The full name and its short alias, each with the whole tree (no redirect: Brigadier's are fragile on clients). */
    public static final List<String> NAMES = List.of("chunkbasemod", "cbm");

    private SeedCommands() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        NAMES.forEach(name -> dispatcher.register(tree(name)));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> tree(String name) {
        return literal(name)
            .then(literal("seed")
                // Brigadier prefers a literal over an argument, so "forget" is never read as a text seed.
                .then(literal("forget").executes(SeedCommands::forget))
                .then(argument("seed", StringArgumentType.greedyString()).executes(SeedCommands::setSeed)))
            .then(literal("status").executes(SeedCommands::status))
            .then(literal("crack")
                .then(literal("status").executes(SeedCommands::crackStatus))
                .then(literal("pause").executes(context -> crack(context, CrackSession::pause, "chunkbasemod.command.crack.paused")))
                .then(literal("resume").executes(context -> {
                    int result = crack(context, CrackSession::resume, "chunkbasemod.command.crack.resumed");
                    SeedSession.rescanLoadedChunks(Minecraft.getInstance());
                    return result;
                }))
                .then(literal("reset").executes(context -> {
                    int result = crack(context, CrackSession::reset, "chunkbasemod.command.crack.reset");
                    SeedSession.rescanLoadedChunks(Minecraft.getInstance());
                    return result;
                }))
                .then(literal("enable").executes(context -> enableCrack(context, true)))
                .then(literal("disable").executes(context -> enableCrack(context, false))));
    }

    private static int crackStatus(CommandContext<FabricClientCommandSource> context) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            context.getSource().sendFeedback(Component.translatable(!SeedSession.settings().get().crackEnabled()
                ? "chunkbasemod.crack.disabled" : "chunkbasemod.command.crack.not_running"));
            return 0;
        }
        CrackStatusText.lines(crack.get().status()).forEach(line -> context.getSource().sendFeedback(line.text()));
        context.getSource().sendFeedback(Component.translatable("chunkbasemod.command.crack.chunks", SeedSession.structures().chunksScanned()));
        return 1;
    }

    private static int crack(CommandContext<FabricClientCommandSource> context, Consumer<CrackSession> action, String done) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            context.getSource().sendError(Component.translatable(!SeedSession.settings().get().crackEnabled()
                ? "chunkbasemod.crack.disabled" : "chunkbasemod.command.crack.not_running"));
            return 0;
        }
        action.accept(crack.get());
        context.getSource().sendFeedback(Component.translatable(done));
        return 1;
    }

    private static int enableCrack(CommandContext<FabricClientCommandSource> context, boolean enabled) {
        SeedSession.settings().update(settings -> settings.withCrackEnabled(enabled));
        context.getSource().sendFeedback(Component.translatable(enabled ? "chunkbasemod.command.crack.enabled" : "chunkbasemod.crack.disabled"));
        return 1;
    }

    private static int setSeed(CommandContext<FabricClientCommandSource> context) {
        return tell(context, ManualSeed.type(StringArgumentType.getString(context, "seed")));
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
