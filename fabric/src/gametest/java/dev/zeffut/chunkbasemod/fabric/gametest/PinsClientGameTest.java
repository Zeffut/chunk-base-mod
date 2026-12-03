package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.WaypointExporter;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.world.Feature;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;

/**
 * Ticket 10 in the real dev client, in a new normal world of a fixed seed, with a fake Map Mod registered as a
 * Waypoint exporter: a real right-click on an empty spot of the Seed Map makes a Pin named after its coordinates, one
 * on a checked Feature makes a Pin named after its kind and tied to it; both are exported to the fake Map Mod and
 * drawn in their colours. In the Pins panel, a name typed and Enter renames a Pin (and its Waypoint), "×" deletes one
 * (and its Waypoint). The world is then closed and opened again: the Pin is still there, drawn, and deleting it now
 * deletes the Waypoint made before the reload. Screenshots {@code pins_*}.
 */
public class PinsClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;

    /** A Map Mod in memory, for the whole test (it outlives the world reload, like an installed mod). */
    private static final class FakeMapMod implements WaypointExporter {
        final Map<String, String> waypoints = Collections.synchronizedMap(new LinkedHashMap<>());
        final List<String> calls = Collections.synchronizedList(new ArrayList<>());
        private int next;

        @Override
        public String id() {
            return "fake_map_mod";
        }

        @Override
        public String displayName() {
            return "Fake Map Mod";
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public String create(PlayedWorld world, Pin pin) {
            String handle = "wp" + next++;
            calls.add("create " + handle + " " + pin.name());
            waypoints.put(handle, pin.name());
            return handle;
        }

        @Override
        public String update(PlayedWorld world, Pin pin, String handle) {
            calls.add("update " + handle + " " + pin.name());
            waypoints.put(handle, pin.name());
            return handle;
        }

        @Override
        public void delete(PlayedWorld world, Pin pin, String handle) {
            calls.add("delete " + handle);
            waypoints.remove(handle);
        }
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        // This run has no Map Mod: Xaero's adapter is not registered (XaeroClientGameTest covers it, in its own run).
        assertThat(context.computeOnClient(mc -> SeedSession.waypointExport().registered().stream()
            .noneMatch(exporter -> exporter.id().equals("xaero"))), "no Xaero's adapter without Xaero's Minimap");
        FakeMapMod mapMod = new FakeMapMod();
        context.runOnClient(mc -> SeedSession.waypointExport().register(mapMod));
        TestWorldSave save;
        Pin kept;
        try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(ui -> {
            ui.setWorldType(new WorldCreationUiState.WorldTypeEntry(
                ui.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
            ui.setSeed(Long.toString(SEED));
        }).create()) {
            save = world.getWorldSave();
            context.waitTicks(20);
            openMap(context);
            assertThat(context.computeOnClient(mc -> SeedSession.pins().orElseThrow().all().isEmpty()), "a new world has no Pin");

            // A right-click on an empty spot: a Pin named after its block.
            moveCursor(context, -60, 40);
            double[] block = context.computeOnClient(mc -> {
                double[] centre = screen(mc).centre();
                return new double[] {Math.floor(centre[0] - 120), Math.floor(centre[1] + 80)};
            });
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            context.waitTicks(2);
            List<Pin> pins = pins(context);
            assertThat(pins.size() == 1, "one Pin after a right-click: " + pins);
            Pin spot = pins.getFirst();
            assertThat(spot.x() == (int) block[0] && spot.z() == (int) block[1] && spot.dimension().equals(Level.OVERWORLD),
                "the Pin is on the clicked block " + (int) block[0] + ", " + (int) block[1] + ": " + spot);
            assertThat(spot.name().equals(I18n.get("chunkbasemod.pin.default_name", spot.x(), spot.z())), "named after its coordinates: " + spot.name());
            assertThat(spot.feature().isEmpty(), "on no Feature");
            assertThat(spot.y() > -64 && spot.y() < 320, "a height in the world: " + spot.y());
            assertThat(mapMod.waypoints.equals(Map.of("wp0", spot.name())), "exported to the Map Mod: " + mapMod.waypoints);
            Component announced = SeedMapScreen.pinCreatedText(spot);
            String coordinates = spot.x() + " " + spot.y() + " " + spot.z();
            assertThat(announced.getString().contains(spot.name()) && containsCopy(announced, coordinates),
                "the chat line names the Pin and copies \"" + coordinates + "\" on click: " + announced.getString());
            moveCursor(context, 0, -100);
            context.waitTicks(5);
            assertThat(context.computeOnClient(mc -> screen(mc).drawnPins()).contains(spot.id()), "the Pin is drawn");
            Path spotShot = context.takeScreenshot("pins_spot");
            long spotPixels = count(read(spotShot), spot.colour());
            LOGGER.info("[ChunkBaseModPins] Pin {} drawn, {} pixels of its colour: {}", spot, spotPixels, spotShot.toAbsolutePath());
            assertThat(spotPixels > 30, "its marker in its colour: " + spotPixels + " pixels");

            // A right-click on a checked Feature's icon: a Pin named after its kind, tied to it. The map is centred on the
            // village nearest to the spawn of this seed (MapToolsClientGameTest finds it there).
            context.runOnClient(mc -> screen(mc).centreOn(-268 + 0.5, 349 + 0.5));
            context.waitTicks(2);
            context.waitFor(mc -> screen(mc).featureView() != null && screen(mc).featureView().unchecked() == 0
                && screen(mc).featureView().waiting() == 0, 1200);
            Feature feature = context.computeOnClient(mc -> visibleFeature(mc).orElseThrow(() -> new AssertionError("expected: a Feature on screen")));
            double[] at = context.computeOnClient(mc -> screen(mc).screenPosition(feature.blockX() + 0.5, feature.blockZ() + 0.5));
            setCursorGui(context, at[0], at[1]);
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            context.waitTicks(2);
            pins = pins(context);
            assertThat(pins.size() == 2, "two Pins: " + pins);
            Pin onFeature = pins.get(1);
            assertThat(onFeature.feature().equals(Optional.of(new Pin.FeatureRef(feature.kind().id(), feature.blockX(), feature.blockZ())))
                && onFeature.x() == feature.blockX() && onFeature.z() == feature.blockZ(), "tied to " + feature + ": " + onFeature);
            assertThat(onFeature.name().equals(I18n.get("chunkbasemod.feature." + feature.kind().id())), "named after its kind: " + onFeature.name());
            assertThat(onFeature.colour() != spot.colour(), "another colour");
            assertThat(mapMod.waypoints.size() == 2, "both exported: " + mapMod.waypoints);

            // Drawn on its Feature, in its colour.
            moveCursor(context, 0, -100);
            context.waitTicks(5);
            assertThat(context.computeOnClient(mc -> screen(mc).drawnPins()).contains(onFeature.id()), "the Feature's Pin drawn");
            Path shot = context.takeScreenshot("pins_on_map");
            long featurePixels = count(read(shot), onFeature.colour());
            LOGGER.info("[ChunkBaseModPins] Pin {} drawn: {} pixels: {}", onFeature, featurePixels, shot.toAbsolutePath());
            assertThat(featurePixels > 30, "its marker in its colour: " + featurePixels);

            // The Pins panel: rename the Pin on the Feature (listed first, newest first) with typing and Enter.
            clickExact(context, "chunkbasemod.tool.pins");
            List<String> names = context.computeOnClient(mc -> fields(mc).stream().map(EditBox::getValue).toList());
            assertThat(names.equals(List.of(onFeature.name(), spot.name())), "the panel lists the Pins, newest first: " + names);
            clickField(context, 0);
            TestInput input = context.getInput();
            input.pressKey(InputConstants.KEY_END);
            for (int i = 0; i < 40; i++) {
                input.pressKey(InputConstants.KEY_BACKSPACE);
            }
            input.typeChars("Home base");
            input.pressKey(InputConstants.KEY_RETURN);
            context.waitTicks(2);
            kept = SeedSessionPins.get(context, onFeature.id());
            assertThat(kept.name().equals("Home base"), "renamed: " + kept);
            assertThat(mapMod.calls.contains("update wp1 Home base") && mapMod.waypoints.get("wp1").equals("Home base"), "the Waypoint renamed: " + mapMod.calls);
            shot = context.takeScreenshot("pins_panel");
            LOGGER.info("[ChunkBaseModPins] Pins panel: {}", shot.toAbsolutePath());

            // Delete the other Pin with its "×" (second row).
            clickNth(context, "×", 1);
            pins = pins(context);
            assertThat(pins.equals(List.of(kept)), "the spot Pin deleted: " + pins);
            assertThat(mapMod.calls.contains("delete wp0") && mapMod.waypoints.equals(Map.of("wp1", "Home base")), "its Waypoint deleted: " + mapMod.calls);

            // Show centres the map on the Pin.
            clickExact(context, "chunkbasemod.pins.show");
            double[] centre = context.computeOnClient(mc -> screen(mc).centre());
            assertThat(centre[0] == kept.x() + 0.5 && centre[1] == kept.z() + 0.5, "Show centres on the Pin: " + centre[0] + ", " + centre[1]);

            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null);
        }

        // Reconnect: the world closed and opened again.
        try (TestSingleplayerContext world = save.open()) {
            context.waitTicks(20);
            List<Pin> pins = pins(context);
            assertThat(pins.equals(List.of(kept)), "the Pin survives the reload: " + pins);
            openMap(context);
            context.runOnClient(mc -> screen(mc).showPin(kept));
            moveCursor(context, 0, -100);
            context.waitTicks(5);
            assertThat(context.computeOnClient(mc -> screen(mc).drawnPins()).contains(kept.id()), "drawn after the reload");
            Path shot = context.takeScreenshot("pins_after_reload");
            LOGGER.info("[ChunkBaseModPins] After the reload: {}", shot.toAbsolutePath());
            assertThat(count(read(shot), kept.colour()) > 30, "its marker is drawn");

            clickExact(context, "chunkbasemod.tool.pins");
            clickNth(context, "×", 0);
            assertThat(pins(context).isEmpty(), "deleted after the reload");
            assertThat(mapMod.calls.getLast().equals("delete wp1") && mapMod.waypoints.isEmpty(),
                "the Waypoint made before the reload is deleted: " + mapMod.calls);
            LOGGER.info("[ChunkBaseModPins] Map Mod calls: {}", mapMod.calls);

            // The Settings tab has an Export section with a row for the registered Map Mod.
            context.runOnClient(mc -> screen(mc).showTab(SeedMapScreen.Tab.SETTINGS));
            context.waitTicks(2);
            String title = I18n.get("chunkbasemod.settings.section.export");
            List<String> rows = context.computeOnClient(mc -> screen(mc).children().stream().filter(AbstractWidget.class::isInstance)
                .map(w -> ((AbstractWidget) w).getMessage().getString()).toList());
            assertThat(rows.stream().anyMatch(row -> row.startsWith("Fake Map Mod")), "a row for the Fake Map Mod (" + title + "): " + rows);
            shot = context.takeScreenshot("pins_settings_export");
            LOGGER.info("[ChunkBaseModPins] Settings tab with the Export section: {}", shot.toAbsolutePath());
            // On the Settings tab, Esc closes the screen at once.
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null);
        }
    }

    /** Reads a Pin on the client thread. */
    private static final class SeedSessionPins {
        static Pin get(ClientGameTestContext context, String id) {
            return context.computeOnClient(mc -> SeedSession.pins().orElseThrow().get(id).orElseThrow());
        }
    }

    private static void openMap(ClientGameTestContext context) {
        context.getInput().pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
        context.waitForScreen(SeedMapScreen.class);
        context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 600);
    }

    private static List<Pin> pins(ClientGameTestContext context) {
        return context.computeOnClient(mc -> SeedSession.pins().orElseThrow().all());
    }

    private static boolean containsCopy(Component component, String text) {
        if (component.getStyle().getClickEvent() instanceof ClickEvent.CopyToClipboard copy && copy.value().equals(text)) {
            return true;
        }
        if (component.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translatable) {
            for (Object argument : translatable.getArgs()) {
                if (argument instanceof Component child && containsCopy(child, text)) {
                    return true;
                }
            }
        }
        return component.getSiblings().stream().anyMatch(child -> containsCopy(child, text));
    }

    /** The checked Feature drawn nearest to the centre of the screen. */
    private static Optional<Feature> visibleFeature(Minecraft mc) {
        SeedMapScreen screen = screen(mc);
        double[] centre = screen.centre();
        return screen.featureView().features().stream().filter(Feature::checked)
            .min(java.util.Comparator.comparingDouble(f -> Math.hypot(f.blockX() + 0.5 - centre[0], f.blockZ() + 0.5 - centre[1])))
            .filter(f -> Math.hypot(f.blockX() + 0.5 - centre[0], f.blockZ() + 0.5 - centre[1]) < 60);
    }

    private static List<EditBox> fields(Minecraft mc) {
        return screen(mc).children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
    }

    private static void clickField(ClientGameTestContext context, int index) {
        double[] at = context.computeOnClient(mc -> {
            EditBox field = fields(mc).get(index);
            return new double[] {field.getX() + field.getWidth() / 2.0, field.getY() + field.getHeight() / 2.0};
        });
        setCursorGui(context, at[0], at[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTick();
    }

    private static void clickExact(ClientGameTestContext context, String key) {
        clickNth(context, I18n.get(key), 0);
    }

    /** Clicks the {@code n}th visible widget whose text is exactly {@code text}. */
    private static void clickNth(ClientGameTestContext context, String text, int n) {
        double[] at = context.computeOnClient(mc -> {
            List<AbstractWidget> matching = screen(mc).children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                .filter(widget -> widget.visible && widget.getMessage().getString().equals(text)).toList();
            if (matching.size() <= n) {
                throw new AssertionError("expected: widget " + n + " \"" + text + "\" on " + screen(mc).children().stream()
                    .filter(AbstractWidget.class::isInstance).map(w -> ((AbstractWidget) w).getMessage().getString()).toList());
            }
            AbstractWidget widget = matching.get(n);
            return new double[] {widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0};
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
