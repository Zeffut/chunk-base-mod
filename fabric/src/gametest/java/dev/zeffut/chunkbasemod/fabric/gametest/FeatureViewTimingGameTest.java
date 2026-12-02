package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

/**
 * Measures (ticket 06) how long a Seed Map view takes to show its Feature icons (every estimate in) and to have them
 * all checked by the exact generation, with the real worker pools and the Layers shown by default. View: a
 * 1920 x 1080 window at GUI scale 3 (640 x 360 GUI pixels) at three zooms. Logs {@code [ChunkBaseModFeatures]} lines
 * in {@code fabric/build/run/gameTest/logs/latest.log}; fails only if a view never settles.
 */
public class FeatureViewTimingGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    private static final int GUI_WIDTH = 640, GUI_HEIGHT = 360;
    /** Same rule as the screen: a kind is drawn while its Features are usually 16 GUI pixels apart or more. */
    private static final double MIN_ICON_SPACING = 16;

    @GameTest(maxTicks = 2400)
    public void featureTimesOfTypicalViews(GameTestHelper helper) {
        for (double blocksPerPixel : new double[] {2, 8, 16}) {
            Set<FeatureKind> kinds = EnumSet.noneOf(FeatureKind.class);
            for (Layer layer : Layer.values()) {
                layer.featureKind().filter(kind -> layer.shownByDefault() && kind.typicalSpacing() / blocksPerPixel >= MIN_ICON_SPACING)
                    .ifPresent(kinds::add);
            }
            double halfWidth = GUI_WIDTH * blocksPerPixel / 2, halfHeight = GUI_HEIGHT * blocksPerPixel / 2;
            List<FeatureRegion> regions = FeatureRegion.covering(-halfWidth, -halfHeight, halfWidth, halfHeight);
            SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
            long start = System.nanoTime();
            long firstIcons = await(map, regions, kinds, view -> view.waiting() == 0) - start;
            long checked = await(map, regions, kinds, SeedMap.FeatureView::settled) - start;
            LOGGER.info("[ChunkBaseModFeatures] view {}x{} blocks ({} blocks/px, {} regions, {} kinds): first icons {} ms, all checked {} ms, {} Features",
                (int) (2 * halfWidth), (int) (2 * halfHeight), blocksPerPixel, regions.size(), kinds.size(),
                firstIcons / 1_000_000, checked / 1_000_000, map.features(regions, kinds).features().size());
            helper.assertTrue(checked > 0, "view settled");
        }
        helper.succeed();
    }

    /** Polls like the screen does each frame, until {@code done}; returns the time it happened. */
    private static long await(SeedMap map, List<FeatureRegion> regions, Set<FeatureKind> kinds, Predicate<SeedMap.FeatureView> done) {
        long deadline = System.nanoTime() + 300_000_000_000L;
        while (System.nanoTime() < deadline) {
            if (done.test(map.features(regions, kinds))) {
                return System.nanoTime();
            }
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        throw new AssertionError("the view never reached the expected state");
    }
}
