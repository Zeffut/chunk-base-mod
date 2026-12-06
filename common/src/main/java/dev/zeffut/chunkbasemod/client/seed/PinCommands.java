package dev.zeffut.chunkbasemod.client.seed;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.client.compat.MapModDeletions;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.pin.AreaPins;
import dev.zeffut.chunkbasemod.pin.Pins;
import dev.zeffut.chunkbasemod.world.BlockArea;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The {@code pins} branch of the client commands (ticket 37): {@code pins area <kind> <x1> <z1> <x2> <z2>} pins every
 * checked Feature of {@code kind} between the two corners (in any order) of the player's dimension, as one Pin Group,
 * like the Seed Map's "Pin an area". The kinds of the player's dimension are suggested. The area is surveyed in the
 * background (the game goes on); the Pins are made on the game's thread, and the answer comes in the chat.
 * {@code pins undo} puts back the Pins last deleted with their Waypoint inside a Map Mod (ticket 38).
 *
 * @param <S> the loader's command source
 */
public final class PinCommands<S> {

    /** Where the command acts: the Pins of the world played, the map of the player's dimension. */
    public record Place(Pins pins, SeedMap map) {
        public ResourceKey<Level> dimension() {
            return map.dimension();
        }
    }

    /** What the command needs from the game (the client's, or a test's). */
    public interface Context {
        /** The player's Place, or none (no world, no known World Seed). */
        Optional<Place> place();

        /** Runs {@code task} on the game's thread, where Pins are made. */
        Executor gameThread();

        AreaPins.Naming naming();

        /**
         * Puts back the Pins last deleted with their Waypoint inside a Map Mod (ticket 38), once; how many came back, 0
         * if none.
         */
        default int undoMapModDeletion() {
            return 0;
        }
    }

    /** The client's: the Pins of the world played, the Seed Map's map of the player's dimension, the client thread. */
    public static Context client() {
        return new Context() {
            @Override
            public Optional<Place> place() {
                Minecraft minecraft = Minecraft.getInstance();
                if (minecraft.player == null) {
                    return Optional.empty();
                }
                return SeedSession.pins().flatMap(pins -> SeedMapScreen.mapFor(minecraft.player.level().dimension()).map(map -> new Place(pins, map)));
            }

            @Override
            public Executor gameThread() {
                return Minecraft.getInstance();
            }

            @Override
            public AreaPins.Naming naming() {
                return AreaPinText.NAMING;
            }

            @Override
            public int undoMapModDeletion() {
                return MapModDeletions.undo();
            }
        };
    }

    private final BiConsumer<S, Component> say;
    private final BiConsumer<S, Component> fail;
    private final Context context;

    /** Answers through {@code say} and {@code fail} (prefixed already). */
    PinCommands(BiConsumer<S, Component> say, BiConsumer<S, Component> fail, Context context) {
        this.say = say;
        this.fail = fail;
        this.context = context;
    }

    /** {@code pins area <kind> <x1> <z1> <x2> <z2>} and {@code pins undo}. */
    LiteralArgumentBuilder<S> tree() {
        RequiredArgumentBuilder<S, Integer> z2 = RequiredArgumentBuilder.<S, Integer>argument("z2", IntegerArgumentType.integer()).executes(this::area);
        return LiteralArgumentBuilder.<S>literal("pins")
            .then(LiteralArgumentBuilder.<S>literal("area")
                .then(RequiredArgumentBuilder.<S, String>argument("kind", StringArgumentType.word()).suggests(this::suggestKinds)
                    .then(RequiredArgumentBuilder.<S, Integer>argument("x1", IntegerArgumentType.integer())
                        .then(RequiredArgumentBuilder.<S, Integer>argument("z1", IntegerArgumentType.integer())
                            .then(RequiredArgumentBuilder.<S, Integer>argument("x2", IntegerArgumentType.integer())
                                .then(z2))))))
            .then(LiteralArgumentBuilder.<S>literal("undo").executes(this::undo));
    }

    /** Puts back the Pins last deleted with their Waypoint in a Map Mod; returns how many. */
    private int undo(CommandContext<S> command) {
        int back = context.undoMapModDeletion();
        if (back == 0) {
            fail.accept(command.getSource(), Component.translatable("chunkbasemod.command.pins.nothing_to_undo"));
        } else {
            say.accept(command.getSource(), Wording.counted("chunkbasemod.command.pins.undone", back));
        }
        return back;
    }

    /** The ids of the Feature Kinds of the player's dimension (every kind without a Place). */
    private CompletableFuture<Suggestions> suggestKinds(CommandContext<S> command, SuggestionsBuilder builder) {
        Optional<ResourceKey<Level>> dimension = context.place().map(Place::dimension);
        String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
        Arrays.stream(FeatureKind.values()).filter(kind -> dimension.isEmpty() || kind.dimension().equals(dimension.get()))
            .map(FeatureKind::id).filter(id -> id.startsWith(typed)).forEach(builder::suggest);
        return builder.buildFuture();
    }

    private int area(CommandContext<S> command) {
        S source = command.getSource();
        Optional<Place> found = context.place();
        if (found.isEmpty()) {
            fail.accept(source, Component.translatable("chunkbasemod.command.pins.no_map"));
            return 0;
        }
        Place place = found.get();
        String id = StringArgumentType.getString(command, "kind");
        Optional<FeatureKind> kind = Arrays.stream(FeatureKind.values()).filter(k -> k.id().equals(id)).findFirst();
        if (kind.isEmpty()) {
            fail.accept(source, Component.translatable("chunkbasemod.command.pins.unknown_kind", id));
            return 0;
        }
        if (!kind.get().dimension().equals(place.dimension())) {
            fail.accept(source, Component.translatable("chunkbasemod.command.pins.other_dimension", AreaPinText.kindName(kind.get()),
                Component.translatable("chunkbasemod.dimension." + kind.get().dimension().identifier().getPath())));
            return 0;
        }
        BlockArea area = BlockArea.of(IntegerArgumentType.getInteger(command, "x1"), IntegerArgumentType.getInteger(command, "z1"),
            IntegerArgumentType.getInteger(command, "x2"), IntegerArgumentType.getInteger(command, "z2"));
        if (!area.sideAtMost(AreaPins.MAX_SIDE)) {
            fail.accept(source, AreaPinText.tooLarge());
            return 0;
        }
        Set<FeatureKind> kinds = Set.of(kind.get());
        say.accept(source, Component.translatable("chunkbasemod.command.pins.searching", Component.translatable("chunkbasemod.layer." + kind.get().id()),
            AreaPinText.area(area)));
        AreaPins.survey(place.map(), kinds, area).whenCompleteAsync((survey, error) -> {
            if (error != null) {
                Constants.LOG.error("Could not survey {} for {}", area, kinds, error);
                fail.accept(source, Component.translatable("chunkbasemod.tool.nearest.failed"));
                return;
            }
            Pins.GroupResult result = AreaPins.pin(place.pins(), survey, context.naming());
            Component export = result instanceof Pins.GroupResult.Created created
                ? place.pins().exportReport(created.pins().getFirst().id()).map(AreaPinText::export).orElse(Component.empty())
                : Component.empty();
            Component text = AreaPinText.result(kinds, result, export);
            if (result instanceof Pins.GroupResult.TooMany) {
                fail.accept(source, text);
            } else {
                say.accept(source, text);
            }
        }, context.gameThread());
        return 1;
    }
}
