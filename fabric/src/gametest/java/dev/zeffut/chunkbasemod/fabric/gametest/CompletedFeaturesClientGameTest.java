package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.NearestFeature;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;

/**
 * Ticket 13 in the real dev client, in a new normal world of a fixed seed: a real Shift + right-click on a checked
 * village's icon marks it Completed (no Pin is made), it is then drawn dimmed with its green tick; the setting "hide
 * completed structures", clicked in the Settings tab, leaves it off the map and makes Nearest find another village.
 * The world is closed and opened again: the mark is still there and drawn; the Nearest panel's button then unmarks it.
 * Screenshots {@code completed_*}.
 */
public class CompletedFeaturesClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    /** The village nearest to the spawn of this seed (MapToolsClientGameTest finds it there). */
    private static final int VILLAGE_X = -268, VILLAGE_Z = 349;
    private static final int BADGE = SeedMapScreen.COMPLETED_BADGE & 0xFFFFFF;

    @Override
    public void runTest(ClientGameTestContext context) {
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withHideCompleted(false)));
        TestWorldSave save;
        Feature village;
        try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(ui -> {
            ui.setWorldType(new WorldCreationUiState.WorldTypeEntry(
                ui.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
            ui.setSeed(Long.toString(SEED));
        }).create()) {
            save = world.getWorldSave();
            context.waitTicks(20);
            openMap(context);
            village = showVillage(context);
            assertThat(!completed(context, village), "a new world has no Completed Feature");
            moveCursor(context, 0, -100);
            context.waitTicks(3);
            long before = count(read(context.takeScreenshot("completed_before")), BADGE);

            // A real Shift + right-click on the village's icon: Completed, and no Pin.
            double[] at = context.computeOnClient(mc -> screen(mc).screenPosition(village.blockX() + 0.5, village.blockZ() + 0.5));
            setCursorGui(context, at[0], at[1]);
            context.getInput().holdShift();
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            context.getInput().releaseShift();
            context.waitTicks(2);
            assertThat(completed(context, village), "marked Completed by Shift + right-click: " + village);
            assertThat(context.computeOnClient(mc -> SeedSession.pins().orElseThrow().all().isEmpty()), "no Pin made by the Shift + right-click");

            // Drawn dimmed with its green tick.
            moveCursor(context, 0, -100);
            context.waitTicks(3);
            assertThat(context.computeOnClient(mc -> screen(mc).drawnCompletedFeatures()).contains(village), "drawn as Completed");
            Path shot = context.takeScreenshot("completed_dimmed");
            long badge = count(read(shot), BADGE);
            LOGGER.info("[ChunkBaseModCompleted] {} marked Completed: {} badge pixels (before: {}): {}", village, badge, before, shot.toAbsolutePath());
            assertThat(badge >= before + 20, "its green tick is drawn: " + badge + " pixels, " + before + " before");

            // The setting, clicked in the Settings tab, hides it.
            clickStartingWith(context, I18n.get("screen.chunkbasemod.tab.settings"));
            clickStartingWith(context, I18n.get("chunkbasemod.settings.hide_completed"));
            assertThat(context.computeOnClient(mc -> SeedSession.settings().get().hideCompleted()), "the setting is on");
            clickStartingWith(context, I18n.get("screen.chunkbasemod.tab.map"));
            moveCursor(context, 0, -100);
            context.waitTicks(3);
            List<Feature> drawn = context.computeOnClient(mc -> screen(mc).drawnFeatures());
            assertThat(!drawn.contains(village) && !drawn.isEmpty(), "the Completed village is no longer drawn, the others are: " + drawn);
            shot = context.takeScreenshot("completed_hidden");
            badge = count(read(shot), BADGE);
            LOGGER.info("[ChunkBaseModCompleted] Hidden: {} badge pixels: {}", badge, shot.toAbsolutePath());
            assertThat(badge <= before, "no green tick once hidden: " + badge);

            // Nearest skips it while hidden.
            NearestFeature nearest = findNearestVillage(context);
            Feature other = nearest.feature().orElseThrow(() -> new AssertionError("expected: another village"));
            LOGGER.info("[ChunkBaseModCompleted] Nearest village while the Completed one is hidden: {} at {} blocks", other, Math.round(nearest.distance()));
            assertThat(other.kind() == FeatureKind.VILLAGE && !sameFeature(other, village), "Nearest skips the hidden Completed village: " + other);

            // Shown again (dimmed) for the rest of the test.
            context.runOnClient(mc -> SeedSession.settings().update(s -> s.withHideCompleted(false)));
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null);
        }

        // Reconnect: the world closed and opened again.
        try (TestSingleplayerContext world = save.open()) {
            context.waitTicks(20);
            assertThat(completed(context, village), "the mark survives the reload");
            openMap(context);
            showVillage(context);
            moveCursor(context, 0, -100);
            context.waitTicks(3);
            assertThat(context.computeOnClient(mc -> screen(mc).drawnCompletedFeatures()).contains(village), "drawn as Completed after the reload");
            Path shot = context.takeScreenshot("completed_after_reload");
            long badge = count(read(shot), BADGE);
            LOGGER.info("[ChunkBaseModCompleted] After the reload: {} badge pixels: {}", badge, shot.toAbsolutePath());
            assertThat(badge >= 20, "its green tick: " + badge);

            // The Nearest panel finds it (not hidden now) and its button unmarks it.
            NearestFeature nearest = findNearestVillage(context);
            assertThat(nearest.feature().filter(f -> sameFeature(f, village)).isPresent(), "Nearest finds the Completed village when shown: " + nearest);
            clickStartingWith(context, I18n.get("chunkbasemod.tool.nearest.unmark"));
            assertThat(!completed(context, village), "unmarked from the Nearest panel");
            assertThat(context.computeOnClient(mc -> visibleLabels(mc)).contains(I18n.get("chunkbasemod.tool.nearest.mark")),
                "the button now offers to mark it again");
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null);
        }
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.with(Settings.HIDE_COMPLETED, false)));
    }

    private static void openMap(ClientGameTestContext context) {
        context.getInput().pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
        context.waitForScreen(SeedMapScreen.class);
        context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 600);
    }

    /** Centres the map on the village near the spawn, waits for its exact check, and gives it. */
    private static Feature showVillage(ClientGameTestContext context) {
        context.runOnClient(mc -> screen(mc).centreOn(VILLAGE_X + 0.5, VILLAGE_Z + 0.5));
        context.waitTicks(2);
        context.waitFor(mc -> screen(mc).featureView() != null && screen(mc).featureView().unchecked() == 0
            && screen(mc).featureView().waiting() == 0, 1200);
        return context.computeOnClient(mc -> screen(mc).featureView().features().stream()
            .filter(f -> f.checked() && f.kind() == FeatureKind.VILLAGE)
            .min(Comparator.comparingDouble(f -> Math.hypot(f.blockX() - VILLAGE_X, f.blockZ() - VILLAGE_Z)))
            .filter(f -> Math.hypot(f.blockX() - VILLAGE_X, f.blockZ() - VILLAGE_Z) < 60)
            .orElseThrow(() -> new AssertionError("expected: the village at " + VILLAGE_X + ", " + VILLAGE_Z)));
    }

    /** Opens the Nearest tool (villages, its first kind, checked alone by default) and clicks Find, then waits for the result. */
    private static NearestFeature findNearestVillage(ClientGameTestContext context) {
        if (!context.computeOnClient(mc -> visibleLabels(mc)).contains(I18n.get("chunkbasemod.tool.nearest.find"))) {
            clickStartingWith(context, I18n.get("chunkbasemod.tool.nearest"));
        }
        assertThat(context.computeOnClient(mc -> screen(mc).nearestKinds()).equals(java.util.Set.of(FeatureKind.VILLAGE)),
            "the Nearest panel has villages checked, alone");
        clickStartingWith(context, I18n.get("chunkbasemod.tool.nearest.find"));
        context.waitFor(mc -> !screen(mc).searchingNearest() && screen(mc).nearestFeature().isPresent(), 1200);
        context.waitTicks(2);
        return context.computeOnClient(mc -> screen(mc).nearestFeature().orElseThrow());
    }

    private static boolean sameFeature(Feature a, Feature b) {
        return a.kind() == b.kind() && a.chunkX() == b.chunkX() && a.chunkZ() == b.chunkZ();
    }

    private static boolean completed(ClientGameTestContext context, Feature feature) {
        return context.computeOnClient(mc -> SeedSession.completed().orElseThrow().isCompleted(feature));
    }

    private static List<String> visibleLabels(Minecraft mc) {
        return screen(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .filter(widget -> widget.visible).map(widget -> widget.getMessage().getString()).toList();
    }

    /** Clicks the first visible, active widget whose text starts with {@code text}. */
    private static void clickStartingWith(ClientGameTestContext context, String text) {
        double[] at = context.computeOnClient(mc -> {
            Optional<AbstractWidget> widget = screen(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                .filter(w -> w.visible && w.active && w.getMessage().getString().startsWith(text)).findFirst();
            AbstractWidget found = widget.orElseThrow(() -> new AssertionError("expected: a widget \"" + text + "\" on " + visibleLabels(mc)));
            return new double[] {found.getX() + found.getWidth() / 2.0, found.getY() + found.getHeight() / 2.0};
        });
        setCursorGui(context, at[0], at[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    /** Puts the mouse on GUI pixel ({@code x}, {@code y}). */
    private static void setCursorGui(ClientGameTestContext context, double x, double y) {
        double scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
        context.getInput().setCursorPos(x * scale, y * scale);
        context.waitTick();
    }

    /** Puts the mouse ({@code dx}, {@code dy}) GUI pixels from the centre of the screen. */
    private static void moveCursor(ClientGameTestContext context, int dx, int dy) {
        double[] centre = context.computeOnClient(mc -> new double[] {mc.getWindow().getGuiScaledWidth() / 2.0, mc.getWindow().getGuiScaledHeight() / 2.0});
        setCursorGui(context, centre[0] + dx, centre[1] + dy);
    }

    private static long count(BufferedImage image, int rgb) {
        long n = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) & 0xFFFFFF) == rgb) {
                    n++;
                }
            }
        }
        return n;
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
