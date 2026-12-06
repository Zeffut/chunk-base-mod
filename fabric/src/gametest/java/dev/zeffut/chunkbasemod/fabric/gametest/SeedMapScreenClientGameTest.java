package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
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
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Drives the real dev client (ticket 03): in a singleplayer world, the Chunk Base Mod key opens the Seed Map, biome
 * tiles fill the screen, and dragging and the mouse wheel move the map. Opt-in, opens a game window:
 * {@code ./gradlew :fabric:runClientGameTest}. Screenshots land in {@code fabric/build/run/clientGameTest/screenshots}.
 */
public class SeedMapScreenClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    /**
     * Share of screenshot pixels, left of the Layer sidebar, that must be biome colours once the map is drawn (status
     * panel, marker, icons and tooltip aside). The sidebar is wider since ticket 31 (names whole), so the status panel and
     * the tooltip take a bigger share of what is left: about 69 % when zoomed out, against 70 % before.
     */
    private static final double MIN_MAP_COVERAGE = 0.65;

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
        // The controls help shown at the first opening of the map would lie where this test drags (ticket 32).
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withControlsHelpSeen(true)));
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            context.waitTicks(20);
            Set<Integer> biomeColours = context.computeOnClient(mc -> mc.level.registryAccess().lookupOrThrow(Registries.BIOME)
                .listElementIds().map(key -> SeedSession.settings().get().palette().argb(key.identifier().toString()) & 0xFFFFFF).collect(Collectors.toSet()));
            TestInput input = context.getInput();

            KeyMapping openSeedMap = KeyMapping.get("key.chunkbasemod.open_seed_map");
            assertThat(openSeedMap != null, "the Chunk Base Mod key mapping is registered");
            assertThat(openSeedMap.getDefaultKey().equals(VersionedVanilla.keyboardKey(InputConstants.KEY_GRAVE)),
                "the Seed Map opens by default with the key left of 1 (` in QWERTY, ² in AZERTY): " + openSeedMap.getDefaultKey());
            input.pressKey(openSeedMap);
            long openedAt = System.nanoTime();
            context.waitForScreen(SeedMapScreen.class);
            measureFeatureTimes(context, openedAt);

            int[] window = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
            input.setCursorPos(window[0] * 0.6, window[1] * 0.75);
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
            input.setCursorPos(window[0] * 0.6, window[1] * 0.75);
            BufferedImage panned = awaitMapDrawn(context, biomeColours, "seed_map_panned");
            assertThat(changedShare(opened, panned) > 0.2, "dragging moved the map");

            input.scroll(-3);
            BufferedImage zoomedOut = awaitMapDrawn(context, biomeColours, "seed_map_zoomed_out");
            assertThat(changedShare(panned, zoomedOut) > 0.2, "the mouse wheel zoomed the map");

            toggleFeatureLayersInTheSidebar(context);

            escapeToGame(context);
        }
        // Multiplayer is covered by MultiplayerSeedClientGameTest.
    }

    /**
     * Logs how long the default view takes, from the key press, to show the icons of the Layers shown by default
     * (every estimate in) and to have them all checked by the exact generation.
     */
    private static void measureFeatureTimes(ClientGameTestContext context, long openedAt) {
        context.waitFor(mc -> view(mc) != null && view(mc).waiting() == 0, 1200);
        long firstIcons = System.nanoTime();
        context.waitFor(mc -> view(mc) != null && view(mc).settled(), 2400);
        long checked = System.nanoTime();
        int[] counts = context.computeOnClient(mc -> new int[] {view(mc).features().size(), mc.getWindow().getGuiScaledWidth(),
            mc.getWindow().getGuiScaledHeight()});
        LOGGER.info("[ChunkBaseModClientTest] features of the default view ({}x{} GUI px): first icons {} ms after the key press, all checked {} ms, {} features",
            counts[1], counts[2], (firstIcons - openedAt) / 1_000_000, (checked - openedAt) / 1_000_000, counts[0]);
    }

    /**
     * The sidebar shows and hides Feature Layers for the session: "None" hides every structure (nothing asked for),
     * one row brings back that kind alone, "All" brings every kind back. Icons are visible on the map.
     */
    private static void toggleFeatureLayersInTheSidebar(ClientGameTestContext context) {
        // Story 18: All and None act on the Feature Kinds only; the other Layers keep their state, whichever it is.
        List<Layer> notFeatureKinds = List.of(Layer.BIOMES, Layer.SLIME_CHUNKS, Layer.WORLD_SPAWN);
        List<Boolean> before = context.computeOnClient(mc -> notFeatureKinds.stream().map(screen(mc)::shows).toList());
        SettingsClientGameTest.clickWidget(context, "chunkbasemod.sidebar.none");
        context.waitFor(mc -> screen(mc).featureView() == null && !screen(mc).shows(Layer.VILLAGE));
        List<Boolean> afterNone = context.computeOnClient(mc -> notFeatureKinds.stream().map(screen(mc)::shows).toList());
        assertThat(afterNone.equals(before), "None leaves the biomes, slime chunks and world spawn alone: " + before + " -> " + afterNone);
        BufferedImage none = mapArea(context, read(context.takeScreenshot("seed_map_features_none")));

        SettingsClientGameTest.clickWidget(context, "chunkbasemod.layer.mineshaft");
        context.waitFor(mc -> screen(mc).shows(Layer.MINESHAFT) && view(mc) != null && view(mc).settled(), 2400);
        Set<FeatureKind> kinds = context.computeOnClient(mc -> view(mc).features().stream().map(Feature::kind).collect(Collectors.toSet()));
        assertThat(kinds.equals(Set.of(FeatureKind.MINESHAFT)), "only mineshafts once their row is clicked: " + kinds);

        SettingsClientGameTest.clickWidget(context, "chunkbasemod.sidebar.all");
        context.waitFor(mc -> view(mc) != null && view(mc).settled(), 2400);
        List<Boolean> afterAll = context.computeOnClient(mc -> notFeatureKinds.stream().map(screen(mc)::shows).toList());
        assertThat(afterAll.equals(before), "All leaves the biomes, slime chunks and world spawn alone: " + before + " -> " + afterAll);
        assertThat(context.computeOnClient(mc -> Layer.featureKindsIn(screen(mc).dimension()).stream().allMatch(screen(mc)::shows)),
            "All shows every Feature Kind");
        context.getInput().setCursorPos(0, 0);
        context.waitTicks(5);
        Path shot = context.takeScreenshot("seed_map_features");
        LOGGER.info("[ChunkBaseModClientTest] Seed Map with Feature icons: {}", shot.toAbsolutePath());
        Set<FeatureKind> all = context.computeOnClient(mc -> view(mc).features().stream().map(Feature::kind).collect(Collectors.toSet()));
        assertThat(all.size() >= 3, "several Feature Kinds once All is clicked: " + all);
        long outline = countColour(mapArea(context, read(shot)), ICON_OUTLINE) - countColour(none, ICON_OUTLINE);
        assertThat(outline > 100, "icons drawn on the map (" + outline + " more icon outline pixels than with None)");
    }

    /** The outline colour of every Feature icon. */
    private static final int ICON_OUTLINE = 0x1A1A1A;

    private static long countColour(BufferedImage image, int rgb) {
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

    private static SeedMap.@Nullable FeatureView view(Minecraft mc) {
        return VersionedScreens.current(mc) instanceof SeedMapScreen screen ? screen.featureView() : null;
    }

    /** The screenshot left of the Layer sidebar: the part where the map is drawn. */
    /**
     * Presses Esc until no screen is left (back in game): on the map, Esc first clears the marked point (ticket 35), so a
     * test that marked one needs a second press.
     */
    static void escapeToGame(ClientGameTestContext context) {
        for (int press = 0; press < 4; press++) {
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            for (int tick = 0; tick < 10; tick++) {
                context.waitTick();
                if (context.computeOnClient(mc -> VersionedScreens.current(mc) == null)) {
                    return;
                }
            }
        }
        context.waitFor(mc -> VersionedScreens.current(mc) == null);
    }

    static BufferedImage mapArea(ClientGameTestContext context, BufferedImage image) {
        int left = context.computeOnClient(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen screen
            ? (int) (screen.sidebarLeft() * mc.getWindow().getGuiScale()) - 4 : image.getWidth());
        int bottom = context.computeOnClient(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen screen
            ? (int) (screen.bottomControlsTop() * mc.getWindow().getGuiScale()) : image.getHeight());
        return image.getSubimage(0, 0, Math.clamp(left, 1, image.getWidth()), Math.clamp(bottom, 1, image.getHeight()));
    }

    /** Waits until the map covers the screen with biome colours, then returns that screenshot. */
    private static BufferedImage awaitMapDrawn(ClientGameTestContext context, Set<Integer> biomeColours, String name) {
        double coverage = 0;
        for (int attempt = 0; attempt < 30; attempt++) {
            context.waitTicks(10);
            BufferedImage image = read(context.takeScreenshot(name));
            coverage = biomeCoverage(mapArea(context, image), biomeColours);
            if (coverage >= MIN_MAP_COVERAGE) {
                LOGGER.info("[ChunkBaseModClientTest] {}: {}% biome pixels after {} ticks", name, Math.round(coverage * 100), (attempt + 1) * 10);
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
