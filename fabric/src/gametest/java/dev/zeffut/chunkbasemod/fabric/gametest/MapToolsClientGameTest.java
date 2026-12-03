package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.map.BiomePalette;
import dev.zeffut.chunkbasemod.map.MeasureTool;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.NearestFeature;
import dev.zeffut.chunkbasemod.world.WorldModel;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;

/**
 * Ticket 09 in the real dev client, in a new normal world of a fixed seed: each tool of the Map tab used with real
 * clicks and typing. Go to (typed X / Z, the Go button, then Enter in a field) centres the map; Measure (opened with
 * Tab and Enter) turns two clicks into a measurement whose length is in the status panel and drawn on the map, Esc
 * clears it then leaves the tool, and a click marks a point again; Biome keeps the chosen biome's colour and dims the
 * others; Nearest finds the same village as the World Model from the player, centres the map on it and draws its
 * pulsing frame, then an ancient city; Esc closes the open tool, then the screen. Screenshots {@code map_tools_*}; timings logged as {@code [ChunkBaseModTools]}.
 */
public class MapToolsClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    /** Colour of the measurement line and of the found Feature's pulsing frame (MapToolbar). */
    private static final int MEASURE = 0xFF6060, PULSE = 0xFFE040;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(ui -> {
            ui.setWorldType(new WorldCreationUiState.WorldTypeEntry(
                ui.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
            ui.setSeed(Long.toString(SEED));
        }).create()) {
            context.waitTicks(20);
            context.getInput().pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
            context.waitForScreen(SeedMapScreen.class);
            context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 600);

            goTo(context);
            measure(context);
            highlightBiome(context);
            nearest(context);

            // Esc closes the open tool first, then the screen.
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(2);
            assertThat(context.computeOnClient(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen
                && exact(mc, "chunkbasemod.tool.nearest.find").isEmpty()), "Esc closes the Nearest panel, the map stays open");
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null);
        }
    }

    private static void goTo(ClientGameTestContext context) {
        clickExact(context, "chunkbasemod.tool.go_to");
        typeInField(context, 0, "1234");
        typeInField(context, 1, "-5678");
        clickExact(context, "chunkbasemod.tool.go_to.go");
        double[] centre = context.computeOnClient(mc -> screen(mc).centre());
        assertThat(centre[0] == 1234.5 && centre[1] == -5677.5, "the map centred on the typed block: " + centre[0] + ", " + centre[1]);

        // Enter in a field goes there too.
        typeInField(context, 0, "-300");
        context.getInput().pressKey(InputConstants.KEY_RETURN);
        context.waitTick();
        centre = context.computeOnClient(mc -> screen(mc).centre());
        assertThat(centre[0] == -299.5 && centre[1] == -5677.5, "Enter in a field goes there: " + centre[0] + ", " + centre[1]);
        typeInField(context, 0, "1234");
        context.getInput().pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(20);
        Path shot = context.takeScreenshot("map_tools_go_to");
        LOGGER.info("[ChunkBaseModTools] Go to 1234, -5678: {}", shot.toAbsolutePath());
        // Closing the tool.
        clickExact(context, "chunkbasemod.tool.go_to");
    }

    private static void measure(ClientGameTestContext context) {
        // Keyboard: Tab reaches the Measure button, Enter opens the tool.
        focusWithTab(context, "chunkbasemod.tool.measure");
        context.getInput().pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> screen(mc).statusLines().contains(I18n.get("chunkbasemod.tool.measure.start"))),
            "the status panel asks for the start point");
        int[] markedBefore = context.computeOnClient(mc -> screen(mc).markedPoint());

        // At 2 blocks per GUI pixel, from the centre (block 1234, -5678) to 30 and 40 GUI pixels away: 60 and 80 blocks.
        clickGui(context, 0, 0);
        clickGui(context, 30, 40);
        Optional<MeasureTool.Measurement> measured = context.computeOnClient(mc -> screen(mc).measurement());
        assertThat(measured.equals(Optional.of(new MeasureTool.Measurement(1234, -5678, 1294, -5598))), "measured 1234,-5678 to 1294,-5598: " + measured);
        assertThat(measured.get().distance() == 100, "100 blocks");
        String expected = I18n.get("chunkbasemod.tool.measure.distance", 100, 60, 80);
        List<String> status = context.computeOnClient(mc -> screen(mc).statusLines());
        assertThat(status.contains(expected), "status shows \"" + expected + "\": " + status);
        assertThat(java.util.Arrays.equals(markedBefore, context.computeOnClient(mc -> screen(mc).markedPoint())), "measuring marks no point");

        moveCursor(context, 0, -60);
        context.waitTicks(5);
        Path shot = context.takeScreenshot("map_tools_measure");
        long line = count(read(shot), Set.of(MEASURE));
        LOGGER.info("[ChunkBaseModTools] Measure 100 blocks, {} line pixels: {}", line, shot.toAbsolutePath());
        assertThat(line > 40, "the measurement line is drawn: " + line + " pixels");

        // Esc clears the measurement, a second Esc leaves the tool, the screen stays open.
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen s && s.measurement().isEmpty()), "Esc clears the measurement");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen s
            && !s.statusLines().contains(I18n.get("chunkbasemod.tool.measure.start"))), "Esc leaves the tool");
        // Without the tool, a click marks a point again.
        clickGui(context, 30, 40);
        int[] marked = context.computeOnClient(mc -> screen(mc).markedPoint());
        assertThat(marked != null && marked[0] == 1294 && marked[1] == -5598, "a click marks a point again");
    }

    private static void highlightBiome(ClientGameTestContext context) {
        BiomePalette palette = SeedSession.settings().get().palette();
        WorldModel model = WorldModel.create(SEED, Level.OVERWORLD);
        ResourceKey<Biome> target = model.biomeAt(1234, SeedMap.SAMPLE_Y, -5678);
        int targetColour = palette.argb(target.identifier().toString()) & 0xFFFFFF;
        Set<Integer> others = context.computeOnClient(mc -> mc.level.registryAccess().lookupOrThrow(Registries.BIOME).listElementIds()
            .filter(key -> !key.equals(target))
            .map(key -> palette.argb(key.identifier().toString()) & 0xFFFFFF).collect(Collectors.toSet()));
        others.remove(targetColour);
        moveCursor(context, 0, -100);
        context.waitTicks(5);
        BufferedImage before = SeedMapScreenClientGameTest.mapArea(context, read(context.takeScreenshot("map_tools_biome_before")));

        clickExact(context, "chunkbasemod.tool.biome");
        for (int i = 0; i < 80 && !context.computeOnClient(mc -> screen(mc).highlightedBiome().equals(Optional.of(target))); i++) {
            clickCycleButton(context);
        }
        assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiome().equals(Optional.of(target))), "picked " + target.identifier());
        moveCursor(context, 0, -100);
        context.waitTicks(10);
        Path shot = context.takeScreenshot("map_tools_biome");
        BufferedImage after = SeedMapScreenClientGameTest.mapArea(context, read(shot));
        double targetBefore = share(before, Set.of(targetColour)), targetAfter = share(after, Set.of(targetColour));
        double othersBefore = share(before, others), othersAfter = share(after, others);
        LOGGER.info("[ChunkBaseModTools] Highlight {}: its pixels {}% -> {}%, other biome colours {}% -> {}%: {}", target.identifier(),
            Math.round(targetBefore * 1000) / 10.0, Math.round(targetAfter * 1000) / 10.0,
            Math.round(othersBefore * 1000) / 10.0, Math.round(othersAfter * 1000) / 10.0, shot.toAbsolutePath());
        assertThat(targetAfter > 0.02 && targetAfter > targetBefore * 0.8, "the highlighted biome keeps its colour: " + targetBefore + " -> " + targetAfter);
        assertThat(othersBefore > 0.1 && othersAfter < othersBefore / 5, "the other biomes are dimmed: " + othersBefore + " -> " + othersAfter);
        clickExact(context, "chunkbasemod.tool.biome");
        assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiome().isPresent()), "the highlight stays when the panel closes");
    }

    private static void nearest(ClientGameTestContext context) {
        clickExact(context, "chunkbasemod.tool.nearest");
        assertThat(context.computeOnClient(mc -> cycleButton(mc).getValue() == FeatureKind.VILLAGE), "villages first");
        double[] player = context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getZ()});
        BufferedImage before = read(context.takeScreenshot("map_tools_nearest_before"));
        long start = System.nanoTime();
        clickExact(context, "chunkbasemod.tool.nearest.find");
        context.waitFor(mc -> !screen(mc).searchingNearest() && screen(mc).nearestFeature().isPresent(), 2400);
        long uiMillis = (System.nanoTime() - start) / 1_000_000;
        NearestFeature found = context.computeOnClient(mc -> screen(mc).nearestFeature().orElseThrow());
        NearestFeature expected = WorldModel.create(SEED, Level.OVERWORLD).nearestFeature(FeatureKind.VILLAGE, player[0], player[1], 10_000);
        assertThat(found.feature().isPresent() && found.feature().equals(expected.feature()),
            "the same village as the World Model: " + found.feature() + " vs " + expected.feature());
        Feature village = found.feature().get();
        double[] centre = context.computeOnClient(mc -> screen(mc).centre());
        assertThat(centre[0] == village.blockX() + 0.5 && centre[1] == village.blockZ() + 0.5, "the map centred on the village");
        String line = I18n.get("chunkbasemod.tool.nearest.found.player", I18n.get("chunkbasemod.feature.village"), village.blockX(), village.blockZ(),
            Math.round(found.distance()));
        List<String> status = context.computeOnClient(mc -> screen(mc).statusLines());
        assertThat(status.contains(line), "status shows \"" + line + "\": " + status);

        moveCursor(context, 0, -100);
        context.waitTicks(10);
        Path shot = context.takeScreenshot("map_tools_nearest");
        long pulse = count(read(shot), Set.of(PULSE)) - count(before, Set.of(PULSE));
        LOGGER.info("[ChunkBaseModTools] Nearest village from the player ({}, {}): {}, {} blocks, found in {} ms (from the click, in game), {} frame pixels: {}",
            Math.round(player[0]), Math.round(player[1]), village, Math.round(found.distance()), uiMillis, pulse, shot.toAbsolutePath());
        assertThat(pulse > 30, "the found village is framed: " + pulse + " frame pixels");

        // Another kind, picked by clicking through the list.
        for (int i = 0; i < 20 && context.computeOnClient(mc -> cycleButton(mc).getValue() != FeatureKind.ANCIENT_CITY); i++) {
            clickCycleButton(context);
        }
        start = System.nanoTime();
        clickExact(context, "chunkbasemod.tool.nearest.find");
        context.waitFor(mc -> !screen(mc).searchingNearest() && screen(mc).nearestFeature().isPresent()
            && screen(mc).nearestFeature().get().feature().map(f -> f.kind() == FeatureKind.ANCIENT_CITY).orElse(true), 2400);
        NearestFeature city = context.computeOnClient(mc -> screen(mc).nearestFeature().orElseThrow());
        LOGGER.info("[ChunkBaseModTools] Nearest ancient city from the player: {}, {} blocks, found in {} ms (from the click, in game)",
            city.feature(), Math.round(city.distance()), (System.nanoTime() - start) / 1_000_000);
        assertThat(city.feature().isPresent() && city.feature().get().checked(), "an ancient city found");
    }

    // --- Input helpers ---

    private static void typeInField(ClientGameTestContext context, int index, String text) {
        double[] at = context.computeOnClient(mc -> {
            EditBox field = screen(mc).children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList().get(index);
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(field.getX() + field.getWidth() / 2.0) * scale, (field.getY() + field.getHeight() / 2.0) * scale};
        });
        TestInput input = context.getInput();
        input.setCursorPos(at[0], at[1]);
        context.waitTick();
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTick();
        input.pressKey(InputConstants.KEY_END);
        for (int i = 0; i < 12; i++) {
            input.pressKey(InputConstants.KEY_BACKSPACE);
        }
        input.typeChars(text);
        context.waitTick();
        List<String> values = context.computeOnClient(mc -> screen(mc).children().stream().filter(EditBox.class::isInstance)
            .map(w -> ((EditBox) w).getValue() + (((EditBox) w).isFocused() ? "*" : "")).toList());
        assertThat(values.size() == 2 && values.get(index).equals(text + "*"), "typed " + text + " in field " + index + ": " + values);
    }

    /** Clicks the widget whose text is exactly the translation of {@code key}. */
    private static void clickExact(ClientGameTestContext context, String key) {
        double[] at = context.computeOnClient(mc -> {
            AbstractWidget widget = exact(mc, key).orElseThrow(() -> new AssertionError("expected: a widget " + I18n.get(key) + " on "
                + VersionedScreens.current(mc).children().stream().filter(AbstractWidget.class::isInstance)
                .map(w -> ((AbstractWidget) w).getMessage().getString()).toList()));
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(widget.getX() + widget.getWidth() / 2.0) * scale, (widget.getY() + widget.getHeight() / 2.0) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static Optional<AbstractWidget> exact(Minecraft mc, String key) {
        String text = I18n.get(key);
        return VersionedScreens.current(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .filter(widget -> widget.visible && widget.getMessage().getString().equals(text)).findFirst();
    }

    private static void focusWithTab(ClientGameTestContext context, String key) {
        for (int i = 0; i < 60; i++) {
            context.getInput().pressKey(InputConstants.KEY_TAB);
            context.waitTick();
            if (context.computeOnClient(mc -> exact(mc, key).map(AbstractWidget::isFocused).orElse(false))) {
                return;
            }
        }
        throw new AssertionError("expected: " + key + " reachable with Tab");
    }

    @SuppressWarnings("unchecked")
    private static <T> CycleButton<T> cycleButton(Minecraft mc) {
        return (CycleButton<T>) screen(mc).children().stream().filter(CycleButton.class::isInstance).findFirst()
            .orElseThrow(() -> new AssertionError("expected: the tool's picker"));
    }

    private static void clickCycleButton(ClientGameTestContext context) {
        double[] at = context.computeOnClient(mc -> {
            CycleButton<?> button = cycleButton(mc);
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(button.getX() + button.getWidth() / 2.0) * scale, (button.getY() + button.getHeight() / 2.0) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTick();
    }

    /** Puts the mouse ({@code dx}, {@code dy}) GUI pixels from the centre of the screen, on a whole window pixel. */
    private static void moveCursor(ClientGameTestContext context, int dx, int dy) {
        double[] at = context.computeOnClient(mc -> {
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(mc.getWindow().getGuiScaledWidth() / 2.0 + dx) * scale, (mc.getWindow().getGuiScaledHeight() / 2.0 + dy) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTick();
    }

    private static void clickGui(ClientGameTestContext context, int dx, int dy) {
        moveCursor(context, dx, dy);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    // --- Pixels ---

    private static long count(BufferedImage image, Set<Integer> colours) {
        long n = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (colours.contains(image.getRGB(x, y) & 0xFFFFFF)) {
                    n++;
                }
            }
        }
        return n;
    }

    private static double share(BufferedImage image, Set<Integer> colours) {
        return (double) count(image, colours) / ((long) image.getWidth() * image.getHeight());
    }

    private static SeedMapScreen screen(Minecraft mc) {
        return (SeedMapScreen) VersionedScreens.current(mc);
    }

    private static BufferedImage read(Path path) {
        try {
            return ImageIO.read(path.toFile());
        } catch (IOException e) {
            throw new AssertionError("unreadable screenshot " + path, e);
        }
    }

    private static void assertThat(boolean condition, String expectation) {
        if (!condition) {
            throw new AssertionError("expected: " + expectation);
        }
    }
}
