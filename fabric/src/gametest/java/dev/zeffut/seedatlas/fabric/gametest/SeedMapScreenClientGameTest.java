package dev.zeffut.seedatlas.fabric.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.seedatlas.fabric.map.SeedMapScreen;
import dev.zeffut.seedatlas.map.BiomePalette;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.registries.Registries;
import org.slf4j.Logger;

/**
 * Drives the real dev client (ticket 03): in a singleplayer world, the Seed Atlas key opens the Seed Map, biome
 * tiles fill the screen, and dragging and the mouse wheel move the map. Opt-in, opens a game window:
 * {@code ./gradlew :fabric:runClientGameTest}. Screenshots land in {@code fabric/build/run/clientGameTest/screenshots}.
 */
public class SeedMapScreenClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Share of screenshot pixels that must be biome colours once the map is drawn (HUD text, marker, tooltip aside). */
    private static final double MIN_MAP_COVERAGE = 0.8;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            context.waitTicks(20);
            Set<Integer> biomeColours = context.computeOnClient(mc -> mc.level.registryAccess().lookupOrThrow(Registries.BIOME)
                .listElementIds().map(key -> BiomePalette.argb(key.identifier().toString()) & 0xFFFFFF).collect(Collectors.toSet()));
            TestInput input = context.getInput();

            KeyMapping openSeedMap = KeyMapping.get("key.seedatlas.open_seed_map");
            assertThat(openSeedMap != null, "the Seed Atlas key mapping is registered");
            input.pressKey(openSeedMap);
            context.waitForScreen(SeedMapScreen.class);

            int[] window = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
            input.setCursorPos(window[0] * 0.75, window[1] * 0.75);
            BufferedImage opened = awaitMapDrawn(context, biomeColours, "seed_map_opened");

            input.setCursorPos(window[0] / 2.0, window[1] / 2.0);
            context.waitTick();
            input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTick();
            // Drag movement is applied once per frame, so move in steps while the button is held.
            for (int i = 0; i < 4; i++) {
                input.moveCursor(window[0] / 16.0, window[1] / 20.0);
                context.waitTick();
            }
            input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
            input.setCursorPos(window[0] * 0.75, window[1] * 0.75);
            BufferedImage panned = awaitMapDrawn(context, biomeColours, "seed_map_panned");
            assertThat(changedShare(opened, panned) > 0.2, "dragging moved the map");

            input.scroll(-3);
            BufferedImage zoomedOut = awaitMapDrawn(context, biomeColours, "seed_map_zoomed_out");
            assertThat(changedShare(panned, zoomedOut) > 0.2, "the mouse wheel zoomed the map");

            input.pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> mc.gui.screen() == null);
        }

        // Multiplayer: no Seed Source yet in this ticket, the screen says the World Seed is unknown and draws no map.
        try (TestDedicatedServerContext server = context.worldBuilder().createServer();
             TestDedicatedServerConnection connection = server.connect()) {
            connection.waitForChunksRender();
            context.getInput().pressKey(KeyMapping.get("key.seedatlas.open_seed_map"));
            context.waitForScreen(SeedMapScreen.class);
            context.waitTicks(20);
            double coverage = biomeCoverage(read(context.takeScreenshot("seed_map_multiplayer")), Set.of(0x2C5FC8, 0x91BD59, 0x1D3F8A));
            assertThat(coverage < 0.01, "no map is drawn without a World Seed");
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> mc.gui.screen() == null);
        }
    }

    /** Waits until the map covers the screen with biome colours, then returns that screenshot. */
    private static BufferedImage awaitMapDrawn(ClientGameTestContext context, Set<Integer> biomeColours, String name) {
        double coverage = 0;
        for (int attempt = 0; attempt < 30; attempt++) {
            context.waitTicks(10);
            BufferedImage image = read(context.takeScreenshot(name));
            coverage = biomeCoverage(image, biomeColours);
            if (coverage >= MIN_MAP_COVERAGE) {
                LOGGER.info("[SeedAtlasClientTest] {}: {}% biome pixels after {} ticks", name, Math.round(coverage * 100), (attempt + 1) * 10);
                return image;
            }
        }
        throw new AssertionError(name + ": map never covered the screen, biome pixels " + Math.round(coverage * 100) + "%");
    }

    private static double biomeCoverage(BufferedImage image, Set<Integer> biomeColours) {
        long hits = 0, total = 0;
        for (int y = 0; y < image.getHeight(); y += 2) {
            for (int x = 0; x < image.getWidth(); x += 2) {
                total++;
                if (biomeColours.contains(image.getRGB(x, y) & 0xFFFFFF)) {
                    hits++;
                }
            }
        }
        return (double) hits / total;
    }

    private static double changedShare(BufferedImage a, BufferedImage b) {
        long changed = 0, total = 0;
        for (int y = 0; y < Math.min(a.getHeight(), b.getHeight()); y += 2) {
            for (int x = 0; x < Math.min(a.getWidth(), b.getWidth()); x += 2) {
                total++;
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    changed++;
                }
            }
        }
        return (double) changed / total;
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
