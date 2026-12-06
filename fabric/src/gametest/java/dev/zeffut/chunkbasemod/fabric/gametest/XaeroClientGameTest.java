package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.client.compat.MapModDeletions;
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
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.hud.minimap.BuiltInHudModules;
import xaero.hud.minimap.module.MinimapSession;
import xaero.hud.minimap.waypoint.WaypointColor;

/**
 * Ticket 12 in the real dev client with the real Xaero's Minimap and World Map (run {@code runXaeroClientGameTest}
 * only: mod {@code chunkbasemod-gametest-xaero}, Xaero's jars added to that run alone). In a new world, a Pin made in the
 * Overworld and one in the Nether become Xaero's waypoints (name, initial, closest colour, position, dimension);
 * renaming a Pin renames its waypoint, deleting it deletes the waypoint. Xaero's keeps such waypoints in memory only:
 * after the world is closed and opened again, the remaining Pin is a waypoint again. Screenshots {@code xaero_*},
 * with Xaero's minimap on screen and its World Map opened by its key.
 *
 * <p>Ticket 38: a waypoint deleted the way Xaero's waypoint list deletes it (marked deleted, Xaero's config saved)
 * deletes its Pin, with a toast and a chat line; {@code /cbm pins undo} puts the Pin back, with a waypoint again. Going
 * to the Nether and back, where Xaero's loads other containers, deletes no Pin.
 */
public class XaeroClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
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

            followsDeletionsInXaeros(context, world, xaero);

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
            List<String> names = context.computeOnClient(mc -> SeedSession.pins().orElseThrow().all().stream().map(Pin::name).toList());
            assertThat(!names.contains("Ruin") && names.contains("Gate"), "the Pin deleted in Xaero's stays deleted after a reload: " + names);
            assertThat(find(context, xaero, Level.OVERWORLD, ruinId) == null, "and gets no waypoint again");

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

    /** The id of the Pin deleted in Xaero's (ticket 38), checked again after the reload. */
    private static String ruinId = "";

    /**
     * Ticket 38: a waypoint deleted in Xaero's deletes its Pin, with a notice and an Undo; changing dimension loses no
     * Pin.
     */
    private static void followsDeletionsInXaeros(ClientGameTestContext context, TestSingleplayerContext world, XaeroWaypointExporter xaero) {
        ChatLog.clear();
        Pin ruin = create(context, "Ruin", Level.OVERWORLD, 60, 64, 60);
        ruinId = ruin.id();
        context.waitTicks(2);
        deleteAsXaerosListDoes(context, xaero, Level.OVERWORLD, ruin.id());
        context.waitFor(mc -> SeedSession.pins().orElseThrow().get(ruin.id()).isEmpty(), 40);
        assertThat(find(context, xaero, Level.OVERWORLD, ruin.id()) == null, "what Xaero's kept of the deleted waypoint is cleaned up");
        String notice = context.computeOnClient(mc -> MapModDeletions.notice().orElse(""));
        assertThat(notice.contains("Ruin"), "the player is told: " + notice);
        assertThat(ChatLog.lines().stream().anyMatch(line -> has(line, "chunkbasemod.toast.pin_deleted_with_waypoint")),
            "and told in the chat, with an Undo: " + ChatLog.lines());
        assertThat(context.computeOnClient(mc -> MapModDeletions.toastShown()), "a toast of the game says so");
        context.waitTicks(20);
        Path shot = context.takeScreenshot("xaero_waypoint_deleted");
        LOGGER.info("[ChunkBaseModXaero] Pin deleted with its waypoint: {}; screenshot {}", notice, shot.toAbsolutePath());

        // The Undo puts the Pin back, the same one, with a waypoint Xaero's shows again; it is not deleted again.
        MultiplayerSeedClientGameTest.command(context, "cbm pins undo");
        context.waitFor(mc -> SeedSession.pins().orElseThrow().get(ruin.id()).isPresent(), 40);
        context.waitTicks(5);
        Waypoint back = find(context, xaero, Level.OVERWORLD, ruin.id());
        assertThat(back != null && !back.isThirdPartyDeleted(), "the Undo gives Xaero's the waypoint again, shown");
        assertThat(context.computeOnClient(mc -> SeedSession.pins().orElseThrow().get(ruin.id()).isPresent()), "and the Pin stays");

        // Deleted again in Xaero's, for the reload below.
        deleteAsXaerosListDoes(context, xaero, Level.OVERWORLD, ruin.id());
        context.waitFor(mc -> SeedSession.pins().orElseThrow().get(ruin.id()).isEmpty(), 40);

        // To the Nether and back: Xaero's loads other containers, no Pin is lost.
        create(context, "Gate", Level.NETHER, 8, 70, 8);
        List<String> before = context.computeOnClient(mc -> SeedSession.pins().orElseThrow().all().stream().map(Pin::id).toList());
        long told = ChatLog.lines().size();
        world.getServer().runCommand("execute in minecraft:the_nether run tp @a 0 100 0");
        context.waitFor(mc -> mc.level != null && mc.level.dimension() == Level.NETHER, 600);
        context.waitTicks(40);
        world.getServer().runCommand("execute in minecraft:overworld run tp @a 0 100 0");
        context.waitFor(mc -> mc.level != null && mc.level.dimension() == Level.OVERWORLD, 600);
        context.waitTicks(40);
        List<String> after = context.computeOnClient(mc -> SeedSession.pins().orElseThrow().all().stream().map(Pin::id).toList());
        assertThat(after.equals(before), "no Pin lost going to the Nether and back: " + before + " -> " + after);
        assertThat(ChatLog.lines().stream().skip(told).noneMatch(line -> has(line, "chunkbasemod.toast.pin_deleted_with_waypoint")
            || has(line, "chunkbasemod.toast.pins_deleted_with_waypoints.one") || has(line, "chunkbasemod.toast.pins_deleted_with_waypoints.other")),
            "nothing told as deleted: " + ChatLog.lines());
    }

    /**
     * Deletes Chunk Base Mod's waypoint {@code id} as Xaero's waypoint list does ({@code GuiWaypoints}, read with javap
     * in Xaero's Minimap 26.6.2): a third-party waypoint is not removed but its render override cleared and marked
     * deleted, then Xaero's config of the world saved. (Its World Map marks it the same way.)
     */
    private static void deleteAsXaerosListDoes(ClientGameTestContext context, XaeroWaypointExporter xaero, ResourceKey<Level> dimension, String id) {
        context.runOnClient(mc -> {
            Waypoint waypoint = xaero.find(dimension, id);
            assertThat(waypoint != null && waypoint.isThirdParty(), "Xaero's has the waypoint " + id + " to delete");
            waypoint.getThirdPartyRenderOverride().clear();
            waypoint.setThirdPartyDeleted(true);
            MinimapSession session = BuiltInHudModules.MINIMAP.getCurrentSession();
            session.getWorldManagerIO().getRootConfigIO().save(session.getWorldManager().getAutoRootContainer());
        });
    }

    /** True if {@code line} or one of its parts is the translated text {@code key}. */
    private static boolean has(Component line, String key) {
        if (line.getContents() instanceof TranslatableContents translatable) {
            if (translatable.getKey().equals(key)) {
                return true;
            }
            for (Object argument : translatable.getArgs()) {
                if (argument instanceof Component child && has(child, key)) {
                    return true;
                }
            }
        }
        return line.getSiblings().stream().anyMatch(child -> has(child, key));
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
