package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.SettingsStore;
import dev.zeffut.chunkbasemod.client.VersionedScreens;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.map.BiomePalette;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.slf4j.Logger;

import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.assertThat;

/**
 * Ticket 36, reported by the player ("when we close and reopen, our choices are not saved"): with real clicks and keys,
 * highlight biomes in the Overworld and the Nether, check Nearest kinds, show and hide Layers in the sidebar, fold it
 * and zoom; close the map and open it again: everything is as left (the map centred on the player). Then read the
 * settings file again as after a restart of the game: every choice is there, and so are the settings already kept
 * before (palette, hide Completed, status details). Screenshots: {@code map_choices_*}.
 */
public class MapChoicesClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(Constants.MOD_ID).resolve("chunkbasemod.properties");
    private static final double ZOOM_STEP = 0.8;

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withControlsHelpSeen(true)));
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            context.waitTicks(20);
            openMap(context);
            double defaultZoom = context.computeOnClient(mc -> screen(mc).blocksPerPixel());
            assertThat(near(defaultZoom, 2), "the map opens at the usual zoom in a new settings file: " + defaultZoom);

            // Overworld: two biomes highlighted, ancient cities instead of villages in Nearest.
            clickExact(context, "chunkbasemod.tool.biome");
            pickBiome(context, Biomes.PLAINS);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(2);
            pickBiome(context, Biomes.DESERT);
            clickExact(context, "chunkbasemod.tool.biome");
            clickExact(context, "chunkbasemod.tool.nearest");
            assertThat(context.computeOnClient(mc -> screen(mc).nearestKinds()).equals(Set.of(FeatureKind.VILLAGE)), "villages checked by default");
            pickKind(context, "ancient", FeatureKind.ANCIENT_CITY);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(2);
            pickKind(context, "village", FeatureKind.VILLAGE);
            clickExact(context, "chunkbasemod.tool.nearest");
            Set<FeatureKind> overworldKinds = Set.of(FeatureKind.ANCIENT_CITY);
            assertThat(context.computeOnClient(mc -> screen(mc).nearestKinds()).equals(overworldKinds), "only ancient cities checked");
            Set<ResourceKey<Biome>> overworldBiomes = Set.of(Biomes.PLAINS, Biomes.DESERT);

            // Nether: the biome under the mouse, with Shift + click; bastions besides the default kind.
            clickExact(context, "chunkbasemod.dimension.the_nether");
            context.waitFor(mc -> screen(mc).dimension().equals(Level.NETHER) && screen(mc).map() != null && screen(mc).map().isReady(), 1200);
            Set<FeatureKind> netherDefault = context.computeOnClient(mc -> screen(mc).nearestKinds());
            assertThat(netherDefault.size() == 1 && netherDefault.iterator().next().dimension().equals(Level.NETHER), "one Nether kind by default: " + netherDefault);
            ResourceKey<Biome> netherBiome = shiftClickBiome(context);
            Set<ResourceKey<Biome>> netherBiomes = Set.of(netherBiome);
            assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiomes()).equals(netherBiomes), "the Nether has its own highlight");
            clickExact(context, "chunkbasemod.tool.nearest");
            FeatureKind other = netherDefault.contains(FeatureKind.BASTION_REMNANT) ? FeatureKind.FORTRESS : FeatureKind.BASTION_REMNANT;
            pickKind(context, other == FeatureKind.BASTION_REMNANT ? "bastion" : "fortress", other);
            clickExact(context, "chunkbasemod.tool.nearest");
            Set<FeatureKind> netherKinds = Set.of(netherDefault.iterator().next(), other);
            assertThat(context.computeOnClient(mc -> screen(mc).nearestKinds()).equals(netherKinds), "Nether kinds checked: " + netherKinds);

            // Back in the Overworld: the sidebar hides the villages and shows the slime chunks, then folds away; + twice.
            clickExact(context, "chunkbasemod.dimension.overworld");
            context.waitFor(mc -> screen(mc).dimension().equals(Level.OVERWORLD));
            assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiomes()).equals(overworldBiomes), "the Overworld keeps its highlight");
            clickLayerRow(context, Layer.VILLAGE);
            clickLayerRow(context, Layer.SLIME_CHUNKS);
            assertThat(context.computeOnClient(mc -> !screen(mc).shows(Layer.VILLAGE) && screen(mc).shows(Layer.SLIME_CHUNKS)),
                "villages hidden, slime chunks shown");
            assertThat(context.computeOnClient(mc -> !SeedSession.settings().get().shownByDefault(Layer.VILLAGE)
                && SeedSession.settings().get().shownByDefault(Layer.SLIME_CHUNKS)), "the sidebar changed the Layers' defaults");
            clickLiteral(context, "»");
            assertThat(context.computeOnClient(mc -> screen(mc).layerRows().isEmpty() && screen(mc).sidebarLeft() == screen(mc).width),
                "the sidebar is folded");
            context.getInput().typeChar('+');
            context.getInput().typeChar('+');
            context.waitTicks(2);
            double zoom = context.computeOnClient(mc -> screen(mc).blocksPerPixel());
            assertThat(near(zoom, defaultZoom * ZOOM_STEP * ZOOM_STEP), "+ twice zooms in: " + zoom);
            context.takeScreenshot("map_choices_before_closing");

            // Closed and opened again: everything as left, centred on the player.
            SeedMapScreenClientGameTest.escapeToGame(context);
            openMap(context);
            context.takeScreenshot("map_choices_reopened");
            assertRestored(context, zoom, overworldBiomes, overworldKinds, netherBiomes, netherKinds);
            double[] centre = context.computeOnClient(mc -> screen(mc).centre());
            double[] player = context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getZ()});
            assertThat(Math.abs(centre[0] - player[0]) < 1 && Math.abs(centre[1] - player[1]) < 1, "the map opens centred on the player");

            // The settings already kept before ticket 36, changed as their controls do.
            context.runOnClient(mc -> SeedSession.settings().update(s -> s.withPalette(BiomePalette.CLASSIC).withHideCompleted(true)
                .withStatusExpanded(true)));
            SeedMapScreenClientGameTest.escapeToGame(context);

            // Restart: a fresh store reads every choice from the file written by the game.
            Settings expected = context.computeOnClient(mc -> SeedSession.settings().get());
            Settings afterRestart = new SettingsStore(FILE).get();
            LOGGER.info("[ChunkBaseModMapChoices] settings file after the choices:\n{}", read(FILE));
            assertThat(afterRestart.equals(expected), "settings read back after a restart: " + afterRestart + " vs " + expected);
            assertThat(near(afterRestart.zoom(), zoom), "zoom read back: " + afterRestart.zoom());
            assertThat(afterRestart.sidebarFolded(), "folded sidebar read back");
            assertThat(!afterRestart.shownByDefault(Layer.VILLAGE) && afterRestart.shownByDefault(Layer.SLIME_CHUNKS), "Layers read back");
            assertThat(afterRestart.highlightedBiomes(Level.OVERWORLD).equals(overworldBiomes)
                && afterRestart.highlightedBiomes(Level.NETHER).equals(netherBiomes), "highlighted biomes read back per dimension");
            assertThat(afterRestart.nearestKinds(Level.OVERWORLD).equals(overworldKinds)
                && afterRestart.nearestKinds(Level.NETHER).equals(netherKinds), "Nearest kinds read back per dimension");
            assertThat(afterRestart.palette() == BiomePalette.CLASSIC && afterRestart.hideCompleted() && afterRestart.statusExpanded(),
                "palette, hide Completed and status details read back");
        } finally {
            MapChoices.reset(context);
            context.runOnClient(mc -> SeedSession.settings().update(s -> s.withPalette(BiomePalette.IN_GAME).withHideCompleted(false)
                .withStatusExpanded(false)));
        }
    }

    private static void assertRestored(ClientGameTestContext context, double zoom, Set<ResourceKey<Biome>> overworldBiomes,
                                       Set<FeatureKind> overworldKinds, Set<ResourceKey<Biome>> netherBiomes, Set<FeatureKind> netherKinds) {
        assertThat(near(context.computeOnClient(mc -> screen(mc).blocksPerPixel()), zoom), "the map opens at the zoom it was left at");
        assertThat(context.computeOnClient(mc -> screen(mc).layerRows().isEmpty() && screen(mc).sidebarLeft() == screen(mc).width),
            "the sidebar is still folded");
        assertThat(context.computeOnClient(mc -> !screen(mc).shows(Layer.VILLAGE) && screen(mc).shows(Layer.SLIME_CHUNKS)), "the Layers as left");
        assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiomes()).equals(overworldBiomes), "the Overworld biomes still highlighted");
        assertThat(context.computeOnClient(mc -> screen(mc).nearestKinds()).equals(overworldKinds), "the Overworld kinds still checked");
        clickExact(context, "chunkbasemod.dimension.the_nether");
        context.waitFor(mc -> screen(mc).dimension().equals(Level.NETHER) && screen(mc).map() != null && screen(mc).map().isReady(), 1200);
        assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiomes()).equals(netherBiomes), "the Nether biome still highlighted");
        assertThat(context.computeOnClient(mc -> screen(mc).nearestKinds()).equals(netherKinds), "the Nether kinds still checked");
        clickExact(context, "chunkbasemod.dimension.overworld");
        context.waitFor(mc -> screen(mc).dimension().equals(Level.OVERWORLD));
    }

    private static void openMap(ClientGameTestContext context) {
        context.getInput().pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
        context.waitForScreen(SeedMapScreen.class);
        context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 1200);
        context.waitTicks(5);
    }

    /** Types the start of the biome's name in the open Biome tool's filter, then clicks its row. */
    private static void pickBiome(ClientGameTestContext context, ResourceKey<Biome> biome) {
        String name = I18n.get(biome.identifier().toLanguageKey("biome"));
        String typed = name.toLowerCase(Locale.ROOT).substring(0, Math.min(name.length(), 6));
        clickFilter(context);
        context.getInput().typeChars(typed);
        context.waitTicks(5);
        java.util.List<String> rows = context.computeOnClient(mc -> screen(mc).pickerRows());
        assertThat(rows.contains(biome.identifier().toString()), "the filter \"" + typed + "\" (focused: "
            + context.computeOnClient(mc -> screen(mc).pickerFilterFocused()) + ") keeps " + biome.identifier() + ": " + rows);
        LOGGER.info("[ChunkBaseModMapChoices] filter {} keeps {}", typed, rows);
        context.takeScreenshot("map_choices_pick_" + biome.identifier().getPath());
        clickAt(context, mc -> screen(mc).biomeRow(biome));
        assertThat(context.computeOnClient(mc -> screen(mc).highlightedBiomes().contains(biome)), "checked " + biome.identifier());
    }

    /** Types {@code filter} in the open Nearest tool's filter, then clicks the row of {@code kind}. */
    private static void pickKind(ClientGameTestContext context, String filter, FeatureKind kind) {
        clickFilter(context);
        context.getInput().typeChars(filter);
        context.waitTicks(2);
        clickAt(context, mc -> screen(mc).featureKindRow(kind));
    }

    /** Clicks the open tool's filter field: typing goes there (after Esc emptied it, the focus may be elsewhere). */
    private static void clickFilter(ClientGameTestContext context) {
        clickWidget(context, mc -> VersionedScreens.current(mc).children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
            .map(AbstractWidget.class::cast).findFirst());
    }

    /** Shift + click in the middle of the map: highlights the biome drawn there, returned. */
    private static ResourceKey<Biome> shiftClickBiome(ClientGameTestContext context) {
        double[] at = context.computeOnClient(mc -> {
            double scale = mc.getWindow().getGuiScale();
            return new double[] {Math.round(mc.getWindow().getGuiScaledWidth() / 2.0 - 40) * scale, Math.round(mc.getWindow().getGuiScaledHeight() / 2.0 - 40) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitFor(mc -> {
            double scale = mc.getWindow().getGuiScale();
            return screen(mc).biomeUnder(mc.mouseHandler.xpos() / scale, mc.mouseHandler.ypos() / scale).isPresent();
        }, 1200);
        ResourceKey<Biome> under = context.computeOnClient(mc -> {
            double scale = mc.getWindow().getGuiScale();
            return screen(mc).biomeUnder(mc.mouseHandler.xpos() / scale, mc.mouseHandler.ypos() / scale).orElseThrow();
        });
        context.getInput().holdShift();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.getInput().releaseShift();
        context.waitTicks(2);
        return under;
    }

    private static void clickLayerRow(ClientGameTestContext context, Layer layer) {
        clickAt(context, mc -> screen(mc).layerRows().stream().filter(row -> row.layer() == layer && row.visible())
            .map(row -> new int[] {row.x(), row.y(), row.width(), row.height()}).findFirst().orElse(null));
    }

    /** Clicks the widget whose text is exactly the translation of {@code key} (the leftmost if several). */
    private static void clickExact(ClientGameTestContext context, String key) {
        clickWidget(context, mc -> widget(mc, I18n.get(key)));
    }

    private static void clickLiteral(ClientGameTestContext context, String text) {
        clickWidget(context, mc -> widget(mc, text));
    }

    private static void clickWidget(ClientGameTestContext context, Function<Minecraft, Optional<AbstractWidget>> widget) {
        clickAt(context, mc -> widget.apply(mc).map(w -> new int[] {w.getX(), w.getY(), w.getWidth(), w.getHeight()}).orElse(null));
    }

    private static Optional<AbstractWidget> widget(Minecraft mc, String text) {
        return VersionedScreens.current(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .filter(widget -> widget.visible && widget.getMessage().getString().equals(text))
            .min(java.util.Comparator.comparingInt(AbstractWidget::getX));
    }

    /** Clicks the middle of the GUI rectangle {x, y, width, height} {@code bounds} gives (null: not on screen). */
    private static void clickAt(ClientGameTestContext context, Function<Minecraft, int[]> bounds) {
        double[] at = context.computeOnClient(mc -> {
            int[] b = bounds.apply(mc);
            if (b == null) {
                throw new AssertionError("expected: the row or widget on screen, got "
                    + VersionedScreens.current(mc).children().stream().filter(AbstractWidget.class::isInstance)
                    .map(w -> ((AbstractWidget) w).getMessage().getString()).toList());
            }
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(b[0] + b[2] / 2.0) * scale, (b[1] + b[3] / 2.0) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-9 * Math.max(1, Math.abs(b));
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new AssertionError("expected: a readable settings file " + file, e);
        }
    }

    private static SeedMapScreen screen(Minecraft mc) {
        if (VersionedScreens.current(mc) instanceof SeedMapScreen screen) {
            return screen;
        }
        throw new AssertionError("expected: the Seed Map screen, got " + VersionedScreens.current(mc));
    }
}
