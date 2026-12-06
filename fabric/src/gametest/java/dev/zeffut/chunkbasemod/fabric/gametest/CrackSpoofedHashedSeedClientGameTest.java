package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.crack.CrackProgress;
import dev.zeffut.chunkbasemod.crack.CrackState;
import dev.zeffut.chunkbasemod.crack.CrackStatus;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import org.slf4j.Logger;

import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.crack;
import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.seconds;
import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.visit;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.assertThat;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.awaitMapDrawn;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.clearSeedProfiles;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.closeScreen;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.openSeedMap;

/**
 * Acceptance test of the Crack on a server that spoofs the Hashed Seed (ticket 19), end to end: a real dedicated
 * server with a default Overworld of a known World Seed, whose Login packet Hashed Seed reaches Chunk Base Mod altered
 * (test-only {@code SpoofedHashedSeedMixin}, as an anti-seedcrack plugin would send it). The player, in spectator,
 * starts the Crack ({@code /chunkbasemod crack start}, ticket 25), visits structures the server generated, then asks it
 * to compute ({@code /cbm crack compute}); the Crack lifts the Structure Seeds, finds that the Hashed Seed fits none,
 * and checks their World Seeds against the biomes observed in the received chunks. The exact World Seed comes out,
 * which Seed Resolution holds as a Candidate with the "Hashed Seed spoofed" warning, source CRACK, and the Seed Map
 * draws. Opt-in, opens a game window: {@code ./gradlew :fabric:runClientGameTest}.
 */
public class CrackSpoofedHashedSeedClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** The seed of {@link CrackClientGameTest#liftingStarts}. */
    private static final long SEED = 8675309L;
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
        SpoofedHashedSeed.set(true);
        try (TestDedicatedServerContext server = context.worldBuilder()
            .setUseConsistentSettings(false)
            .adjustSettings(settings -> settings.setSeed(Long.toString(SEED)))
            .createServer(properties)) {

            List<CrackClientGameTest.Target> targets = server.computeOnServer(CrackClientGameTest::liftingStarts);
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                server.runCommand("gamemode spectator @a");
                assertThat(SeedSession.crack().isPresent(), "the Crack exists in multiplayer");
                MultiplayerSeedClientGameTest.command(context, "chunkbasemod crack start");
                context.waitFor(mc -> crack(context).status().collecting(), 40);
                int visited = 0;
                for (CrackClientGameTest.Target target : targets) {
                    visit(context, server, VersionedClientTests.chunks(connection), target);
                    visited++;
                }
                assertThat(crack(context).status().requirements().met() && SeedSession.status().worldSeed().isEmpty(),
                    "ready, and nothing computed before asked: " + crack(context).status());
                long cracking = System.nanoTime();
                MultiplayerSeedClientGameTest.command(context, "cbm crack compute");
                context.waitFor(mc -> crack(context).status().computing(), 40);
                try {
                    context.waitFor(mc -> SeedSession.status().worldSeed().isPresent(), CRACK_TIMEOUT_TICKS);
                } catch (AssertionError | RuntimeException e) {
                    throw new AssertionError("no seed found: " + SeedSession.status() + ", Crack " + crack(context).status(), e);
                }
                SeedStatus status = SeedSession.status();
                CrackStatus crackStatus = crack(context).status();
                CrackProgress progress = crackStatus.progress();
                LOGGER.info("[ChunkBaseModCrackTest] spoofed Hashed Seed: {} after {} visits, {} s after the last one; Crack {}, hint {}",
                    status, visited, seconds(cracking), progress, crackStatus.hint());
                assertThat(status.worldSeed().equals(OptionalLong.of(SEED)), "the server's World Seed: " + status);
                assertThat(status.state() == SeedState.CANDIDATE
                    && status.reason().equals(Optional.of(SeedStatus.Reason.HASHED_SEED_SPOOFED)), "a Candidate, Hashed Seed spoofed: " + status);
                assertThat(status.source().equals(Optional.of(SeedSource.CRACK)), "found by the Crack: " + status);
                assertThat(progress.state() == CrackState.FOUND && progress.biomeToCheck() > 0
                    && progress.biomeChecked() == progress.biomeToCheck(), "found by the biome check: " + progress);
                assertThat(crackStatus.hint() == CrackStatus.Hint.DONE, "hint " + crackStatus.hint());

                openSeedMap(context);
                assertThat(context.computeOnClient(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen screen
                    && screen.map() != null && screen.map().worldSeed() == SEED), "the Seed Map uses the cracked seed");
                // The status panel, with the Candidate warning and the Crack lines, covers much of the map: 15 % is enough.
                awaitMapDrawn(context, "crack_spoofed_hashed_seed_candidate", 0.15);
                closeScreen(context);
            }
        } finally {
            SpoofedHashedSeed.set(false);
        }
        LOGGER.info("[ChunkBaseModCrackTest] spoofed Hashed Seed test done in {} s", seconds(started));
    }
}
