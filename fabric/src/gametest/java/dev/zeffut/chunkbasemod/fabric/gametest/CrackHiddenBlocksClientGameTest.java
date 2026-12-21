package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.crack.CrackStatus;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.crack;
import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.seconds;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.assertThat;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.clearSeedProfiles;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.closeScreen;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.openSeedMap;

/**
 * Ticket 40: the Crack on a server like the one that reported "no structure yet" (Paper with AntiPie and
 * Multiverse-Core). The player plays a world of the server that is not its main one, named
 * {@code minecraft:smp_season} (as Paper names a Multiverse world) with the Overworld's dimension type and generation
 * (the data pack {@code data/minecraft/dimension/smp_season.json} of the GameTest mod), and the server imitates AntiPie
 * ({@link AntiPieImitation}): the chunk packets leave out the block entities of chests, spawners, vaults... farther than
 * 5 blocks from the player, and a chunk is sent again once the player comes near one. The structures visited are
 * recorded all the same (the finders read blocks, not block entities), a chunk sent again finds nothing new, the Crack
 * screen says that the server hides blocks, and the Crack finds the World Seed. Opt-in:
 * {@code ./gradlew :fabric:runClientGameTest}.
 */
public class CrackHiddenBlocksClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    static final ResourceKey<Level> SMP_SEASON = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("smp_season"));
    /** 15 min, as {@link CrackClientGameTest}. */
    private static final int CRACK_TIMEOUT_TICKS = 20 * 60 * 15;
    private static final int TIMEOUT_TICKS = 20 * 60;
    /** Visits before the screenshot: four structures carry fewer than the 40 bits the lifting needs. */
    private static final int BEFORE_SCREENSHOT = 4;

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
        long started = System.nanoTime();
        clearSeedProfiles();
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withCrackAutoCollect(true)));
        Properties properties = new Properties();
        properties.setProperty("view-distance", "5");
        properties.setProperty("simulation-distance", "4");
        AntiPieImitation.set(true);
        try (TestDedicatedServerContext server = context.worldBuilder()
            .setUseConsistentSettings(false)
            .adjustSettings(settings -> settings.setSeed(Long.toString(SEED)))
            .createServer(properties)) {

            List<CrackClientGameTest.Target> targets = server.computeOnServer(s -> CrackClientGameTest.liftingStarts(level(s)));
            LOGGER.info("[ChunkBaseModHiddenBlocksTest] {} structures picked in {}: {}", targets.size(), SMP_SEASON.identifier(),
                targets.stream().map(CrackClientGameTest.Target::observation).toList());

            try (var connection = server.connect()) {
                ChunkWaits chunks = VersionedClientTests.chunks(connection);
                chunks.waitForChunksRender();
                server.runCommand("gamemode spectator @a");
                assertThat(crack(context).status().collecting(), "the Crack collects by itself (setting on)");

                // The first structure, in the server's second world: recorded, though its chests came without block entity.
                visit(context, server, chunks, targets.getFirst());
                assertThat(context.computeOnClient(mc -> mc.level.dimension().equals(SMP_SEASON)), "playing minecraft:smp_season");
                assertThat(AntiPieImitation.leftOut() > 0, "the server left block entities out of its chunk packets");

                // A hidden block entity revealed: its chunk comes again, and nothing is recorded twice.
                Optional<BlockPos> hidden = server.computeOnServer(s -> AntiPieImitation.anyHidden(level(s)));
                assertThat(hidden.isPresent(), "a hidden block entity near the player");
                BlockPos pos = hidden.get();
                assertThat(context.computeOnClient(mc -> !mc.level.getChunkAt(pos).getBlockEntities().containsKey(pos)
                    && !mc.level.getBlockState(pos).isAir()), "the client has the block at " + pos + " but not its block entity");
                List<StructureObservation> before = crack(context).observations();
                server.runCommand("execute in " + SMP_SEASON.identifier() + " run tp @a " + pos.getX() + " " + (pos.getY() + 1) + " " + pos.getZ());
                int revealed = 0;
                for (int tick = 0; tick < TIMEOUT_TICKS && !context.computeOnClient(mc -> mc.level.getChunkAt(pos).getBlockEntities()
                    .containsKey(pos)); tick += 5) {
                    revealed += server.computeOnServer(AntiPieImitation::reveal);
                    context.waitTicks(5);
                }
                assertThat(revealed > 0 && context.computeOnClient(mc -> mc.level.getChunkAt(pos).getBlockEntities().containsKey(pos)),
                    "the block entity at " + pos + " revealed by sending its chunk again (" + revealed + " sent)");
                context.waitTicks(20 * 7);
                assertThat(crack(context).observations().equals(before), "nothing new from the chunk sent again: "
                    + crack(context).observations() + " vs " + before);

                // A few structures in, the Crack screen says that the server hides blocks (while more are needed).
                for (CrackClientGameTest.Target target : targets.subList(1, BEFORE_SCREENSHOT)) {
                    visit(context, server, chunks, target);
                }
                assertThat(context.computeOnClient(mc -> SeedSession.blocksHidden()), "the client tells that the server hides blocks");
                assertThat(!crack(context).status().requirements().met(), "more structures needed yet");
                openSeedMap(context);
                Path shot = context.takeScreenshot("crack_hidden_blocks");
                LOGGER.info("[ChunkBaseModHiddenBlocksTest] Crack screen, blocks hidden: {}", shot.toAbsolutePath());
                closeScreen(context);
                for (CrackClientGameTest.Target target : targets.subList(BEFORE_SCREENSHOT, targets.size())) {
                    visit(context, server, chunks, target);
                }

                CrackStatus ready = crack(context).status();
                assertThat(ready.requirements().liftingReady(), "the lifting path ready: " + ready);
                long cracking = System.nanoTime();
                assertThat(context.computeOnClient(mc -> crack(context).compute()) == CrackSession.Compute.STARTED, "computing");
                try {
                    context.waitFor(mc -> SeedSession.status().state() == SeedState.CONFIRMED, CRACK_TIMEOUT_TICKS);
                } catch (AssertionError | RuntimeException e) {
                    throw new AssertionError("seed never confirmed: " + SeedSession.status() + ", Crack " + crack(context).status(), e);
                }
                SeedStatus confirmed = SeedSession.status();
                LOGGER.info("[ChunkBaseModHiddenBlocksTest] {} after {} visits, {} s after compute, {} block entities left out",
                    confirmed, targets.size(), seconds(cracking), AntiPieImitation.leftOut());
                assertThat(confirmed.worldSeed().equals(OptionalLong.of(SEED)), "the server's World Seed: " + confirmed);
                assertThat(confirmed.source().equals(Optional.of(SeedSource.CRACK)), "found by the Crack: " + confirmed);
                List<StructureObservation> observations = crack(context).observations();
                List<StructureObservation> wrong = server.computeOnServer(s -> CrackClientGameTest.notStarted(level(s), observations));
                assertThat(wrong.isEmpty(), "every Observation a real start chunk of minecraft:smp_season, wrong: " + wrong);
            }
        } finally {
            AntiPieImitation.set(false);
            context.runOnClient(mc -> SeedSession.settings().update(s -> s.withCrackAutoCollect(Settings.DEFAULTS.crackAutoCollect())));
        }
        LOGGER.info("[ChunkBaseModHiddenBlocksTest] done in {} s", seconds(started));
    }

    private static ServerLevel level(net.minecraft.server.MinecraftServer server) {
        ServerLevel level = server.getLevel(SMP_SEASON);
        if (level == null) {
            throw new AssertionError("no level " + SMP_SEASON.identifier() + " (data pack of the GameTest mod)");
        }
        return level;
    }

    /** Teleports the player to the structure in minecraft:smp_season and waits until the Crack recorded it. */
    private static void visit(ClientGameTestContext context, TestDedicatedServerContext server, ChunkWaits chunks,
                              CrackClientGameTest.Target target) {
        long started = System.nanoTime();
        server.runCommand("execute in " + SMP_SEASON.identifier() + " run tp @a " + target.x() + " " + target.y() + " " + target.z());
        chunks.waitForChunksDownload();
        CrackClientGameTest.awaitRecorded(context, target);
        LOGGER.info("[ChunkBaseModHiddenBlocksTest] {} recognised in {} s", target.observation(), seconds(started));
    }
}
