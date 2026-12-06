package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.client.VersionedScreens;
import dev.zeffut.chunkbasemod.client.compat.MapModDeletions;
import dev.zeffut.chunkbasemod.fabric.gametest.journeymap.JourneyMapProbe;
import dev.zeffut.chunkbasemod.fabric.gametest.journeymap.JourneyMapProbe.JmWaypoint;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.WaypointExporter;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

/**
 * Ticket 11 in the real dev client with the real JourneyMap (added to the client GameTests by Gradle): each Pin made,
 * renamed or deleted through the Pins of the world being played gives, renames or deletes a JourneyMap Waypoint, in a
 * "Chunk Base Mod" group, with the Pin's name, colour, position and dimension, as JourneyMap's own client API reports it
 * (through the GameTest mod's JourneyMap plugin). A Pin made while the export to JourneyMap is off gets its Waypoint
 * once the export is back on; a Waypoint removed from JourneyMap outside its screens (by another mod...) is not made
 * again, and its Pin stays; one the player deletes in a JourneyMap screen deletes its Pin, with a notice and an Undo
 * (ticket 38). The Waypoints survive a world
 * reload without being duplicated by the catch-up, and are still deleted with their Pins; another world of JourneyMap
 * does not see them.
 *
 * <p>Run without JourneyMap ({@code -PwithoutJourneyMap}), it only checks that Chunk Base Mod has no JourneyMap exporter;
 * the rest of the client suite then shows the mod working without JourneyMap. Screenshot {@code journeymap_waypoints}.
 */
public class JourneyMapClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String JOURNEYMAP = "journeymap";
    private static final String GROUP = "Chunk Base Mod";

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
        List<String> exporters = context.computeOnClient(mc -> SeedSession.waypointExport().registered().stream().map(WaypointExporter::id).toList());
        if (!FabricLoader.getInstance().isModLoaded(JOURNEYMAP)) {
            assertThat(!exporters.contains(JOURNEYMAP), "no JourneyMap exporter without JourneyMap: " + exporters);
            LOGGER.info("[ChunkBaseModJourneyMap] JourneyMap not loaded: no JourneyMap exporter, test skipped");
            return;
        }
        assertThat(exporters.contains(JOURNEYMAP), "a JourneyMap exporter with JourneyMap: " + exporters);
        String displayName = context.computeOnClient(mc -> SeedSession.waypointExport().registered().stream()
            .filter(e -> e.id().equals(JOURNEYMAP)).findFirst().orElseThrow().displayName());
        assertThat(displayName.equals("JourneyMap"), "named JourneyMap in the Settings tab: " + displayName);

        TestWorldSave save;
        Pin base;
        String baseGuid;
        String outpostGuid;
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            save = world.getWorldSave();
            waitForMapping(context);
            assertThat(waypoints(context).isEmpty(), "a new world has no Chunk Base Mod Waypoint in JourneyMap");

            // A Pin in the Overworld: a Waypoint with its name, colour, position and dimension, in the Chunk Base Mod group.
            base = context.computeOnClient(mc -> SeedSession.pins().orElseThrow()
                .create("Base", Level.OVERWORLD, 20, 70, -30, Optional.empty()));
            List<JmWaypoint> waypoints = waypoints(context);
            assertThat(waypoints.size() == 1, "one JourneyMap Waypoint for one Pin: " + waypoints);
            JmWaypoint waypoint = waypoints.getFirst();
            baseGuid = waypoint.guid();
            assertThat(waypoint.name().equals("Base") && waypoint.x() == 20 && waypoint.y() == 70 && waypoint.z() == -30,
                "the Pin's name and position: " + waypoint);
            assertThat(waypoint.dimension().equals("minecraft:overworld") && waypoint.dimensions().equals(List.of("minecraft:overworld")),
                "in the Overworld: " + waypoint);
            assertThat(waypoint.colour() == base.colour(), "the Pin's colour " + Integer.toHexString(base.colour()) + ": " + waypoint);
            assertThat(GROUP.equals(waypoint.group()), "in the Chunk Base Mod group: " + waypoint);
            assertThat(guidsIn(context, Level.OVERWORLD).contains(baseGuid), "shown by JourneyMap in the Overworld");

            // A Pin in the Nether: a Waypoint of the Nether, in the same group.
            Pin nether = context.computeOnClient(mc -> SeedSession.pins().orElseThrow()
                .create("Fortress", Level.NETHER, -40, 64, 25, Optional.empty()));
            JmWaypoint netherWaypoint = only(waypoints(context), "Fortress");
            assertThat(netherWaypoint.dimension().equals("minecraft:the_nether") && netherWaypoint.x() == -40 && netherWaypoint.z() == 25,
                "in the Nether at the Pin's coordinates: " + netherWaypoint);
            assertThat(netherWaypoint.colour() == nether.colour() && GROUP.equals(netherWaypoint.group()), "its colour and group: " + netherWaypoint);
            assertThat(guidsIn(context, Level.NETHER).contains(netherWaypoint.guid())
                && !guidsIn(context, Level.OVERWORLD).contains(netherWaypoint.guid()), "shown by JourneyMap in the Nether only");
            // The Base Waypoint is near the spawn: JourneyMap shows it on its minimap and as a beacon.
            context.waitTicks(20);
            Path shot = context.takeScreenshot("journeymap_waypoints");
            LOGGER.info("[ChunkBaseModJourneyMap] Waypoints in JourneyMap world {}: {}; screenshot {}", context.computeOnClient(mc -> JourneyMapProbe.worldId()),
                waypoints(context), shot.toAbsolutePath());

            // Renaming the Pin renames its Waypoint, the same one.
            context.runOnClient(mc -> SeedSession.pins().orElseThrow().rename(base.id(), "Home base"));
            JmWaypoint renamed = only(waypoints(context), "Home base");
            assertThat(renamed.guid().equals(baseGuid) && renamed.x() == 20 && renamed.z() == -30 && GROUP.equals(renamed.group()),
                "the same Waypoint, renamed: " + renamed);
            assertThat(waypoints(context).size() == 2, "still two Waypoints: " + waypoints(context));

            // A new colour (ticket 34): the same Waypoint takes it; the export report and its text name JourneyMap.
            context.runOnClient(mc -> SeedSession.pins().orElseThrow().edit(base.id(), "Home base", Pin.COLOURS.get(6)));
            JmWaypoint recoloured = only(waypoints(context), "Home base");
            assertThat(recoloured.guid().equals(baseGuid) && recoloured.colour() == Pin.COLOURS.get(6), "the same Waypoint, teal: " + recoloured);
            List<String> sentTo = context.computeOnClient(mc -> SeedSession.pins().orElseThrow().exportReport(base.id()).orElseThrow().sentTo());
            assertThat(sentTo.equals(List.of("JourneyMap")), "the export report names JourneyMap: " + sentTo);
            String exportText = context.computeOnClient(mc -> dev.zeffut.chunkbasemod.client.map.SeedMapScreen.exportText(
                SeedSession.pins().orElseThrow().exportReport(base.id()).orElseThrow()).getString());
            assertThat(exportText.equals(net.minecraft.client.resources.language.I18n.get("chunkbasemod.export.sent.one", 1, "JourneyMap")),
                "the export text: " + exportText);

            // Deleting the Nether Pin deletes its Waypoint only.
            context.runOnClient(mc -> SeedSession.pins().orElseThrow().delete(nether.id()));
            waypoints = waypoints(context);
            assertThat(waypoints.size() == 1 && waypoints.getFirst().guid().equals(baseGuid), "only the Home base Waypoint left: " + waypoints);

            // A Pin made while the export to JourneyMap is off gets no Waypoint; turned back on, JourneyMap catches up.
            setExport(context, false);
            Pin outpost = context.computeOnClient(mc -> SeedSession.pins().orElseThrow()
                .create("Outpost", Level.OVERWORLD, 100, 64, 100, Optional.empty()));
            context.waitTicks(5);
            assertThat(named(waypoints(context), "Outpost").isEmpty(), "no Waypoint for a Pin made while the export is off: " + waypoints(context));
            setExport(context, true);
            context.waitFor(mc -> !named(JourneyMapProbe.waypoints(Constants.MOD_ID), "Outpost").isEmpty(), 100);
            JmWaypoint outpostWaypoint = only(waypoints(context), "Outpost");
            assertThat(outpostWaypoint.x() == 100 && outpostWaypoint.z() == 100 && outpostWaypoint.colour() == outpost.colour()
                && GROUP.equals(outpostWaypoint.group()), "the Pin's Waypoint, made once the export is back on: " + outpostWaypoint);
            outpostGuid = outpostWaypoint.guid();
            assertThat(waypoints(context).size() == 2, "Home base and Outpost, nothing given twice: " + waypoints(context));

            // A Waypoint removed from JourneyMap outside its screens (another mod, a server's rule...) is not made again
            // (ticket 11), and its Pin stays without one (ticket 38: only the player's deletions in JourneyMap count).
            Pin ruin = context.computeOnClient(mc -> SeedSession.pins().orElseThrow().create("Ruin", Level.OVERWORLD, -100, 64, -100, Optional.empty()));
            String ruinGuid = only(waypoints(context), "Ruin").guid();
            assertThat(context.computeOnClient(mc -> JourneyMapProbe.delete(Constants.MOD_ID, ruinGuid)), "the Ruin Waypoint removed from JourneyMap");
            context.waitTicks(5);
            assertThat(context.computeOnClient(mc -> SeedSession.pins().orElseThrow().get(ruin.id()).isPresent()),
                "removed outside JourneyMap's screens, the Waypoint leaves its Pin");
            setExport(context, false);
            setExport(context, true);
            context.waitTicks(5);
            assertThat(named(waypoints(context), "Ruin").isEmpty(), "a Waypoint removed from JourneyMap is not made again: " + waypoints(context));
            assertThat(waypoints(context).size() == 2, "catching up again changes nothing: " + waypoints(context));

            followsDeletionsInJourneyMap(context);
            // In singleplayer JourneyMap's integrated server keeps the Waypoints (in the save): its client sends each
            // change as a packet, so the world stays open a moment for the last ones to arrive, as for a player.
            context.waitTicks(40);
        }

        // JourneyMap keeps Waypoints per world: a new world has none of them.
        try (TestSingleplayerContext other = context.worldBuilder().create()) {
            waitForMapping(context);
            assertThat(waypoints(context).isEmpty(),
                "another world has none of the first world's Waypoints: " + waypoints(context));
        }

        // Back in the first world: its Waypoint is still in JourneyMap, and deleting the Pin deletes it.
        try (TestSingleplayerContext world = save.open()) {
            waitForMapping(context);
            // JourneyMap kept its Waypoints; catching up on the reopened world duplicates none and remakes no deleted one.
            context.waitTicks(20);
            List<JmWaypoint> waypoints = waypoints(context);
            assertThat(waypoints.size() == 2, "Home base and Outpost only, once each, across the reload: " + waypoints);
            JmWaypoint home = only(waypoints, "Home base");
            assertThat(home.guid().equals(baseGuid) && only(waypoints, "Outpost").guid().equals(outpostGuid),
                "the same Waypoints kept by JourneyMap across the reload: " + waypoints);
            context.runOnClient(mc -> SeedSession.pins().orElseThrow().delete(base.id()));
            waypoints = waypoints(context);
            assertThat(waypoints.size() == 1 && waypoints.getFirst().guid().equals(outpostGuid),
                "Home base deleted with its Pin after the reload, Outpost left: " + waypoints);
        }
    }

    /**
     * Ticket 38: a Waypoint the player deletes in one of JourneyMap's screens deletes its Pin, with a notice; the Undo
     * puts the Pin back with a new Waypoint. The Pin is then deleted, leaving the Waypoints as they were.
     */
    private static void followsDeletionsInJourneyMap(ClientGameTestContext context) {
        Pin cave = context.computeOnClient(mc -> SeedSession.pins().orElseThrow().create("Cave", Level.OVERWORLD, 50, 40, -50, Optional.empty()));
        String caveGuid = only(waypoints(context), "Cave").guid();
        openJourneyMapScreen(context);
        // Deleted while JourneyMap's full-screen map is open, as the player deletes it there or in its Waypoint list.
        assertThat(context.computeOnClient(mc -> JourneyMapProbe.delete(Constants.MOD_ID, caveGuid)), "the Cave Waypoint deleted in JourneyMap");
        context.waitFor(mc -> SeedSession.pins().orElseThrow().get(cave.id()).isEmpty(), 40);
        String notice = context.computeOnClient(mc -> MapModDeletions.notice().orElse(""));
        assertThat(notice.contains("Cave"), "the player is told: " + notice);
        assertThat(context.computeOnClient(mc -> MapModDeletions.toastShown()), "a toast of the game says so, over JourneyMap's screen");
        context.waitTicks(20);
        Path shot = context.takeScreenshot("journeymap_waypoint_deleted");
        context.runOnClient(mc -> VersionedScreens.set(mc, null));
        LOGGER.info("[ChunkBaseModJourneyMap] Pin deleted with its Waypoint: {}; screenshot {}", notice, shot.toAbsolutePath());
        assertThat(waypoints(context).size() == 2, "Home base and Outpost left: " + waypoints(context));

        MultiplayerSeedClientGameTest.command(context, "cbm pins undo");
        context.waitFor(mc -> SeedSession.pins().orElseThrow().get(cave.id()).isPresent(), 40);
        context.waitTicks(5);
        JmWaypoint again = only(waypoints(context), "Cave");
        assertThat(!again.guid().equals(caveGuid) && again.x() == 50 && GROUP.equals(again.group()), "put back with a new Waypoint: " + again);
        assertThat(context.computeOnClient(mc -> SeedSession.pins().orElseThrow().get(cave.id()).isPresent()), "and the Pin stays");

        context.runOnClient(mc -> SeedSession.pins().orElseThrow().delete(cave.id()));
        assertThat(waypoints(context).size() == 2, "deleting the Pin in Chunk Base Mod deletes its Waypoint, no loop: " + waypoints(context));
    }

    /** Opens JourneyMap's full-screen map by its key, as the player does. */
    private static void openJourneyMapScreen(ClientGameTestContext context) {
        KeyMapping key = context.computeOnClient(mc -> Arrays.stream(mc.options.keyMappings)
            .filter(mapping -> mapping.getName().equals("key.journeymap.map_toggle_alt")).findFirst()
            .orElseGet(() -> Arrays.stream(mc.options.keyMappings).filter(mapping -> mapping.getName().equals("key.journeymap.map_toggle"))
                .findFirst().orElse(null)));
        assertThat(key != null, "JourneyMap's full-screen map has its key");
        context.getInput().pressKey(key);
        context.waitFor(mc -> VersionedScreens.current(mc) != null && VersionedScreens.current(mc).getClass().getName().startsWith("journeymap."), 100);
        context.waitTicks(10);
    }

    /** Waits until JourneyMap maps the world just joined (it stores Waypoints only then) and Chunk Base Mod has its Pins. */
    private static void waitForMapping(ClientGameTestContext context) {
        context.waitFor(mc -> JourneyMapProbe.isMapping() && SeedSession.pins().isPresent(), 1200);
        context.waitTicks(20);
    }

    /** Turns the export of Pins to JourneyMap on or off, as its row of the Settings tab does, and waits for it. */
    private static void setExport(ClientGameTestContext context, boolean on) {
        context.runOnClient(mc -> SeedSession.settings().update(settings -> settings.with(Settings.receivesPins(JOURNEYMAP), on)));
        context.waitFor(mc -> SeedSession.settings().get().get(Settings.receivesPins(JOURNEYMAP)) == on, 40);
        context.waitTicks(2);
    }

    private static List<JmWaypoint> named(List<JmWaypoint> waypoints, String name) {
        return waypoints.stream().filter(w -> w.name().equals(name)).toList();
    }

    private static JmWaypoint only(List<JmWaypoint> waypoints, String name) {
        List<JmWaypoint> named = waypoints.stream().filter(w -> w.name().equals(name)).toList();
        assertThat(named.size() == 1, "one Waypoint named " + name + ": " + waypoints);
        return named.getFirst();
    }

    private static void assertThat(boolean condition, String expectation) {
        if (!condition) {
            throw new AssertionError("expected: " + expectation);
        }
    }

    /** JourneyMap's Waypoints of Chunk Base Mod, read on the client thread like Chunk Base Mod writes them. */
    private static List<JmWaypoint> waypoints(ClientGameTestContext context) {
        return context.computeOnClient(mc -> JourneyMapProbe.waypoints(Constants.MOD_ID));
    }

    private static List<String> guidsIn(ClientGameTestContext context, net.minecraft.resources.ResourceKey<Level> dimension) {
        return context.computeOnClient(mc -> JourneyMapProbe.guidsIn(dimension));
    }
}
