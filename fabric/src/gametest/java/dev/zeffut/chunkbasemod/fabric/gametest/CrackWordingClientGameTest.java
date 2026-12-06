package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.VersionedScreens;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.CrackStatusText;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.crack.CrackStatus;
import dev.zeffut.chunkbasemod.seed.SeedState;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.gui.components.Button;
import org.slf4j.Logger;

import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.crack;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.assertThat;

/**
 * The seed cracker's page in the player's words (ticket 33, F11), in English and French at 854 x 480: while it
 * collects, once a method is ready, and while it computes; the technical details on hover, and {@code /cbm crack status}
 * in the chat. The structures are real starts of the server's world, given to the Crack directly (the finders are
 * tested by {@link CrackClientGameTest}). Screenshots: {@code crack_wording_*}.
 */
public class CrackWordingClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    /** Four temples: short of the structures method's 40 bits. */
    private static final int COLLECTING = 4;

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
        int[] window = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
        MultiplayerSeedClientGameTest.clearSeedProfiles();
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withCrackAutoCollect(false)));
        Properties properties = new Properties();
        properties.setProperty("view-distance", "4");
        properties.setProperty("simulation-distance", "4");
        try (TestDedicatedServerContext server = context.worldBuilder()
            .setUseConsistentSettings(false)
            .adjustSettings(settings -> settings.setSeed(Long.toString(SEED)))
            .createServer(properties)) {
            List<CrackClientGameTest.Target> targets = server.computeOnServer(CrackClientGameTest::liftingStarts);
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                server.runCommand("gamemode spectator @a");
                // The join toasts (chat not verified, social interactions) go away before the screenshots.
                context.waitTicks(20 * 15);
                OnboardingClientGameTest.setSize(context, 854, 480, 0);
                MultiplayerSeedClientGameTest.command(context, "cbm crack start");
                context.waitFor(mc -> crack(context).status().collecting(), 40);
                observe(context, targets.subList(0, COLLECTING));
                CrackStatus collecting = crack(context).status();
                assertThat(!collecting.requirements().met(), "collecting, no method ready: " + collecting);

                for (String language : List.of("en_us", "fr_fr")) {
                    OnboardingClientGameTest.setLanguage(context, language);
                    page(context, "crack_wording_collecting_" + language + "_854x480");
                    details(context, "crack_wording_details_" + language + "_854x480");
                    MultiplayerSeedClientGameTest.closeScreen(context);
                }
                chatStatus(context, "fr_fr");

                observe(context, targets.subList(COLLECTING, targets.size()));
                CrackStatus ready = crack(context).status();
                assertThat(ready.requirements().liftingReady() && !ready.computing(), "the structures method ready: " + ready);
                for (String language : List.of("fr_fr", "en_us")) {
                    OnboardingClientGameTest.setLanguage(context, language);
                    page(context, "crack_wording_ready_" + language + "_854x480");
                    // Computing: the progress bar, then Cancel (so that the other language computes again).
                    CrackClientGameTest.clickCrackButton(context, true);
                    assertThat(crack(context).status().computing(), "computing once Crack the seed is pressed");
                    context.waitFor(mc -> crack(context).status().progress().search().done() > 0
                        || !crack(context).status().computing() || SeedSession.status().state() != SeedState.UNKNOWN, 20 * 60);
                    if (crack(context).status().computing() && SeedSession.status().state() == SeedState.UNKNOWN) {
                        screenshot(context, "crack_wording_computing_" + language + "_854x480");
                        assertOnScreen(context, language + ", computing");
                        CrackClientGameTest.clickCrackButton(context, true);
                        context.waitFor(mc -> !crack(context).status().computing(), 200);
                    } else {
                        LOGGER.warn("[ChunkBaseModClientTest] the Crack finished before its computing screenshot ({})", language);
                    }
                    MultiplayerSeedClientGameTest.closeScreen(context);
                    if (SeedSession.status().state() != SeedState.UNKNOWN) {
                        break;
                    }
                }
            }
        } finally {
            OnboardingClientGameTest.setLanguage(context, "en_us");
            context.restoreDefaultGameOptions();
            context.getInput().resizeWindow(window[0], window[1]);
            MultiplayerSeedClientGameTest.clearSeedProfiles();
        }
    }

    /** Gives the Crack these structures, as if the player had found them. */
    private static void observe(ClientGameTestContext context, List<CrackClientGameTest.Target> targets) {
        context.runOnClient(mc -> targets.forEach(target -> crack(context).observe(target.observation())));
        context.waitTicks(2);
    }

    /** Opens the Seed Map on the cracker's page, checks its layout and takes a screenshot. */
    private static void page(ClientGameTestContext context, String name) {
        MultiplayerSeedClientGameTest.openSeedMap(context);
        context.waitFor(mc -> screen(mc).map() == null && !screen(mc).crackRouteBoxes().isEmpty(), 40);
        screenshot(context, name);
        assertOnScreen(context, name);
        List<String> lines = context.computeOnClient(mc -> {
            List<String> text = new ArrayList<>();
            CrackStatus status = crack(context).status();
            text.add(CrackStatusText.found(status).text().getString());
            CrackStatusText.routes(status).forEach(route -> {
                text.add(route.title().text().getString());
                route.items().forEach(item -> text.add(item.text().getString()));
            });
            text.add(CrackStatusText.hint(status).text().getString());
            return text;
        });
        LOGGER.info("[ChunkBaseModClientTest] {}: {}", name, lines);
        for (String line : lines) {
            for (String jargon : List.of("bits", "lifting", "Lifting", "pillar seed", "Hashed", "(s)")) {
                assertThat(!line.contains(jargon), name + ": \"" + jargon + "\" in \"" + line + "\"");
            }
        }
    }

    /** The panel, its two methods and its buttons stay on screen, the methods side by side and above the buttons. */
    private static void assertOnScreen(ClientGameTestContext context, String where) {
        List<String> problems = context.computeOnClient(mc -> {
            List<String> found = new ArrayList<>();
            SeedMapScreen screen = screen(mc);
            if (screen.crackPanelBottom() > screen.height) {
                found.add("panel ends at " + screen.crackPanelBottom() + " of " + screen.height);
            }
            List<int[]> boxes = screen.crackRouteBoxes();
            if (boxes.size() != 2) {
                found.add(boxes.size() + " methods drawn");
            }
            Button compute = screen.crackComputeButton().orElseThrow();
            for (int[] box : boxes) {
                if (box[0] < 0 || box[2] > screen.width || box[3] > compute.getY()) {
                    found.add("method at " + java.util.Arrays.toString(box) + " off screen or over the buttons (y " + compute.getY() + ")");
                }
            }
            if (compute.getY() + compute.getHeight() > screen.height) {
                found.add("buttons off screen");
            }
            return found;
        });
        assertThat(problems.isEmpty(), where + ": " + problems);
    }

    /** The mouse on the structures method: its details as a tooltip. */
    private static void details(ClientGameTestContext context, String name) {
        double[] at = context.computeOnClient(mc -> {
            int[] box = screen(mc).crackRouteBoxes().getFirst();
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(box[0] + 20) * scale, (box[1] + 4) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTicks(3);
        context.takeScreenshot(name);
    }

    /** {@code /cbm crack status} in the chat. */
    private static void chatStatus(ClientGameTestContext context, String language) {
        OnboardingClientGameTest.setLanguage(context, language);
        MultiplayerSeedClientGameTest.command(context, "cbm crack status");
        context.waitTicks(10);
        context.takeScreenshot("crack_wording_status_" + language);
    }

    /** A screenshot with the mouse in the top left corner, on no method: no tooltip in the way. */
    private static void screenshot(ClientGameTestContext context, String name) {
        context.getInput().setCursorPos(1, 1);
        context.waitTicks(3);
        context.takeScreenshot(name);
    }

    private static SeedMapScreen screen(net.minecraft.client.Minecraft mc) {
        if (VersionedScreens.current(mc) instanceof SeedMapScreen screen) {
            return screen;
        }
        throw new AssertionError("expected: the Seed Map screen, got " + VersionedScreens.current(mc));
    }
}
