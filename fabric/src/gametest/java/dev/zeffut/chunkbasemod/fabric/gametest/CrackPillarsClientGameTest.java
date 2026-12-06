package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.crack.CrackProgress;
import dev.zeffut.chunkbasemod.crack.PillarObservation;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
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
 * built are recorded from the received chunks (the Crack started with {@code /cbm crack start}, ticket 25), and kept
 * across a reconnect. Back in the Overworld, four lifting structures (under the lifting's 40 bits, past the pillars'
 * 32) make the pillars path ready; "Crack the seed", pressed in the Seed Map, runs the 2^32 search with its progress
 * bar, and the Crack finds the World Seed, which Seed Resolution confirms with source CRACK. Opt-in, opens a game window:
 * {@code ./gradlew :fabric:runClientGameTest}.
 */
public class CrackPillarsClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    private static final int STRUCTURES = 4;
    private static final int PILLARS_TIMEOUT_TICKS = 20 * 60;
    /** 15 min: the biome check of the World Seed candidates is about twice as slow before 26.3 (26.1.2: ~5 min). */
    private static final int CRACK_TIMEOUT_TICKS = 20 * 60 * 15;

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
        long started = System.nanoTime();
        clearSeedProfiles();
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withCrackAutoCollect(false)));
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
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                server.runCommand("gamemode spectator @a");
                MultiplayerSeedClientGameTest.command(context, "cbm crack start");
                context.waitFor(mc -> crack(context).status().collecting(), 40);
                long end = System.nanoTime();
                server.runCommand("execute in minecraft:the_end run tp @a 0 120 0");
                context.waitFor(mc -> mc.level != null && Level.END.equals(mc.level.dimension()), PILLARS_TIMEOUT_TICKS);
                VersionedClientTests.chunks(connection).waitForChunksDownload();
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
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                server.runCommand("execute in minecraft:overworld run tp @a 0 120 0");
                context.waitFor(mc -> mc.level != null && Level.OVERWORLD.equals(mc.level.dimension()), PILLARS_TIMEOUT_TICKS);
                assertThat(crack(context).pillarsSeen(), "the pillars kept across the reconnect: " + crack(context).status());
                for (CrackClientGameTest.Target target : targets) {
                    visit(context, server, VersionedClientTests.chunks(connection), target);
                }
                CrackProgress fed = crack(context).status().progress();
                assertThat(fed.liftingBits() < CrackProgress.LIFTING_BITS_NEEDED && fed.baseBits() >= CrackProgress.PILLAR_BITS_NEEDED,
                    "too few bits for the lifting, enough with the pillars: " + fed);
                assertThat(crack(context).status().requirements().pillarsReady() && !crack(context).status().computing(),
                    "the pillars path ready, nothing computed yet: " + crack(context).status());

                // Crack the seed, from the Seed Map: the 2^32 search shows its progress bar.
                MultiplayerSeedClientGameTest.openSeedMap(context);
                Path checklist = context.takeScreenshot("crack_pillars_checklist_ready");
                LOGGER.info("[ChunkBaseModCrackTest] checklist, pillars path ready: {}", checklist.toAbsolutePath());
                long cracking = System.nanoTime();
                CrackClientGameTest.clickCrackButton(context, true);
                try {
                    context.waitFor(mc -> crack(context).status().progress().search().done() > 0
                        || SeedSession.status().state() == SeedState.CONFIRMED, CRACK_TIMEOUT_TICKS);
                } catch (AssertionError | RuntimeException e) {
                    throw new AssertionError("no search progress: " + crack(context).status(), e);
                }
                if (SeedSession.status().state() != SeedState.CONFIRMED) {
                    context.waitTicks(10);
                    CrackProgress.Search search = crack(context).status().progress().search();
                    Path bar = context.takeScreenshot("crack_progress_bar");
                    LOGGER.info("[ChunkBaseModCrackTest] progress bar at {}: {}", search, bar.toAbsolutePath());
                    assertThat(!search.known() || search.fraction() < 1 && search.eta().isPresent(), "a search with its time left: " + search);
                    int[] bottom = context.computeOnClient(mc -> new int[] {((SeedMapScreen) VersionedScreens.current(mc)).crackPanelBottom(),
                        VersionedScreens.current(mc).height});
                    assertThat(bottom[0] <= bottom[1], "the progress bar on screen: panel ends at " + bottom[0] + " of " + bottom[1]);
                }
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
                context.waitFor(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen screen && screen.map() != null,
                    MultiplayerSeedClientGameTest.TIMEOUT_TICKS);
                MultiplayerSeedClientGameTest.closeScreen(context);
            }
        }
        LOGGER.info("[ChunkBaseModCrackTest] pillars path done in {} s", seconds(started));
    }
}
