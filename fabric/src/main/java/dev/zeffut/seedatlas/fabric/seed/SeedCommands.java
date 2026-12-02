package dev.zeffut.seedatlas.fabric.seed;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.zeffut.seedatlas.crack.CrackSession;
import dev.zeffut.seedatlas.seed.SeedResolution;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.WorldOptions;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * Client-side commands (never sent to the server): {@code /seedatlas seed <seed>}, {@code /seedatlas seed forget},
 * {@code /seedatlas status}, and for the built-in Crack {@code /seedatlas crack status|pause|resume|reset|enable|disable}
 * (enable and disable change the setting the settings panel of ticket 14 will show).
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
            .then(literal("status").executes(SeedCommands::status))
            .then(literal("crack")
                .then(literal("status").executes(SeedCommands::crackStatus))
                .then(literal("pause").executes(context -> crack(context, CrackSession::pause, "seedatlas.command.crack.paused")))
                .then(literal("resume").executes(context -> {
                    int result = crack(context, CrackSession::resume, "seedatlas.command.crack.resumed");
                    SeedSession.rescanLoadedChunks(Minecraft.getInstance());
                    return result;
                }))
                .then(literal("reset").executes(context -> {
                    int result = crack(context, CrackSession::reset, "seedatlas.command.crack.reset");
                    SeedSession.rescanLoadedChunks(Minecraft.getInstance());
                    return result;
                }))
                .then(literal("enable").executes(context -> enableCrack(context, true)))
                .then(literal("disable").executes(context -> enableCrack(context, false)))));
    }

    private static int crackStatus(CommandContext<FabricClientCommandSource> context) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            context.getSource().sendFeedback(Component.translatable(!SeedSession.settings().get().crackEnabled()
                ? "seedatlas.crack.disabled" : "seedatlas.command.crack.not_running"));
            return 0;
        }
        CrackStatusText.lines(crack.get().status()).forEach(line -> context.getSource().sendFeedback(line.text()));
        context.getSource().sendFeedback(Component.translatable("seedatlas.command.crack.chunks", SeedSession.structures().chunksScanned()));
        return 1;
    }

    private static int crack(CommandContext<FabricClientCommandSource> context, Consumer<CrackSession> action, String done) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            context.getSource().sendError(Component.translatable(!SeedSession.settings().get().crackEnabled()
                ? "seedatlas.crack.disabled" : "seedatlas.command.crack.not_running"));
            return 0;
        }
        action.accept(crack.get());
        context.getSource().sendFeedback(Component.translatable(done));
        return 1;
    }

    private static int enableCrack(CommandContext<FabricClientCommandSource> context, boolean enabled) {
        SeedSession.settings().update(settings -> settings.withCrackEnabled(enabled));
        context.getSource().sendFeedback(Component.translatable(enabled ? "seedatlas.command.crack.enabled" : "seedatlas.crack.disabled"));
        return 1;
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
