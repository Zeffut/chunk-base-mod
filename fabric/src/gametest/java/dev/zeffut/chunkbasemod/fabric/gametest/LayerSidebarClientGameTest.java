package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.VersionedScreens;
import dev.zeffut.chunkbasemod.client.map.LayerRow;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import org.slf4j.Logger;

import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.assertThat;

/**
 * The Layer sidebar stays readable (ticket 31, review items F3, F4 and F18): in English and French, at 854 x 480 and
 * 1920 x 1080, every name is drawn whole or ends with "..." and has a tooltip with the full name; a Layer on but hidden
 * at this zoom looks neither like a shown one nor like an off one; the list scrolls only when its rows do not fit, with
 * a scrollbar beside the names and the mouse wheel. Screenshots: {@code layers_*}.
 */
public class LayerSidebarClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Where a row's name starts, after the check box and the icon ({@code SidebarLayout.TEXT_X}). */
    private static final int TEXT_X = 29;
    private static final String ELLIPSIS = "...";

    @Override
    public void runTest(ClientGameTestContext context) {
        int[] window = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            TestInput input = context.getInput();
            setSize(context, 854, 480, 0);
            context.waitTicks(20);
            input.pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
            context.waitForScreen(SeedMapScreen.class);
            context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 1200);
            context.waitTicks(10);

            // 854 x 480, GUI scale auto (2): 21 Overworld rows do not fit even compact, so the list scrolls.
            assertReadable(context, "English, 854 x 480");
            screenshot(context, "layers_en_854x480");
            scrollsWithTheWheelAndTheScrollbar(context);
            threeStates(context);

            for (int scale : new int[] {0, 2, 3}) {
                setSize(context, 1920, 1080, scale);
                context.waitTicks(10);
                String size = "1920 x 1080, GUI scale " + (scale == 0 ? "auto" : scale);
                assertReadable(context, "English, " + size);
                assertThat(context.computeOnClient(mc -> !screen(mc).layerSidebarScrolls()), "every Overworld row fits without scrolling at " + size);
                assertThat(context.computeOnClient(mc -> screen(mc).layerRows().stream().allMatch(LayerRow::visible)), "every row visible at " + size);
                screenshot(context, "layers_en_1920x1080_gui" + (scale == 0 ? "auto" : scale));
            }

            setLanguage(context, "fr_fr");
            assertThat(context.computeOnClient(mc -> screen(mc).layerRows().stream().anyMatch(row -> row.name().equals("Monuments océaniques"))),
                "the sidebar is in French");
            assertReadable(context, "French, 1920 x 1080, GUI scale 3");
            screenshot(context, "layers_fr_1920x1080_gui3");
            setSize(context, 1920, 1080, 0);
            context.waitTicks(10);
            assertReadable(context, "French, 1920 x 1080, GUI scale auto");
            assertThat(context.computeOnClient(mc -> !screen(mc).layerSidebarScrolls()), "no scrolling in French at 1920 x 1080, GUI scale auto");
            screenshot(context, "layers_fr_1920x1080_guiauto");
            setSize(context, 854, 480, 0);
            context.waitTicks(10);
            assertReadable(context, "French, 854 x 480");
            screenshot(context, "layers_fr_854x480");
            hoverFirst(context, row -> row.ellipsized() || row.name().equals("Monuments océaniques"));
            context.waitTicks(5);
            context.takeScreenshot("layers_fr_854x480_tooltip");

            input.pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null);
        } finally {
            setLanguage(context, "en_us");
            context.restoreDefaultGameOptions();
            context.getInput().resizeWindow(window[0], window[1]);
        }
    }

    /**
     * Every visible name is either drawn whole or cut short with "..." and the full name as the first line of its
     * tooltip, and the text never runs past its row (so never under the scrollbar).
     */
    private static void assertReadable(ClientGameTestContext context, String where) {
        List<String> problems = context.computeOnClient(mc -> {
            List<String> found = new ArrayList<>();
            for (LayerRow row : screen(mc).layerRows()) {
                if (!row.visible()) {
                    continue;
                }
                String drawn = row.drawnName();
                int mark = row.state() == LayerRow.State.HIDDEN_AT_THIS_ZOOM ? 9 : 0;
                if (TEXT_X + mc.font.width(drawn) + mark > row.width()) {
                    found.add(row.layer() + ": \"" + drawn + "\" runs past its row (" + row.width() + " px)");
                }
                if (row.ellipsized()) {
                    String start = drawn.endsWith(ELLIPSIS) ? drawn.substring(0, drawn.length() - ELLIPSIS.length()) : null;
                    if (start == null || !row.name().startsWith(start)) {
                        found.add(row.layer() + ": \"" + drawn + "\" is cut without \"...\"");
                    }
                    if (row.tooltip().isEmpty() || !row.tooltip().get(0).equals(row.name())) {
                        found.add(row.layer() + ": cut short but its tooltip " + row.tooltip() + " lacks the full name");
                    }
                }
            }
            return found;
        });
        String summary = context.computeOnClient(mc -> screen(mc).layerRows().stream().filter(LayerRow::visible)
            .map(row -> row.ellipsized() ? row.drawnName() + " (" + row.name() + ")" : row.drawnName()).collect(Collectors.joining(", ")));
        long cut = context.computeOnClient(mc -> screen(mc).layerRows().stream().filter(row -> row.visible() && row.ellipsized()).count());
        int[] gui = context.computeOnClient(mc -> new int[] {mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(),
            mc.getWindow().getGuiScaledWidth() - screen(mc).sidebarLeft()});
        LOGGER.info("[ChunkBaseModClientTest] Layer sidebar, {} ({} x {} GUI px, sidebar {} px wide): {} cut short; {}", where, gui[0], gui[1], gui[2], cut, summary);
        assertThat(problems.isEmpty(), "every Layer name readable (" + where + "): " + problems);
    }

    /** The wheel over the sidebar scrolls its rows, not the map; a press on the scrollbar jumps there. */
    private static void scrollsWithTheWheelAndTheScrollbar(ClientGameTestContext context) {
        TestInput input = context.getInput();
        assertThat(context.computeOnClient(mc -> screen(mc).layerSidebarScrolls()), "21 rows scroll at 854 x 480");
        assertThat(context.computeOnClient(mc -> firstVisible(mc) == 0), "the list starts at its first row");
        double[] mapBefore = context.computeOnClient(mc -> screen(mc).screenPosition(0, 0));
        double[] overRows = context.computeOnClient(mc -> {
            LayerRow row = screen(mc).layerRows().get(3);
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(row.x() + row.width() / 2.0) * scale, (row.y() + row.height() / 2.0) * scale};
        });
        input.setCursorPos(overRows[0], overRows[1]);
        context.waitTick();
        input.scroll(-1);
        context.waitTicks(2);
        int scrolled = context.computeOnClient(LayerSidebarClientGameTest::firstVisible);
        assertThat(scrolled > 0, "the wheel scrolled the rows: first row " + scrolled);
        double[] mapAfter = context.computeOnClient(mc -> screen(mc).screenPosition(0, 0));
        assertThat(mapBefore[0] == mapAfter[0] && mapBefore[1] == mapAfter[1], "the wheel over the sidebar left the map's zoom alone");
        screenshot(context, "layers_en_854x480_scrolled");

        // The bottom of the scrollbar, right of the rows: the end of the list.
        double[] bar = context.computeOnClient(mc -> {
            List<LayerRow> rows = screen(mc).layerRows();
            LayerRow last = rows.stream().filter(LayerRow::visible).reduce((a, b) -> b).orElseThrow();
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(last.x() + last.width() + 2.5) * scale, (last.y() + last.height() - 1) * scale};
        });
        input.setCursorPos(bar[0], bar[1]);
        context.waitTick();
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> screen(mc).layerRows().getLast().visible()), "a press at the bottom of the scrollbar shows the last row");
        input.setCursorPos(overRows[0], overRows[1]);
        context.waitTick();
        input.scroll(30);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> firstVisible(mc) == 0), "the wheel scrolled back to the top");
    }

    /** Zoomed out, a Layer on but too dense to draw is told apart from a shown one and an off one. */
    private static void threeStates(ClientGameTestContext context) {
        TestInput input = context.getInput();
        int[] window = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
        input.setCursorPos(window[0] * 0.3, window[1] * 0.5);
        context.waitTick();
        input.scroll(-12);
        context.waitTicks(20);
        Set<LayerRow.State> states = context.computeOnClient(mc -> screen(mc).layerRows().stream().filter(LayerRow::visible).map(LayerRow::state)
            .collect(Collectors.toCollection(() -> EnumSet.noneOf(LayerRow.State.class))));
        assertThat(states.equals(EnumSet.allOf(LayerRow.State.class)), "shown, hidden-at-this-zoom and off rows all visible zoomed out: " + states);
        String hiddenTooltip = context.computeOnClient(mc -> screen(mc).layerRows().stream()
            .filter(row -> row.state() == LayerRow.State.HIDDEN_AT_THIS_ZOOM).findFirst().orElseThrow().tooltip().get(1));
        assertThat(hiddenTooltip.equals(context.computeOnClient(mc -> I18n.get("chunkbasemod.sidebar.state.hidden_at_this_zoom"))),
            "a row hidden at this zoom says to zoom in: " + hiddenTooltip);
        String rows = context.computeOnClient(mc -> screen(mc).layerRows().stream().filter(LayerRow::visible)
            .map(row -> row.layer() + "=" + row.state()).collect(Collectors.joining(", ")));
        LOGGER.info("[ChunkBaseModClientTest] Layer states zoomed out: {}", rows);
        hoverFirst(context, row -> row.state() == LayerRow.State.HIDDEN_AT_THIS_ZOOM);
        context.waitTicks(5);
        context.takeScreenshot("layers_en_854x480_three_states");
        input.setCursorPos(window[0] * 0.3, window[1] * 0.5);
        context.waitTick();
        input.scroll(12);
        context.waitTicks(5);
        assertThat(context.computeOnClient(mc -> screen(mc).layerRows().stream().noneMatch(row -> row.state() == LayerRow.State.HIDDEN_AT_THIS_ZOOM)),
            "zoomed back in, every Layer on is shown");
    }

    /** Puts the mouse over the first visible row matching {@code which}, so its tooltip shows. */
    private static void hoverFirst(ClientGameTestContext context, java.util.function.Predicate<LayerRow> which) {
        double[] at = context.computeOnClient(mc -> {
            LayerRow row = screen(mc).layerRows().stream().filter(LayerRow::visible).filter(which).findFirst().orElseThrow();
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(row.x() + 20) * scale, (row.y() + row.height() / 2.0) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
    }

    private static int firstVisible(Minecraft mc) {
        List<LayerRow> rows = screen(mc).layerRows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).visible()) {
                return i;
            }
        }
        return -1;
    }

    /** A screenshot with the mouse on the sidebar's top margin: no tooltip in the way. */
    private static void screenshot(ClientGameTestContext context, String name) {
        double[] at = context.computeOnClient(mc -> {
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(screen(mc).sidebarLeft() - 1) * scale, 25 * scale};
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
        // The loading overlay fades out, then lays the screen out again.
        context.waitTicks(40);
    }

    private static SeedMapScreen screen(Minecraft mc) {
        return (SeedMapScreen) VersionedScreens.current(mc);
    }
}
