package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;

/**
 * Ticket 21 in the real dev client, in a new singleplayer normal world of a fixed seed: the player (spectator) is
 * teleported next to a structure the integrated server really started (the nearest lifting structure, as in
 * {@link CrackClientGameTest}), its chunks load, the structure finders recognise it and its Feature becomes Observed;
 * the Seed Map then draws it with the blue eye badge while the Features around stay Predicted. The world is closed and
 * opened again: the Observation is still there. Screenshot {@code observed_feature}.
 */
public class ObservedFeaturesClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    private static final int BADGE = SeedMapScreen.OBSERVED_BADGE & 0xFFFFFF;
    private static final Map<StructureObservation.Kind, FeatureKind> KINDS = Map.of(
        StructureObservation.Kind.DESERT_PYRAMID, FeatureKind.DESERT_PYRAMID,
        StructureObservation.Kind.JUNGLE_PYRAMID, FeatureKind.JUNGLE_TEMPLE,
        StructureObservation.Kind.SWAMP_HUT, FeatureKind.SWAMP_HUT,
        StructureObservation.Kind.IGLOO, FeatureKind.IGLOO,
        StructureObservation.Kind.SHIPWRECK, FeatureKind.SHIPWRECK);

    @Override
    public void runTest(ClientGameTestContext context) {
        TestWorldSave save;
        Feature target;
        // Consistent settings leave structures out of the world: the finders need real ones.
        try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(ui -> {
            ui.setGenerateStructures(true);
            ui.setWorldType(new WorldCreationUiState.WorldTypeEntry(
                ui.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
            ui.setSeed(Long.toString(SEED));
        }).create()) {
            save = world.getWorldSave();
            context.waitTicks(20);
            CrackClientGameTest.Target structure = world.getServer().computeOnServer(CrackClientGameTest::liftingStarts).getFirst();
            FeatureKind kind = KINDS.get(structure.observation().kind());
            target = new Feature(kind, Identifier.withDefaultNamespace(kind.id()), structure.observation().chunkX(),
                structure.observation().chunkZ(), structure.x(), structure.z(), true);
            assertThat(!observed(context, target), "a new world has no Observed Feature: " + target);

            // The player goes there: the chunks load and the finders recognise the structure.
            long started = System.nanoTime();
            world.getServer().runCommand("gamemode spectator @a");
            world.getServer().runCommand("tp @a " + structure.x() + " " + structure.y() + " " + structure.z());
            VersionedClientTests.chunks(world).waitForChunksDownload();
            try {
                context.waitFor(mc -> observed(target), 20 * 60);
            } catch (AssertionError | RuntimeException e) {
                throw new AssertionError("structure not observed: " + structure + ", chunks scanned " + SeedSession.structures().chunksScanned(), e);
            }
            LOGGER.info("[ChunkBaseModObserved] {} observed {} s after the teleport", structure.observation(), CrackClientGameTest.seconds(started));

            // The Seed Map draws it Observed, with its eye badge; the other Features stay Predicted.
            openMap(context);
            context.runOnClient(mc -> screen(mc).setShown(Layer.of(kind), true));
            context.runOnClient(mc -> screen(mc).centreOn(structure.x() + 0.5, structure.z() + 0.5));
            context.waitTicks(2);
            context.waitFor(mc -> screen(mc).featureView() != null && screen(mc).featureView().unchecked() == 0
                && screen(mc).featureView().waiting() == 0, 1200);
            moveCursor(context, 0, -100);
            context.waitTicks(3);
            List<Feature> drawn = context.computeOnClient(mc -> screen(mc).drawnFeatures());
            List<Feature> drawnObserved = context.computeOnClient(mc -> screen(mc).drawnObservedFeatures());
            assertThat(drawnObserved.stream().anyMatch(f -> same(f, target)), "drawn as Observed: " + target + ", Observed drawn " + drawnObserved);
            assertThat(drawn.size() > drawnObserved.size(), "the other Features stay Predicted: " + drawn.size() + " drawn, "
                + drawnObserved.size() + " Observed");
            Path shot = context.takeScreenshot("observed_feature");
            long badge = count(read(shot), BADGE);
            LOGGER.info("[ChunkBaseModObserved] {} drawn Observed, {} of {} drawn Features Observed, {} badge pixels: {}", target,
                drawnObserved.size(), drawn.size(), badge, shot.toAbsolutePath());
            assertThat(badge >= 20, "its eye badge is drawn: " + badge + " pixels");
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null);
        }

        // The world closed and opened again: the Observation was saved in the Seed Profile.
        try (TestSingleplayerContext world = save.open()) {
            context.waitTicks(20);
            assertThat(observed(context, target), "the Observation survives the reload: " + target);
        }
    }

    private static boolean same(Feature a, Feature b) {
        return a.kind() == b.kind() && a.chunkX() == b.chunkX() && a.chunkZ() == b.chunkZ();
    }

    private static boolean observed(Feature feature) {
        return SeedSession.observed().map(o -> o.isObserved(feature)).orElse(false);
    }

    private static boolean observed(ClientGameTestContext context, Feature feature) {
        return context.computeOnClient(mc -> observed(feature));
    }

    private static void openMap(ClientGameTestContext context) {
        context.getInput().pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
        context.waitForScreen(SeedMapScreen.class);
        context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 600);
    }

    /** Puts the mouse ({@code dx}, {@code dy}) GUI pixels from the centre of the screen. */
    private static void moveCursor(ClientGameTestContext context, int dx, int dy) {
        double[] at = context.computeOnClient(mc -> new double[] {
            (mc.getWindow().getGuiScaledWidth() / 2.0 + dx) * mc.getWindow().getGuiScale(),
            (mc.getWindow().getGuiScaledHeight() / 2.0 + dy) * mc.getWindow().getGuiScale()});
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTick();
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
