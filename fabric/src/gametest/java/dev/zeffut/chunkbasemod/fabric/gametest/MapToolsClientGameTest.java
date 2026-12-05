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
import dev.zeffut.chunkbasemod.world.NearestBiome;
import dev.zeffut.chunkbasemod.world.NearestFeature;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.world.WorldModel;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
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
 * clears it then leaves the tool, and a click marks a point again; Biome (ticket 30): two biomes checked through the
 * filter typed with real keys, they keep their colour while the others are dimmed, kept when the map is opened again,
 * then "Find nearest", "Next" and "Pin it", and Shift + click toggling the biome under the mouse; Nearest finds the same
 * village as the World Model from the player, centres the map on it and draws its pulsing frame, then the nearest of
 * villages and pillager outposts, then an ancient city; Esc closes the open tool, then the screen. Screenshots {@code map_tools_*}; timings logged as {@code [ChunkBaseModTools]}.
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
        // A second biome of the view: the most common other one around the centre.
        Map<ResourceKey<Biome>, Integer> around = new HashMap<>();
        for (int dx = -160; dx <= 160; dx += 16) {
            for (int dz = -100; dz <= 100; dz += 16) {
                around.merge(model.biomeAt(1234 + dx, SeedMap.SAMPLE_Y, -5678 + dz), 1, Integer::sum);
            }
        }
        around.remove(target);
        ResourceKey<Biome> second = around.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
        Set<Integer> kept = Set.of(palette.argb(target.identifier().toString()) & 0xFFFFFF, palette.argb(second.identifier().toString()) & 0xFFFFFF);
        Set<Integer> others = context.computeOnClient(mc -> mc.level.registryAccess().lookupOrThrow(Registries.BIOME).listElementIds()
            .filter(key -> !key.equals(target) && !key.equals(second))
            .map(key -> palette.argb(key.identifier().toString()) & 0xFFFFFF).collect(Collectors.toSet()));
        others.removeAll(kept);
        moveCursor(context, 0, -100);
        context.waitTicks(5);
        BufferedImage before = SeedMapScreenClientGameTest.mapArea(context, read(context.takeScreenshot("map_tools_biome_before")));

        // The panel opens with the filter focused: typing goes there.
        clickExact(context, "chunkbasemod.tool.biome");
        assertThat(context.computeOnClient(mc -> screen(mc).pickerFilterFocused()), "the filter has the focus when the panel opens");
        int all = context.computeOnClient(mc -> screen(mc).pickerRows().size());
        assertThat(all > 40, "every Overworld biome listed: " + all);
        pickBiome(context, target);
        // Esc empties the filter, the panel stays open.
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> screen(mc).pickerRows().size()) == all && context.computeOnClient(mc -> exact(mc, "chunkbasemod.tool.biome.find").isPresent()),
            "Esc empties the filter and keeps the panel");
        clickWidget(context, mc -> screen(mc).children().stream().filter(EditBox.class::isInstance).map(AbstractWidget.class::cast).findFirst().orElseThrow());
        pickBiome(context, second);
        assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiomes()).equals(Set.of(target, second)), "two biomes highlighted");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        moveCursor(context, -200, -100);
        context.waitTicks(10);
        Path pickerShot = context.takeScreenshot("map_tools_biome_picker");
        LOGGER.info("[ChunkBaseModTools] Biome picker with {} and {} checked: {}", target.identifier(), second.identifier(), pickerShot.toAbsolutePath());

        // The panel closed, the highlight stays.
        clickExact(context, "chunkbasemod.tool.biome");
        moveCursor(context, 0, -100);
        context.waitTicks(10);
        Path shot = context.takeScreenshot("map_tools_biome");
        BufferedImage after = SeedMapScreenClientGameTest.mapArea(context, read(shot));
        double keptBefore = share(before, kept), keptAfter = share(after, kept);
        double othersBefore = share(before, others), othersAfter = share(after, others);
        LOGGER.info("[ChunkBaseModTools] Highlight {} + {}: their pixels {}% -> {}%, other biome colours {}% -> {}%: {}", target.identifier(),
            second.identifier(), Math.round(keptBefore * 1000) / 10.0, Math.round(keptAfter * 1000) / 10.0,
            Math.round(othersBefore * 1000) / 10.0, Math.round(othersAfter * 1000) / 10.0, shot.toAbsolutePath());
        assertThat(share(after, Set.of(palette.argb(second.identifier().toString()) & 0xFFFFFF)) > 0.01, "the second biome keeps its colour too");
        assertThat(keptAfter > 0.02 && keptAfter > keptBefore * 0.8, "the highlighted biomes keep their colour: " + keptBefore + " -> " + keptAfter);
        assertThat(othersBefore > 0.05 && othersAfter < othersBefore / 5, "the other biomes are dimmed: " + othersBefore + " -> " + othersAfter);

        // Closing and opening the map again keeps the highlighted biomes.
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitFor(mc -> VersionedScreens.current(mc) == null);
        context.getInput().pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
        context.waitForScreen(SeedMapScreen.class);
        context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 600);
        assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiomes()).equals(Set.of(target, second)), "kept when the map is opened again");

        findBiomes(context, model, Set.of(target, second));
        shiftClickToggles(context);

        // "None" unchecks everything: no highlight for the tests after this one.
        clickExact(context, "chunkbasemod.picker.none");
        assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiomes().isEmpty()), "None unchecks every biome");
        clickExact(context, "chunkbasemod.tool.biome");
    }

    /** Types part of the biome's name in the filter with real keys, then clicks its row. */
    private static void pickBiome(ClientGameTestContext context, ResourceKey<Biome> biome) {
        String name = I18n.get(biome.identifier().toLanguageKey("biome"));
        String typed = name.toLowerCase(Locale.ROOT).substring(0, Math.min(name.length(), 6));
        context.getInput().typeChars(typed);
        context.waitTicks(2);
        List<String> rows = context.computeOnClient(mc -> screen(mc).pickerRows());
        assertThat(rows.contains(biome.identifier().toString()) && rows.size() < 20, "the filter \"" + typed + "\" keeps " + biome.identifier() + ": " + rows);
        clickWidgetAt(context, mc -> screen(mc).biomeRow(biome));
        assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiomes().contains(biome)), "checked " + biome.identifier());
    }

    /** "Find nearest", then "Next", then "Pin it", with real clicks. */
    private static void findBiomes(ClientGameTestContext context, WorldModel model, Set<ResourceKey<Biome>> biomes) {
        clickExact(context, "chunkbasemod.tool.biome");
        BufferedImage before = read(context.takeScreenshot("map_tools_biome_find_before"));
        long start = System.nanoTime();
        clickExact(context, "chunkbasemod.tool.biome.find");
        context.waitFor(mc -> !screen(mc).searchingBiome() && screen(mc).nearestBiome().isPresent(), 2400);
        long millis = (System.nanoTime() - start) / 1_000_000;
        NearestBiome first = context.computeOnClient(mc -> screen(mc).nearestBiome().orElseThrow());
        NearestBiome.Spot spot = first.spot().orElseThrow(() -> new AssertionError("expected: one of " + biomes + " near the player"));
        assertThat(biomes.contains(model.biomeAt(spot.blockX(), SeedMap.SAMPLE_Y, spot.blockZ())), "the block found is in a highlighted biome: " + spot);
        assertShownBesidePanel(context, spot.blockX() + 0.5, spot.blockZ() + 0.5, "the block found");
        String line = I18n.get("chunkbasemod.tool.biome.found.player", I18n.get(spot.biome().identifier().toLanguageKey("biome")), spot.blockX(),
            spot.blockZ(), Math.round(first.distance()));
        assertThat(context.computeOnClient(mc -> screen(mc).statusLines()).contains(line), "status shows \"" + line + "\"");
        moveCursor(context, 60, -100);
        context.waitTicks(10);
        Path shot = context.takeScreenshot("map_tools_biome_find");
        long marker = count(read(shot), Set.of(PULSE)) - count(before, Set.of(PULSE));
        LOGGER.info("[ChunkBaseModTools] Nearest of {}: {} at {} blocks, in {} ms, {} marker pixels: {}", biomes, spot, Math.round(first.distance()),
            millis, marker, shot.toAbsolutePath());
        assertThat(marker > 30, "the block found is marked: " + marker);

        clickExact(context, "chunkbasemod.tool.biome.next");
        context.waitFor(mc -> !screen(mc).searchingBiome() && screen(mc).nearestBiome().isPresent()
            && !screen(mc).nearestBiome().get().spot().equals(first.spot()), 2400);
        NearestBiome next = context.computeOnClient(mc -> screen(mc).nearestBiome().orElseThrow());
        NearestBiome.Spot nextSpot = next.spot().orElseThrow(() -> new AssertionError("expected: another patch"));
        assertThat(next.distance() >= first.distance() && !first.excluding().contains(nextSpot.blockX(), nextSpot.blockZ()),
            "a patch further away, not the first one: " + nextSpot + " at " + next.distance());
        assertThat(biomes.contains(model.biomeAt(nextSpot.blockX(), SeedMap.SAMPLE_Y, nextSpot.blockZ())), "in a highlighted biome");
        String nextLine = I18n.get("chunkbasemod.tool.biome.next_found.player", I18n.get(nextSpot.biome().identifier().toLanguageKey("biome")), 2,
            nextSpot.blockX(), nextSpot.blockZ(), Math.round(next.distance()));
        assertThat(context.computeOnClient(mc -> screen(mc).statusLines()).contains(nextLine), "status shows \"" + nextLine + "\"");
        moveCursor(context, 60, -100);
        context.waitTicks(5);
        Path nextShot = context.takeScreenshot("map_tools_biome_next");
        LOGGER.info("[ChunkBaseModTools] Next patch: {} at {} blocks: {}", nextSpot, Math.round(next.distance()), nextShot.toAbsolutePath());

        // "Pin it" opens the dialog of a new Pin, named after the biome; Enter makes it (ticket 34).
        clickExact(context, "chunkbasemod.tool.biome.pin");
        String biomeName = I18n.get(nextSpot.biome().identifier().toLanguageKey("biome"));
        assertThat(context.computeOnClient(mc -> screen(mc).pinEditorOpen()
            && screen(mc).pinEditorField().map(EditBox::getValue).orElse("").equals(biomeName)), "the dialog opens named " + biomeName);
        context.getInput().pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> !screen(mc).pinEditorOpen()), "Enter closes the dialog");
        Pin pin = context.computeOnClient(mc -> SeedSession.pins().orElseThrow().all().stream()
            .filter(p -> p.x() == nextSpot.blockX() && p.z() == nextSpot.blockZ()).findFirst()
            .orElseThrow(() -> new AssertionError("expected: a Pin at " + nextSpot)));
        assertThat(pin.name().equals(I18n.get(nextSpot.biome().identifier().toLanguageKey("biome"))), "the Pin is named after the biome: " + pin.name());
        // The toast's Undo removes it (a real click).
        int[] undo = context.computeOnClient(mc -> screen(mc).toastActionBounds());
        assertThat(undo != null, "the toast offers Undo: " + context.computeOnClient(mc -> screen(mc).toastText()));
        clickWidgetAt(context, mc -> undo);
        assertThat(context.computeOnClient(mc -> SeedSession.pins().orElseThrow().get(pin.id()).isEmpty()), "Undo removes the Pin");
    }

    /** Shift + a real click on the map adds the biome under the mouse, a second one removes it; no point is marked. */
    private static void shiftClickToggles(ClientGameTestContext context) {
        int[] marked = context.computeOnClient(mc -> screen(mc).markedPoint());
        moveCursor(context, 40, -60);
        context.waitTicks(5);
        ResourceKey<Biome> under = context.computeOnClient(mc -> {
            double scale = mc.getWindow().getGuiScale();
            return screen(mc).biomeUnder(mc.mouseHandler.xpos() / scale, mc.mouseHandler.ypos() / scale)
                .orElseThrow(() -> new AssertionError("expected: a biome drawn under the mouse"));
        });
        Set<ResourceKey<Biome>> before = context.computeOnClient(mc -> screen(mc).highlightedBiomes());
        context.getInput().holdShift();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.getInput().releaseShift();
        context.waitTicks(2);
        Set<ResourceKey<Biome>> after = context.computeOnClient(mc -> screen(mc).highlightedBiomes());
        assertThat(after.contains(under) != before.contains(under) && after.size() == before.size() + (before.contains(under) ? -1 : 1),
            "Shift+click toggles " + under.identifier() + ": " + before + " -> " + after);
        context.getInput().holdShift();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.getInput().releaseShift();
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiomes()).equals(before), "a second Shift+click toggles it back");
        assertThat(java.util.Arrays.equals(marked, context.computeOnClient(mc -> screen(mc).markedPoint())), "Shift+click marks no point");
        LOGGER.info("[ChunkBaseModTools] Shift+click toggled {}", under.identifier());
    }

    private static void nearest(ClientGameTestContext context) {
        clickExact(context, "chunkbasemod.tool.nearest");
        assertThat(context.computeOnClient(mc -> screen(mc).nearestKinds()).equals(Set.of(FeatureKind.VILLAGE)), "villages checked by default");
        assertThat(context.computeOnClient(mc -> screen(mc).pickerFilterFocused()), "the filter has the focus");
        double[] player = context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getZ()});
        context.takeScreenshot("map_tools_nearest_before");
        long start = System.nanoTime();
        clickExact(context, "chunkbasemod.tool.nearest.find");
        context.waitFor(mc -> !screen(mc).searchingNearest() && screen(mc).nearestFeature().isPresent(), 2400);
        long uiMillis = (System.nanoTime() - start) / 1_000_000;
        NearestFeature found = context.computeOnClient(mc -> screen(mc).nearestFeature().orElseThrow());
        WorldModel model = WorldModel.create(SEED, Level.OVERWORLD);
        NearestFeature expected = model.nearestFeature(FeatureKind.VILLAGE, player[0], player[1], 10_000);
        assertThat(found.feature().isPresent() && found.feature().equals(expected.feature()),
            "the same village as the World Model: " + found.feature() + " vs " + expected.feature());
        Feature village = found.feature().get();
        assertShownBesidePanel(context, village.blockX() + 0.5, village.blockZ() + 0.5, "the village");
        String line = I18n.get("chunkbasemod.tool.nearest.found.player", I18n.get("chunkbasemod.feature.village"), village.blockX(), village.blockZ(),
            Math.round(found.distance()));
        List<String> status = context.computeOnClient(mc -> screen(mc).statusLines());
        assertThat(status.contains(line), "status shows \"" + line + "\": " + status);

        moveCursor(context, 60, -100);
        context.waitTicks(10);
        Path shot = context.takeScreenshot("map_tools_nearest");
        // The frame's pixels around the village (the biome found before is marked in the same yellow elsewhere).
        long pulse = countAround(context, read(shot), village.blockX() + 0.5, village.blockZ() + 0.5, Set.of(PULSE));
        LOGGER.info("[ChunkBaseModTools] Nearest village from the player ({}, {}): {}, {} blocks, found in {} ms (from the click, in game), {} frame pixels: {}",
            Math.round(player[0]), Math.round(player[1]), village, Math.round(found.distance()), uiMillis, pulse, shot.toAbsolutePath());
        assertThat(pulse > 30, "the found village is framed: " + pulse + " frame pixels");

        // "Pin it" (ticket 34, F10): the dialog of a new Pin on the village, named after it; Enter makes it.
        clickExact(context, "chunkbasemod.tool.nearest.pin");
        String villageName = I18n.get("chunkbasemod.feature.village");
        assertThat(context.computeOnClient(mc -> screen(mc).pinEditorOpen()
            && screen(mc).pinEditorField().map(EditBox::getValue).orElse("").equals(villageName)), "the dialog opens named " + villageName);
        Path pinShot = context.takeScreenshot("map_tools_nearest_pin_dialog");
        LOGGER.info("[ChunkBaseModTools] Nearest, Pin it: {}", pinShot.toAbsolutePath());
        context.getInput().pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(2);
        Pin villagePin = context.computeOnClient(mc -> SeedSession.pins().orElseThrow().all().stream()
            .filter(p -> p.x() == village.blockX() && p.z() == village.blockZ()).findFirst()
            .orElseThrow(() -> new AssertionError("expected: a Pin on " + village)));
        assertThat(villagePin.name().equals(villageName)
                && villagePin.feature().equals(Optional.of(new Pin.FeatureRef(village.kind().id(), village.blockX(), village.blockZ()))),
            "the Pin is the village's: " + villagePin);
        context.runOnClient(mc -> SeedSession.pins().orElseThrow().delete(villagePin.id()));

        // Several kinds: villages and the pillager outposts checked through the filter, the nearest of either.
        clickWidget(context, mc -> screen(mc).children().stream().filter(EditBox.class::isInstance).map(AbstractWidget.class::cast).findFirst().orElseThrow());
        context.getInput().typeChars("outpost");
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> screen(mc).pickerRows()).equals(List.of("chunkbasemod:pillager_outpost")), "the filter keeps the outposts");
        clickWidgetAt(context, mc -> screen(mc).featureKindRow(FeatureKind.PILLAGER_OUTPOST));
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        Set<FeatureKind> both = Set.of(FeatureKind.VILLAGE, FeatureKind.PILLAGER_OUTPOST);
        assertThat(context.computeOnClient(mc -> screen(mc).nearestKinds()).equals(both), "villages and outposts checked");
        moveCursor(context, -200, -100);
        context.waitTicks(5);
        Path pickerShot = context.takeScreenshot("map_tools_nearest_picker");
        LOGGER.info("[ChunkBaseModTools] Nearest picker: {}", pickerShot.toAbsolutePath());
        clickExact(context, "chunkbasemod.tool.nearest.find");
        context.waitFor(mc -> !screen(mc).searchingNearest() && screen(mc).nearestFeature().isPresent(), 2400);
        NearestFeature either = context.computeOnClient(mc -> screen(mc).nearestFeature().orElseThrow());
        NearestFeature outpost = model.nearestFeature(FeatureKind.PILLAGER_OUTPOST, player[0], player[1], 10_000);
        Optional<Feature> closer = outpost.feature().isPresent() && outpost.distance() < expected.distance() ? outpost.feature() : expected.feature();
        LOGGER.info("[ChunkBaseModTools] Nearest village or outpost: {} (village {} blocks, outpost {} blocks)", either.feature(),
            Math.round(expected.distance()), Math.round(outpost.distance()));
        assertThat(either.feature().equals(closer), "the closer of the nearest village and outpost: " + either.feature() + " vs " + closer);

        // Only ancient cities: None, then the filter.
        clickExact(context, "chunkbasemod.picker.none");
        clickWidget(context, mc -> screen(mc).children().stream().filter(EditBox.class::isInstance).map(AbstractWidget.class::cast).findFirst().orElseThrow());
        context.getInput().typeChars("ancient");
        context.waitTicks(2);
        clickWidgetAt(context, mc -> screen(mc).featureKindRow(FeatureKind.ANCIENT_CITY));
        assertThat(context.computeOnClient(mc -> screen(mc).nearestKinds()).equals(Set.of(FeatureKind.ANCIENT_CITY)), "only ancient cities checked");
        start = System.nanoTime();
        clickExact(context, "chunkbasemod.tool.nearest.find");
        context.waitFor(mc -> !screen(mc).searchingNearest() && screen(mc).nearestFeature().isPresent()
            && screen(mc).nearestFeature().get().feature().map(f -> f.kind() == FeatureKind.ANCIENT_CITY).orElse(true), 2400);
        NearestFeature city = context.computeOnClient(mc -> screen(mc).nearestFeature().orElseThrow());
        LOGGER.info("[ChunkBaseModTools] Nearest ancient city from the player: {}, {} blocks, found in {} ms (from the click, in game)",
            city.feature(), Math.round(city.distance()), (System.nanoTime() - start) / 1_000_000);
        assertThat(city.feature().isPresent() && city.feature().get().checked(), "an ancient city found");

        // Back to villages alone, for the tests after this one.
        clickExact(context, "chunkbasemod.picker.none");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        clickWidgetAt(context, mc -> screen(mc).featureKindRow(FeatureKind.VILLAGE));
        assertThat(context.computeOnClient(mc -> screen(mc).nearestKinds()).equals(Set.of(FeatureKind.VILLAGE)), "villages alone again");
    }

    /**
     * The block is drawn halfway down the map, in the middle of the area between the open tool's list (on the left)
     * and the Layer sidebar: the map moved there rather than leaving it under the list.
     */
    private static void assertShownBesidePanel(ClientGameTestContext context, double blockX, double blockZ, String what) {
        double[] at = context.computeOnClient(mc -> screen(mc).screenPosition(blockX, blockZ));
        int[] size = context.computeOnClient(mc -> new int[] {mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), screen(mc).sidebarLeft()});
        assertThat(Math.abs(at[1] - size[1] / 2.0) < 1 && at[0] > size[0] / 2.0 + 20 && at[0] < size[2] - 20,
            what + " shown beside the list, at " + at[0] + ", " + at[1] + " (screen " + size[0] + " x " + size[1] + ", sidebar at " + size[2] + ")");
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

    /** Clicks the widget whose text is exactly the translation of {@code key} (the leftmost if several). */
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
            .filter(widget -> widget.visible && widget.getMessage().getString().equals(text))
            // The leftmost: the tools' "None" before the Layer sidebar's.
            .min(java.util.Comparator.comparingInt(AbstractWidget::getX));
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

    /** Clicks the middle of the widget {@code widget} gives. */
    private static void clickWidget(ClientGameTestContext context, Function<Minecraft, AbstractWidget> widget) {
        clickWidgetAt(context, mc -> {
            AbstractWidget w = widget.apply(mc);
            return new int[] {w.getX(), w.getY(), w.getWidth(), w.getHeight()};
        });
    }

    /** Clicks the middle of the GUI rectangle {x, y, width, height} {@code bounds} gives (null: not on screen). */
    private static void clickWidgetAt(ClientGameTestContext context, Function<Minecraft, int[]> bounds) {
        double[] at = context.computeOnClient(mc -> {
            int[] b = bounds.apply(mc);
            if (b == null) {
                throw new AssertionError("expected: the row or widget on screen");
            }
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(b[0] + b[2] / 2.0) * scale, (b[1] + b[3] / 2.0) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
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

    /** Pixels of {@code colours} within 24 GUI pixels of the block's place on screen. */
    private static long countAround(ClientGameTestContext context, BufferedImage image, double blockX, double blockZ, Set<Integer> colours) {
        double[] at = context.computeOnClient(mc -> screen(mc).screenPosition(blockX, blockZ));
        double scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
        int half = (int) (24 * scale), cx = (int) (at[0] * scale), cy = (int) (at[1] * scale);
        int x0 = Math.max(0, cx - half), y0 = Math.max(0, cy - half);
        int x1 = Math.min(image.getWidth(), cx + half), y1 = Math.min(image.getHeight(), cy + half);
        return count(image.getSubimage(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0)), colours);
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
