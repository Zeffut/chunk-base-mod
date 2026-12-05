package dev.zeffut.chunkbasemod.client.seed;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The client commands' help and the prefix of their answers (ticket 32, F12), through a dispatcher of their own. */
class SeedCommandsTest {

    /** A command source keeping what it is told. */
    record Source(List<Component> said, List<Component> errors) {
        Source() {
            this(new ArrayList<>(), new ArrayList<>());
        }

        List<Component> all() {
            List<Component> all = new ArrayList<>(said);
            all.addAll(errors);
            return all;
        }
    }

    private final CommandDispatcher<Source> dispatcher = new CommandDispatcher<>();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    SeedCommandsTest() {
        new SeedCommands<Source>((source, line) -> source.said().add(line), (source, line) -> source.errors().add(line)).register(dispatcher);
    }

    private Source run(String command) throws CommandSyntaxException {
        Source source = new Source();
        dispatcher.execute(command, source);
        return source;
    }

    private static Optional<String> translationKey(Component line) {
        return line.getContents() instanceof TranslatableContents translatable ? Optional.of(translatable.getKey()) : Optional.empty();
    }

    /** The text a click on {@code line} (or one of its parts) puts in the chat field, if any. */
    private static Optional<String> suggested(Component line) {
        if (line.getStyle().getClickEvent() instanceof ClickEvent.SuggestCommand suggest) {
            return Optional.of(suggest.command());
        }
        List<Component> parts = new ArrayList<>(line.getSiblings());
        if (line.getContents() instanceof TranslatableContents translatable) {
            for (Object argument : translatable.getArgs()) {
                if (argument instanceof Component child) {
                    parts.add(child);
                }
            }
        }
        return parts.stream().map(SeedCommandsTest::suggested).flatMap(Optional::stream).findFirst();
    }

    private static boolean hasHover(Component line) {
        if (line.getStyle().getHoverEvent() instanceof HoverEvent.ShowText) {
            return true;
        }
        if (line.getContents() instanceof TranslatableContents translatable) {
            for (Object argument : translatable.getArgs()) {
                if (argument instanceof Component child && hasHover(child)) {
                    return true;
                }
            }
        }
        return line.getSiblings().stream().anyMatch(SeedCommandsTest::hasHover);
    }

    @Test
    void theShortAliasAloneListsTheCommands_likeHelp() throws CommandSyntaxException {
        List<Component> alone = run("cbm").said();
        List<Component> help = run("cbm help").said();

        assertEquals(help, alone);
        assertTrue(alone.size() >= 6, "a title and the commands: " + alone);
    }

    @Test
    void theHelpStartsWithThePrefixedTitle_thenEachCommandIsTypedInChatByAClick() throws CommandSyntaxException {
        List<Component> help = run("cbm help").said();

        assertEquals(Optional.of("chunkbasemod.announce"), translationKey(help.getFirst()));
        for (Component line : help.subList(1, help.size())) {
            Optional<String> command = suggested(line);
            assertTrue(command.isPresent() && command.get().startsWith("/cbm "), "a click types a /cbm command: " + line.getString());
            assertTrue(line.getString().contains(command.get().strip()), "the line shows what a click types: " + line.getString());
            assertTrue(hasHover(line), "hovering tells what a click does: " + line.getString());
        }
    }

    @Test
    void theFullNameListsItsOwnName() throws CommandSyntaxException {
        List<Component> help = run("chunkbasemod").said();

        for (Component line : help.subList(1, help.size())) {
            assertTrue(suggested(line).orElseThrow().startsWith("/chunkbasemod "), line.getString());
        }
    }

    @Test
    void theHelpShowsOneSeedSyntax_andTheMapStatusSeedAndCrackCommands() throws CommandSyntaxException {
        List<String> commands = run("cbm help").said().stream().skip(1).map(line -> suggested(line).orElseThrow()).toList();

        assertTrue(commands.contains("/cbm map"), commands.toString());
        assertTrue(commands.contains("/cbm status"), commands.toString());
        assertTrue(commands.contains("/cbm seed set "), commands.toString());
        assertTrue(commands.contains("/cbm seed forget"), commands.toString());
        assertTrue(commands.stream().anyMatch(command -> command.startsWith("/cbm crack")), commands.toString());
        assertEquals(1, commands.stream().filter(command -> command.startsWith("/cbm seed ") && !command.equals("/cbm seed forget")).count(),
            "one way to type a seed: " + commands);
    }

    @Test
    void everyAnswerStartsWithThePrefix() throws CommandSyntaxException {
        for (String command : List.of("cbm status", "cbm crack status", "cbm crack start", "cbm crack compute", "cbm crack reset",
            "cbm seed forget", "cbm seed set 42", "cbm seed 42")) {
            List<Component> answer = run(command).all();
            assertFalse(answer.isEmpty(), command + " answers");
            assertEquals(Optional.of("chunkbasemod.announce"), translationKey(answer.getFirst()), command + ": " + answer.getFirst().getString());
        }
    }

    @Test
    void mapAsksToOpenTheSeedMap() throws CommandSyntaxException {
        assertEquals(1, dispatcher.execute("cbm map", new Source()));
    }
}
