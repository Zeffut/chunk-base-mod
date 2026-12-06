package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.map.FeatureBudget;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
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
        MapChoices.reset(context);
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
            structuresCoverTheView(context);
            context.takeScreenshot("zoomed_out_settled");

            SeedMapScreenClientGameTest.escapeToGame(context);
        } finally {
            context.restoreDefaultGameOptions();
            context.getInput().resizeWindow(window[0], window[1]);
        }
    }

    /**
     * Ticket 35 (review item F5): the structures drawn cover the whole view, not a disc around its centre. Waits for
     * every estimate of the view, then measures the share of an 8 x 8 grid over the map area (left of the sidebar)
     * holding at least one icon, against the same measure for the Features of the 1 024 regions nearest the centre
     * (what the view asked for before), the share of the view the asked regions cover, the time the Features take per
     * frame and the memory in use.
     */
    private static void structuresCoverTheView(ClientGameTestContext context) {
        long start = System.nanoTime();
        int waiting = -1;
        for (int attempt = 0; attempt < 240; attempt++) {
            context.waitTicks(5);
            waiting = context.computeOnClient(mc -> {
                SeedMap.FeatureView view = screen(mc).featureView();
                return view == null ? -1 : view.waiting();
            });
            if (waiting == 0) {
                break;
            }
        }
        long seconds = (System.nanoTime() - start) / 1_000_000_000L;
        assertThat(waiting == 0, "every estimate of the view computed (still waiting: " + waiting + ")");
        context.waitTicks(40);
        double[] measures = context.computeOnClient(mc -> {
            SeedMapScreen screen = screen(mc);
            int right = screen.sidebarLeft(), bottom = screen.height;
            double minX = screen.blockAt(0, 0)[0], minZ = screen.blockAt(0, 0)[1];
            double maxX = screen.blockAt(screen.width, bottom)[0], maxZ = screen.blockAt(screen.width, bottom)[1];
            List<FeatureRegion> all = FeatureRegion.covering(minX, minZ, maxX, maxZ);
            Set<FeatureRegion> nearest = Set.copyOf(all.subList(0, Math.min(1024, all.size())));
            boolean[] after = new boolean[64], before = new boolean[64];
            for (Feature feature : screen.drawnFeatures()) {
                double[] at = screen.screenPosition(feature.blockX() + 0.5, feature.blockZ() + 0.5);
                if (at[0] < 0 || at[0] >= right || at[1] < 0 || at[1] >= bottom) {
                    continue;
                }
                int cell = (int) (at[1] * 8 / bottom) * 8 + (int) (at[0] * 8 / right);
                after[cell] = true;
                if (nearest.contains(FeatureRegion.ofChunk(feature.blockX() >> 4, feature.blockZ() >> 4))) {
                    before[cell] = true;
                }
            }
            Runtime runtime = Runtime.getRuntime();
            double[] frame = screen.featureFrameMillis();
            return new double[] {cells(after) / 64.0, cells(before) / 64.0, FeatureBudget.coverage(all, minX, minZ, maxX, maxZ),
                FeatureBudget.coverage(nearest, minX, minZ, maxX, maxZ), frame[0], frame[1], screen.drawnFeatures().size(),
                screen.askedFeaturePairs(), (runtime.totalMemory() - runtime.freeMemory()) / 1e6, runtime.maxMemory() / 1e6, all.size()};
        });
        String kinds = context.computeOnClient(mc -> screen(mc).askedFeatureKinds() + ", too dense: " + screen(mc).tooDenseFeatureKinds());
        LOGGER.info("[ChunkBaseModClientTest] zoomed out structures: estimates in {} s; icons over {}% of an 8 x 8 grid (the old 1 024-region cap: {}%); "
                + "regions asked cover {}% of the view (old cap: {}%, {} regions in view); {} icons, {} (kind, region) pairs; kinds {}; "
                + "Features {} ms per frame on average, {} ms at worst; {} MB in use of {} MB",
            seconds, Math.round(measures[0] * 100), Math.round(measures[1] * 100), Math.round(measures[2] * 100), Math.round(measures[3] * 100),
            (int) measures[10], (int) measures[6], (int) measures[7], kinds, String.format("%.2f", measures[4]), String.format("%.2f", measures[5]),
            Math.round(measures[8]), Math.round(measures[9]));
        assertThat(measures[2] > 0.99, "every region of the view is asked for: " + measures[2]);
        assertThat(measures[0] > measures[1], "the icons cover more of the view than the old disc: " + measures[0] + " vs " + measures[1]);
        assertThat(measures[0] >= 0.6, "the icons cover the view: " + measures[0]);
    }

    private static int cells(boolean[] cells) {
        int count = 0;
        for (boolean cell : cells) {
            count += cell ? 1 : 0;
        }
        return count;
    }

    private static SeedMapScreen screen(net.minecraft.client.Minecraft mc) {
        return (SeedMapScreen) VersionedScreens.current(mc);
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
