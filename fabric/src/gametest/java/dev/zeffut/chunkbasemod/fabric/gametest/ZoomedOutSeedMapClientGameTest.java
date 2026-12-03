package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.registries.Registries;
import org.slf4j.Logger;

/**
 * Ticket 26: a large window at GUI scale 2, the Seed Map zoomed out to where Feature icons are still drawn (just
 * under 32 blocks per GUI pixel). The view then holds several hundred tiles, more than the Tile Cache's base
 * capacity; once filled, the map must stay filled, frame after frame, instead of tiles turning into the dark
 * background and coming back. Counts the dark (background or pending tile) pixels of consecutive screenshots.
 */
public class ZoomedOutSeedMapClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** The bug report's map: about 1030 x 890 GUI pixels at GUI scale 2. */
    private static final int WINDOW_WIDTH = 2060, WINDOW_HEIGHT = 1780;
    /** {@code SeedMapScreen.BACKGROUND} and {@code PENDING_TILE}, without alpha. */
    private static final Set<Integer> DARK = Set.of(0x101418, 0x1C2228);
    /** Share of biome pixels once the map is filled (status panel, icons and sidebar edge aside). */
    private static final double MIN_MAP_COVERAGE = 0.7;
    /** Share of dark pixels tolerated in a filled frame (a few icon outlines happen to be that dark). */
    private static final double MAX_DARK_SHARE = 0.005;

    @Override
    public void runTest(ClientGameTestContext context) {
        int[] window = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            TestInput input = context.getInput();
            input.resizeWindow(WINDOW_WIDTH, WINDOW_HEIGHT);
            context.runOnClient(mc -> {
                mc.options.guiScale().set(2);
                mc.resizeGui();
            });
            context.waitTicks(20);
            Set<Integer> biomeColours = context.computeOnClient(mc -> mc.level.registryAccess().lookupOrThrow(Registries.BIOME)
                .listElementIds().map(key -> SeedSession.settings().get().palette().argb(key.identifier().toString()) & 0xFFFFFF).collect(Collectors.toSet()));

            input.pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
            context.waitForScreen(SeedMapScreen.class);
            // The map opens at 2 blocks per GUI pixel; each notch zooms out by 1.25: 2 x 1.25^12 = 29.1.
            input.setCursorPos(WINDOW_WIDTH / 2.0, WINDOW_HEIGHT / 2.0);
            input.scroll(-12);
            context.waitTick();
            double blocksPerPixel = context.computeOnClient(mc -> {
                SeedMapScreen screen = (SeedMapScreen) VersionedScreens.current(mc);
                return 10_000 / (screen.screenPosition(10_000, 0)[0] - screen.screenPosition(0, 0)[0]);
            });
            int guiWidth = context.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
            int guiHeight = context.computeOnClient(mc -> mc.getWindow().getGuiScaledHeight());
            LOGGER.info("[ChunkBaseModClientTest] zoomed out: {} blocks per GUI pixel, {} x {} GUI pixels", blocksPerPixel, guiWidth, guiHeight);
            assertThat(blocksPerPixel > 16 && blocksPerPixel <= 32, "zoomed out to where Feature icons are still drawn: " + blocksPerPixel);

            // Filled: biome colours cover the map and no tile is left dark (background or pending).
            int filledAfter = -1;
            double coverage = 0, dark = 1;
            for (int attempt = 0; attempt < 60 && filledAfter < 0; attempt++) {
                context.waitTicks(10);
                BufferedImage image = mapArea(context, read(context.takeScreenshot("zoomed_out_filling")));
                coverage = share(image, biomeColours);
                dark = share(image, DARK);
                if (coverage >= MIN_MAP_COVERAGE && dark <= MAX_DARK_SHARE) {
                    filledAfter = (attempt + 1) * 10;
                }
            }
            LOGGER.info("[ChunkBaseModClientTest] zoomed out: {}% biome pixels, {}% dark, filled after {} ticks", Math.round(coverage * 100),
                String.format("%.3f", dark * 100), filledAfter);
            assertThat(filledAfter >= 0, "the zoomed-out map filled the screen (biome pixels " + Math.round(coverage * 100) + "%, dark "
                + String.format("%.3f", dark * 100) + "%)");

            double worstDark = 0;
            for (int frame = 0; frame < 10; frame++) {
                context.waitTicks(3);
                BufferedImage image = mapArea(context, read(context.takeScreenshot("zoomed_out_frame_" + frame)));
                double frameDark = share(image, DARK);
                worstDark = Math.max(worstDark, frameDark);
                LOGGER.info("[ChunkBaseModClientTest] zoomed out frame {}: {}% dark pixels", frame, String.format("%.3f", frameDark * 100));
            }
            assertThat(worstDark <= MAX_DARK_SHARE, "once filled, no tile turns dark again: worst frame " + worstDark * 100 + "% dark");
            context.takeScreenshot("zoomed_out_settled");

            context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null);
        } finally {
            context.restoreDefaultGameOptions();
            context.getInput().resizeWindow(window[0], window[1]);
        }
    }

    private static BufferedImage mapArea(ClientGameTestContext context, BufferedImage image) {
        return SeedMapScreenClientGameTest.mapArea(context, image);
    }

    private static double share(BufferedImage image, Set<Integer> colours) {
        long hits = 0, total = 0;
        for (int y = 0; y < image.getHeight(); y += 2) {
            for (int x = 0; x < image.getWidth(); x += 2) {
                total++;
                if (colours.contains(image.getRGB(x, y) & 0xFFFFFF)) {
                    hits++;
                }
            }
        }
        return (double) hits / total;
    }

    private static BufferedImage read(Path path) {
        try {
            return ImageIO.read(path.toFile());
        } catch (IOException e) {
            throw new AssertionError("cannot read screenshot " + path, e);
        }
    }

    private static void assertThat(boolean condition, String expectation) {
        if (!condition) {
            throw new AssertionError("expected: " + expectation);
        }
    }
}
