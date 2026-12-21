package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.VersionedScreens;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.map.MapCamera;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

/**
 * Ticket 41: "when I open the mod's window my game freezes". The player's settings (zoom left at 18.6 blocks per
 * pixel, their Layers: biomes, world spawn, strongholds), their World Seed and a 1920 x 1080 window: opens the Seed Map
 * and times every frame while it fills and a second after, at their zoom and at the widest, at GUI scales auto, 2 and 1.
 *
 * <p>Asserts on the Seed Map's own drawing per frame (its {@code extractRenderState}, render thread), not on the whole
 * frame: the whole frame also holds the world, the integrated server and whatever else the test machine runs, and
 * would make the test flaky; it is logged next to it. Before the fix, the widest zoom took 81 ms per frame at GUI scale
 * 2 and 425 ms at GUI scale 1 (the map never filled), all of it in the Seed Map's drawing.
 */
public class MapOpenFrameTimeClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** The player's World Seed (a Paper server). */
    private static final long SEED = 2048000552393630338L;
    /** The zoom the player's map was left at, in blocks per GUI pixel. */
    private static final double PLAYER_ZOOM = 18.626451492309684;
    private static final int WINDOW_WIDTH = 1920, WINDOW_HEIGHT = 1080;
    /** Frames timed after the key press at most, while the map fills (about 50 s at most). */
    private static final int MAX_FRAMES = 1000;
    /** Wall time a measure lasts at most. */
    private static final long MAX_NANOS = 20_000_000_000L;
    /** Frames timed once the map is filled. */
    private static final int SETTLED_FRAMES = 60;
    /** The Seed Map's drawing in one frame, at most. */
    private static final long MAX_DRAWING_NANOS = 50_000_000L;
    /** The Overworld Layers of the player's settings file. */
    private static final Set<Layer> PLAYER_LAYERS = Set.of(Layer.BIOMES, Layer.WORLD_SPAWN, Layer.STRONGHOLD);

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
        int[] window = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
        context.runOnClient(mc -> SeedSession.settings().update(settings -> {
            var player = settings.withZoom(PLAYER_ZOOM);
            for (Layer layer : Layer.values()) {
                if (layer.isIn(Level.OVERWORLD)) {
                    player = player.withShownByDefault(layer, PLAYER_LAYERS.contains(layer));
                }
            }
            return player;
        }));
        try (TestSingleplayerContext world = context.worldBuilder()
            .adjustSettings(settings -> settings.setSeed(Long.toString(SEED)))
            .create()) {
            context.getInput().resizeWindow(WINDOW_WIDTH, WINDOW_HEIGHT);
            VersionedClientTests.chunks(world).waitForChunksRender();
            context.waitTicks(20);
            for (int scale : new int[] {0, 2, 1}) {
                context.runOnClient(mc -> {
                    mc.options.guiScale().set(scale);
                    mc.resizeGui();
                });
                context.waitTicks(5);
                int guiScale = context.computeOnClient(mc -> (int) mc.getWindow().getGuiScale());
                for (double zoom : new double[] {PLAYER_ZOOM, MapCamera.MAX_BLOCKS_PER_PIXEL}) {
                    context.runOnClient(mc -> SeedSession.settings().update(settings -> settings.withZoom(zoom)));
                    measureOpening(context, "zoom " + zoom + ", GUI scale " + guiScale, zoom == PLAYER_ZOOM);
                }
            }
        } finally {
            MapChoices.reset(context);
            context.restoreDefaultGameOptions();
            context.getInput().resizeWindow(window[0], window[1]);
        }
    }

    /** Opens the map, times the frames until it is filled (tiles and Features) and a while after, then closes it. */
    private static void measureOpening(ClientGameTestContext context, String label, boolean strongholdsDrawn) {
        long gcBefore = gcMillis();
        int gcCountBefore = gcCount();
        FrameTimes.start();
        long openedAt = System.nanoTime();
        context.getInput().pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
        int filledAt = -1;
        int frame = 0;
        for (; frame < MAX_FRAMES && System.nanoTime() - openedAt < MAX_NANOS; frame++) {
            context.waitTick();
            if (filledAt < 0 && context.computeOnClient(MapOpenFrameTimeClientGameTest::filled)) {
                filledAt = frame;
            }
            if (filledAt >= 0 && frame - filledAt >= SETTLED_FRAMES) {
                break;
            }
        }
        double seconds = (System.nanoTime() - openedAt) / 1e9;
        List<long[]> frames = FrameTimes.stop();
        long gcMillis = gcMillis() - gcBefore;
        int gcCount = gcCount() - gcCountBefore;
        String state = context.computeOnClient(mc -> {
            if (!(VersionedScreens.current(mc) instanceof SeedMapScreen screen)) {
                return "no Seed Map";
            }
            int[] tiles = screen.pendingTiles();
            SeedMap.FeatureView view = screen.featureView();
            return tiles[0] + "/" + tiles[1] + " tiles pending, Features " + (view == null ? "none" : view.waiting() + " waiting, "
                + view.unchecked() + " unchecked");
        });
        LOGGER.info("[ChunkBaseModClientTest] map opening, {}: {} frames in {} s, filled at frame {}; {}; whole frame {}; Seed Map drawing {}; "
                + "GC {} collections, {} ms", label, frames.size(), String.format("%.1f", seconds), filledAt, state,
            stats(frames, 0), stats(frames, 1), gcCount, gcMillis);
        StringBuilder worst = new StringBuilder();
        for (int i = 0; i < frames.size(); i++) {
            if (frames.get(i)[0] > 50_000_000L) {
                worst.append(i).append(':').append(frames.get(i)[0] / 1_000_000).append('/').append(frames.get(i)[1] / 1_000_000).append(' ');
            }
        }
        LOGGER.info("[ChunkBaseModClientTest] map opening, {}: frames over 50 ms (index:frame/drawing ms): {}", label, worst);
        long strongholds = context.computeOnClient(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen screen
            ? screen.drawnFeatures().stream().filter(f -> f.kind() == FeatureKind.STRONGHOLD).count() : 0L);
        LOGGER.info("[ChunkBaseModClientTest] map opening, {}: {} strongholds drawn", label, strongholds);
        SeedMapScreenClientGameTest.escapeToGame(context);
        context.waitTicks(20);
        assertThat(!strongholdsDrawn || strongholds > 0, label + ": strongholds drawn");
        long worstDrawing = frames.stream().mapToLong(f -> f[1]).max().orElse(0);
        assertThat(filledAt >= 0, label + ": the map filled (" + state + ")");
        assertThat(worstDrawing <= MAX_DRAWING_NANOS, label + ": the Seed Map's drawing stays under 50 ms a frame, worst " + worstDrawing / 1e6 + " ms");
    }

    /** True once every tile of the view is drawn and every Feature estimate is in. */
    private static boolean filled(Minecraft mc) {
        if (!(VersionedScreens.current(mc) instanceof SeedMapScreen screen) || screen.map() == null || !screen.map().isReady()) {
            return false;
        }
        int[] tiles = screen.pendingTiles();
        SeedMap.FeatureView view = screen.featureView();
        return tiles[1] > 0 && tiles[0] == 0 && (view == null || view.waiting() == 0);
    }

    /** "max X ms, p95 Y ms, mean Z ms, N over 50 ms" of column {@code column}. */
    static String stats(List<long[]> frames, int column) {
        long[] values = frames.stream().mapToLong(f -> f[column]).sorted().toArray();
        if (values.length == 0) {
            return "no frame";
        }
        long over = Arrays.stream(values).filter(v -> v > 50_000_000L).count();
        return String.format("max %.1f ms, p95 %.1f ms, mean %.1f ms, %d over 50 ms", values[values.length - 1] / 1e6,
            values[(int) (values.length * 0.95) - (values.length * 0.95 == (int) (values.length * 0.95) && values.length > 1 ? 1 : 0)] / 1e6,
            Arrays.stream(values).average().orElse(0) / 1e6, over);
    }

    private static void assertThat(boolean condition, String expectation) {
        if (!condition) {
            throw new AssertionError("expected: " + expectation);
        }
    }

    private static long gcMillis() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
    }

    private static int gcCount() {
        return (int) ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
    }
}
