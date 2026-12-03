package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.map.BiomePalette;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import dev.zeffut.chunkbasemod.world.WorldModel;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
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
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.Registries;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Ticket 08 in the real dev client, in a new normal world of a fixed seed, the player in the Overworld. The Seed Map
 * opens on the Overworld with its own Layers only; the dimension selector switches to the Nether (Nether biome
 * colours, fortress / bastion / ruined portal icons, every one checked, screenshot {@code seed_map_nether}), where a
 * click on the map marks a point whose Overworld counterpart (x 8) is shown in the status panel; then to the End,
 * centred on an end city of the seed (End biome colours, end city icons, screenshot {@code seed_map_end}), where a
 * marked point has no portal counterpart, so none is marked back in the Overworld.
 */
public class NetherEndClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(ui -> {
            ui.setWorldType(new WorldCreationUiState.WorldTypeEntry(
                ui.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
            ui.setSeed(Long.toString(SEED));
        }).create()) {
            context.waitTicks(20);
            TestInput input = context.getInput();
            input.pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
            context.waitForScreen(SeedMapScreen.class);
            context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 600);
            assertThat(context.computeOnClient(mc -> screen(mc).dimension()) == Level.OVERWORLD, "the map opens on the player's dimension");
            assertThat(context.computeOnClient(mc -> !hasWidget(mc, "chunkbasemod.layer.fortress") && hasWidget(mc, "chunkbasemod.layer.village")),
                "Overworld Layers only in the sidebar");

            nether(context);
            end(context);

            // Back to the Overworld from the End: no counterpart, so no marked point.
            SettingsClientGameTest.clickWidget(context, "chunkbasemod.dimension.overworld");
            context.waitFor(mc -> screen(mc).dimension() == Level.OVERWORLD && screen(mc).map().isReady(), 600);
            assertThat(context.computeOnClient(mc -> screen(mc).markedPoint() == null), "an End point has no Overworld counterpart");

            input.pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null);
        }
    }

    private static void nether(ClientGameTestContext context) {
        SettingsClientGameTest.clickWidget(context, "chunkbasemod.dimension.the_nether");
        context.waitFor(mc -> screen(mc).dimension() == Level.NETHER && screen(mc).map().isReady()
            && screen(mc).map().dimension() == Level.NETHER, 600);
        assertThat(context.computeOnClient(mc -> hasWidget(mc, "chunkbasemod.layer.fortress") && hasWidget(mc, "chunkbasemod.layer.bastion_remnant")
            && !hasWidget(mc, "chunkbasemod.layer.village") && !hasWidget(mc, "chunkbasemod.layer.slime_chunks")), "Nether Layers only in the sidebar");
        // Out a little, so a few fortresses and bastions are in view.
        TestInput input = context.getInput();
        input.setCursorPos(context.computeOnClient(mc -> mc.getWindow().getWidth() / 3.0), context.computeOnClient(mc -> mc.getWindow().getHeight() / 2.0));
        context.waitTick();
        input.scroll(-4);
        context.waitFor(mc -> view(mc) != null && view(mc).settled() && !view(mc).features().isEmpty(), 1200);
        Set<FeatureKind> kinds = context.computeOnClient(mc -> view(mc).features().stream().map(Feature::kind).collect(Collectors.toSet()));
        assertThat(Set.of(FeatureKind.FORTRESS, FeatureKind.BASTION_REMNANT, FeatureKind.NETHER_RUINED_PORTAL).containsAll(kinds)
            && kinds.contains(FeatureKind.FORTRESS) && kinds.contains(FeatureKind.BASTION_REMNANT), "Nether structures on the map: " + kinds);
        assertThat(context.computeOnClient(mc -> view(mc).features().stream().allMatch(Feature::checked)), "every Nether structure checked");

        input.setCursorPos(0, 0);
        context.waitTicks(30);
        Path shot = context.takeScreenshot("seed_map_nether");
        BufferedImage map = SeedMapScreenClientGameTest.mapArea(context, read(shot));
        double biomes = share(map, colours(BiomePalette.IN_GAME, "nether_wastes", "crimson_forest", "warped_forest", "soul_sand_valley", "basalt_deltas"));
        double icons = share(map, Set.of(0x4A1C22, 0x7A3036, 0x3A3540, 0x5A5462, 0xF0C030));
        LOGGER.info("[ChunkBaseModClientTest] Nether map: {}% Nether biome pixels, {}% fortress / bastion icon pixels, kinds {}: {}",
            Math.round(biomes * 100), Math.round(icons * 1000) / 10.0, kinds, shot.toAbsolutePath());
        assertThat(biomes > 0.6, "the Nether map is drawn in Nether biome colours: " + biomes);
        assertThat(icons > 0.0005, "fortress and bastion icons drawn: " + icons);

        // A click on the map marks a point; the status panel gives its Overworld counterpart.
        clickMapCentre(context);
        int[] point = context.computeOnClient(mc -> screen(mc).markedPoint());
        assertThat(point != null, "a click marks a point");
        String expected = I18n.get("screen.chunkbasemod.portal_link.overworld", point[0] * 8, point[1] * 8);
        List<String> status = context.computeOnClient(mc -> screen(mc).statusLines());
        LOGGER.info("[ChunkBaseModClientTest] Nether point {},{}: status {}", point[0], point[1], status);
        assertThat(status.contains(expected), "status shows \"" + expected + "\": " + status);
    }

    private static void end(ClientGameTestContext context) {
        SettingsClientGameTest.clickWidget(context, "chunkbasemod.dimension.the_end");
        context.waitFor(mc -> screen(mc).dimension() == Level.END && screen(mc).map().isReady() && screen(mc).map().dimension() == Level.END, 600);
        assertThat(context.computeOnClient(mc -> hasWidget(mc, "chunkbasemod.layer.end_city") && !hasWidget(mc, "chunkbasemod.layer.fortress")),
            "End Layers only in the sidebar");
        // Centre on an end city of the seed (out on the outer islands).
        WorldModel model = WorldModel.create(SEED, Level.END);
        Feature city = null;
        for (int rx = 2; rx < 10 && city == null; rx++) {
            List<Feature> found = model.features(FeatureKind.END_CITY, new FeatureRegion(rx, 0));
            city = found.isEmpty() ? null : found.getFirst();
        }
        assertThat(city != null, "an end city out east");
        Feature target = city;
        context.runOnClient(mc -> screen(mc).centreOn(target.blockX(), target.blockZ()));
        context.waitFor(mc -> view(mc) != null && view(mc).settled() && view(mc).features().stream().anyMatch(f -> f.kind() == FeatureKind.END_CITY), 1200);
        context.getInput().setCursorPos(0, 0);
        context.waitTicks(30);
        Path shot = context.takeScreenshot("seed_map_end");
        BufferedImage map = SeedMapScreenClientGameTest.mapArea(context, read(shot));
        double biomes = share(map, colours(BiomePalette.IN_GAME, "end_highlands", "end_midlands", "small_end_islands", "end_barrens", "the_end"));
        double icons = share(map, Set.of(0xA070A8, 0xD8B0DC));
        LOGGER.info("[ChunkBaseModClientTest] End map around the city at {},{}: {}% End biome pixels, {}% end city icon pixels: {}",
            target.blockX(), target.blockZ(), Math.round(biomes * 100), Math.round(icons * 1000) / 10.0, shot.toAbsolutePath());
        assertThat(biomes > 0.6, "the End map is drawn in End biome colours: " + biomes);
        assertThat(icons > 0.0002, "end city icons drawn: " + icons);

        clickMapCentre(context);
        assertThat(context.computeOnClient(mc -> screen(mc).markedPoint() != null), "a click marks a point in the End too");
        String overworld = I18n.get("chunkbasemod.dimension.overworld"), nether = I18n.get("chunkbasemod.dimension.the_nether");
        List<String> status = context.computeOnClient(mc -> screen(mc).statusLines());
        assertThat(status.stream().noneMatch(line -> line.startsWith(overworld + ":") || line.startsWith(nether + ":")),
            "no portal counterpart in the End: " + status);
    }

    private static void clickMapCentre(ClientGameTestContext context) {
        TestInput input = context.getInput();
        input.setCursorPos(context.computeOnClient(mc -> mc.getWindow().getWidth() / 3.0), context.computeOnClient(mc -> mc.getWindow().getHeight() / 2.0));
        context.waitTick();
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static Set<Integer> colours(BiomePalette palette, String... biomes) {
        Set<Integer> colours = new HashSet<>();
        for (String biome : biomes) {
            colours.add(palette.argb("minecraft:" + biome) & 0xFFFFFF);
        }
        return colours;
    }

    private static double share(BufferedImage image, Set<Integer> colours) {
        long hits = 0, total = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                total++;
                if (colours.contains(image.getRGB(x, y) & 0xFFFFFF)) {
                    hits++;
                }
            }
        }
        return (double) hits / total;
    }

    private static boolean hasWidget(Minecraft mc, String key) {
        String text = I18n.get(key);
        return VersionedScreens.current(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .anyMatch(widget -> widget.getMessage().getString().startsWith(text));
    }

    private static SeedMapScreen screen(Minecraft mc) {
        return (SeedMapScreen) VersionedScreens.current(mc);
    }

    private static SeedMap.@Nullable FeatureView view(Minecraft mc) {
        return VersionedScreens.current(mc) instanceof SeedMapScreen screen ? screen.featureView() : null;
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
