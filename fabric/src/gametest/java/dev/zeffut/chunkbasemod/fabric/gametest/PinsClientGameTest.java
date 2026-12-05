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
import net.minecraft.client.gui.components.Button;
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
 * Pins in the real dev client (tickets 10 and 34), in a new normal world of a fixed seed, with a fake Map Mod registered
 * as a Waypoint exporter (JourneyMap too, in the default run), at 854 × 480, with real clicks and typing:
 * <ul>
 *   <li>a right-click on an empty spot opens the menu "Add a pin here…", "Copy the coordinates", "Centre the map here";
 *   copying puts the block in the game's clipboard; "Add" opens the dialog named after the biome, all of it selected:
 *   typing replaces it, a swatch picks the colour, Enter makes the Pin, exported, told in chat and in the toast with
 *   where it went; Esc cancels a dialog; the toast's Undo removes a Pin just added;</li>
 *   <li>on a checked Feature, the menu pins it (named after its kind, tied to it, the next colour) and marks it
 *   Completed or not; a left click selects it (framed, its line in the status panel);</li>
 *   <li>on a Pin, the menu edits it (name and colour, its Waypoint follows, drawn in the new colour) or deletes it, and
 *   the toast's Undo puts it back, the same Pin;</li>
 *   <li>the Pins panel: a backing, the rows newest first with their place, inline rename, the colour opening the
 *   dialog, "×" with Ctrl + Z, "Show", and its empty message within the map;</li>
 *   <li>the same in French (screenshots); then the world is closed and opened again: the Pins are still there, drawn in
 *   their colours, and deleting one deletes the Waypoint made before the reload.</li>
 * </ul>
 * Screenshots {@code pins_*}. Last of the client GameTests.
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
            calls.add("update " + handle + " " + pin.name() + " " + Integer.toHexString(pin.colour()));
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
        int[] window = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
        // The game's clipboard is the system's: what was there is put back at the end.
        String clipboard = context.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
        try {
            OnboardingClientGameTest.setSize(context, 854, 480, 0);
            run(context, mapMod);
        } finally {
            context.runOnClient(mc -> mc.keyboardHandler.setClipboard(clipboard));
            OnboardingClientGameTest.setLanguage(context, "en_us");
            context.getInput().resizeWindow(window[0], window[1]);
        }
    }

    private static void run(ClientGameTestContext context, FakeMapMod mapMod) {
        TestWorldSave save;
        List<Pin> kept;
        try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(ui -> {
            ui.setWorldType(new WorldCreationUiState.WorldTypeEntry(
                ui.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
            ui.setSeed(Long.toString(SEED));
        }).create()) {
            save = world.getWorldSave();
            context.waitTicks(20);
            openMap(context);
            assertThat(context.computeOnClient(mc -> SeedSession.pins().orElseThrow().all().isEmpty()), "a new world has no Pin");

            Pin camp = emptySpot(context, mapMod);
            Pin village = onFeature(context, mapMod);
            village = onPin(context, mapMod, village);
            Pin base = pinsPanel(context, camp, village);
            french(context, village);
            kept = List.of(base, village);
            assertThat(pins(context).equals(kept), "two Pins kept for the reload: " + pins(context));

            // The Pins panel is open: Esc closes it, then the map.
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null);
        }

        // Reconnect: the world closed and opened again.
        try (TestSingleplayerContext world = save.open()) {
            context.waitTicks(20);
            List<Pin> pins = pins(context);
            assertThat(pins.equals(kept), "the Pins survive the reload, colours included: " + pins);
            openMap(context);
            Pin village = kept.get(1);
            context.runOnClient(mc -> screen(mc).showPin(village));
            moveCursor(context, 0, -100);
            context.waitTicks(5);
            assertThat(context.computeOnClient(mc -> screen(mc).drawnPins()).contains(village.id()), "drawn after the reload");
            Path shot = context.takeScreenshot("pins_after_reload");
            LOGGER.info("[ChunkBaseModPins] After the reload: {}", shot.toAbsolutePath());
            assertThat(count(read(shot), village.colour()) > 30, "its marker is drawn in its colour");

            String handle = mapMod.calls.stream().filter(call -> call.startsWith("create ") && call.endsWith(" " + village.name()))
                .reduce((first, second) -> second).orElseThrow().split(" ")[1];
            clickExact(context, "chunkbasemod.tool.pins");
            clickNth(context, "×", 0);
            assertThat(pins(context).equals(List.of(kept.getFirst())), "deleted after the reload: " + pins(context));
            assertThat(mapMod.calls.getLast().equals("delete " + handle) && !mapMod.waypoints.containsKey(handle),
                "the Waypoint made before the reload is deleted: " + mapMod.calls);
            LOGGER.info("[ChunkBaseModPins] Map Mod calls: {}", mapMod.calls);

            // The Settings tab has an Export section with a row for the registered Map Mod.
            context.runOnClient(mc -> screen(mc).showTab(SeedMapScreen.Tab.SETTINGS));
            context.waitTicks(2);
            String title = I18n.get("chunkbasemod.settings.section.export");
            List<String> rows = context.computeOnClient(mc -> labels(mc));
            assertThat(rows.stream().anyMatch(row -> row.startsWith("Fake Map Mod")), "a row for the Fake Map Mod (" + title + "): " + rows);
            shot = context.takeScreenshot("pins_settings_export");
            LOGGER.info("[ChunkBaseModPins] Settings tab with the Export section: {}", shot.toAbsolutePath());
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(mc -> VersionedScreens.current(mc) == null);
        }
    }

    /** The menu of an empty spot: copy, a dialog cancelled, a Pin named and coloured, an added Pin undone, centre. */
    private static Pin emptySpot(ClientGameTestContext context, FakeMapMod mapMod) {
        TestInput input = context.getInput();
        double[] spot = guiPoint(context, -60, 40);
        int[] block = context.computeOnClient(mc -> new int[] {(int) Math.floor(screen(mc).centre()[0] - 120), (int) Math.floor(screen(mc).centre()[1] + 80)});

        rightClick(context, spot);
        List<String> entries = context.computeOnClient(mc -> screen(mc).menuEntries());
        assertThat(entries.equals(List.of("add_pin", "copy", "centre")), "the menu of an empty spot: " + entries);
        assertThat(context.computeOnClient(mc -> screen(mc).menuLabels()).getFirst().equals(I18n.get("chunkbasemod.menu.add_pin")),
            "its first entry is " + I18n.get("chunkbasemod.menu.add_pin"));
        screenshot(context, "pins_menu_empty_en_854x480", null);

        // Copy: the block's coordinates in the clipboard ("x ~ z" when its height is not known).
        clickMenu(context, "copy");
        String copied = context.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
        assertThat(copied.matches(block[0] + " (~|-?\\d+) " + block[1]), "the clipboard has the block " + block[0] + ", " + block[1] + ": " + copied);
        assertThat(toast(context).equals(Optional.of(I18n.get("chunkbasemod.toast.copied", copied))), "the toast tells it: " + toast(context));
        assertThat(context.computeOnClient(mc -> screen(mc).menuBounds() == null), "the menu closed");

        // Add, then Esc: the dialog closes, nothing is made, the map stays open.
        rightClick(context, spot);
        clickMenu(context, "add_pin");
        assertThat(context.computeOnClient(mc -> screen(mc).pinEditorOpen()), "Add a pin here opens the dialog");
        input.typeChars("Nope");
        input.pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> !screen(mc).pinEditorOpen()), "Esc closes the dialog");
        assertThat(pins(context).isEmpty(), "Esc makes no Pin");
        assertThat(context.computeOnClient(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen), "the map is still open");

        // Add, named after the biome, all of it selected: typing replaces it; a swatch picks teal; Enter makes the Pin.
        String biome = context.computeOnClient(mc -> screen(mc).biomeUnder(spot[0], spot[1])
            .map(key -> I18n.get(key.identifier().toLanguageKey("biome")))
            .orElseGet(() -> I18n.get("chunkbasemod.pin.default_name", block[0], block[1])));
        ChatLog.clear();
        rightClick(context, spot);
        clickMenu(context, "add_pin");
        String suggested = context.computeOnClient(mc -> screen(mc).pinEditorField().orElseThrow().getValue());
        assertThat(suggested.equals(biome), "the dialog suggests the biome's name " + biome + ": " + suggested);
        assertThat(context.computeOnClient(mc -> screen(mc).pinEditorField().orElseThrow().isFocused()
            && screen(mc).pinEditorField().orElseThrow().getHighlighted().equals(biome)), "the name has the focus, all of it selected");
        assertThat(context.computeOnClient(mc -> screen(mc).pinEditorColour().getAsInt()).intValue() == Pin.COLOURS.getFirst(), "the first colour suggested");
        input.typeChars("Camp");
        clickSwatch(context, 6);
        assertThat(context.computeOnClient(mc -> screen(mc).pinEditorColour().getAsInt()).intValue() == Pin.COLOURS.get(6), "teal chosen");
        screenshot(context, "pins_editor_en_854x480", null);
        input.pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> !screen(mc).pinEditorOpen()), "Enter closes the dialog");
        List<Pin> pins = pins(context);
        assertThat(pins.size() == 1, "one Pin: " + pins);
        Pin camp = pins.getFirst();
        assertThat(camp.name().equals("Camp") && camp.colour() == Pin.COLOURS.get(6) && camp.x() == block[0] && camp.z() == block[1]
            && camp.dimension().equals(Level.OVERWORLD) && camp.feature().isEmpty(), "Camp, teal, on the block clicked: " + camp);
        assertThat(camp.y() > -64 && camp.y() < 320, "a height in the world: " + camp.y());
        assertThat(mapMod.waypoints.containsValue("Camp"), "exported to the Map Mod: " + mapMod.waypoints);
        String export = context.computeOnClient(mc -> SeedMapScreen.exportText(SeedSession.pins().orElseThrow().exportReport(camp.id()).orElseThrow()).getString());
        LOGGER.info("[ChunkBaseModPins] export of {}: {}", camp.name(), export);
        assertThat(export.contains("Fake Map Mod"), "the export names the Map Mod: " + export);
        String added = I18n.get("chunkbasemod.toast.with_export", I18n.get("chunkbasemod.toast.pin_added", "Camp"), export);
        assertThat(toast(context).equals(Optional.of(added)), "the toast: \"" + added + "\", got " + toast(context));
        assertThat(ChatLog.lines().stream().anyMatch(line -> line.getString().contains("Camp") && line.getString().contains(export)
            && containsCopy(line, camp.x() + " " + camp.y() + " " + camp.z())), "the chat line names it, its export, and copies its coordinates: "
            + ChatLog.lines().stream().map(Component::getString).toList());
        context.waitTicks(3);
        assertThat(context.computeOnClient(mc -> screen(mc).drawnPins()).contains(camp.id()), "the Pin is drawn");
        Path shot = screenshot(context, "pins_toast_added_en_854x480", quietSpot(context));
        long tealPixels = count(read(shot), camp.colour());
        assertThat(tealPixels > 30, "its marker in teal: " + tealPixels + " pixels");

        // Another Pin, then the toast's Undo: it is removed, with its Waypoint.
        double[] other = guiPoint(context, -100, 20);
        rightClick(context, other);
        clickMenu(context, "add_pin");
        input.typeChars("Temp");
        input.pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(3);
        Pin temp = pins(context).getLast();
        assertThat(temp.name().equals("Temp") && pins(context).size() == 2, "Temp added: " + pins(context));
        clickToastAction(context);
        assertThat(pins(context).equals(List.of(camp)), "Undo removes the Pin just added: " + pins(context));
        assertThat(!mapMod.waypoints.containsValue("Temp"), "and its Waypoint: " + mapMod.waypoints);
        assertThat(toast(context).equals(Optional.of(I18n.get("chunkbasemod.toast.pin_removed", "Temp"))), "the toast says so: " + toast(context));

        // Centre the map here.
        rightClick(context, other);
        int[] otherBlock = context.computeOnClient(mc -> new int[] {(int) Math.floor(screen(mc).centre()[0] - 200), (int) Math.floor(screen(mc).centre()[1] + 40)});
        clickMenu(context, "centre");
        double[] centre = context.computeOnClient(mc -> screen(mc).centre());
        assertThat(centre[0] == otherBlock[0] + 0.5 && centre[1] == otherBlock[1] + 0.5,
            "centred on " + otherBlock[0] + ", " + otherBlock[1] + ": " + centre[0] + ", " + centre[1]);
        return camp;
    }

    /** The menu of a checked Feature: pin it, Completed on and off; a left click selects it. */
    private static Pin onFeature(ClientGameTestContext context, FakeMapMod mapMod) {
        // The village nearest to the spawn of this seed (MapToolsClientGameTest finds it there).
        context.runOnClient(mc -> screen(mc).centreOn(-268 + 0.5, 349 + 0.5));
        Feature feature = awaitFeature(context);
        double[] at = context.computeOnClient(mc -> screen(mc).screenPosition(feature.blockX() + 0.5, feature.blockZ() + 0.5));
        rightClick(context, at);
        List<String> entries = context.computeOnClient(mc -> screen(mc).menuEntries());
        assertThat(entries.equals(List.of("pin_feature", "complete", "add_pin", "copy", "centre")), "the menu of a structure: " + entries);
        String kind = I18n.get("chunkbasemod.feature." + feature.kind().id());
        assertThat(context.computeOnClient(mc -> screen(mc).menuLabels()).getFirst().equals(I18n.get("chunkbasemod.menu.pin_feature", kind)),
            "Pin " + kind);
        screenshot(context, "pins_menu_structure_en_854x480", null);

        clickMenu(context, "pin_feature");
        assertThat(context.computeOnClient(mc -> screen(mc).pinEditorField().orElseThrow().getValue()).equals(kind), "the dialog named " + kind);
        int suggested = context.computeOnClient(mc -> screen(mc).pinEditorColour().getAsInt());
        assertThat(suggested == Pin.COLOURS.get(7), "the colour after teal suggested: " + Integer.toHexString(suggested));
        context.getInput().pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(2);
        List<Pin> pins = pins(context);
        assertThat(pins.size() == 2, "two Pins: " + pins);
        Pin village = pins.get(1);
        assertThat(village.feature().equals(Optional.of(new Pin.FeatureRef(feature.kind().id(), feature.blockX(), feature.blockZ())))
            && village.x() == feature.blockX() && village.z() == feature.blockZ() && village.name().equals(kind)
            && village.colour() == Pin.COLOURS.get(7), "tied to " + feature + ", pink: " + village);
        assertThat(mapMod.waypoints.size() == 2, "both exported: " + mapMod.waypoints);

        // Mark as completed, then as not completed, from the menu.
        rightClick(context, at);
        clickMenu(context, "complete");
        assertThat(completed(context, feature), "marked completed from the menu");
        rightClick(context, at);
        assertThat(context.computeOnClient(mc -> screen(mc).menuLabels()).get(1).equals(I18n.get("chunkbasemod.menu.unmark_completed")),
            "the menu now offers to unmark it");
        clickMenu(context, "complete");
        assertThat(!completed(context, feature), "unmarked from the menu");

        // A left click on its icon selects it: framed, its name, place and distance in the status panel.
        setCursorGui(context, at[0], at[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> screen(mc).selectedFeature()).equals(Optional.of(feature)), "the structure is selected");
        double[] player = context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getZ()});
        long distance = Math.round(Math.hypot(feature.blockX() + 0.5 - player[0], feature.blockZ() + 0.5 - player[1]));
        List<String> status = context.computeOnClient(mc -> screen(mc).statusLines());
        assertThat(status.stream().anyMatch(line -> line.contains(kind) && line.contains("X " + feature.blockX()) && line.contains(Long.toString(distance))),
            "the status panel names it, its place and its distance " + distance + ": " + status);
        screenshot(context, "pins_selected_en_854x480", quietSpot(context));
        return village;
    }

    /** The menu of a Pin: edit its name and colour (drawn in it, its Waypoint updated); delete it, then Undo. */
    private static Pin onPin(ClientGameTestContext context, FakeMapMod mapMod, Pin village) {
        double[] head = pinHead(context, village);
        rightClick(context, head);
        List<String> entries = context.computeOnClient(mc -> screen(mc).menuEntries());
        assertThat(entries.equals(List.of("edit_pin", "delete_pin", "add_pin", "copy", "centre")), "the menu of a Pin: " + entries);
        screenshot(context, "pins_menu_pin_en_854x480", null);

        clickMenu(context, "edit_pin");
        assertThat(context.computeOnClient(mc -> screen(mc).pinEditorField().orElseThrow().getValue()).equals(village.name())
            && context.computeOnClient(mc -> screen(mc).pinEditorColour().getAsInt()).intValue() == village.colour(), "the dialog starts from the Pin");
        context.getInput().typeChars("Village home");
        clickSwatch(context, 2);
        clickNth(context, I18n.get("chunkbasemod.pin_editor.save"), 0);
        Pin edited = get(context, village.id());
        assertThat(edited.name().equals("Village home") && edited.colour() == Pin.COLOURS.get(2), "renamed and yellow: " + edited);
        assertThat(mapMod.calls.stream().anyMatch(call -> call.startsWith("update ") && call.endsWith(" Village home " + Integer.toHexString(Pin.COLOURS.get(2)))),
            "its Waypoint updated: " + mapMod.calls);
        assertThat(toast(context).equals(Optional.of(I18n.get("chunkbasemod.toast.pin_saved", "Village home"))), "the toast: " + toast(context));
        moveCursor(context, 0, -100);
        context.waitTicks(5);
        Path shot = context.takeScreenshot("pins_edited_en_854x480");
        long yellow = count(read(shot), edited.colour());
        LOGGER.info("[ChunkBaseModPins] edited Pin {}: {} yellow pixels: {}", edited, yellow, shot.toAbsolutePath());
        assertThat(yellow > 30, "drawn in its new colour: " + yellow + " pixels");

        // Delete, then the toast's Undo: the same Pin, back in its place, exported again.
        rightClick(context, head);
        clickMenu(context, "delete_pin");
        assertThat(pins(context).stream().noneMatch(pin -> pin.id().equals(edited.id())), "deleted: " + pins(context));
        assertThat(!mapMod.waypoints.containsValue("Village home"), "with its Waypoint: " + mapMod.waypoints);
        assertThat(toast(context).equals(Optional.of(I18n.get("chunkbasemod.toast.pin_deleted", "Village home"))), "the toast: " + toast(context));
        screenshot(context, "pins_toast_deleted_en_854x480", quietSpot(context));
        clickToastAction(context);
        assertThat(get(context, edited.id()).equals(edited) && pins(context).getLast().equals(edited), "Undo puts the same Pin back: " + pins(context));
        assertThat(mapMod.waypoints.containsValue("Village home"), "exported again: " + mapMod.waypoints);
        assertThat(toast(context).equals(Optional.of(I18n.get("chunkbasemod.toast.pin_restored", "Village home"))), "the toast: " + toast(context));
        return edited;
    }

    /** The Pins panel: backing, rows, inline rename, the colour opening the dialog, × with Ctrl + Z, Show, empty message. */
    private static Pin pinsPanel(ClientGameTestContext context, Pin camp, Pin village) {
        clickExact(context, "chunkbasemod.tool.pins");
        List<String> names = context.computeOnClient(mc -> fields(mc).stream().map(EditBox::getValue).toList());
        assertThat(names.equals(List.of(village.name(), camp.name())), "the panel lists the Pins, newest first: " + names);
        int[] backing = context.computeOnClient(mc -> screen(mc).pinsPanelBacking());
        int sidebar = context.computeOnClient(mc -> screen(mc).sidebarLeft());
        assertThat(backing != null && backing[0] + backing[2] <= sidebar, "the panel has a backing, left of the Layers: "
            + (backing == null ? null : List.of(backing[0], backing[1], backing[2], backing[3])) + ", Layers at " + sidebar);
        String place = I18n.get("chunkbasemod.pins.info", camp.x(), camp.z());
        assertThat(context.computeOnClient(mc -> labels(mc)).stream().anyMatch(label -> label.startsWith(place)),
            "a row gives the place " + place + ": " + context.computeOnClient(mc -> labels(mc)));
        screenshot(context, "pins_panel_en_854x480", quietSpot(context));

        // Rename Camp in its row: typing and Enter.
        clickField(context, 1);
        TestInput input = context.getInput();
        input.pressKey(InputConstants.KEY_END);
        for (int i = 0; i < 20; i++) {
            input.pressKey(InputConstants.KEY_BACKSPACE);
        }
        input.typeChars("Base camp");
        input.pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(2);
        Pin base = get(context, camp.id());
        assertThat(base.name().equals("Base camp") && base.colour() == camp.colour(), "renamed in its row, same colour: " + base);

        // The colour of a row opens the edit dialog; Esc leaves it unchanged.
        clickNth(context, I18n.get("chunkbasemod.pins.colour", village.name()), 0);
        assertThat(context.computeOnClient(mc -> screen(mc).pinEditorOpen()
            && screen(mc).pinEditorField().orElseThrow().getValue().equals(village.name())), "the colour opens the dialog of " + village.name());
        input.pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> !screen(mc).pinEditorOpen()) && get(context, village.id()).equals(village), "Esc changes nothing");
        assertThat(context.computeOnClient(mc -> screen(mc).pinsPanelBacking()) != null, "the panel is back");

        // × deletes Base camp; Ctrl + Z puts it back.
        clickNth(context, "×", 1);
        assertThat(pins(context).equals(List.of(village)), "Base camp deleted: " + pins(context));
        input.holdControl();
        input.pressKey(InputConstants.KEY_Z);
        input.releaseControl();
        context.waitTicks(2);
        assertThat(pins(context).equals(List.of(base, village)), "Ctrl + Z puts it back in its place: " + pins(context));

        // Show centres the map on a Pin.
        clickNth(context, I18n.get("chunkbasemod.pins.show"), 0);
        double[] centre = context.computeOnClient(mc -> screen(mc).centre());
        assertThat(centre[0] == village.x() + 0.5 && centre[1] == village.z() + 0.5, "Show centres on the Pin: " + centre[0] + ", " + centre[1]);

        // In the End, no Pin: the message stays within the map, on the backing.
        emptyPanel(context, "en");
        return base;
    }

    /** The Pins panel of the End, empty: its message wrapped left of the Layers. Back to the Overworld after. */
    private static void emptyPanel(ClientGameTestContext context, String language) {
        context.runOnClient(mc -> screen(mc).showDimension(Level.END));
        context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 600);
        context.waitTicks(2);
        List<String> message = context.computeOnClient(mc -> screen(mc).pinsPanelEmptyMessage());
        int[] backing = context.computeOnClient(mc -> screen(mc).pinsPanelBacking());
        int sidebar = context.computeOnClient(mc -> screen(mc).sidebarLeft());
        LOGGER.info("[ChunkBaseModPins] empty panel ({}): {} in {}", language, message,
            backing == null ? null : List.of(backing[0], backing[1], backing[2], backing[3]));
        assertThat(!message.isEmpty(), "the empty message is shown");
        assertThat(backing != null && backing[0] + backing[2] <= sidebar, "within the map, left of the Layers at " + sidebar);
        screenshot(context, "pins_panel_empty_" + language + "_854x480", quietSpot(context));
        context.runOnClient(mc -> screen(mc).showDimension(Level.OVERWORLD));
        context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 600);
    }

    /** The same screens in French, for the screenshots; copying, a delete and its Undo there too. Leaves the Pins panel open. */
    private static void french(ClientGameTestContext context, Pin village) {
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitFor(mc -> VersionedScreens.current(mc) == null);
        OnboardingClientGameTest.setLanguage(context, "fr_fr");
        openMap(context);
        context.runOnClient(mc -> screen(mc).centreOn(village.x() + 0.5, village.z() + 0.5));
        Feature feature = awaitFeature(context);
        double[] at = context.computeOnClient(mc -> screen(mc).screenPosition(feature.blockX() + 0.5, feature.blockZ() + 0.5));
        rightClick(context, at);
        assertThat(context.computeOnClient(mc -> screen(mc).menuLabels()).contains("Copier les coordonnées"), "the menu in French");
        screenshot(context, "pins_menu_structure_fr_854x480", null);
        clickMenu(context, "add_pin");
        screenshot(context, "pins_editor_fr_854x480", null);
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);

        rightClick(context, pinHead(context, village));
        screenshot(context, "pins_menu_pin_fr_854x480", null);
        clickMenu(context, "copy");
        assertThat(toast(context).orElse("").startsWith("Copié : "), "copied, in French: " + toast(context));
        screenshot(context, "pins_toast_copied_fr_854x480", quietSpot(context));

        clickExact(context, "chunkbasemod.tool.pins");
        screenshot(context, "pins_panel_fr_854x480", quietSpot(context));
        clickNth(context, "×", 0);
        assertThat(toast(context).equals(Optional.of(I18n.get("chunkbasemod.toast.pin_deleted", village.name()))), "the toast in French: " + toast(context));
        screenshot(context, "pins_toast_deleted_fr_854x480", quietSpot(context));
        clickToastAction(context);
        assertThat(get(context, village.id()).equals(village), "Annuler puts it back");
        emptyPanel(context, "fr");
        OnboardingClientGameTest.setLanguage(context, "en_us");
        context.waitFor(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen);
        context.waitTicks(2);
    }

    /** Waits for the Features around the centre to be checked; the checked one drawn nearest to the centre. */
    private static Feature awaitFeature(ClientGameTestContext context) {
        context.waitTicks(2);
        context.waitFor(mc -> screen(mc).featureView() != null && screen(mc).featureView().unchecked() == 0
            && screen(mc).featureView().waiting() == 0, 1200);
        context.waitTicks(2);
        return context.computeOnClient(mc -> visibleFeature(mc).orElseThrow(() -> new AssertionError("expected: a Feature on screen")));
    }

    /** Where the head of {@code pin}'s marker is drawn, in GUI pixels. */
    private static double[] pinHead(ClientGameTestContext context, Pin pin) {
        double[] at = context.computeOnClient(mc -> screen(mc).screenPosition(pin.x() + 0.5, pin.z() + 0.5));
        return new double[] {at[0], at[1] - 9};
    }

    private static boolean completed(ClientGameTestContext context, Feature feature) {
        return context.computeOnClient(mc -> SeedSession.completed().orElseThrow().isCompleted(feature));
    }

    private static Optional<String> toast(ClientGameTestContext context) {
        return context.computeOnClient(mc -> screen(mc).toastText());
    }

    private static Pin get(ClientGameTestContext context, String id) {
        return context.computeOnClient(mc -> SeedSession.pins().orElseThrow().get(id).orElseThrow());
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
        return screen.drawnFeatures().stream().filter(Feature::checked)
            .min(java.util.Comparator.comparingDouble(f -> Math.hypot(f.blockX() + 0.5 - centre[0], f.blockZ() + 0.5 - centre[1])))
            .filter(f -> Math.hypot(f.blockX() + 0.5 - centre[0], f.blockZ() + 0.5 - centre[1]) < 60);
    }

    private static List<EditBox> fields(Minecraft mc) {
        return screen(mc).children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
    }

    private static List<String> labels(Minecraft mc) {
        return screen(mc).children().stream().filter(AbstractWidget.class::isInstance).map(w -> ((AbstractWidget) w).getMessage().getString()).toList();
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

    private static void clickSwatch(ClientGameTestContext context, int index) {
        double[] at = context.computeOnClient(mc -> {
            Button swatch = screen(mc).pinEditorSwatches().get(index);
            return new double[] {swatch.getX() + swatch.getWidth() / 2.0, swatch.getY() + swatch.getHeight() / 2.0};
        });
        setCursorGui(context, at[0], at[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static void clickMenu(ClientGameTestContext context, String id) {
        int[] box = context.computeOnClient(mc -> screen(mc).menuEntryBounds(id));
        assertThat(box != null, "a menu entry " + id + " in " + context.computeOnClient(mc -> screen(mc).menuEntries()));
        setCursorGui(context, box[0] + box[2] / 2.0, box[1] + box[3] / 2.0);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static void clickToastAction(ClientGameTestContext context) {
        context.waitTicks(2);
        int[] box = context.computeOnClient(mc -> screen(mc).toastActionBounds());
        assertThat(box != null, "the toast has its action: " + toast(context));
        setCursorGui(context, box[0] + box[2] / 2.0, box[1] + box[3] / 2.0);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static void rightClick(ClientGameTestContext context, double[] at) {
        setCursorGui(context, at[0], at[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(2);
        assertThat(context.computeOnClient(mc -> screen(mc).menuBounds() != null), "a right-click opens the menu");
    }

    /** Takes a screenshot, the mouse first moved to {@code mouse} (GUI pixels) if given; returns it. */
    private static Path screenshot(ClientGameTestContext context, String name, double[] mouse) {
        if (mouse != null) {
            setCursorGui(context, mouse[0], mouse[1]);
        }
        context.waitTicks(3);
        Path shot = context.takeScreenshot(name);
        LOGGER.info("[ChunkBaseModPins] screenshot {}: {}", name, shot.toAbsolutePath());
        return shot;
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
                throw new AssertionError("expected: widget " + n + " \"" + text + "\" on " + labels(mc));
            }
            AbstractWidget widget = matching.get(n);
            return new double[] {widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0};
        });
        setCursorGui(context, at[0], at[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    /** A place for the mouse during a screenshot: on the Layers sidebar (no map tooltip, nothing covered). */
    private static double[] quietSpot(ClientGameTestContext context) {
        return new double[] {guiWidth(context) - 20, 50};
    }

    private static int guiWidth(ClientGameTestContext context) {
        return context.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
    }

    /** The GUI point ({@code dx}, {@code dy}) from the centre of the screen. */
    private static double[] guiPoint(ClientGameTestContext context, int dx, int dy) {
        return context.computeOnClient(mc -> new double[] {mc.getWindow().getGuiScaledWidth() / 2.0 + dx, mc.getWindow().getGuiScaledHeight() / 2.0 + dy});
    }

    /** Puts the mouse on GUI pixel ({@code x}, {@code y}). */
    private static void setCursorGui(ClientGameTestContext context, double x, double y) {
        double scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
        context.getInput().setCursorPos(x * scale, y * scale);
        context.waitTick();
    }

    /** Puts the mouse ({@code dx}, {@code dy}) GUI pixels from the centre of the screen. */
    private static void moveCursor(ClientGameTestContext context, int dx, int dy) {
        double[] at = guiPoint(context, dx, dy);
        setCursorGui(context, at[0], at[1]);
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
