package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.ChunkBaseModClient;
import dev.zeffut.chunkbasemod.client.VersionedScreens;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.assertThat;

/**
 * Getting started with the mod (ticket 32, review items F1, F2, F7, F12 and F20): the join message names the real Seed
 * Map key, says on a server that the seed is unknown, and comes once per world and game session; the controls help
 * shows by itself at the first opening of the map only, the "?" button and the H key toggle it, a click on it closes it;
 * "Me" and C centre the map on the player, from another dimension too; the arrow and movement keys pan the map, + and -
 * zoom it; a scale bar sits at the bottom, clear of every widget; {@code /cbm} and {@code /cbm help} list the commands,
 * {@code /cbm map} opens the map and the Seed Map key closes it. In English and French, at 854 x 480 and 1920 x 1080.
 * Runs first among the client GameTests: their worlds and server would otherwise have had their join message already.
 * Screenshots: {@code onboarding_*}.
 */
public class OnboardingClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** GUI pixels per press of an arrow key ({@code SeedMapScreen.KEY_PAN_STEP}). */
    private static final int KEY_PAN_STEP = 48;

    @Override
    public void runTest(ClientGameTestContext context) {
        int[] window = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
        MultiplayerSeedClientGameTest.clearSeedProfiles();
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withJoinMessage(true).withControlsHelpSeen(false).withCrackAutoCollect(false)));
        try {
            multiplayerJoinMessage(context);
            singleplayer(context);
        } finally {
            setLanguage(context, "en_us");
            context.runOnClient(mc -> SeedSession.settings().update(s -> s.withControlsHelpSeen(true)));
            context.restoreDefaultGameOptions();
            context.getInput().resizeWindow(window[0], window[1]);
        }
    }

    /** On a server whose seed is unknown: the line says so, with the key and how to type the seed; once per world. */
    private static void multiplayerJoinMessage(ClientGameTestContext context) {
        ChatLog.clear();
        try (TestDedicatedServerContext server = context.worldBuilder().setUseConsistentSettings(false).createServer()) {
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                Component line = awaitChatLine(context, "chunkbasemod.join.seed_unknown");
                String key = keyName(context);
                String text = line.getString();
                LOGGER.info("[ChunkBaseModClientTest] multiplayer join message: {}", text);
                assertThat(text.startsWith("[Chunk Base Mod] "), "the join message starts with the mod's prefix: " + text);
                assertThat(text.contains("[" + key + "]"), "it names the Seed Map key [" + key + "]: " + text);
                assertThat(text.contains("unknown"), "it says the seed is unknown: " + text);
                assertThat(suggests(line, "/cbm map") && suggests(line, "/cbm seed set "), "a click types /cbm map or /cbm seed set: " + text);
                assertThat(hovers(line), "hovering the key tells where to change it");
                context.waitTicks(5);
                context.takeScreenshot("onboarding_join_multiplayer");
            }
            // Joining the same server again in this game session: nothing more.
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                context.waitTicks(300);
                long told = ChatLog.lines().stream().filter(line -> find(line, "chunkbasemod.join.seed_unknown").isPresent()).count();
                assertThat(told == 1, "the join message comes once per world and game session, got " + told);
            }
        }
    }

    private static void singleplayer(ClientGameTestContext context) {
        ChatLog.clear();
        TestInput input = context.getInput();
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            VersionedClientTests.chunks(world).waitForChunksRender();
            Component line = awaitChatLine(context, "chunkbasemod.join.map");
            String key = keyName(context);
            String text = line.getString();
            LOGGER.info("[ChunkBaseModClientTest] singleplayer join message: {}", text);
            assertThat(text.startsWith("[Chunk Base Mod] Seed Map: press [" + key + "]"), "a discreet line names the key: " + text);
            assertThat(suggests(line, "/cbm help") && suggests(line, "/cbm map"), "a click types /cbm help or /cbm map: " + text);
            assertThat(ChatLog.lines().stream().noneMatch(l -> find(l, "chunkbasemod.join.seed_unknown").isPresent()),
                "no unknown seed in singleplayer");
            context.waitTicks(5);
            context.takeScreenshot("onboarding_join_singleplayer");

            setSize(context, 854, 480, 0);
            context.waitTicks(10);
            controlsHelp(context);
            keyboardAndMe(context);
            assertScaleBar(context, "English, 854 x 480");
            screenshot(context, "onboarding_en_854x480");

            setSize(context, 1920, 1080, 0);
            context.waitTicks(10);
            assertScaleBar(context, "English, 1920 x 1080");
            showHelp(context, "English, 1920 x 1080", "onboarding_en_1920x1080_help");

            setLanguage(context, "fr_fr");
            assertThat(context.computeOnClient(mc -> screen(mc).meButton().orElseThrow().getMessage().getString().equals("Moi")), "the map is in French");
            assertScaleBar(context, "French, 1920 x 1080");
            showHelp(context, "French, 1920 x 1080", "onboarding_fr_1920x1080_help");
            setSize(context, 854, 480, 0);
            context.waitTicks(10);
            assertScaleBar(context, "French, 854 x 480");
            screenshot(context, "onboarding_fr_854x480");
            showHelp(context, "French, 854 x 480", "onboarding_fr_854x480_help");

            commands(context, "fr");
            setLanguage(context, "en_us");
            commands(context, "en");

            // /cbm map opens the map, the Seed Map key closes it.
            input.pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null, 40);
            MultiplayerSeedClientGameTest.command(context, "cbm map");
            context.waitForScreen(SeedMapScreen.class);
            input.pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
            context.waitFor(mc -> VersionedScreens.current(mc) == null, 40);
        }
    }

    /** Shown by itself at the first opening only; H, the "?" button and a click on it toggle it. */
    private static void controlsHelp(ClientGameTestContext context) {
        TestInput input = context.getInput();
        openMap(context);
        assertThat(context.computeOnClient(mc -> screen(mc).controlsHelpShown()), "the controls help shows at the first opening of the map");
        assertThat(context.computeOnClient(mc -> SeedSession.settings().get().controlsHelpSeen()), "and is remembered as seen");
        List<String> lines = context.computeOnClient(mc -> screen(mc).controlsHelpLines());
        LOGGER.info("[ChunkBaseModClientTest] controls help: {}", lines);
        assertThat(lines.size() >= 9, "the help lists the gestures and keys: " + lines);
        String moves = context.computeOnClient(mc -> mc.options.keyUp.getTranslatedKeyMessage().getString());
        assertThat(lines.getFirst().contains(moves), "the help names the movement keys as bound (" + moves + "): " + lines.getFirst());
        assertHelpLaidOut(context, "English, 854 x 480");
        screenshot(context, "onboarding_help_first_open_en_854x480");

        input.pressKey(InputConstants.KEY_H);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> !screen(mc).controlsHelpShown()), "H hides the help");
        input.pressKey(InputConstants.KEY_ESCAPE);
        context.waitFor(mc -> VersionedScreens.current(mc) == null, 40);
        openMap(context);
        context.waitTicks(5);
        assertThat(context.computeOnClient(mc -> !screen(mc).controlsHelpShown()), "the help does not show by itself again");

        click(context, mc -> screen(mc).helpButton().orElseThrow());
        assertThat(context.computeOnClient(mc -> screen(mc).controlsHelpShown()), "the ? button shows the help");
        screenshot(context, "onboarding_help_button_en_854x480");
        double[] panel = context.computeOnClient(mc -> {
            int[] bounds = screen(mc).controlsHelpBounds();
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(bounds[0] + bounds[2] / 2.0) * scale, (bounds[1] + bounds[3] / 2.0) * scale};
        });
        input.setCursorPos(panel[0], panel[1]);
        context.waitTick();
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> !screen(mc).controlsHelpShown()), "a click on the help closes it");
        assertThat(context.computeOnClient(mc -> screen(mc).markedPoint() == null), "and marks no point on the map");
        input.pressKey(InputConstants.KEY_H);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> screen(mc).controlsHelpShown()), "H shows the help again");
        input.pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> !screen(mc).controlsHelpShown() && VersionedScreens.current(mc) instanceof SeedMapScreen),
            "Esc hides the help first, the map stays open");
    }

    /** Arrows and movement keys pan the map, + and - zoom it, C and "Me" centre it on the player. */
    private static void keyboardAndMe(ClientGameTestContext context) {
        TestInput input = context.getInput();
        double[] start = centre(context);
        double zoom = context.computeOnClient(mc -> screen(mc).blocksPerPixel());
        input.pressKey(InputConstants.KEY_RIGHT);
        input.pressKey(InputConstants.KEY_RIGHT);
        input.pressKey(options -> options.keyUp);
        context.waitTicks(2);
        double[] moved = centre(context);
        assertThat(near(moved[0], start[0] + 2 * KEY_PAN_STEP * zoom) && near(moved[1], start[1] - KEY_PAN_STEP * zoom),
            "the right arrow twice and the forward key pan the map east and north: " + start[0] + ", " + start[1] + " -> " + moved[0] + ", " + moved[1]);
        input.typeChar('+');
        context.waitTicks(2);
        double zoomedIn = context.computeOnClient(mc -> screen(mc).blocksPerPixel());
        assertThat(near(zoomedIn, zoom * 0.8), "+ zooms in: " + zoom + " -> " + zoomedIn);
        input.typeChar('-');
        context.waitTicks(2);
        assertThat(near(context.computeOnClient(mc -> screen(mc).blocksPerPixel()), zoom), "- zooms back out");
        screenshot(context, "onboarding_keyboard_pan_en_854x480");

        input.pressKey(InputConstants.KEY_C);
        context.waitTicks(2);
        assertCentredOnPlayer(context, "C");
        input.pressKey(options -> options.keyLeft);
        input.pressKey(InputConstants.KEY_DOWN);
        context.waitTicks(2);
        assertThat(!near(centre(context)[0], player(context)[0]), "the left movement key panned the map away");
        click(context, mc -> screen(mc).meButton().orElseThrow());
        assertCentredOnPlayer(context, "the Me button");

        context.runOnClient(mc -> screen(mc).showDimension(Level.NETHER));
        context.waitTicks(5);
        click(context, mc -> screen(mc).meButton().orElseThrow());
        assertThat(context.computeOnClient(mc -> screen(mc).dimension().equals(Level.OVERWORLD)), "Me from the Nether map shows the player's Overworld");
        assertCentredOnPlayer(context, "the Me button from the Nether");
        screenshot(context, "onboarding_centred_on_me_en_854x480");
    }

    private static void assertCentredOnPlayer(ClientGameTestContext context, String how) {
        double[] centre = centre(context), player = player(context);
        assertThat(near(centre[0], player[0]) && near(centre[1], player[1]),
            how + " centres the map on the player " + player[0] + ", " + player[1] + ": " + centre[0] + ", " + centre[1]);
    }

    /** The help, shown with the H key, fits in the map area at this size and language. */
    private static void showHelp(ClientGameTestContext context, String where, String screenshot) {
        context.getInput().pressKey(InputConstants.KEY_H);
        context.waitTicks(3);
        assertHelpLaidOut(context, where);
        screenshot(context, screenshot);
        context.getInput().pressKey(InputConstants.KEY_H);
        context.waitTicks(2);
    }

    /** The help panel is below the tabs, left of the Layer sidebar and on screen. */
    private static void assertHelpLaidOut(ClientGameTestContext context, String where) {
        context.waitTicks(2);
        int[] layout = context.computeOnClient(mc -> {
            int[] bounds = screen(mc).controlsHelpBounds();
            return bounds == null ? null : new int[] {bounds[0], bounds[1], bounds[2], bounds[3], screen(mc).sidebarLeft(),
                mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()};
        });
        assertThat(layout != null, "the help is drawn (" + where + ")");
        LOGGER.info("[ChunkBaseModClientTest] controls help, {}: x {} y {} {} x {} GUI px, sidebar at {}, screen {} x {}", where,
            layout[0], layout[1], layout[2], layout[3], layout[4], layout[5], layout[6]);
        assertThat(layout[0] >= 0 && layout[0] + layout[2] <= layout[4], "the help stays left of the Layer sidebar (" + where + ")");
        assertThat(layout[1] >= 24 && layout[1] + layout[3] <= layout[6], "the help stays below the tabs and on screen (" + where + ")");
    }

    /** A round length, left of "Me", right of the other bottom controls, overlapping no widget. */
    private static void assertScaleBar(ClientGameTestContext context, String where) {
        context.waitTicks(2);
        List<String> problems = context.computeOnClient(mc -> {
            List<String> found = new ArrayList<>();
            SeedMapScreen screen = screen(mc);
            Optional<int[]> bar = screen.scaleBar();
            if (bar.isEmpty()) {
                found.add("no scale bar");
                return found;
            }
            int blocks = bar.get()[0], pixels = bar.get()[1], left = bar.get()[2], y = bar.get()[3];
            String digits = Integer.toString(blocks);
            if (!digits.substring(1).chars().allMatch(c -> c == '0') || "125".indexOf(digits.charAt(0)) < 0) {
                found.add(blocks + " blocks is not a round length");
            }
            if (Math.abs(blocks / screen.blocksPerPixel() - pixels) > 1) {
                found.add(blocks + " blocks drawn " + pixels + " px long at " + screen.blocksPerPixel() + " blocks per pixel");
            }
            String label = I18n.get("chunkbasemod.tool.measure.length", blocks);
            int labelWidth = mc.font.width(label);
            int right = left + pixels;
            int labelLeft = Math.min(right - labelWidth, left + (pixels - labelWidth) / 2);
            int[] box = {Math.min(left, labelLeft) - 2, y - 13, right + 1, y + 2};
            Button me = screen.meButton().orElseThrow();
            if (right > me.getX() - 4) {
                found.add("the bar runs into the Me button");
            }
            for (var child : screen.children()) {
                if (child instanceof AbstractWidget widget && widget.visible && widget.getX() < box[2] && widget.getX() + widget.getWidth() > box[0]
                    && widget.getY() < box[3] && widget.getY() + widget.getHeight() > box[1]) {
                    found.add("the bar and \"" + label + "\" overlap " + widget.getMessage().getString());
                }
            }
            LOGGER.info("[ChunkBaseModClientTest] scale bar, {}: {} ({} px) from x {} to {}, Me at {}", where, label, pixels, box[0], box[2], me.getX());
            return found;
        });
        assertThat(problems.isEmpty(), "a readable scale bar (" + where + "): " + problems);
    }

    /** {@code /cbm help} and {@code /cbm} list the commands in the chat. */
    private static void commands(ClientGameTestContext context, String language) {
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitFor(mc -> VersionedScreens.current(mc) == null, 40);
        ChatLog.clear();
        MultiplayerSeedClientGameTest.command(context, language.equals("fr") ? "cbm help" : "cbm");
        context.waitFor(mc -> ChatLog.lines().size() >= 7, 40);
        List<Component> lines = ChatLog.lines();
        LOGGER.info("[ChunkBaseModClientTest] /cbm help ({}): {}", language, lines.stream().map(Component::getString).toList());
        assertThat(find(lines.getFirst(), "chunkbasemod.help.title").isPresent(), "the help starts with its title");
        assertThat(lines.getFirst().getString().startsWith("[Chunk Base Mod] "), "prefixed: " + lines.getFirst().getString());
        for (String command : List.of("/cbm map", "/cbm status", "/cbm seed set ", "/cbm seed forget", "/cbm crack ", "/cbm help")) {
            assertThat(lines.stream().anyMatch(line -> suggests(line, command)), "a line of the help types " + command);
        }
        String key = keyName(context);
        assertThat(lines.stream().anyMatch(line -> line.getString().contains(key)), "the help names the Seed Map key " + key);
        context.waitTicks(5);
        context.takeScreenshot("onboarding_" + language + "_cbm_help");
        openMap(context);
    }

    private static Component awaitChatLine(ClientGameTestContext context, String key) {
        context.waitFor(mc -> ChatLog.lines().stream().anyMatch(line -> find(line, key).isPresent()), 20 * 30);
        return ChatLog.lines().stream().filter(line -> find(line, key).isPresent()).findFirst().orElseThrow();
    }

    /** The part of {@code line} translated with {@code key}, among its arguments and siblings too. */
    private static Optional<Component> find(Component line, String key) {
        if (line.getContents() instanceof TranslatableContents translatable) {
            if (translatable.getKey().equals(key)) {
                return Optional.of(line);
            }
            for (Object argument : translatable.getArgs()) {
                if (argument instanceof Component child) {
                    Optional<Component> found = find(child, key);
                    if (found.isPresent()) {
                        return found;
                    }
                }
            }
        }
        return line.getSiblings().stream().map(child -> find(child, key)).flatMap(Optional::stream).findFirst();
    }

    /** True if a click on some part of {@code line} types {@code command} in the chat field. */
    private static boolean suggests(Component line, String command) {
        return parts(line).stream().anyMatch(part -> part.getStyle().getClickEvent() instanceof ClickEvent.SuggestCommand suggest
            && suggest.command().equals(command));
    }

    private static boolean hovers(Component line) {
        return parts(line).stream().anyMatch(part -> part.getStyle().getHoverEvent() instanceof HoverEvent.ShowText);
    }

    private static List<Component> parts(Component line) {
        List<Component> parts = new ArrayList<>();
        parts.add(line);
        if (line.getContents() instanceof TranslatableContents translatable) {
            for (Object argument : translatable.getArgs()) {
                if (argument instanceof Component child) {
                    parts.addAll(parts(child));
                }
            }
        }
        line.getSiblings().forEach(child -> parts.addAll(parts(child)));
        return parts;
    }

    private static String keyName(ClientGameTestContext context) {
        return context.computeOnClient(mc -> ChunkBaseModClient.openSeedMapKeyName().orElseThrow().getString());
    }

    private static void openMap(ClientGameTestContext context) {
        context.getInput().pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
        context.waitForScreen(SeedMapScreen.class);
        context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 1200);
        context.waitTicks(5);
    }

    private static void click(ClientGameTestContext context, Function<Minecraft, Button> button) {
        double[] at = context.computeOnClient(mc -> {
            Button target = button.apply(mc);
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(target.getX() + target.getWidth() / 2.0) * scale, (target.getY() + target.getHeight() / 2.0) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static double[] centre(ClientGameTestContext context) {
        return context.computeOnClient(mc -> screen(mc).centre());
    }

    private static double[] player(ClientGameTestContext context) {
        return context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getZ()});
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6 * Math.max(1, Math.abs(b));
    }

    /** A screenshot with the mouse on the top bar, left of the "?" button: no tooltip in the way. */
    private static void screenshot(ClientGameTestContext context, String name) {
        double[] at = context.computeOnClient(mc -> {
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(screen(mc).helpButton().orElseThrow().getX() - 6) * scale, 3 * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTicks(3);
        context.takeScreenshot(name);
    }

    private static void setSize(ClientGameTestContext context, int width, int height, int guiScale) {
        context.getInput().resizeWindow(width, height);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(guiScale);
            mc.resizeGui();
        });
    }

    private static void setLanguage(ClientGameTestContext context, String code) {
        if (context.computeOnClient(mc -> mc.getLanguageManager().getSelected().equals(code))) {
            return;
        }
        CompletableFuture<?>[] reload = new CompletableFuture<?>[1];
        context.runOnClient(mc -> {
            mc.options.languageCode = code;
            mc.getLanguageManager().setSelected(code);
            reload[0] = mc.reloadResourcePacks();
        });
        context.waitFor(mc -> reload[0].isDone(), 4800);
        context.waitTicks(40);
    }

    private static SeedMapScreen screen(Minecraft mc) {
        return (SeedMapScreen) VersionedScreens.current(mc);
    }
}
