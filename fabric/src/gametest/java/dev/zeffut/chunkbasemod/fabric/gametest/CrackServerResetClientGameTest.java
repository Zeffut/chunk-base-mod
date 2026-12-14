package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.crack.CrackState;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import dev.zeffut.chunkbasemod.seed.WorldChange;
import dev.zeffut.chunkbasemod.world.VanillaDimensions;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Properties;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import org.slf4j.Logger;

import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.crack;
import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.screen;
import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.seconds;
import static dev.zeffut.chunkbasemod.fabric.gametest.CrackClientGameTest.visit;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.assertThat;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.awaitStatus;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.clearSeedProfiles;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.closeScreen;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.command;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.openSeedMap;

/**
 * Acceptance test of a server whose world was reset (ticket 39), end to end on two real dedicated servers at the same
 * address, one after the other: the first with a World Seed, the second with another, as a server reset to a new map.
 * In the first world the player starts the seed cracker, records a few structures, has the seed confirmed (typed) and
 * makes a Pin. On the second, at join, the remembered seed is rejected by the new Hashed Seed: the former world is set
 * aside (structures, Pin, seed), the chat and the Crack panel say so with Undo. Undo puts it back (the player says it
 * is the same world): the Crack then mixes both worlds and fails; the panel offers "Keep only this world's structures"
 * and "Clear all"; keeping this world's lets the Crack find the new World Seed, which Seed Resolution confirms.
 * Opt-in, opens a game window: {@code ./gradlew :fabric:runClientGameTest}.
 */
public class CrackServerResetClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long OLD_SEED = -4530634556500121041L;
    /** The seed of {@link CrackClientGameTest}. */
    private static final long NEW_SEED = 8675309L;
    private static final int OLD_STRUCTURES = 3;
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

        // The old world: a few structures recorded, the seed confirmed and remembered, a Pin.
        PlayedWorld oldWorld;
        List<StructureObservation> oldStructures;
        try (TestDedicatedServerContext server = context.worldBuilder()
            .setUseConsistentSettings(false)
            .adjustSettings(settings -> settings.setSeed(Long.toString(OLD_SEED)))
            .createServer(properties)) {
            List<CrackClientGameTest.Target> targets = server.computeOnServer(CrackClientGameTest::liftingStarts);
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                server.runCommand("gamemode spectator @a");
                command(context, "chunkbasemod crack start");
                context.waitFor(mc -> crack(context).status().collecting(), 40);
                for (CrackClientGameTest.Target target : targets.subList(0, OLD_STRUCTURES)) {
                    visit(context, server, VersionedClientTests.chunks(connection), target);
                }
                oldStructures = crack(context).observations();
                command(context, "cbm seed set " + OLD_SEED);
                awaitStatus(context, status -> status.state() == SeedState.CONFIRMED, "the old world's seed confirmed");
                context.runOnClient(mc -> SeedSession.pins().orElseThrow().create("Old base", VanillaDimensions.OVERWORLD, 0, 64, 0,
                    Optional.empty()));
                oldWorld = crack(context).world();
            }
        }
        assertThat(oldStructures.size() >= OLD_STRUCTURES, "the old structures recorded: " + oldStructures);

        // The same address, a new world.
        try (TestDedicatedServerContext server = context.worldBuilder()
            .setUseConsistentSettings(false)
            .adjustSettings(settings -> settings.setSeed(Long.toString(NEW_SEED)))
            .createServer(properties)) {
            List<CrackClientGameTest.Target> targets = server.computeOnServer(CrackClientGameTest::liftingStarts);
            ChatLog.clear();
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                server.runCommand("gamemode spectator @a");
                assertThat(crack(context).world().equals(oldWorld), "the same server: " + crack(context).world() + " vs " + oldWorld);
                context.waitFor(mc -> SeedSession.worldChange().flatMap(WorldChange::notice).isPresent(), 20 * 30);
                WorldChange.Outcome outcome = SeedSession.worldChange().flatMap(WorldChange::notice).orElseThrow();
                LOGGER.info("[ChunkBaseModCrackTest] server reset: {}", outcome);
                assertThat(outcome.reason() == SeedProfiles.SetAsideWorld.Reason.WORLD_CHANGED && outcome.structures() == oldStructures.size()
                    && outcome.pins() == 1 && outcome.seed(), "the old world set aside: " + outcome);
                assertThat(crack(context).observations().stream().noneMatch(oldStructures::contains),
                    "the Crack starts clean: " + crack(context).observations());
                assertThat(crack(context).status().collecting(), "and still collects");
                assertThat(SeedSession.pins().orElseThrow().all().isEmpty(), "the old Pin set aside");
                SeedStatus unknown = awaitStatus(context, status -> status.state() == SeedState.UNKNOWN, "the rejected seed set aside");
                LOGGER.info("[ChunkBaseModCrackTest] after the reset: {}", unknown);
                String told = context.computeOnClient(mc -> I18n.get("chunkbasemod.world_change.changed"));
                context.waitFor(mc -> ChatLog.lines().stream().anyMatch(line -> line.getString().contains(told)), 40);

                openSeedMap(context);
                assertThat(context.computeOnClient(mc -> screen(mc).crackUndoButton().isPresent()), "Undo on the Crack panel");
                Path setAside = context.takeScreenshot("crack_server_reset_set_aside");
                LOGGER.info("[ChunkBaseModCrackTest] the old world set aside: {}", setAside.toAbsolutePath());
                click(context, SeedMapScreen::crackUndoButton);
                context.waitFor(mc -> crack(context).observations().containsAll(oldStructures), 40);
                assertThat(SeedSession.pins().orElseThrow().all().size() == 1, "the Pin back");
                closeScreen(context);

                // Both worlds mixed (the player said it was the same world): the Crack fails, then keeps this world's.
                for (CrackClientGameTest.Target target : targets) {
                    visit(context, server, VersionedClientTests.chunks(connection), target);
                }
                command(context, "cbm crack compute");
                context.waitFor(mc -> crack(context).status().computing(), 40);
                try {
                    context.waitFor(mc -> crack(context).status().progress().state() == CrackState.FAILED, CRACK_TIMEOUT_TICKS);
                } catch (AssertionError | RuntimeException e) {
                    throw new AssertionError("the mixed Crack did not fail: " + crack(context).status(), e);
                }
                openSeedMap(context);
                assertThat(context.computeOnClient(mc -> screen(mc).crackKeepThisWorldButton().isPresent()
                    && screen(mc).crackClearAllButton().isPresent()), "Keep only this world's structures and Clear all after the failure");
                Path failed = context.takeScreenshot("crack_server_reset_failed");
                LOGGER.info("[ChunkBaseModCrackTest] failed, mixing worlds: {}", failed.toAbsolutePath());
                click(context, SeedMapScreen::crackKeepThisWorldButton);
                context.waitFor(mc -> crack(context).observations().stream().noneMatch(oldStructures::contains), 40);
                long cracking = System.nanoTime();
                CrackClientGameTest.clickCrackButton(context, true);
                try {
                    context.waitFor(mc -> SeedSession.status().state() == SeedState.CONFIRMED, CRACK_TIMEOUT_TICKS);
                } catch (AssertionError | RuntimeException e) {
                    throw new AssertionError("new seed never confirmed: " + SeedSession.status() + ", Crack " + crack(context).status(), e);
                }
                SeedStatus confirmed = SeedSession.status();
                LOGGER.info("[ChunkBaseModCrackTest] the new world's seed: {} in {} s", confirmed, seconds(cracking));
                assertThat(confirmed.worldSeed().equals(OptionalLong.of(NEW_SEED)), "the new World Seed: " + confirmed);
                assertThat(confirmed.source().equals(Optional.of(SeedSource.CRACK)), "found by the Crack: " + confirmed);
                closeScreen(context);
            }
        }
        LOGGER.info("[ChunkBaseModCrackTest] server reset test done in {} s", seconds(started));
    }

    /** Clicks a button of the Crack panel with the mouse; it must be shown and enabled. */
    private static void click(ClientGameTestContext context, Function<SeedMapScreen, Optional<Button>> which) {
        double[] at = context.computeOnClient(mc -> {
            Button button = which.apply(screen(mc)).orElseThrow(() -> new AssertionError("expected: the button on the Crack panel"));
            assertThat(button.visible && button.active, button.getMessage().getString() + " shown and enabled");
            assertThat(button.getY() >= 0 && button.getY() + button.getHeight() <= screen(mc).height,
                button.getMessage().getString() + " on screen: y " + button.getY());
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(button.getX() + button.getWidth() / 2.0) * scale, (button.getY() + button.getHeight() / 2.0) * scale};
        });
        TestInput input = context.getInput();
        input.setCursorPos(at[0], at[1]);
        context.waitTick();
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }
}
