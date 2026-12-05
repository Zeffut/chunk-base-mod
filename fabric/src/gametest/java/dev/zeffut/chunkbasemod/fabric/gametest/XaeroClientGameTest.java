package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.client.compat.xaero.XaeroCompat;
import dev.zeffut.chunkbasemod.client.compat.xaero.XaeroWaypointExporter;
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
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.hud.minimap.waypoint.WaypointColor;

/**
 * Ticket 12 in the real dev client with the real Xaero's Minimap and World Map (run {@code runXaeroClientGameTest}
 * only: mod {@code chunkbasemod-gametest-xaero}, Xaero's jars added to that run alone). In a new world, a Pin made in the
 * Overworld and one in the Nether become Xaero's waypoints (name, initial, closest colour, position, dimension);
 * renaming a Pin renames its waypoint, deleting it deletes the waypoint. Xaero's keeps such waypoints in memory only:
 * after the world is closed and opened again, the remaining Pin is a waypoint again. Screenshots {@code xaero_*},
 * with Xaero's minimap on screen and its World Map opened by its key.
 */
public class XaeroClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public void runTest(ClientGameTestContext context) {
        assertThat(XaeroCompat.MOD_IDS.stream().anyMatch(FabricLoader.getInstance()::isModLoaded), "Xaero's Minimap is loaded");
        assertThat(context.computeOnClient(mc -> SeedSession.waypointExport().registered().stream().map(WaypointExporter::id).toList())
            .contains(XaeroWaypointExporter.ID), "the Xaero's adapter is registered");
        XaeroWaypointExporter xaero = XaeroCompat.exporter().orElseThrow();
        TestWorldSave save;
        Pin home;
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            save = world.getWorldSave();
            context.waitTicks(40);
            assertThat(context.computeOnClient(mc -> SeedSession.waypointExport().usable().contains(xaero)),
                "Xaero's is ready in the world");

            Pin village = create(context, "Village", Level.OVERWORLD, -40, 72, 30);
            Pin fortress = create(context, "fortress", Level.NETHER, 40, 70, -120);
            Waypoint villageWaypoint = find(context, xaero, Level.OVERWORLD, village.id());
            assertThat(villageWaypoint != null, "the Overworld Pin is a waypoint of Xaero's");
            assertThat(villageWaypoint.getName().equals("Village") && villageWaypoint.getInitials().equals("V"),
                "named after the Pin, with its initial: " + villageWaypoint.getName() + " / " + villageWaypoint.getInitials());
            assertThat(villageWaypoint.getX() == -40 && villageWaypoint.getY() == 72 && villageWaypoint.getZ() == 30,
                "at the Pin's position: " + villageWaypoint.getX() + " " + villageWaypoint.getY() + " " + villageWaypoint.getZ());
            assertThat(villageWaypoint.getWaypointColor() == WaypointColor.RED,
                "red Pin (" + Integer.toHexString(village.colour()) + "), red waypoint: " + villageWaypoint.getWaypointColor());
            assertThat(villageWaypoint.isThirdParty(), "a third-party waypoint, outside the player's own sets");
            assertThat(find(context, xaero, Level.NETHER, village.id()) == null, "not in the Nether");
            Waypoint fortressWaypoint = find(context, xaero, Level.NETHER, fortress.id());
            assertThat(fortressWaypoint != null && fortressWaypoint.getInitials().equals("F") && fortressWaypoint.getX() == 40,
                "the Nether Pin is a waypoint of the Nether: " + fortressWaypoint);
            assertThat(find(context, xaero, Level.OVERWORLD, fortress.id()) == null, "not in the Overworld");
            LOGGER.info("[ChunkBaseModXaero] palette {}", Arrays.stream(WaypointColor.values())
                .map(colour -> colour + "=" + Integer.toHexString(colour.getHex() & 0xFFFFFF)).toList());

            context.runOnClient(mc -> SeedSession.pins().orElseThrow().rename(village.id(), "Home base"));
            Waypoint renamed = find(context, xaero, Level.OVERWORLD, village.id());
            assertThat(renamed != null && renamed.getName().equals("Home base") && renamed.getInitials().equals("H"),
                "renaming the Pin renames its waypoint: " + (renamed == null ? null : renamed.getName()));
            // A new colour (ticket 34): the waypoint takes Xaero's colour closest to it, and the export names Xaero's.
            context.runOnClient(mc -> SeedSession.pins().orElseThrow().edit(village.id(), "Home base", Pin.COLOURS.get(3)));
            Waypoint recoloured = find(context, xaero, Level.OVERWORLD, village.id());
            assertThat(recoloured != null && recoloured.getWaypointColor() == WaypointColor.GREEN,
                "green Pin, green waypoint: " + (recoloured == null ? null : recoloured.getWaypointColor()));
            List<String> sentTo = context.computeOnClient(mc -> SeedSession.pins().orElseThrow().exportReport(village.id()).orElseThrow().sentTo());
            assertThat(sentTo.contains(xaero.displayName()), "the export report names Xaero's: " + sentTo);
            home = SeedSession.pins().orElseThrow().get(village.id()).orElseThrow();

            context.runOnClient(mc -> SeedSession.pins().orElseThrow().delete(fortress.id()));
            assertThat(find(context, xaero, Level.NETHER, fortress.id()) == null, "deleting the Pin deletes its waypoint");

            context.waitTicks(5);
            Path minimap = context.takeScreenshot("xaero_minimap");
            pressWorldMapKey(context);
            context.waitTicks(40);
            Path worldMap = context.takeScreenshot("xaero_world_map");
            String worldMapScreen = context.computeOnClient(mc -> VersionedScreens.current(mc) == null ? "none" : VersionedScreens.current(mc).getClass().getName());
            LOGGER.info("[ChunkBaseModXaero] screen opened by the World Map key: {}", worldMapScreen);
            assertThat(worldMapScreen.startsWith("xaero.map."), "Xaero's World Map opened: " + worldMapScreen);
            context.runOnClient(mc -> VersionedScreens.set(mc, null));
            LOGGER.info("[ChunkBaseModXaero] screenshots {} {}", minimap.toAbsolutePath(), worldMap.toAbsolutePath());
        }

        // Xaero's forgets third-party waypoints with the world: once open again, the Pin is a waypoint again.
        try (TestSingleplayerContext world = save.open()) {
            context.waitTicks(40);
            Waypoint again = find(context, xaero, Level.OVERWORLD, home.id());
            assertThat(again != null && again.getName().equals("Home base"), "after a reload the Pin is a waypoint again");
            assertThat(context.computeOnClient(mc -> !SeedSession.waypointExport().disabled(XaeroWaypointExporter.ID)),
                "the adapter never failed");

            // Turned off in the settings: new Pins no longer reach Xaero's.
            context.runOnClient(mc -> SeedSession.settings().update(settings -> settings.with(Settings.receivesPins(XaeroWaypointExporter.ID), false)));
            Pin unexported = create(context, "Hidden", Level.OVERWORLD, 0, 64, 0);
            assertThat(find(context, xaero, Level.OVERWORLD, unexported.id()) == null, "not exported once turned off");
            context.runOnClient(mc -> SeedSession.settings().update(settings -> settings.with(Settings.receivesPins(XaeroWaypointExporter.ID), true)));
            context.waitTicks(2);
            assertThat(find(context, xaero, Level.OVERWORLD, unexported.id()) != null, "given to Xaero's when turned back on");
            context.runOnClient(mc -> SeedSession.pins().orElseThrow().delete(unexported.id()));
            context.runOnClient(mc -> SeedSession.pins().orElseThrow().delete(home.id()));
            assertThat(find(context, xaero, Level.OVERWORLD, home.id()) == null, "deleted after a reload too");
        }
    }

    private static Pin create(ClientGameTestContext context, String name, ResourceKey<Level> dimension, int x, int y, int z) {
        return context.computeOnClient(mc -> SeedSession.pins().orElseThrow().create(name, dimension, x, y, z, Optional.empty()));
    }

    private static @Nullable Waypoint find(ClientGameTestContext context, XaeroWaypointExporter xaero, ResourceKey<Level> dimension, String id) {
        return context.computeOnClient(mc -> xaero.find(dimension, id));
    }

    private static void pressWorldMapKey(ClientGameTestContext context) {
        KeyMapping key = context.computeOnClient(mc -> Arrays.stream(mc.options.keyMappings)
            .filter(mapping -> mapping.getName().equals("gui.xaero_open_map")).findFirst().orElse(null));
        assertThat(key != null, "Xaero's World Map has its key");
        context.getInput().pressKey(key);
    }

    private static void assertThat(boolean condition, String expectation) {
        if (!condition) {
            throw new AssertionError("expected: " + expectation);
        }
    }
}
