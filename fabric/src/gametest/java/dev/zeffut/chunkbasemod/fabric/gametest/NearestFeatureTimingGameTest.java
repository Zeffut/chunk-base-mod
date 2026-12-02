package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.NearestFeature;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

/**
 * Measures (ticket 09) how long the Seed Map's nearest Feature search takes, with the real worker pools and the radius
 * of the map's tool (10 000 blocks), for villages, ancient cities and woodland mansions from three starting blocks.
 * Runs off the server thread; logs {@code [ChunkBaseModNearest]} lines in
 * {@code fabric/build/run/gameTest/logs/latest.log}; fails only if a search fails or never ends.
 */
public class NearestFeatureTimingGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    private static final int RADIUS = 10_000;
    private static final int[][] ORIGINS = {{0, 0}, {4000, -3000}, {-9000, 7000}};
    private static final FeatureKind[] KINDS = {FeatureKind.VILLAGE, FeatureKind.ANCIENT_CITY, FeatureKind.WOODLAND_MANSION};

    @GameTest(maxTicks = 20 * 600)
    public void nearestSearchTimes(GameTestHelper helper) {
        CompletableFuture<Void> all = CompletableFuture.runAsync(() -> {
            SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
            for (FeatureKind kind : KINDS) {
                for (int[] origin : ORIGINS) {
                    long start = System.nanoTime();
                    NearestFeature nearest = map.nearest(kind, origin[0], origin[1], RADIUS).orTimeout(5, TimeUnit.MINUTES).join();
                    LOGGER.info("[ChunkBaseModNearest] {} from {},{}: {} ms, {} regions searched, {}", kind.id(), origin[0], origin[1],
                        (System.nanoTime() - start) / 1_000_000, nearest.searched().size(),
                        nearest.feature().map(f -> "at " + f.blockX() + "," + f.blockZ() + ", " + Math.round(nearest.distance()) + " blocks")
                            .orElse("none within " + RADIUS));
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(all.isDone(), "searches still running");
            all.join();
        });
    }
}
