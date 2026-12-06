package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.VersionedScreens;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.pin.AreaPins;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.WaypointExport;
import dev.zeffut.chunkbasemod.world.BlockArea;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;

/**
 * "Pin an area" on the Seed Map (ticket 37), in the real dev client, in a new normal world of a fixed seed, with real
 * clicks and drags:
 * <ul>
 *   <li>the toolbar button opens the tool, its Feature Kinds checked as the map shows them; "None" then a row picks
 *   villages;</li>
 *   <li>a drag on the map draws the area: its outline, size and count are drawn live while the button is held, then the
 *   confirm button says what it does ("Pin 5 Villages"); a click makes one Pin Group on the Features found, exported,
 *   told in the toast, whose Undo deletes it;</li>
 *   <li>the right-click menu opens the tool too; "Whole view" takes the view as the area; the Pins panel shows the group
 *   as one row, whose "×" deletes it, and Undo puts it back;</li>
 *   <li>Esc forgets the area, then closes the tool;</li>
 *   <li>the drag in English and French, at 854 × 480 and 1920 × 1080 (screenshots {@code area_*}).</li>
 * </ul>
 */
public class AreaPinsClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
        int[] window = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
        try {
            OnboardingClientGameTest.setSize(context, 854, 480, 0);
            try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(ui -> {
                ui.setWorldType(new WorldCreationUiState.WorldTypeEntry(
                    ui.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
                ui.setSeed(Long.toString(SEED));
            }).create()) {
                context.waitTicks(20);
                openMap(context);
                pinAnArea(context);
                menuWholeViewAndPanel(context);
                escape(context);
                for (String language : List.of("en_us", "fr_fr")) {
                    OnboardingClientGameTest.setLanguage(context, language);
                    for (int[] size : new int[][] {{854, 480}, {1920, 1080}}) {
                        OnboardingClientGameTest.setSize(context, size[0], size[1], 0);
                        context.waitTicks(5);
                        dragShots(context, language.substring(0, 2) + "_" + size[0] + "x" + size[1]);
                    }
                }
                SeedMapScreenClientGameTest.escapeToGame(context);
            }
        } finally {
            OnboardingClientGameTest.setLanguage(context, "en_us");
            context.getInput().resizeWindow(window[0], window[1]);
        }
    }

    /** The toolbar button, the kinds, a drag with its live count, the confirm button, the group made, and its Undo. */
    private static void pinAnArea(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            screen(mc).showControlsHelp(false);
            screen(mc).centreOn(0, 0);
        });
        // Zoomed out enough for a drag to hold a few villages.
        while (context.computeOnClient(mc -> screen(mc).blocksPerPixel()) < 32) {
            context.runOnClient(mc -> screen(mc).zoomKey(false));
        }
        context.waitTicks(5);
        clickExact(context, "chunkbasemod.tool.area");
        assertThat(context.computeOnClient(mc -> screen(mc).areaToolOpen()), "the toolbar button opens Pin an area");
        Set<FeatureKind> checked = context.computeOnClient(mc -> screen(mc).areaKinds());
        LOGGER.info("[ChunkBaseModAreaPins] kinds checked at first: {}", checked);
        assertThat(!checked.isEmpty() && checked.stream().allMatch(kind -> kind.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)),
            "the kinds of the map are checked: " + checked);
        assertThat(lines(context).equals(List.of(I18n.get("chunkbasemod.tool.area.draw"))), "it says to drag: " + lines(context));
        screenshot(context, "area_tool_open_en_854x480", quietSpot(context));

        clickLeftmost(context, "chunkbasemod.picker.none");
        assertThat(context.computeOnClient(mc -> screen(mc).areaKinds()).isEmpty(), "None unchecks every kind");
        clickRow(context, FeatureKind.VILLAGE);
        assertThat(context.computeOnClient(mc -> screen(mc).areaKinds()).equals(Set.of(FeatureKind.VILLAGE)), "the village row checks villages");

        double[][] corners = dragCorners(context);
        int[] start = block(context, corners[0]), end = block(context, corners[1]);
        TestInput input = context.getInput();
        setCursorGui(context, corners[0][0], corners[0][1]);
        input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        for (int step = 1; step <= 8; step++) {
            setCursorGui(context, corners[0][0] + (corners[1][0] - corners[0][0]) * step / 8, corners[0][1] + (corners[1][1] - corners[0][1]) * step / 8);
        }
        context.waitFor(AreaPinsClientGameTest::surveyed, 2400);
        context.waitTicks(3);
        assertThat(context.computeOnClient(mc -> screen(mc).pinArea()).equals(Optional.of(BlockArea.of(start[0], start[1], end[0], end[1]))),
            "the drag draws the area from the press to the mouse: " + context.computeOnClient(mc -> screen(mc).pinArea()));
        assertThat(context.computeOnClient(mc -> screen(mc).areaLabelBounds()) != null, "its label is drawn while dragging");
        AreaPins.Survey survey = context.computeOnClient(mc -> screen(mc).areaSurvey().orElseThrow());
        int found = survey.features().size();
        LOGGER.info("[ChunkBaseModAreaPins] the drag holds {} villages in {} at {} blocks/px: {}", found, survey.area(),
            context.computeOnClient(mc -> screen(mc).blocksPerPixel()), lines(context));
        Path shot = screenshot(context, "area_drag_live_en_854x480", null);
        assertThat(found >= 1 && found <= AreaPins.LIMIT, "villages in the area: " + found);
        assertThat(lines(context).getFirst().startsWith(I18n.get("chunkbasemod.tool.area.found", "").strip()), "the count, live: " + lines(context));
        input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(3);
        assertThat(context.computeOnClient(mc -> screen(mc).areaToolOpen() && screen(mc).pinArea().isPresent()), "the area stays once drawn");

        String label = context.computeOnClient(mc -> screen(mc).areaConfirmButton().orElseThrow().getMessage().getString());
        String expectedLabel = context.computeOnClient(mc -> I18n.get("chunkbasemod.tool.area.confirm",
            dev.zeffut.chunkbasemod.client.seed.AreaPinText.counted(Set.of(FeatureKind.VILLAGE), found).getString()));
        assertThat(label.equals(expectedLabel), "the button says what it does: " + label + " (expected " + expectedLabel + ")");
        assertThat(context.computeOnClient(mc -> screen(mc).areaConfirmButton().orElseThrow().active), "and can be clicked");
        screenshot(context, "area_confirm_en_854x480", quietSpot(context));

        clickWidget(context, mc -> screen(mc).areaConfirmButton().orElseThrow());
        List<Pin> pins = pins(context);
        assertThat(pins.size() == found, found + " Pins made: " + pins.size());
        assertThat(pins.stream().map(Pin::group).distinct().count() == 1 && pins.getFirst().group().isPresent(), "as one Pin Group");
        for (int i = 0; i < found; i++) {
            Feature feature = survey.features().get(i);
            assertThat(pins.get(i).x() == feature.blockX() && pins.get(i).z() == feature.blockZ(), "Pin " + i + " on its village");
        }
        WaypointExport.Report report = context.computeOnClient(mc -> SeedSession.pins().orElseThrow().exportReport(pins.getFirst().id()).orElseThrow());
        if (FabricLoader.getInstance().isModLoaded("journeymap")) {
            assertThat(report.sentTo().contains("JourneyMap"), "exported to JourneyMap like any Pin: " + report);
        }
        LOGGER.info("[ChunkBaseModAreaPins] export: {}", report);
        assertThat(!context.computeOnClient(mc -> screen(mc).areaToolOpen()), "the tool closes once the Pins are made");
        String toast = context.computeOnClient(mc -> screen(mc).toastText()).orElse("");
        assertThat(toast.contains(pins.getFirst().group().orElseThrow().name()), "the toast names the group: " + toast);
        screenshot(context, "area_pinned_toast_en_854x480", quietSpot(context));

        clickToastAction(context);
        assertThat(pins(context).isEmpty(), "Undo deletes the group: " + pins(context));
        String undone = context.computeOnClient(mc -> screen(mc).toastText()).orElse("");
        LOGGER.info("[ChunkBaseModAreaPins] after Undo: {}", undone);
    }

    /** The menu's entry, "Whole view", the group in the Pins panel, its "×" and Undo. */
    private static void menuWholeViewAndPanel(ClientGameTestContext context) {
        // The whole view within the largest area (10 000 blocks a side).
        while (context.computeOnClient(mc -> screen(mc).blocksPerPixel() * mc.getWindow().getGuiScaledWidth()) > AreaPins.MAX_SIDE) {
            context.runOnClient(mc -> screen(mc).zoomKey(true));
        }
        context.waitTicks(5);
        double[] spot = mapSpot(context);
        setCursorGui(context, spot[0], spot[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(2);
        List<String> entries = context.computeOnClient(mc -> screen(mc).menuEntries());
        assertThat(entries.contains("pin_area"), "the menu offers to pin an area: " + entries);
        clickMenu(context, "pin_area");
        assertThat(context.computeOnClient(mc -> screen(mc).areaToolOpen()), "the menu opens the tool");
        context.runOnClient(mc -> screen(mc).setAreaKinds(Set.of(FeatureKind.VILLAGE)));
        clickExact(context, "chunkbasemod.tool.area.view");
        context.waitFor(AreaPinsClientGameTest::surveyed, 2400);
        context.waitTicks(3);
        int found = context.computeOnClient(mc -> screen(mc).areaSurvey().orElseThrow().features().size());
        assertThat(found >= 2, "the whole view holds villages: " + found);
        clickWidget(context, mc -> screen(mc).areaConfirmButton().orElseThrow());
        List<Pin> pins = pins(context);
        assertThat(pins.size() == found, "the view's villages pinned: " + pins.size());
        Pin.Group group = pins.getFirst().group().orElseThrow();

        clickExact(context, "chunkbasemod.tool.pins");
        List<String> labels = context.computeOnClient(AreaPinsClientGameTest::labels);
        assertThat(labels.contains(group.name()), "the Pins panel shows the group as one row: " + labels);
        assertThat(labels.stream().filter("×"::equals).count() == 1, "one row, one ×: " + labels);
        screenshot(context, "area_group_panel_en_854x480", quietSpot(context));
        clickNth(context, "×", 0);
        assertThat(pins(context).isEmpty(), "× deletes the whole group");
        String toast = context.computeOnClient(mc -> screen(mc).toastText()).orElse("");
        assertThat(toast.contains(group.name()), "the toast names it: " + toast);
        screenshot(context, "area_group_deleted_en_854x480", quietSpot(context));
        clickToastAction(context);
        assertThat(pins(context).equals(pins), "Undo puts the group back: " + pins(context).size());
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
    }

    /** Esc forgets the area, then closes the tool. */
    private static void escape(ClientGameTestContext context) {
        clickExact(context, "chunkbasemod.tool.area");
        clickExact(context, "chunkbasemod.tool.area.view");
        assertThat(context.computeOnClient(mc -> screen(mc).pinArea()).isPresent(), "an area");
        // The filter of the picker has the focus: a click on the map leaves it, so Esc goes to the tool.
        setCursorGui(context, mapSpot(context)[0], mapSpot(context)[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> screen(mc).pinArea()).isEmpty() && toolOpen(context), "Esc forgets the area first");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        assertThat(!toolOpen(context), "then closes the tool");
    }

    /** The tool open, a drag held with its live count (screenshot), released (screenshot), then Esc twice. */
    private static void dragShots(ClientGameTestContext context, String suffix) {
        context.runOnClient(mc -> screen(mc).showControlsHelp(false));
        clickExact(context, "chunkbasemod.tool.area");
        context.runOnClient(mc -> screen(mc).setAreaKinds(Set.of(FeatureKind.VILLAGE, FeatureKind.PILLAGER_OUTPOST)));
        double[][] corners = dragCorners(context);
        TestInput input = context.getInput();
        setCursorGui(context, corners[0][0], corners[0][1]);
        input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        for (int step = 1; step <= 6; step++) {
            setCursorGui(context, corners[0][0] + (corners[1][0] - corners[0][0]) * step / 6, corners[0][1] + (corners[1][1] - corners[0][1]) * step / 6);
        }
        try {
            context.waitFor(AreaPinsClientGameTest::surveyed, 2400);
        } catch (AssertionError e) {
            LOGGER.info("[ChunkBaseModAreaPins] {}: no survey; tool open {}, area {}, kinds {}, lines {}", suffix, toolOpen(context),
                context.computeOnClient(mc -> screen(mc).pinArea()), context.computeOnClient(mc -> screen(mc).areaKinds()), lines(context));
            screenshot(context, "area_failed_" + suffix, null);
            throw e;
        }
        context.waitTicks(3);
        int[] label = context.computeOnClient(mc -> screen(mc).areaLabelBounds());
        int[] result = context.computeOnClient(mc -> screen(mc).toolResultBounds());
        int right = context.computeOnClient(mc -> screen(mc).sidebarLeft());
        assertThat(label != null && label[0] >= 0 && label[0] + label[2] <= right + 2, suffix + ": the label within the map: " + java.util.Arrays.toString(label));
        assertThat(result == null || result[0] + result[2] <= right, suffix + ": the result within the map");
        screenshot(context, "area_drag_" + suffix, null);
        input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(3);
        Button confirm = context.computeOnClient(mc -> screen(mc).areaConfirmButton().orElseThrow());
        assertThat(confirm.getX() + confirm.getWidth() <= right, suffix + ": the confirm button within the map: " + confirm.getMessage().getString());
        screenshot(context, "area_confirm_" + suffix, quietSpot(context));
        input.pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(1);
        input.pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(1);
        if (toolOpen(context)) {
            input.pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(1);
        }
        assertThat(!toolOpen(context), suffix + ": Esc closes the tool");
    }

    /** Two corners of a drag on the free part of the map: right of the picker, left of the sidebar, above the tools. */
    private static double[][] dragCorners(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            SeedMapScreen screen = screen(mc);
            int[] picker = screen.pickerBounds();
            double left = picker == null ? 10 : picker[0] + picker[2] + 10, right = screen.sidebarLeft() - 10;
            double top = 40, bottom = mc.getWindow().getGuiScaledHeight() - 70;
            return new double[][] {{left + (right - left) * 0.1, top + (bottom - top) * 0.15}, {left + (right - left) * 0.9, top + (bottom - top) * 0.85}};
        });
    }

    /** A spot of the map clear of the panels. */
    private static double[] mapSpot(ClientGameTestContext context) {
        return context.computeOnClient(mc -> {
            SeedMapScreen screen = screen(mc);
            int[] picker = screen.pickerBounds();
            double left = picker == null ? 10 : picker[0] + picker[2] + 10;
            return new double[] {(left + screen.sidebarLeft()) / 2, 60};
        });
    }

    private static int[] block(ClientGameTestContext context, double[] gui) {
        double[] block = context.computeOnClient(mc -> screen(mc).blockAt(gui[0], gui[1]));
        return new int[] {(int) Math.floor(block[0]), (int) Math.floor(block[1])};
    }

    private static List<String> lines(ClientGameTestContext context) {
        return context.computeOnClient(mc -> screen(mc).toolResultLines());
    }

    private static List<Pin> pins(ClientGameTestContext context) {
        return context.computeOnClient(mc -> SeedSession.pins().orElseThrow().all());
    }

    private static void openMap(ClientGameTestContext context) {
        context.getInput().pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
        context.waitForScreen(SeedMapScreen.class);
        context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 600);
    }

    private static void clickRow(ClientGameTestContext context, FeatureKind kind) {
        int[] row = context.computeOnClient(mc -> screen(mc).featureKindRow(kind));
        assertThat(row != null, "a row for " + kind.id());
        setCursorGui(context, row[0] + row[2] / 2.0, row[1] + row[3] / 2.0);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static void clickMenu(ClientGameTestContext context, String id) {
        int[] box = context.computeOnClient(mc -> screen(mc).menuEntryBounds(id));
        assertThat(box != null, "a menu entry " + id);
        setCursorGui(context, box[0] + box[2] / 2.0, box[1] + box[3] / 2.0);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static void clickToastAction(ClientGameTestContext context) {
        context.waitTicks(2);
        int[] box = context.computeOnClient(mc -> screen(mc).toastActionBounds());
        assertThat(box != null, "the toast has its Undo");
        setCursorGui(context, box[0] + box[2] / 2.0, box[1] + box[3] / 2.0);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static void clickWidget(ClientGameTestContext context, java.util.function.Function<Minecraft, AbstractWidget> widget) {
        double[] at = context.computeOnClient(mc -> {
            AbstractWidget found = widget.apply(mc);
            return new double[] {found.getX() + found.getWidth() / 2.0, found.getY() + found.getHeight() / 2.0};
        });
        setCursorGui(context, at[0], at[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static void clickExact(ClientGameTestContext context, String key) {
        clickNth(context, I18n.get(key), 0);
    }

    /** The count shown is the one of the area drawn now (a survey of an earlier step of the drag is replaced). */
    private static boolean surveyed(net.minecraft.client.Minecraft mc) {
        return screen(mc).areaSurvey().map(AreaPins.Survey::area).equals(screen(mc).pinArea())
            && screen(mc).areaSurvey().map(survey -> survey.kinds().equals(screen(mc).areaKinds())).orElse(false);
    }

    /** Clicks the leftmost visible widget saying {@code key}: the tool's, not the layer bar's (which has All and None too). */
    private static void clickLeftmost(ClientGameTestContext context, String key) {
        String text = I18n.get(key);
        int n = context.computeOnClient(mc -> {
            List<AbstractWidget> matching = screen(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                .filter(widget -> widget.visible && widget.getMessage().getString().equals(text)).toList();
            int best = 0;
            for (int i = 1; i < matching.size(); i++) {
                if (matching.get(i).getX() < matching.get(best).getX()) {
                    best = i;
                }
            }
            return best;
        });
        clickNth(context, text, n);
    }

    /** Clicks the {@code n}th visible widget whose text is exactly {@code text}. */
    private static void clickNth(ClientGameTestContext context, String text, int n) {
        double[] at = context.computeOnClient(mc -> {
            List<AbstractWidget> matching = screen(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                .filter(widget -> widget.visible && widget.getMessage().getString().equals(text)).toList();
            if (matching.size() <= n) {
                throw new AssertionError("expected: widget " + n + " \"" + text + "\" on " + labels(mc));
            }
            AbstractWidget widget = matching.get(n);
            return new double[] {widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0};
        });
        setCursorGui(context, at[0], at[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static List<String> labels(Minecraft mc) {
        return screen(mc).children().stream().filter(AbstractWidget.class::isInstance).map(w -> ((AbstractWidget) w).getMessage().getString()).toList();
    }

    /** Takes a screenshot, the mouse first moved to {@code mouse} (GUI pixels) if given; returns it. */
    private static Path screenshot(ClientGameTestContext context, String name, double[] mouse) {
        if (mouse != null) {
            setCursorGui(context, mouse[0], mouse[1]);
        }
        context.waitTicks(3);
        Path shot = context.takeScreenshot(name);
        LOGGER.info("[ChunkBaseModAreaPins] screenshot {}: {}", name, shot.toAbsolutePath());
        return shot;
    }

    /** A place for the mouse during a screenshot: on the Layers sidebar (no map tooltip, nothing covered). */
    private static double[] quietSpot(ClientGameTestContext context) {
        return context.computeOnClient(mc -> new double[] {mc.getWindow().getGuiScaledWidth() - 20, 50});
    }

    private static void setCursorGui(ClientGameTestContext context, double x, double y) {
        double scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
        context.getInput().setCursorPos(x * scale, y * scale);
        context.waitTick();
    }

    private static SeedMapScreen screen(Minecraft mc) {
        return (SeedMapScreen) VersionedScreens.current(mc);
    }

    private static boolean toolOpen(ClientGameTestContext context) {
        return context.computeOnClient(mc -> screen(mc).areaToolOpen());
    }

    private static void assertThat(boolean condition, String expectation) {
        if (!condition) {
            throw new AssertionError("expected: " + expectation);
        }
    }
}
