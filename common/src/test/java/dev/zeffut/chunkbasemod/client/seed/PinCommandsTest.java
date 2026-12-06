package dev.zeffut.chunkbasemod.client.seed;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.Suggestion;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.pin.AreaPins;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.Pins;
import dev.zeffut.chunkbasemod.pin.WaypointExport;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.world.BlockArea;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code /chunkbasemod pins area} (ticket 37) through a dispatcher of its own, on a real Seed Map. */
class PinCommandsTest {

    private static final long SEED = 8675309L;
    private static SeedMap overworld;

    @TempDir
    Path dir;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        overworld = SeedMap.open(SEED, Level.OVERWORLD);
    }

    /** Runs the game-thread work handed over, as the client would on its next tick. */
    private final LinkedBlockingQueue<Runnable> gameThread = new LinkedBlockingQueue<>();

    private record Answer(boolean error, Component line) {
    }

    private final LinkedBlockingQueue<Answer> answers = new LinkedBlockingQueue<>();
    /** How many Pins deleted with their Waypoint in a Map Mod the Undo would put back (ticket 38). */
    private int toPutBack;

    private CommandDispatcher<Object> dispatcher(Optional<PinCommands.Place> place) {
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        new SeedCommands<Object>((source, line) -> answers.add(new Answer(false, line)), (source, line) -> answers.add(new Answer(true, line)),
            () -> { }, new PinCommands.Context() {
                @Override
                public Optional<PinCommands.Place> place() {
                    return place;
                }

                @Override
                public Executor gameThread() {
                    return gameThread::add;
                }

                @Override
                public AreaPins.Naming naming() {
                    return AreaPinText.NAMING;
                }

                @Override
                public int undoMapModDeletion() {
                    int back = toPutBack;
                    toPutBack = 0;
                    return back;
                }
            }).register(dispatcher);
        return dispatcher;
    }

    private Pins pins() {
        return Pins.open(PlayedWorld.server("play.example.net"), new SeedProfiles(dir), new WaypointExport(() -> Settings.DEFAULTS));
    }

    /** The key of the answer's own line (inside the "[Chunk Base Mod] %s" prefix). */
    private static String key(Answer answer) {
        TranslatableContents prefix = (TranslatableContents) answer.line().getContents();
        assertEquals("chunkbasemod.announce", prefix.getKey());
        return ((TranslatableContents) ((Component) prefix.getArgs()[0]).getContents()).getKey();
    }

    /** The next answer, after running the game-thread work that arrives in the meantime. */
    private Answer next() throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(120);
        while (System.nanoTime() < until) {
            Answer answer = answers.poll();
            if (answer != null) {
                return answer;
            }
            Runnable task = gameThread.poll(50, TimeUnit.MILLISECONDS);
            if (task != null) {
                task.run();
            }
        }
        throw new AssertionError("no answer");
    }

    @Test
    void theCommandPinsTheStructuresOfAnAreaAsOneGroupThenNothingNew() throws Exception {
        Pins pins = pins();
        CommandDispatcher<Object> dispatcher = dispatcher(Optional.of(new PinCommands.Place(pins, overworld)));
        int expected = AreaPins.survey(overworld, Set.of(FeatureKind.VILLAGE), BlockArea.of(-1500, -1500, 1500, 1500)).get(120, TimeUnit.SECONDS)
            .features().size();
        assertTrue(expected > 0);

        assertEquals(1, dispatcher.execute("cbm pins area village 1500 -1500 -1500 1500", new Object()));
        assertEquals("chunkbasemod.command.pins.searching", key(next()));
        Answer done = next();
        assertEquals(false, done.error(), done.line().getString());
        assertEquals("chunkbasemod.toast.with_export", key(done));
        assertEquals(expected, pins.all().size());
        assertEquals(1, pins.groups().size());
        assertTrue(pins.all().stream().allMatch(pin -> pin.feature().map(Pin.FeatureRef::kind).orElse("").equals("village")));

        dispatcher.execute("chunkbasemod pins area village -1500 -1500 1500 1500", new Object());
        next();
        assertEquals("chunkbasemod.area.all_pinned.other", key(next()));
        assertEquals(expected, pins.all().size());
    }

    @Test
    void wrongKindsAndAreasAreRefusedAtOnce() throws Exception {
        CommandDispatcher<Object> dispatcher = dispatcher(Optional.of(new PinCommands.Place(pins(), overworld)));

        assertEquals(0, dispatcher.execute("cbm pins area castle 0 0 10 10", new Object()));
        assertEquals("chunkbasemod.command.pins.unknown_kind", key(answers.take()));
        assertEquals(0, dispatcher.execute("cbm pins area fortress 0 0 10 10", new Object()));
        assertEquals("chunkbasemod.command.pins.other_dimension", key(answers.take()));
        assertEquals(0, dispatcher.execute("cbm pins area village -6000 0 6000 10", new Object()));
        assertEquals("chunkbasemod.area.too_large", key(answers.take()));
        assertEquals(0, dispatcher(Optional.empty()).execute("cbm pins area village 0 0 10 10", new Object()));
        assertEquals("chunkbasemod.command.pins.no_map", key(answers.take()));
    }

    @Test
    void theKindsOfThePlayersDimensionAreSuggested() throws Exception {
        CommandDispatcher<Object> dispatcher = dispatcher(Optional.of(new PinCommands.Place(pins(), overworld)));
        var parse = dispatcher.parse("cbm pins area anc", new Object());
        List<String> suggested = dispatcher.getCompletionSuggestions(parse).get(10, TimeUnit.SECONDS).getList().stream().map(Suggestion::getText).toList();
        assertEquals(List.of("ancient_city"), suggested);

        parse = dispatcher.parse("cbm pins area ", new Object());
        suggested = dispatcher.getCompletionSuggestions(parse).get(10, TimeUnit.SECONDS).getList().stream().map(Suggestion::getText).toList();
        assertTrue(suggested.contains("village") && suggested.contains("ancient_city"), suggested.toString());
        assertTrue(!suggested.contains("fortress"), "no Nether kind in the Overworld: " + suggested);
        assertNotNull(parse);
    }

    @Test
    void undoPutsBackThePinsLastDeletedWithTheirWaypointInAMapModOnce() throws Exception {
        CommandDispatcher<Object> dispatcher = dispatcher(Optional.empty());
        toPutBack = 2;

        assertEquals(2, dispatcher.execute("cbm pins undo", new Object()));
        Answer done = answers.take();
        assertEquals(false, done.error());
        assertEquals("chunkbasemod.command.pins.undone.other", key(done));
        assertEquals(0, dispatcher.execute("cbm pins undo", new Object()));
        Answer nothing = answers.take();
        assertTrue(nothing.error());
        assertEquals("chunkbasemod.command.pins.nothing_to_undo", key(nothing));
    }
}
