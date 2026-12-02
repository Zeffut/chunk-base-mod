package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.crack.CrackProgress;
import dev.zeffut.chunkbasemod.crack.PillarObservation;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.fabric.seed.SeedSession;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.crack;
import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.seconds;
import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.visit;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.assertThat;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.clearSeedProfiles;

/**
 * Acceptance test of the End pillars path of the Crack (ticket 18) on a real dedicated server of a known World Seed,
 * the player never told the seed. The player, in spectator, goes to the End's central island: the pillars the server
 * built are recorded from the received chunks, and kept across a reconnect. Back in the Overworld, four lifting
 * structures (under the lifting's 40 bits, past the pillars' 32) are enough: the Crack finds the World Seed through
 * the 2^32 search, which Seed Resolution confirms with source CRACK. Opt-in, opens a game window:
 * {@code ./gradlew :fabric:runClientGameTest}.
 */
public class CrackPillarsClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    private static final int STRUCTURES = 4;
    private static final int PILLARS_TIMEOUT_TICKS = 20 * 60;
    private static final int CRACK_TIMEOUT_TICKS = 20 * 60 * 5;

    @Override
    public void runTest(ClientGameTestContext context) {
        long started = System.nanoTime();
        clearSeedProfiles();
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withCrackEnabled(true)));
        Properties properties = new Properties();
        properties.setProperty("view-distance", "5");
        properties.setProperty("simulation-distance", "4");
        try (TestDedicatedServerContext server = context.worldBuilder()
            .setUseConsistentSettings(false)
            .adjustSettings(settings -> settings.setSeed(Long.toString(SEED)))
            .createServer(properties)) {

            List<CrackClientGameTest.Target> targets = server.computeOnServer(CrackClientGameTest::liftingStarts).subList(0, STRUCTURES);

            // First session: the End's central island.
            PillarObservation pillars;
            try (TestDedicatedServerConnection connection = server.connect()) {
                connection.waitForChunksRender();
                server.runCommand("gamemode spectator @a");
                long end = System.nanoTime();
                server.runCommand("execute in minecraft:the_end run tp @a 0 120 0");
                context.waitFor(mc -> mc.level != null && Level.END.equals(mc.level.dimension()), PILLARS_TIMEOUT_TICKS);
                connection.waitForChunksDownload();
                try {
                    context.waitFor(mc -> crack(context).pillarsSeen(), PILLARS_TIMEOUT_TICKS);
                } catch (AssertionError | RuntimeException e) {
                    throw new AssertionError("pillars not recognised: " + crack(context).status()
                        + ", chunks scanned " + SeedSession.structures().chunksScanned(), e);
                }
                CrackProgress progress = crack(context).status().progress();
                LOGGER.info("[ChunkBaseModCrackTest] End pillars recorded in {} s: {}", seconds(end), progress);
                assertThat(!progress.pillarSeeds().isEmpty(), "a pillar seed for the server's pillars: " + progress);
                pillars = new SeedProfiles(FabricLoader.getInstance().getConfigDir().resolve(Constants.MOD_ID).resolve("profiles"))
                    .crack(crack(context).world()).pillars()
                    .orElseThrow(() -> new AssertionError("expected: the pillars kept in the Seed Profile"));
            }

            // Reconnect: the pillars come back from the Seed Profile; a few Overworld structures finish the Crack.
            try (TestDedicatedServerConnection connection = server.connect()) {
                connection.waitForChunksRender();
                server.runCommand("execute in minecraft:overworld run tp @a 0 120 0");
                context.waitFor(mc -> mc.level != null && Level.OVERWORLD.equals(mc.level.dimension()), PILLARS_TIMEOUT_TICKS);
                assertThat(crack(context).pillarsSeen(), "the pillars kept across the reconnect: " + crack(context).status());
                for (CrackClientGameTest.Target target : targets) {
                    visit(context, server, connection, target);
                }
                CrackProgress fed = crack(context).status().progress();
                assertThat(fed.liftingBits() < CrackProgress.LIFTING_BITS_NEEDED && fed.baseBits() >= CrackProgress.PILLAR_BITS_NEEDED,
                    "too few bits for the lifting, enough with the pillars: " + fed);
                long cracking = System.nanoTime();
                try {
                    context.waitFor(mc -> SeedSession.status().state() == SeedState.CONFIRMED, CRACK_TIMEOUT_TICKS);
                } catch (AssertionError | RuntimeException e) {
                    throw new AssertionError("seed never confirmed: " + SeedSession.status() + ", Crack " + crack(context).status(), e);
                }
                SeedStatus confirmed = SeedSession.status();
                List<StructureObservation> observations = crack(context).observations();
                LOGGER.info("[ChunkBaseModCrackTest] {} with the pillars {} and {} structures, {} s after the last visit", confirmed,
                    pillars.heights(), observations.size(), seconds(cracking));
                assertThat(confirmed.worldSeed().equals(OptionalLong.of(SEED)), "the server's World Seed: " + confirmed);
                assertThat(confirmed.source().equals(Optional.of(SeedSource.CRACK)), "found by the Crack: " + confirmed);
                assertThat(CrackProgress.liftingBits(observations) < CrackProgress.LIFTING_BITS_NEEDED,
                    "found through the pillars, the lifting never had its bits: " + observations);
            }
        }
        LOGGER.info("[ChunkBaseModCrackTest] pillars path done in {} s", seconds(started));
    }
}
