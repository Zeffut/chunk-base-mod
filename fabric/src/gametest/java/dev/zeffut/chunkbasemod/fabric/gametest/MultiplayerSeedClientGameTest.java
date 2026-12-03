package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.fabric.ChunkBaseModFabricClient;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.registries.Registries;
import org.slf4j.Logger;

/**
 * Seed Resolution in multiplayer, on a real dedicated server with a default (vanilla) Overworld of a known World
 * Seed (ticket 04). Without a seed the Seed Map explains how to get one; a wrong typed seed is rejected by the
 * Hashed Seed of the Login packet; the right one is confirmed, survives the biome Observations of the client-loaded
 * chunks, draws the map, and is still known after a reconnect thanks to the Seed Profile; {@code forget} clears it.
 * Opt-in, opens a game window: {@code ./gradlew :fabric:runClientGameTest}.
 */
public class MultiplayerSeedClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    static final int TIMEOUT_TICKS = 20 * 60;

    @Override
    public void runTest(ClientGameTestContext context) {
        clearSeedProfiles();
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withCrackAutoCollect(false)));
        assertNoAmbiguousCommands();
        try (TestDedicatedServerContext server = context.worldBuilder()
            .setUseConsistentSettings(false)
            .adjustSettings(settings -> settings.setSeed(Long.toString(SEED)))
            .createServer()) {

            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                assertThat(SeedSession.status().state() == SeedState.UNKNOWN, "no seed on a new server");
                openSeedMap(context);
                assertThat(context.computeOnClient(mc -> ((SeedMapScreen) VersionedScreens.current(mc)).map() == null),
                    "no map without a World Seed");
                double coverage = biomeCoverage(read(context.takeScreenshot("multiplayer_seed_unknown")),
                    Set.of(0x2C5FC8, 0x91BD59, 0x1D3F8A)); // ocean, plains, deep ocean: common map colours
                assertThat(coverage < 0.01, "no biome drawn without a World Seed, got " + coverage);

                // The Crack exists but is off by default (ticket 25): nothing recorded until the player starts it.
                assertThat(SeedSession.crack().isPresent(), "the Crack exists on a server without a World Seed");
                assertThat(context.computeOnClient(mc -> !SeedSession.crack().orElseThrow().status().collecting()),
                    "the Crack is off by default");
                // The Settings tab's automatic collection starts it, and stops it when turned off again.
                SettingsClientGameTest.clickWidget(context, "screen.chunkbasemod.tab.settings");
                SettingsClientGameTest.clickWidget(context, "chunkbasemod.settings.crack_auto");
                context.waitFor(mc -> SeedSession.crack().orElseThrow().status().collecting(), 40);
                SettingsClientGameTest.clickWidget(context, "chunkbasemod.settings.crack_auto");
                context.waitFor(mc -> !SeedSession.crack().orElseThrow().status().collecting(), 40);
                LOGGER.info("[ChunkBaseModClientTest] automatic collection turned on and off from the Settings tab");
                closeScreen(context);

                // The commands: start, compute refused without enough structures, stop.
                command(context, "cbm crack start");
                context.waitFor(mc -> SeedSession.crack().orElseThrow().status().collecting(), 40);
                command(context, "chunkbasemod crack compute");
                context.waitTicks(10);
                assertThat(context.computeOnClient(mc -> !SeedSession.crack().orElseThrow().status().computing()),
                    "compute refused without the structures a path needs");
                command(context, "chunkbasemod crack stop");
                context.waitFor(mc -> !SeedSession.crack().orElseThrow().status().collecting(), 40);

                // A wrong seed, typed with the short alias /cbm: only the Hashed Seed read from the Login packet can
                // reject it this early.
                command(context, "cbm seed 1");
                SeedStatus wrong = awaitStatus(context, s -> s.state() == SeedState.REJECTED, "seed 1 rejected");
                assertThat(wrong.reason().equals(Optional.of(SeedStatus.Reason.HASHED_SEED_MISMATCH)), "rejected by the Hashed Seed: " + wrong);

                // The right seed, typed as text-free number: confirmed, and the observed biomes agree.
                command(context, "chunkbasemod seed " + SEED);
                awaitStatus(context, s -> s.state() == SeedState.CONFIRMED && s.worldSeed().equals(OptionalLong.of(SEED)), "seed confirmed");
                SeedStatus observed = awaitStatus(context, s -> s.biomesChecked() >= 16, "16 biome Observations");
                assertThat(observed.state() == SeedState.CONFIRMED, "still confirmed after the biome check: " + observed);
                LOGGER.info("[ChunkBaseModClientTest] multiplayer seed {} after {} biomes, {} mismatches",
                    observed.state(), observed.biomesChecked(), observed.biomeMismatches());

                openSeedMap(context);
                assertThat(context.computeOnClient(mc -> {
                    SeedMapScreen screen = (SeedMapScreen) VersionedScreens.current(mc);
                    return screen.map() != null && screen.map().worldSeed() == SEED;
                }), "the Seed Map uses the resolved seed");
                awaitMapDrawn(context, "multiplayer_seed_confirmed");
                closeScreen(context);
            }

            // Reconnect: the Seed Profile brings the seed back, verified again against the new Login packet.
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                SeedStatus again = awaitStatus(context, s -> s.state() == SeedState.CONFIRMED, "seed confirmed after reconnect");
                assertThat(again.worldSeed().equals(OptionalLong.of(SEED)), "same seed after reconnect: " + again);
                assertThat(again.source().equals(Optional.of(SeedSource.MANUAL)), "source kept after reconnect: " + again);
                openSeedMap(context);
                awaitMapDrawn(context, "multiplayer_seed_after_reconnect");

                // Forgetting while the map is open turns the screen into the explanation.
                command(context, "chunkbasemod seed forget");
                awaitStatus(context, s -> s.state() == SeedState.UNKNOWN, "seed forgotten");
                context.waitFor(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen screen && screen.map() == null, TIMEOUT_TICKS);
                closeScreen(context);
            }
        }
    }

    /**
     * Brigadier finds no two sibling nodes of {@code /chunkbasemod} (or {@code /cbm}) that would both accept the same
     * input: {@code seed forget} and {@code seed <number>} once clashed (ticket 25).
     */
    private static void assertNoAmbiguousCommands() {
        CommandDispatcher<FabricClientCommandSource> dispatcher = new CommandDispatcher<>();
        ChunkBaseModFabricClient.COMMANDS.register(dispatcher);
        List<String> ambiguities = new ArrayList<>();
        dispatcher.findAmbiguities((parent, child, sibling, inputs) ->
            ambiguities.add(child.getName() + " / " + sibling.getName() + " on " + inputs));
        assertThat(ambiguities.isEmpty(), "no ambiguous commands: " + ambiguities);
    }

    static void command(ClientGameTestContext context, String command) {
        context.runOnClient(mc -> mc.player.connection.sendCommand(command));
    }

    static SeedStatus awaitStatus(ClientGameTestContext context, Predicate<SeedStatus> condition, String what) {
        try {
            context.waitFor(mc -> condition.test(SeedSession.status()), TIMEOUT_TICKS);
        } catch (AssertionError | RuntimeException e) {
            throw new AssertionError("expected: " + what + ", status " + SeedSession.status(), e);
        }
        return SeedSession.status();
    }

    static void openSeedMap(ClientGameTestContext context) {
        context.getInput().pressKey(KeyMapping.get("key.chunkbasemod.open_seed_map"));
        context.waitForScreen(SeedMapScreen.class);
        context.waitTicks(5);
    }

    static void closeScreen(ClientGameTestContext context) {
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitFor(mc -> VersionedScreens.current(mc) == null);
    }

    static void awaitMapDrawn(ClientGameTestContext context, String name) {
        awaitMapDrawn(context, name, 0.6);
    }

    /** As {@link #awaitMapDrawn(ClientGameTestContext, String)}, with the share of biome pixels expected. */
    static void awaitMapDrawn(ClientGameTestContext context, String name, double minCoverage) {
        Set<Integer> colours = biomeColours(context);
        double coverage = 0;
        for (int attempt = 0; attempt < 30; attempt++) {
            context.waitTicks(10);
            coverage = biomeCoverage(SeedMapScreenClientGameTest.mapArea(context, read(context.takeScreenshot(name))), colours);
            if (coverage >= minCoverage) {
                LOGGER.info("[ChunkBaseModClientTest] {}: {}% biome pixels", name, Math.round(coverage * 100));
                return;
            }
        }
        throw new AssertionError(name + ": map never drawn, biome pixels " + Math.round(coverage * 100) + "%");
    }

    private static Set<Integer> biomeColours(ClientGameTestContext context) {
        return context.computeOnClient(mc -> mc.level.registryAccess().lookupOrThrow(Registries.BIOME)
            .listElementIds().map(key -> SeedSession.settings().get().palette().argb(key.identifier().toString()) & 0xFFFFFF).collect(Collectors.toSet()));
    }

    private static double biomeCoverage(BufferedImage image, Set<Integer> colours) {
        long hits = 0, total = 0;
        for (int y = 0; y < image.getHeight(); y += 2) {
            for (int x = 0; x < image.getWidth(); x += 2) {
                total++;
                if (colours.contains(image.getRGB(x, y) & 0xFFFFFF)) {
                    hits++;
                }
            }
        }
        return (double) hits / total;
    }

    /** Seed Profiles of earlier runs live in this test run directory's config; start from none. */
    static void clearSeedProfiles() {
        Path profiles = FabricLoader.getInstance().getConfigDir().resolve(Constants.MOD_ID).resolve("profiles");
        if (!Files.isDirectory(profiles)) {
            return;
        }
        try (Stream<Path> files = Files.walk(profiles)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        } catch (IOException e) {
            throw new AssertionError("cannot clear " + profiles, e);
        }
    }

    private static BufferedImage read(Path path) {
        try {
            return ImageIO.read(path.toFile());
        } catch (IOException e) {
            throw new AssertionError("cannot read screenshot " + path, e);
        }
    }

    static void assertThat(boolean condition, String expectation) {
        if (!condition) {
            throw new AssertionError("expected: " + expectation);
        }
    }
}
