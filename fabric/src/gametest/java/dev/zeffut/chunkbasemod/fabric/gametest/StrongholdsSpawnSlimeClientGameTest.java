package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.SlimeChunks;
import dev.zeffut.chunkbasemod.world.WorldModel;
import dev.zeffut.chunkbasemod.world.WorldSpawn;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Ticket 07 in the real dev client. For new normal worlds of fixed seeds, the world spawn the integrated server picks
 * is in the World Model's spawn chunk (the block itself needs the terrain). In the first world, the Seed Map shows the
 * world spawn and the strongholds by default; the sidebar turns the slime chunks on, which tint the map at the default
 * close zoom (screenshot {@code seed_map_slime_chunks}) and step aside when zoomed out, where the strongholds of the
 * first ring show (screenshot {@code seed_map_strongholds}).
 */
public class StrongholdsSpawnSlimeClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long[] SEEDS = {8675309L, -4530634556500121041L};

    @Override
    public void runTest(ClientGameTestContext context) {
        for (int i = 0; i < SEEDS.length; i++) {
            long seed = SEEDS[i];
            try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(ui -> {
                ui.setWorldType(new WorldCreationUiState.WorldTypeEntry(
                    ui.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
                ui.setSeed(Long.toString(seed));
            }).create()) {
                context.waitTicks(20);
                BlockPos serverSpawn = world.getServer().computeOnServer(server -> server.getRespawnData().pos());
                WorldSpawn ours = WorldModel.create(seed, Level.OVERWORLD).worldSpawn();
                ChunkPos serverChunk = ChunkPos.containing(serverSpawn);
                LOGGER.info("[ChunkBaseModClientTest] seed {}: new world spawn {} in chunk {}, ours chunk {},{} shown at {},{} ({} blocks off)",
                    seed, serverSpawn.toShortString(), serverChunk, ours.chunkX(), ours.chunkZ(), ours.blockX(), ours.blockZ(),
                    Math.round(Math.hypot(serverSpawn.getX() - ours.blockX(), serverSpawn.getZ() - ours.blockZ())));
                assertThat(serverChunk.x() == ours.chunkX() && serverChunk.z() == ours.chunkZ(),
                    "seed " + seed + ": the server's spawn " + serverSpawn.toShortString() + " is in our spawn chunk " + ours);
                if (i == 0) {
                    exploreTheMap(context, seed, ours);
                }
            }
        }
    }

    private static void exploreTheMap(ClientGameTestContext context, long seed, WorldSpawn spawn) {
        TestInput input = context.getInput();
        input.pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
        context.waitForScreen(SeedMapScreen.class);
        context.waitFor(mc -> screen(mc).map() != null && screen(mc).map().isReady(), 600);
        assertThat(context.computeOnClient(mc -> screen(mc).map().worldSeed()) == seed, "the map of the world's own seed");
        assertThat(context.computeOnClient(mc -> screen(mc).shows(Layer.WORLD_SPAWN) && screen(mc).shows(Layer.STRONGHOLD)
            && !screen(mc).shows(Layer.SLIME_CHUNKS)), "world spawn and strongholds shown by default, slime chunks not");
        assertThat(context.computeOnClient(mc -> screen(mc).map().worldSpawn()).equals(Optional.of(spawn)), "the map's world spawn");

        // Close zoom (the default): turn the slime chunks on from the sidebar.
        input.setCursorPos(0, 0);
        context.waitTicks(40);
        BufferedImage without = SeedMapScreenClientGameTest.mapArea(context, read(context.takeScreenshot("seed_map_slime_chunks_off")));
        SettingsClientGameTest.clickWidget(context, "chunkbasemod.layer.slime_chunks");
        context.waitFor(mc -> screen(mc).shows(Layer.SLIME_CHUNKS) && slime(mc) != null && slime(mc).waiting() == 0, 600);
        input.setCursorPos(0, 0);
        context.waitTicks(5);
        Path shot = context.takeScreenshot("seed_map_slime_chunks");
        LOGGER.info("[ChunkBaseModClientTest] Seed Map with slime chunks: {}", shot.toAbsolutePath());
        int[] counts = context.computeOnClient(mc -> {
            SeedMap.SlimeChunkView view = slime(mc);
            int slime = 0;
            for (SlimeChunks.Region region : view.regions()) {
                slime += region.count();
                for (int cz = region.region().minChunkZ(); cz < region.region().minChunkZ() + 32; cz += 5) {
                    for (int cx = region.region().minChunkX(); cx < region.region().minChunkX() + 32; cx += 5) {
                        assertThat(region.isSlimeChunk(cx, cz) == SlimeChunks.isSlimeChunk(seed, cx, cz), "slime chunk " + cx + "," + cz);
                    }
                }
            }
            return new int[] {view.regions().size(), slime};
        });
        double changed = changedShare(without, SeedMapScreenClientGameTest.mapArea(context, read(shot)));
        LOGGER.info("[ChunkBaseModClientTest] slime chunks: {} regions, {} slime chunks, {}% of the map tinted", counts[0], counts[1],
            Math.round(changed * 100));
        assertThat(counts[1] > 0 && changed > 0.03 && changed < 0.4, "slime chunks tint about a tenth of the map: " + changed);

        // Zoomed out: no slime chunks any more, the strongholds of the first ring show.
        input.setCursorPos(context.computeOnClient(mc -> mc.getWindow().getWidth() / 3.0), context.computeOnClient(mc -> mc.getWindow().getHeight() / 2.0));
        context.waitTick();
        input.scroll(-10);
        context.waitFor(mc -> slime(mc) == null && view(mc) != null && view(mc).settled(), 2400);
        List<ChunkPos> firstRing = WorldModel.create(seed, Level.OVERWORLD).strongholdChunks().subList(0, 3);
        Set<ChunkPos> shown = context.computeOnClient(mc -> view(mc).features().stream().filter(f -> f.kind() == FeatureKind.STRONGHOLD)
            .map(f -> new ChunkPos(f.chunkX(), f.chunkZ())).collect(Collectors.toSet()));
        input.setCursorPos(0, 0);
        context.waitTicks(5);
        Path strongholds = context.takeScreenshot("seed_map_strongholds");
        LOGGER.info("[ChunkBaseModClientTest] strongholds shown {}, first ring {}: {}", shown, firstRing, strongholds.toAbsolutePath());
        assertThat(!shown.isEmpty() && shown.stream().anyMatch(firstRing::contains), "strongholds of the first ring on the map: " + shown);
        assertThat(context.computeOnClient(mc -> view(mc).features().stream().filter(f -> f.kind() == FeatureKind.STRONGHOLD)
            .allMatch(Feature::checked)), "every stronghold checked");

        input.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
        context.waitFor(mc -> VersionedScreens.current(mc) == null);
    }

    private static SeedMapScreen screen(Minecraft mc) {
        return (SeedMapScreen) VersionedScreens.current(mc);
    }

    private static SeedMap.@Nullable SlimeChunkView slime(Minecraft mc) {
        return VersionedScreens.current(mc) instanceof SeedMapScreen screen ? screen.slimeChunkView() : null;
    }

    private static SeedMap.@Nullable FeatureView view(Minecraft mc) {
        return VersionedScreens.current(mc) instanceof SeedMapScreen screen ? screen.featureView() : null;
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
            throw new AssertionError("unreadable screenshot " + path, e);
        }
    }

    private static void assertThat(boolean condition, String expectation) {
        if (!condition) {
            throw new AssertionError("expected: " + expectation);
        }
    }
}
