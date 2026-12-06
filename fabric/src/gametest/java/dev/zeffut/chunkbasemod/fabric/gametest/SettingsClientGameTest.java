package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import com.terraformersmc.modmenu.ModMenu;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.SettingsStore;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.map.BiomePalette;
import dev.zeffut.chunkbasemod.map.Layer;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.Registries;
import org.slf4j.Logger;

/**
 * Acceptance test of ticket 14, driving the real dev client with the mouse and keyboard: the mod's only key opens
 * the Seed Map, whose Settings tab changes the palette (the map is recoloured), the default Layers (the biomes
 * disappear) and the Crack setting; every change is in the plain settings file, read back as after a restart; the
 * key reminder leads to the vanilla controls and back; Mod Menu's configuration button opens the same tab, in game
 * and from the title screen. The live effect of the Crack setting on a running Crack is checked on a server by
 * {@link MultiplayerSeedClientGameTest}. Opt-in, opens a game window: {@code ./gradlew :fabric:runClientGameTest}.
 */
public class SettingsClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(Constants.MOD_ID).resolve("chunkbasemod.properties");

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
        resetSettings(context);
        assertOnlyOneKey(context);
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            context.waitTicks(20);
            TestInput input = context.getInput();
            input.pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
            context.waitForScreen(SeedMapScreen.class);
            assertThat(screen(context).tab() == SeedMapScreen.Tab.MAP, "the key opens the Map tab");
            awaitCoverage(context, BiomePalette.IN_GAME, 0.6, "settings_map_in_game");

            clickWidget(context, "screen.chunkbasemod.tab.settings");
            context.waitFor(mc -> screen(mc).tab() == SeedMapScreen.Tab.SETTINGS);
            context.waitTicks(5);
            Path shot = context.takeScreenshot("settings_tab");
            LOGGER.info("[ChunkBaseModSettingsTest] Settings tab screenshot: {}", shot.toAbsolutePath());

            // Palette: the map is recoloured at once, and the choice is in the file.
            clickWidget(context, "chunkbasemod.settings.palette");
            awaitSetting(context, s -> s.palette() == BiomePalette.CLASSIC, "palette classic");
            assertFile("map.palette=classic");
            clickWidget(context, "screen.chunkbasemod.tab.map");
            context.waitFor(mc -> screen(mc).tab() == SeedMapScreen.Tab.MAP);
            awaitCoverage(context, BiomePalette.CLASSIC, 0.6, "settings_map_classic");
            double oldColours = coverage(SeedMapScreenClientGameTest.mapArea(context, read(context.takeScreenshot("settings_map_classic_check"))), colours(context, BiomePalette.IN_GAME));
            assertThat(oldColours < 0.2, "the in-game colours are gone, still " + oldColours);

            // Default Layers: hiding the biomes by default hides them on the open map too.
            clickWidget(context, "screen.chunkbasemod.tab.settings");
            context.waitFor(mc -> screen(mc).tab() == SeedMapScreen.Tab.SETTINGS);
            clickWidget(context, "chunkbasemod.layer.biomes");
            awaitSetting(context, s -> !s.shownByDefault(Layer.BIOMES), "biomes hidden by default");
            assertFile("layer.biomes.default=false");
            clickWidget(context, "screen.chunkbasemod.tab.map");
            context.waitFor(mc -> screen(mc).tab() == SeedMapScreen.Tab.MAP && !screen(mc).shows(Layer.BIOMES));
            context.waitTicks(5);
            double hidden = coverage(SeedMapScreenClientGameTest.mapArea(context, read(context.takeScreenshot("settings_map_biomes_hidden"))), colours(context, BiomePalette.CLASSIC));
            assertThat(hidden < 0.05, "no biome drawn with the biome Layer hidden, got " + hidden);

            // The seed cracker's automatic collection (off by default, ticket 25) is for servers: greyed out in a
            // singleplayer world (ticket 35); MultiplayerSeedClientGameTest turns it on and off on a server.
            clickWidget(context, "screen.chunkbasemod.tab.settings");
            context.waitFor(mc -> screen(mc).tab() == SeedMapScreen.Tab.SETTINGS);
            assertThat(context.computeOnClient(mc -> widget(mc, "chunkbasemod.settings.crack_auto").map(w -> !w.active).orElse(false)),
                "the seed cracker's setting is greyed out in singleplayer");

            // Keyboard: Tab reaches the settings in view, Enter changes the focused one (the Layer rows clicked above
            // scrolled the palette out of view: scroll back first).
            scrollIntoView(context, "chunkbasemod.settings.palette");
            focusWithTab(context, "chunkbasemod.settings.palette");
            input.pressKey(InputConstants.KEY_RETURN);
            awaitSetting(context, s -> s.palette() == BiomePalette.IN_GAME, "palette back to in game with the keyboard");

            // Restart: a fresh store reads every change from the file.
            Settings expected = SeedSession.settings().get();
            Settings afterRestart = new SettingsStore(FILE).get();
            assertThat(afterRestart.equals(expected), "settings read back after a restart: " + afterRestart + " vs " + expected);
            assertThat(!afterRestart.shownByDefault(Layer.BIOMES), "changes kept: " + afterRestart);

            // Key reminder: the current key is named, and its button leads to the vanilla controls and back here.
            String keyName = context.computeOnClient(mc -> KeyMapping.get("key.chunkbasemod.open_seed_map").getTranslatedKeyMessage().getString());
            String reminder = context.computeOnClient(mc -> I18n.get("chunkbasemod.settings.key", keyName));
            assertThat(context.computeOnClient(mc -> VersionedScreens.current(mc).children().stream().filter(AbstractWidget.class::isInstance)
                .anyMatch(w -> ((AbstractWidget) w).getMessage().getString().equals(reminder))), "the Settings tab shows " + reminder);
            clickWidget(context, "chunkbasemod.settings.key.change");
            context.waitForScreen(KeyBindsScreen.class);
            input.pressKey(InputConstants.KEY_ESCAPE);
            context.waitForScreen(SeedMapScreen.class);
            assertThat(screen(context).tab() == SeedMapScreen.Tab.SETTINGS, "back on the Settings tab after the controls");

            SeedMapScreenClientGameTest.escapeToGame(context);

            // Mod Menu, in game: its configuration button opens the Settings tab, and closing goes back to its list.
            assertThat(ModMenu.hasConfigScreen(Constants.MOD_ID), "Mod Menu sees the configuration entrypoint");
            openFromModMenu(context, "settings_mod_menu_in_game");
        }
        context.waitForScreen(TitleScreen.class);
        // Mod Menu from the title screen, with no world: the Settings tab still works.
        openFromModMenu(context, "settings_mod_menu_title");
        context.setScreen(() -> new TitleScreen());
        resetSettings(context);
    }

    private static void openFromModMenu(ClientGameTestContext context, String screenshot) {
        context.setScreen(() -> ModMenuApi.createModsScreen(VersionedScreens.current(Minecraft.getInstance())));
        Class<? extends Screen> modsScreen = context.computeOnClient(mc -> VersionedScreens.current(mc).getClass());
        context.setScreen(() -> ModMenu.getConfigScreen(Constants.MOD_ID, VersionedScreens.current(Minecraft.getInstance())));
        context.waitForScreen(SeedMapScreen.class);
        assertThat(screen(context).tab() == SeedMapScreen.Tab.SETTINGS, "Mod Menu opens the Settings tab");
        context.waitTicks(5);
        context.takeScreenshot(screenshot);
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitForScreen(modsScreen);
    }

    /** Only the Chunk Base Mod key, in its own category, with the key left of 1 by default. */
    private static void assertOnlyOneKey(ClientGameTestContext context) {
        List<KeyMapping> ours = context.computeOnClient(mc -> Arrays.stream(mc.options.keyMappings)
            .filter(key -> key.getCategory().id().getNamespace().equals(Constants.MOD_ID) || key.getName().contains(Constants.MOD_ID))
            .toList());
        assertThat(ours.size() == 1, "exactly one Chunk Base Mod key: " + ours.stream().map(KeyMapping::getName).toList());
        KeyMapping key = ours.getFirst();
        assertThat(key.getName().equals("key.chunkbasemod.open_seed_map"), "the key opens the Seed Map: " + key.getName());
        assertThat(key.getCategory().id().getPath().equals(Constants.MOD_ID), "category Chunk Base Mod: " + key.getCategory());
        assertThat(key.getDefaultKey().equals(VersionedVanilla.keyboardKey(InputConstants.KEY_GRAVE)),
            "default key left of 1: " + key.getDefaultKey());
    }

    private static void resetSettings(ClientGameTestContext context) {
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withCrackAutoCollect(false).withPalette(BiomePalette.IN_GAME)
            .withShownByDefault(Layer.BIOMES, true)));
    }

    static SeedMapScreen screen(ClientGameTestContext context) {
        return context.computeOnClient(SettingsClientGameTest::screen);
    }

    private static SeedMapScreen screen(Minecraft mc) {
        if (VersionedScreens.current(mc) instanceof SeedMapScreen screen) {
            return screen;
        }
        throw new AssertionError("expected: the Seed Map screen, got " + VersionedScreens.current(mc));
    }

    /** The widget of the current screen whose text starts with the translation of {@code key}. */
    private static Optional<AbstractWidget> widget(Minecraft mc, String key) {
        String text = I18n.get(key);
        return VersionedScreens.current(mc).children().stream()
            .filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .filter(widget -> widget.getMessage().getString().startsWith(text))
            .findFirst();
    }

    /**
     * Clicks the middle of the widget named {@code key} with the real (emulated) mouse, first scrolling the wheel over
     * it while it is scrolled out of view (rows of the Layer sidebar).
     */
    static void clickWidget(ClientGameTestContext context, String key) {
        scrollIntoView(context, key);
        double[] at = context.computeOnClient(mc -> {
            AbstractWidget widget = widget(mc, key).orElseThrow(() -> new AssertionError("expected: a widget " + key + " on "
                + VersionedScreens.current(mc).children().stream().filter(AbstractWidget.class::isInstance)
                .map(w -> ((AbstractWidget) w).getMessage().getString()).toList()));
            assertThat(widget.active, key + " can be clicked");
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(widget.getX() + widget.getWidth() / 2.0) * scale, (widget.getY() + widget.getHeight() / 2.0) * scale};
        });
        TestInput input = context.getInput();
        input.setCursorPos(at[0], at[1]);
        context.waitTick();
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    /** Scrolls the wheel over the widget named {@code key} while it is scrolled out of view (Settings tab, Layer sidebar). */
    static void scrollIntoView(ClientGameTestContext context, String key) {
        for (int i = 0; i < 40; i++) {
            double[] scroll = context.computeOnClient(mc -> widget(mc, key).filter(w -> !w.visible).map(w -> {
                double scale = mc.getWindow().getGuiScale();
                return new double[] {(w.getX() + w.getWidth() / 2.0) * scale, mc.getWindow().getHeight() / 2.0,
                    w.getY() > mc.getWindow().getGuiScaledHeight() / 2 ? -1 : 1};
            }).orElse(null));
            if (scroll == null) {
                break;
            }
            context.getInput().setCursorPos(scroll[0], scroll[1]);
            context.waitTick();
            context.getInput().scroll(scroll[2]);
            context.waitTick();
        }
    }

    private static void focusWithTab(ClientGameTestContext context, String key) {
        for (int i = 0; i < 40; i++) {
            context.getInput().pressKey(InputConstants.KEY_TAB);
            context.waitTick();
            if (context.computeOnClient(mc -> widget(mc, key).map(AbstractWidget::isFocused).orElse(false))) {
                return;
            }
        }
        throw new AssertionError("expected: " + key + " reachable with Tab");
    }

    private static void awaitSetting(ClientGameTestContext context, java.util.function.Predicate<Settings> condition, String what) {
        try {
            context.waitFor(mc -> condition.test(SeedSession.settings().get()), 40);
        } catch (AssertionError | RuntimeException e) {
            throw new AssertionError("expected: " + what + ", settings " + SeedSession.settings().get(), e);
        }
    }

    private static void assertFile(String line) {
        try {
            List<String> lines = Files.readAllLines(FILE);
            assertThat(lines.contains(line), FILE + " contains " + line + ": " + lines);
        } catch (IOException e) {
            throw new AssertionError("cannot read " + FILE, e);
        }
    }

    private static Set<Integer> colours(ClientGameTestContext context, BiomePalette palette) {
        return context.computeOnClient(mc -> mc.level.registryAccess().lookupOrThrow(Registries.BIOME).listElementIds()
            .map(key -> palette.argb(key.identifier().toString()) & 0xFFFFFF).collect(Collectors.toSet()));
    }

    private static void awaitCoverage(ClientGameTestContext context, BiomePalette palette, double min, String name) {
        Set<Integer> colours = colours(context, palette);
        double coverage = 0;
        for (int attempt = 0; attempt < 30; attempt++) {
            context.waitTicks(10);
            coverage = coverage(SeedMapScreenClientGameTest.mapArea(context, read(context.takeScreenshot(name))), colours);
            if (coverage >= min) {
                LOGGER.info("[ChunkBaseModSettingsTest] {}: {}% pixels in the {} palette", name, Math.round(coverage * 100), palette);
                return;
            }
        }
        throw new AssertionError(name + ": map never drawn in " + palette + ", " + Math.round(coverage * 100) + "%");
    }

    private static double coverage(BufferedImage image, Set<Integer> colours) {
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

    static void assertThat(boolean condition, String expectation) {
        if (!condition) {
            throw new AssertionError("expected: " + expectation);
        }
    }
}
