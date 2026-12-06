package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.VersionedScreens;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.resources.language.I18n;
import org.slf4j.Logger;

import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.assertThat;

/**
 * Ticket 35 (review items F6, F19, F13, F17), driving the real client with the mouse and keyboard, in English and French
 * at 854 x 480 (GUI scale auto, 2) and once at 1920 x 1080:
 * <ul>
 *   <li>the status panel is one line folded, the test world's warning (not the default generation) counted on it; a
 *   click on it unfolds the details, remembered when the map is opened again, and folds them back;</li>
 *   <li>the Nearest tool's result is written next to the tool, under no panel, and the status panel stays above the
 *   tools, unfolded or not;</li>
 *   <li>the marked point is cleared by Esc, by the "×" of its line, and by a click on its cross;</li>
 *   <li>the current tab and dimension look selected (yellow, underlined), not greyed out;</li>
 *   <li>the Settings tab has a "Done" button back to the map, section titles, the Layers under a heading per
 *   dimension, and the seed cracker's setting greyed out in singleplayer.</li>
 * </ul>
 * Screenshots: {@code status_*} and {@code settings_*}.
 */
public class StatusPanelSettingsClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** {@code ChatFormatting.YELLOW}: the selected tab's, dimension's and tool's label. */
    private static final int SELECTED_YELLOW = 0xFFFF55;
    /** The tool results' colour ({@code MapToolbar.RESULT_TEXT}). */
    private static final int RESULT_TEXT = 0xFFA0A0;

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
        int[] window = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withStatusExpanded(false).withControlsHelpSeen(true)));
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            setSize(context, 854, 480, 0);
            context.waitTicks(20);
            openMap(context);

            for (String language : List.of("en_us", "fr_fr")) {
                setLanguage(context, language);
                String suffix = "_" + language.substring(0, 2) + "_854x480";
                statusPanel(context, suffix);
                nearestBesideItsTool(context, suffix);
                if (language.equals("en_us")) {
                    selectedLooks(context);
                    markedPointCleared(context);
                }
                settings(context, suffix);
            }

            setLanguage(context, "en_us");
            setSize(context, 1920, 1080, 0);
            context.waitTicks(20);
            screenshot(context, "status_en_1920x1080");
            SettingsClientGameTest.clickWidget(context, "screen.chunkbasemod.tab.settings");
            context.waitFor(mc -> screen(mc).tab() == SeedMapScreen.Tab.SETTINGS);
            assertDoneBelowThePanel(context, "1920 x 1080");
            screenshot(context, "settings_en_1920x1080");
            SettingsClientGameTest.clickWidget(context, "gui.done");
            context.waitFor(mc -> screen(mc).tab() == SeedMapScreen.Tab.MAP);

            SeedMapScreenClientGameTest.escapeToGame(context);
        } finally {
            setLanguage(context, "en_us");
            context.runOnClient(mc -> SeedSession.settings().update(s -> s.withStatusExpanded(false)));
            context.restoreDefaultGameOptions();
            context.getInput().resizeWindow(window[0], window[1]);
        }
    }

    private static void openMap(ClientGameTestContext context) {
        context.getInput().pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
        context.waitForScreen(SeedMapScreen.class);
        context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 1200);
        context.waitTicks(10);
    }

    /** Folded: one line, the warning counted; a click unfolds it (remembered on reopening), another folds it. */
    private static void statusPanel(ClientGameTestContext context, String suffix) {
        String warning = context.computeOnClient(mc -> I18n.get("screen.chunkbasemod.not_vanilla"));
        assertThat(context.computeOnClient(mc -> screen(mc).statusLines().contains(warning)),
            "the test world (a flat world) has the warning \"" + warning + "\"");
        assertThat(context.computeOnClient(mc -> !screen(mc).statusExpanded()), "folded by default");
        List<String> folded = context.computeOnClient(mc -> screen(mc).statusPanelLines());
        int[] foldedBox = context.computeOnClient(mc -> screen(mc).statusPanelBounds());
        LOGGER.info("[ChunkBaseModStatusTest] folded{}: {} at {}", suffix, folded, Arrays.toString(foldedBox));
        String seedWord = context.computeOnClient(mc -> I18n.get("screen.chunkbasemod.status.short.confirmed"));
        assertThat(folded.size() == 1 && folded.getFirst().contains(seedWord), "one line, the seed and its status: " + folded);
        assertThat(folded.getFirst().contains("⚠"), "the folded warning is counted on the seed line: " + folded);
        assertThat(foldedBox[3] <= 16, "one line high: " + Arrays.toString(foldedBox));
        screenshot(context, "status_compact" + suffix);

        clickGui(context, foldedBox[0] + 20, foldedBox[1] + 6);
        assertThat(context.computeOnClient(mc -> screen(mc).statusExpanded()), "a click unfolds the details");
        context.waitTicks(2);
        List<String> unfolded = context.computeOnClient(mc -> screen(mc).statusPanelLines());
        LOGGER.info("[ChunkBaseModStatusTest] unfolded{}: {}", suffix, unfolded);
        assertThat(unfolded.contains(warning) && unfolded.size() >= 3, "unfolded, the warning and the details: " + unfolded);
        screenshot(context, "status_expanded" + suffix);

        // Remembered: closing and opening the map again keeps the details unfolded.
        SeedMapScreenClientGameTest.escapeToGame(context);
        openMap(context);
        assertThat(context.computeOnClient(mc -> screen(mc).statusExpanded() && screen(mc).statusPanelLines().contains(warning)),
            "still unfolded when the map opens again");
        int[] box = context.computeOnClient(mc -> screen(mc).statusPanelBounds());
        clickGui(context, box[0] + 20, box[1] + 6);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> !screen(mc).statusExpanded() && screen(mc).statusPanelLines().size() == 1), "folded again");
    }

    /**
     * The Nearest tool's result is drawn between its list and its buttons, overlapping neither, and the status panel
     * ends above the tool, folded or unfolded.
     */
    private static void nearestBesideItsTool(ClientGameTestContext context, String suffix) {
        context.runOnClient(mc -> {
            screen(mc).setNearestKinds(java.util.Set.of(FeatureKind.VILLAGE));
            screen(mc).showNearestTool(true);
        });
        context.waitTicks(2);
        SettingsClientGameTest.clickWidget(context, "chunkbasemod.tool.nearest.find");
        context.waitFor(mc -> !screen(mc).searchingNearest() && screen(mc).nearestFeature().isPresent()
            && screen(mc).toolResultBounds() != null, 2400);
        context.waitTicks(5);
        int[] result = context.computeOnClient(mc -> screen(mc).toolResultBounds());
        int[] picker = context.computeOnClient(mc -> screen(mc).pickerBounds());
        int[] status = context.computeOnClient(mc -> screen(mc).statusPanelBounds());
        int findTop = context.computeOnClient(mc -> widget(mc, "chunkbasemod.tool.nearest.find").map(AbstractWidget::getY).orElse(-1));
        List<String> lines = context.computeOnClient(mc -> screen(mc).toolResultLines());
        LOGGER.info("[ChunkBaseModStatusTest] nearest{}: result {} at {}, picker {}, status {}, Find at y {}", suffix, lines,
            Arrays.toString(result), Arrays.toString(picker), Arrays.toString(status), findTop);
        assertThat(!overlap(result, picker), "the result is not under the list: " + Arrays.toString(result) + " vs " + Arrays.toString(picker));
        assertThat(result[1] + result[3] <= findTop, "the result is above the Find button");
        assertThat(result[1] >= picker[1] + picker[3] - 2, "the result is below the list");
        assertThat(status[1] + status[3] <= picker[1], "the status panel ends above the tool");
        Path shot = screenshot(context, "status_nearest" + suffix);
        long text = countIn(read(shot), result, RESULT_TEXT, context);
        assertThat(text > 20, "the result's text is drawn, visible: " + text + " pixels");

        // Unfolded, the status panel still ends above the tool: its last lines are left out.
        context.runOnClient(mc -> screen(mc).setStatusExpanded(true));
        context.waitTicks(3);
        int[] unfolded = context.computeOnClient(mc -> screen(mc).statusPanelBounds());
        int[] pickerNow = context.computeOnClient(mc -> screen(mc).pickerBounds());
        LOGGER.info("[ChunkBaseModStatusTest] nearest{}, unfolded: status {} {}", suffix, Arrays.toString(unfolded),
            context.computeOnClient(mc -> screen(mc).statusPanelLines()));
        assertThat(unfolded[1] + unfolded[3] <= pickerNow[1], "unfolded, the status panel still ends above the tool");
        screenshot(context, "status_expanded_nearest" + suffix);
        context.runOnClient(mc -> screen(mc).setStatusExpanded(false));
        context.runOnClient(mc -> screen(mc).showNearestTool(false));
        context.waitTicks(2);
    }

    /** The current tab and dimension are drawn yellow and underlined, and stay clickable, not greyed out. */
    private static void selectedLooks(ClientGameTestContext context) {
        assertSelected(context, "screen.chunkbasemod.tab.map", true);
        assertSelected(context, "screen.chunkbasemod.tab.settings", false);
        assertSelected(context, "chunkbasemod.dimension.overworld", true);
        assertSelected(context, "chunkbasemod.dimension.the_nether", false);
        Path shot = screenshot(context, "status_tabs_en_854x480");
        int[] tab = context.computeOnClient(mc -> widget(mc, "screen.chunkbasemod.tab.map")
            .map(w -> new int[] {w.getX(), w.getY(), w.getWidth(), w.getHeight()}).orElseThrow());
        long yellow = countIn(read(shot), tab, SELECTED_YELLOW, context);
        LOGGER.info("[ChunkBaseModStatusTest] the Map tab: {} yellow pixels", yellow);
        assertThat(yellow > 20, "the Map tab's label is yellow: " + yellow);
    }

    private static void assertSelected(ClientGameTestContext context, String key, boolean selected) {
        boolean[] state = context.computeOnClient(mc -> widget(mc, key)
            .map(w -> new boolean[] {w.active, SeedMapScreen.looksSelected(w.getMessage())}).orElseThrow(() -> new AssertionError("no " + key)));
        assertThat(state[0], key + " is not greyed out");
        assertThat(state[1] == selected, key + (selected ? " looks selected" : " does not look selected"));
    }

    /** Esc, the "×" of its line and a click on its cross each clear the marked point; the map stays open. */
    private static void markedPointCleared(ClientGameTestContext context) {
        double[] spot = context.computeOnClient(mc -> new double[] {(screen(mc).sidebarLeft()) * 0.55, screen(mc).height * 0.45});
        clickGui(context, spot[0], spot[1]);
        assertThat(context.computeOnClient(mc -> screen(mc).markedPoint() != null), "a click marks a point");
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> screen(mc).statusPanelLines().size() >= 2 && screen(mc).clearPointBounds() != null),
            "its line, with a \"×\", is in the status panel");
        screenshot(context, "status_point_en_854x480");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen s && s.markedPoint() == null),
            "Esc clears the point, the map stays open");

        clickGui(context, spot[0], spot[1]);
        context.waitTicks(2);
        int[] cross = context.computeOnClient(mc -> screen(mc).clearPointBounds());
        assertThat(cross != null, "the \"×\" is drawn");
        clickGui(context, cross[0] + cross[2] / 2.0, cross[1] + cross[3] / 2.0);
        assertThat(context.computeOnClient(mc -> screen(mc).markedPoint() == null), "the \"×\" clears the point");

        clickGui(context, spot[0], spot[1]);
        double[] mark = context.computeOnClient(mc -> screen(mc).markedPointOnScreen());
        assertThat(mark != null, "a point again");
        clickGui(context, mark[0], mark[1]);
        assertThat(context.computeOnClient(mc -> screen(mc).markedPoint() == null), "a click on its cross clears the point");
    }

    /** "Done", section titles, the Layers under their dimension, the seed cracker greyed out in singleplayer. */
    private static void settings(ClientGameTestContext context, String suffix) {
        SettingsClientGameTest.clickWidget(context, "screen.chunkbasemod.tab.settings");
        context.waitFor(mc -> screen(mc).tab() == SeedMapScreen.Tab.SETTINGS);
        context.waitTicks(3);
        assertThat(context.computeOnClient(mc -> widget(mc, "screen.chunkbasemod.tab.settings").map(w -> SeedMapScreen.looksSelected(w.getMessage()))
            .orElse(false)), "the Settings tab looks selected");
        List<String> headings = context.computeOnClient(mc -> screen(mc).settingsHeadings());
        List<String> expected = context.computeOnClient(mc -> List.of(I18n.get("chunkbasemod.settings.section.layers"),
            I18n.get("chunkbasemod.settings.layers.all"), I18n.get("chunkbasemod.dimension.overworld"),
            I18n.get("chunkbasemod.dimension.the_nether"), I18n.get("chunkbasemod.dimension.the_end")));
        LOGGER.info("[ChunkBaseModStatusTest] settings{} headings: {}", suffix, headings);
        int layers = headings.indexOf(expected.getFirst());
        assertThat(layers >= 0 && headings.subList(layers, headings.size()).equals(expected), "the Layers under a heading per dimension: " + headings);
        assertThat(headings.getFirst().equals(context.computeOnClient(mc -> I18n.get("chunkbasemod.settings.section.seed"))), "the seed section first");
        assertThat(context.computeOnClient(mc -> widget(mc, "chunkbasemod.settings.crack_auto").map(w -> !w.active).orElse(false)),
            "the seed cracker's setting is greyed out in singleplayer");
        String note = context.computeOnClient(mc -> I18n.get("chunkbasemod.settings.seed.singleplayer"));
        assertThat(context.computeOnClient(mc -> VersionedScreens.current(mc).children().stream().filter(AbstractWidget.class::isInstance)
            .anyMatch(w -> ((AbstractWidget) w).getMessage().getString().equals(note))), "with why: " + note);
        assertDoneBelowThePanel(context, suffix);
        screenshot(context, "settings" + suffix);

        // Scrolled to the end: the Layers of each dimension, under their heading.
        double[] over = context.computeOnClient(mc -> new double[] {mc.getWindow().getWidth() / 2.0, mc.getWindow().getHeight() / 2.0});
        context.getInput().setCursorPos(over[0], over[1]);
        context.waitTick();
        for (int i = 0; i < 30; i++) {
            context.getInput().scroll(-1);
            context.waitTick();
        }
        assertThat(context.computeOnClient(mc -> widget(mc, "chunkbasemod.layer.end_city").map(w -> w.visible).orElse(false)),
            "the End's Layer in view at the end of the list");
        screenshot(context, "settings_layers" + suffix);

        SettingsClientGameTest.clickWidget(context, "gui.done");
        context.waitFor(mc -> screen(mc).tab() == SeedMapScreen.Tab.MAP);
        assertThat(context.computeOnClient(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen), "Done goes back to the map");
    }

    private static void assertDoneBelowThePanel(ClientGameTestContext context, String where) {
        int[] done = context.computeOnClient(mc -> screen(mc).settingsDoneButton()
            .map(b -> new int[] {b.getX(), b.getY(), b.getWidth(), b.getHeight(), b.visible ? 1 : 0, screen(mc).height}).orElseThrow());
        assertThat(done[4] == 1 && done[1] + done[3] <= done[5], "Done is shown, on screen (" + where + "): " + Arrays.toString(done));
    }

    private static boolean overlap(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }

    /** Pixels of {@code colour} inside the GUI rectangle {@code box} of a screenshot. */
    private static long countIn(BufferedImage image, int[] box, int colour, ClientGameTestContext context) {
        double scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
        long count = 0;
        for (int y = (int) (box[1] * scale); y < Math.min(image.getHeight(), (box[1] + box[3]) * scale); y++) {
            for (int x = (int) (box[0] * scale); x < Math.min(image.getWidth(), (box[0] + box[2]) * scale); x++) {
                if ((image.getRGB(x, y) & 0xFFFFFF) == colour) {
                    count++;
                }
            }
        }
        return count;
    }

    private static Optional<AbstractWidget> widget(Minecraft mc, String key) {
        String text = I18n.get(key);
        return VersionedScreens.current(mc).children().stream()
            .filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .filter(widget -> widget.getMessage().getString().startsWith(text))
            .findFirst();
    }

    /** A left click at GUI pixel ({@code x}, {@code y}) with the real (emulated) mouse. */
    private static void clickGui(ClientGameTestContext context, double x, double y) {
        double scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
        TestInput input = context.getInput();
        input.setCursorPos(x * scale, y * scale);
        context.waitTick();
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    /** A screenshot with the mouse parked at the top of the sidebar's left edge, where no tooltip shows. */
    private static Path screenshot(ClientGameTestContext context, String name) {
        double[] at = context.computeOnClient(mc -> {
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(screen(mc).sidebarLeft() - 1) * scale, 25 * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTicks(3);
        Path shot = context.takeScreenshot(name);
        LOGGER.info("[ChunkBaseModStatusTest] {}: {}", name, shot.toAbsolutePath());
        return shot;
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
        // The loading overlay fades out, then lays the screen out again.
        context.waitTicks(40);
    }

    private static BufferedImage read(Path path) {
        try {
            return ImageIO.read(path.toFile());
        } catch (IOException e) {
            throw new AssertionError("cannot read screenshot " + path, e);
        }
    }

    private static SeedMapScreen screen(Minecraft mc) {
        if (VersionedScreens.current(mc) instanceof SeedMapScreen screen) {
            return screen;
        }
        throw new AssertionError("expected: the Seed Map screen, got " + VersionedScreens.current(mc));
    }
}
