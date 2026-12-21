package dev.zeffut.chunkbasemod.client.seed;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.zeffut.chunkbasemod.client.ChunkBaseModClient;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.seed.WorldChange;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/**
 * Client-side commands (never sent to the server): {@code /chunkbasemod} alone or {@code /chunkbasemod help} (the list
 * of commands, each typed in the chat field by a click, ticket 32), {@code /chunkbasemod map} (opens the Seed Map),
 * {@code /chunkbasemod seed set <seed>} (a number or a text; {@code seed <number>} still works but is no longer shown),
 * {@code /chunkbasemod seed forget}, {@code /chunkbasemod status}, and for the built-in
 * Crack (ticket 25, as the Seed Map's buttons) {@code /chunkbasemod crack start|stop|compute|cancel|status|reset};
 * {@code pause} and {@code resume}, from before ticket 25, are kept as other names of {@code stop} and {@code start};
 * {@code /chunkbasemod pins area <kind> <x1> <z1> <x2> <z2>} pins the structures of an area ({@link PinCommands}, ticket 37).
 * {@code /chunkbasemod pins undo} puts back the Pins last deleted with their Waypoint in a Map Mod (ticket 38).
 * {@code /chunkbasemod crack keep-this-world} sets aside the structures of other worlds, {@code /chunkbasemod crack undo}
 * puts back the latest Set-Aside World (ticket 39, as the Crack panel's buttons).
 * {@code /cbm} is a short alias of {@code /chunkbasemod}, with the same tree. Each loader has its own client command
 * source {@code S}: it registers the tree with its dispatcher and says how to send feedback and errors to that source.
 * Every answer starts with the mod's "[Chunk Base Mod]" prefix, like its announcements (the first line of a longer one).
 *
 * <p>No two siblings accept the same input, so Brigadier finds no ambiguity: under {@code seed}, the literals
 * {@code forget} and {@code set} sit next to a number argument (which "forget" is not), and a text seed goes after
 * {@code set} (ticket 25: a text argument next to {@code forget} was flagged at every join).
 */
public final class SeedCommands<S> {

    /** The full name and its short alias, each with the whole tree (no redirect: Brigadier's are fragile on clients). */
    public static final List<String> NAMES = List.of("chunkbasemod", "cbm");

    /** One line of the help: what the player types, what a click puts in the chat field, and what it does. */
    private record HelpEntry(String usage, String suggestion, String description) {
    }

    /** The commands listed by the help, after the name typed ({@code cbm} or {@code chunkbasemod}). */
    private static final List<HelpEntry> HELP = List.of(
        new HelpEntry("map", "map", "chunkbasemod.help.map"),
        new HelpEntry("status", "status", "chunkbasemod.help.status"),
        new HelpEntry("seed set <seed>", "seed set ", "chunkbasemod.help.seed_set"),
        new HelpEntry("seed forget", "seed forget", "chunkbasemod.help.seed_forget"),
        new HelpEntry("crack <start|stop|compute|cancel|status|reset>", "crack ", "chunkbasemod.help.crack"),
        new HelpEntry("crack keep-this-world", "crack keep-this-world", "chunkbasemod.help.crack_keep"),
        new HelpEntry("crack undo", "crack undo", "chunkbasemod.help.crack_undo"),
        new HelpEntry("pins area <kind> <x1> <z1> <x2> <z2>", "pins area ", "chunkbasemod.help.pins_area"),
        new HelpEntry("pins undo", "pins undo", "chunkbasemod.help.pins_undo"),
        new HelpEntry("help", "help", "chunkbasemod.help.help"));

    private final BiConsumer<S, Component> feedback;
    private final BiConsumer<S, Component> error;
    private final Runnable openSeedMap;
    private final PinCommands<S> pins;

    /** Commands answering through the loader's {@code feedback} and {@code error} of its command source. */
    public SeedCommands(BiConsumer<S, Component> feedback, BiConsumer<S, Component> error) {
        this(feedback, error, ChunkBaseModClient::requestSeedMap);
    }

    /** The same, {@code openSeedMap} asking for the Seed Map ({@code /chunkbasemod map}). */
    public SeedCommands(BiConsumer<S, Component> feedback, BiConsumer<S, Component> error, Runnable openSeedMap) {
        this(feedback, error, openSeedMap, PinCommands.client());
    }

    /** The same, the {@code pins} commands acting through {@code pinContext} (the client's, or a test's). */
    public SeedCommands(BiConsumer<S, Component> feedback, BiConsumer<S, Component> error, Runnable openSeedMap, PinCommands.Context pinContext) {
        this.feedback = feedback;
        this.error = error;
        this.openSeedMap = openSeedMap;
        this.pins = new PinCommands<>(this::say, this::fail, pinContext);
    }

    /** "[Chunk Base Mod] {@code line}", as the mod starts every chat line of its own. */
    public static MutableComponent prefixed(Component line) {
        return Component.translatable("chunkbasemod.announce", line);
    }

    private void say(S source, Component line) {
        feedback.accept(source, prefixed(line));
    }

    private void fail(S source, Component line) {
        error.accept(source, prefixed(line));
    }

    /**
     * "/cbm map" in yellow: a click types {@code suggestion} in the chat field (the player completes it and presses
     * Enter), hovering says so.
     */
    public static Component clickToType(String shown, String suggestion) {
        return Component.literal(shown).withStyle(style -> style
            .withColor(ChatFormatting.YELLOW)
            .withClickEvent(new ClickEvent.SuggestCommand(suggestion))
            .withHoverEvent(new HoverEvent.ShowText(Component.translatable("chunkbasemod.help.click", suggestion.strip()))));
    }

    /** The help: a prefixed title, then one line per command, with the name the player typed. */
    private int help(CommandContext<S> context, String name) {
        say(context.getSource(), Component.translatable("chunkbasemod.help.title"));
        for (HelpEntry entry : HELP) {
            Component description = entry.usage().equals("map")
                ? ChunkBaseModClient.openSeedMapKeyName()
                    .<Component>map(key -> Component.translatable("chunkbasemod.help.map.key", key))
                    .orElse(Component.translatable(entry.description()))
                : Component.translatable(entry.description());
            feedback.accept(context.getSource(), Component.literal(" ")
                .append(clickToType("/" + name + " " + entry.usage(), "/" + name + " " + entry.suggestion()))
                .append(Component.literal(" - ").withStyle(ChatFormatting.DARK_GRAY))
                .append(description.copy().withStyle(ChatFormatting.GRAY)));
        }
        return 1;
    }

    private int map(CommandContext<S> context) {
        openSeedMap.run();
        return 1;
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
            .executes(context -> help(context, name))
            .then(literal("help").executes(context -> help(context, name)))
            .then(literal("map").executes(this::map))
            .then(literal("seed")
                .then(literal("forget").executes(this::forget))
                .then(literal("set").then(argument("seed", StringArgumentType.greedyString()).executes(this::setSeed)))
                .then(argument("number", LongArgumentType.longArg()).executes(this::setNumber)))
            .then(literal("status").executes(this::status))
            .then(pins.tree())
            .then(literal("crack")
                .then(literal("status").executes(this::crackStatus))
                .then(literal("start").executes(this::start))
                .then(literal("resume").executes(this::start))
                .then(literal("stop").executes(context -> crack(context, CrackSession::stop, "chunkbasemod.command.crack.stopped")))
                .then(literal("pause").executes(context -> crack(context, CrackSession::stop, "chunkbasemod.command.crack.stopped")))
                .then(literal("compute").executes(this::compute))
                .then(literal("cancel").executes(context -> crack(context, CrackSession::cancel, "chunkbasemod.command.crack.cancelled")))
                .then(literal("keep-this-world").executes(this::keepThisWorld))
                .then(literal("undo").executes(this::undo))
                .then(literal("reset").executes(context -> {
                    int result = crack(context, CrackSession::reset, "chunkbasemod.command.crack.reset");
                    if (result == 1) {
                        SeedSession.rescanLoadedChunks(Minecraft.getInstance());
                    }
                    return result;
                })));
    }

    private int keepThisWorld(CommandContext<S> context) {
        Optional<WorldChange> change = SeedSession.worldChange();
        if (change.isEmpty()) {
            fail(context.getSource(), Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        Optional<WorldChange.Outcome> kept = change.get().keepOnlyThisWorld();
        if (kept.isEmpty()) {
            fail(context.getSource(), Component.translatable("chunkbasemod.world_change.no_other_world"));
            return 0;
        }
        say(context.getSource(), Component.empty().append(CrackStatusText.setAside(kept.get())).append(" ").append(SeedSession.undoLink()));
        return 1;
    }

    private int undo(CommandContext<S> context) {
        Optional<WorldChange> change = SeedSession.worldChange();
        if (change.isEmpty()) {
            fail(context.getSource(), Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        Optional<WorldChange.Outcome> back = change.get().undo();
        if (back.isEmpty()) {
            fail(context.getSource(), Component.translatable("chunkbasemod.world_change.nothing_to_undo"));
            return 0;
        }
        say(context.getSource(), CrackStatusText.putBack(back.get()));
        return 1;
    }

    private int crackStatus(CommandContext<S> context) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            say(context.getSource(), Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        List<CrackStatusText.Line> lines = new java.util.ArrayList<>(CrackStatusText.lines(crack.get().status()));
        if (SeedSession.blocksHidden()) {
            lines.add(CrackStatusText.hiddenBlocks());
        }
        for (int i = 0; i < lines.size(); i++) {
            if (i == 0) {
                say(context.getSource(), lines.get(i).text());
            } else {
                feedback.accept(context.getSource(), lines.get(i).text());
            }
        }
        feedback.accept(context.getSource(), Component.translatable("chunkbasemod.command.crack.chunks", SeedSession.structures().chunksScanned()));
        return 1;
    }

    private int start(CommandContext<S> context) {
        if (!SeedSession.startCrack()) {
            fail(context.getSource(), Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        say(context.getSource(), Component.translatable("chunkbasemod.command.crack.started"));
        return 1;
    }

    private int compute(CommandContext<S> context) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            fail(context.getSource(), Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        CrackSession.Compute result = crack.get().compute();
        Component message = CrackStatusText.compute(result, crack.get().status());
        if (result == CrackSession.Compute.STARTED || result == CrackSession.Compute.ALREADY_COMPUTING) {
            say(context.getSource(), message);
            return 1;
        }
        fail(context.getSource(), message);
        return 0;
    }

    private int crack(CommandContext<S> context, Consumer<CrackSession> action, String done) {
        Optional<CrackSession> crack = SeedSession.crack();
        if (crack.isEmpty()) {
            fail(context.getSource(), Component.translatable("chunkbasemod.command.crack.not_running"));
            return 0;
        }
        action.accept(crack.get());
        say(context.getSource(), Component.translatable(done));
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
            say(context.getSource(), outcome.message());
            return 1;
        }
        fail(context.getSource(), outcome.message());
        return 0;
    }

    private int status(CommandContext<S> context) {
        List<Component> lines = SeedStatusText.details(SeedSession.status());
        say(context.getSource(), lines.getFirst());
        lines.subList(1, lines.size()).forEach(line -> feedback.accept(context.getSource(), line));
        return 1;
    }
}
