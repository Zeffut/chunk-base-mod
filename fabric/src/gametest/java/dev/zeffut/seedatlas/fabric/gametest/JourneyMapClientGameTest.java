package dev.zeffut.seedatlas.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.seedatlas.Constants;
import dev.zeffut.seedatlas.fabric.gametest.journeymap.JourneyMapProbe;
import dev.zeffut.seedatlas.fabric.gametest.journeymap.JourneyMapProbe.JmWaypoint;
import dev.zeffut.seedatlas.fabric.seed.SeedSession;
import dev.zeffut.seedatlas.pin.Pin;
import dev.zeffut.seedatlas.pin.WaypointExporter;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

/**
 * Ticket 11 in the real dev client with the real JourneyMap (added to the client GameTests by Gradle): each Pin made,
 * renamed or deleted through the Pins of the world being played gives, renames or deletes a JourneyMap Waypoint, in a
 * "Seed Atlas" group, with the Pin's name, colour, position and dimension, as JourneyMap's own client API reports it
 * (through the GameTest mod's JourneyMap plugin). The Waypoint survives a world reload and is still deleted with its
 * Pin; another world of JourneyMap does not see it.
 *
 * <p>Run without JourneyMap ({@code -PwithoutJourneyMap}), it only checks that Seed Atlas has no JourneyMap exporter;
 * the rest of the client suite then shows the mod working without JourneyMap. Screenshot {@code journeymap_waypoints}.
 */
public class JourneyMapClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String JOURNEYMAP = "journeymap";
    private static final String GROUP = "Seed Atlas";

    @Override
    public void runTest(ClientGameTestContext context) {
        List<String> exporters = context.computeOnClient(mc -> SeedSession.waypointExport().registered().stream().map(WaypointExporter::id).toList());
        if (!FabricLoader.getInstance().isModLoaded(JOURNEYMAP)) {
            assertThat(!exporters.contains(JOURNEYMAP), "no JourneyMap exporter without JourneyMap: " + exporters);
            LOGGER.info("[SeedAtlasJourneyMap] JourneyMap not loaded: no JourneyMap exporter, test skipped");
            return;
        }
        assertThat(exporters.contains(JOURNEYMAP), "a JourneyMap exporter with JourneyMap: " + exporters);
        String displayName = context.computeOnClient(mc -> SeedSession.waypointExport().registered().stream()
            .filter(e -> e.id().equals(JOURNEYMAP)).findFirst().orElseThrow().displayName());
        assertThat(displayName.equals("JourneyMap"), "named JourneyMap in the Settings tab: " + displayName);

        TestWorldSave save;
        Pin base;
        String baseGuid;
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            save = world.getWorldSave();
            waitForMapping(context);
            assertThat(waypoints(context).isEmpty(), "a new world has no Seed Atlas Waypoint in JourneyMap");

            // A Pin in the Overworld: a Waypoint with its name, colour, position and dimension, in the Seed Atlas group.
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
            assertThat(GROUP.equals(waypoint.group()), "in the Seed Atlas group: " + waypoint);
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
            LOGGER.info("[SeedAtlasJourneyMap] Waypoints in JourneyMap world {}: {}; screenshot {}", context.computeOnClient(mc -> JourneyMapProbe.worldId()),
                waypoints(context), shot.toAbsolutePath());

            // Renaming the Pin renames its Waypoint, the same one.
            context.runOnClient(mc -> SeedSession.pins().orElseThrow().rename(base.id(), "Home base"));
            JmWaypoint renamed = only(waypoints(context), "Home base");
            assertThat(renamed.guid().equals(baseGuid) && renamed.x() == 20 && renamed.z() == -30 && GROUP.equals(renamed.group()),
                "the same Waypoint, renamed: " + renamed);
            assertThat(waypoints(context).size() == 2, "still two Waypoints: " + waypoints(context));

            // Deleting the Nether Pin deletes its Waypoint only.
            context.runOnClient(mc -> SeedSession.pins().orElseThrow().delete(nether.id()));
            waypoints = waypoints(context);
            assertThat(waypoints.size() == 1 && waypoints.getFirst().guid().equals(baseGuid), "only the Home base Waypoint left: " + waypoints);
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
            List<JmWaypoint> waypoints = waypoints(context);
            assertThat(waypoints.size() == 1 && waypoints.getFirst().guid().equals(baseGuid) && waypoints.getFirst().name().equals("Home base"),
                "the Waypoint kept by JourneyMap across the reload: " + waypoints);
            context.runOnClient(mc -> SeedSession.pins().orElseThrow().delete(base.id()));
            assertThat(waypoints(context).isEmpty(),
                "deleted with its Pin after the reload: " + waypoints(context));
        }
    }

    /** Waits until JourneyMap maps the world just joined (it stores Waypoints only then) and Seed Atlas has its Pins. */
    private static void waitForMapping(ClientGameTestContext context) {
        context.waitFor(mc -> JourneyMapProbe.isMapping() && SeedSession.pins().isPresent(), 1200);
        context.waitTicks(20);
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

    /** JourneyMap's Waypoints of Seed Atlas, read on the client thread like Seed Atlas writes them. */
    private static List<JmWaypoint> waypoints(ClientGameTestContext context) {
        return context.computeOnClient(mc -> JourneyMapProbe.waypoints(Constants.MOD_ID));
    }

    private static List<String> guidsIn(ClientGameTestContext context, net.minecraft.resources.ResourceKey<Level> dimension) {
        return context.computeOnClient(mc -> JourneyMapProbe.guidsIn(dimension));
    }
}
