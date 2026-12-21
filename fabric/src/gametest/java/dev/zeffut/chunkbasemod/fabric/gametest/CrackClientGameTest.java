package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.crack.CrackState;
import dev.zeffut.chunkbasemod.crack.CrackStatus;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.client.crack.StructureObserver;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import org.slf4j.Logger;

import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.assertThat;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.awaitMapDrawn;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.awaitStatus;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.clearSeedProfiles;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.closeScreen;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.openSeedMap;

/**
 * Acceptance test of the built-in Crack (tickets 16 and 25) on a real dedicated server with a default Overworld of a
 * known World Seed, the player never told the seed. The structures to visit are picked from vanilla's own structure
 * generation on that server (the STRUCTURE_STARTS of the lifting structures' potential start chunks, nearest regions
 * first); the player, in spectator, is teleported to each in turn. The Crack is off until the player starts it with
 * the Seed Map's button (real clicks): a structure visited before is not recorded, then it is (the chunks around the
 * player are scanned again). The structures recognised are recorded, survive a reconnect in the Seed Profile (the
 * collection too), and the checklist follows them; "Crack the seed" stays greyed out until the lifting has its 40 bits,
 * nothing is computed until it is pressed, then the Crack finds the World Seed, which Seed Resolution confirms with
 * source CRACK and the Seed Map draws by itself. Opt-in, opens a game window: {@code ./gradlew :fabric:runClientGameTest}.
 */
public class CrackClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    private static final int PER_KIND = 3;
    private static final int REGION_RADIUS = 16;
    /** Visits before the mid-test reconnect: four structures carry fewer than the 40 bits the lifting needs. */
    private static final int BEFORE_RECONNECT = 4;
    private static final int VISIT_TIMEOUT_TICKS = 20 * 60;
    /** 15 min: the biome check of the World Seed candidates is about twice as slow before 26.3 (26.1.2: ~5 min). */
    private static final int CRACK_TIMEOUT_TICKS = 20 * 60 * 15;

    /** A structure the server started: its Observation and where to stand to receive its chunks. */
    record Target(StructureObservation observation, int x, int y, int z) {
    }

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

            long picking = System.nanoTime();
            List<Target> targets = server.computeOnServer(CrackClientGameTest::liftingStarts);
            LOGGER.info("[ChunkBaseModCrackTest] {} structures picked from the server's generation in {} s: {}", targets.size(),
                seconds(picking), targets.stream().map(Target::observation).toList());

            // First session: off by default, started from the Seed Map; a few structures, too few bits to crack.
            List<StructureObservation> recorded;
            long firstSession = System.nanoTime();
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                server.runCommand("gamemode spectator @a");
                assertThat(SeedSession.status().state() == SeedState.UNKNOWN, "no seed on a new server");
                assertThat(SeedSession.crack().isPresent(), "the Crack exists in multiplayer");
                assertThat(!crack(context).status().collecting(), "the Crack is off by default");
                Target first = targets.getFirst();
                server.runCommand("tp @a " + first.x() + " " + first.y() + " " + first.z());
                VersionedClientTests.chunks(connection).waitForChunksDownload();
                context.waitTicks(40);
                assertThat(crack(context).observations().isEmpty(), "no Observation before the start: " + crack(context).observations());

                openSeedMap(context);
                assertThat(context.computeOnClient(mc -> screen(mc).map() == null && screen(mc).crackStartStopButton().isPresent()),
                    "a Start the seed cracker button on the World Seed unknown page");
                Path off = context.takeScreenshot("crack_off");
                LOGGER.info("[ChunkBaseModCrackTest] Crack off: {}", off.toAbsolutePath());
                clickCrackButton(context, false);
                context.waitFor(mc -> crack(context).status().collecting(), 40);
                // The chunks already around the player are scanned again: the first structure gets recorded.
                awaitRecorded(context, first);
                closeScreen(context);
                for (Target target : targets.subList(1, BEFORE_RECONNECT)) {
                    visit(context, server, VersionedClientTests.chunks(connection), target);
                }
                recorded = crack(context).observations();
                assertThat(recorded.containsAll(targets.subList(0, BEFORE_RECONNECT).stream().map(Target::observation).toList()),
                    "the visited structures recorded: " + recorded);
                CrackStatus few = crack(context).status();
                assertThat(few.progress().state() == CrackState.NEED_MORE_DATA && !few.computing() && !few.requirements().met(),
                    "not enough bits yet, nothing computed: " + few);

                openSeedMap(context);
                assertThat(context.computeOnClient(mc -> screen(mc).crackComputeButton().map(button -> !button.active).orElse(false)),
                    "Crack the seed greyed out while no path is ready");
                Path checklist = context.takeScreenshot("crack_checklist_collecting");
                LOGGER.info("[ChunkBaseModCrackTest] checklist while collecting: {}", checklist.toAbsolutePath());
                closeScreen(context);
            }
            LOGGER.info("[ChunkBaseModCrackTest] first session: {} structures recorded in {} s", recorded.size(), seconds(firstSession));

            // Reconnect: the Observations and the collection come back from the Seed Profile; once the lifting has its
            // bits, nothing is computed until "Crack the seed" is pressed.
            long secondSession = System.nanoTime();
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                List<StructureObservation> reloaded = crack(context).observations();
                assertThat(reloaded.containsAll(recorded), "Observations kept across the reconnect: " + reloaded + " vs " + recorded);
                assertThat(crack(context).status().collecting(), "the collection kept across the reconnect");
                for (Target target : targets.subList(BEFORE_RECONNECT, targets.size())) {
                    visit(context, server, VersionedClientTests.chunks(connection), target);
                }
                CrackStatus ready = crack(context).status();
                assertThat(ready.requirements().liftingReady() && !ready.computing() && ready.hint() == CrackStatus.Hint.READY,
                    "the lifting path ready, nothing computed yet: " + ready);
                context.waitTicks(20);
                assertThat(SeedSession.status().state() == SeedState.UNKNOWN && crack(context).status().progress().state()
                    == CrackState.NEED_MORE_DATA, "no computation by itself: " + crack(context).status());

                openSeedMap(context);
                Path readyShot = context.takeScreenshot("crack_checklist_ready");
                LOGGER.info("[ChunkBaseModCrackTest] checklist, lifting path ready: {}", readyShot.toAbsolutePath());
                long cracking = System.nanoTime();
                clickCrackButton(context, true);
                assertThat(crack(context).status().computing(), "computing once Crack the seed is pressed: " + crack(context).status());
                assertThat(context.computeOnClient(mc -> screen(mc).crackComputeButton().map(button -> button.getMessage().getString())
                    .orElse("")).equals(context.computeOnClient(mc -> I18n.get("screen.chunkbasemod.crack.cancel"))), "the button turns into Cancel");
                try {
                    context.waitFor(mc -> SeedSession.status().state() == SeedState.CONFIRMED, CRACK_TIMEOUT_TICKS);
                } catch (AssertionError | RuntimeException e) {
                    throw new AssertionError("seed never confirmed: " + SeedSession.status() + ", Crack " + crack(context).status(), e);
                }
                SeedStatus confirmed = SeedSession.status();
                LOGGER.info("[ChunkBaseModCrackTest] {} after {} visits, {} Observations ({}), {} s after Crack the seed, second session {} s",
                    confirmed, targets.size(), crack(context).observations().size(), crack(context).status().perKind(), seconds(cracking),
                    seconds(secondSession));
                assertThat(confirmed.worldSeed().equals(OptionalLong.of(SEED)), "the server's World Seed: " + confirmed);
                assertThat(confirmed.source().equals(Optional.of(SeedSource.CRACK)), "found by the Crack: " + confirmed);

                // Every Observation is a structure the server really started there, found off the render thread.
                List<StructureObservation> observations = crack(context).observations();
                List<StructureObservation> wrong = server.computeOnServer(s -> notStarted(s, observations));
                assertThat(wrong.isEmpty(), "every Observation a real start chunk, wrong: " + wrong);
                assertThat(StructureObserver.THREAD_NAME.equals(SeedSession.structures().lastScanThread()),
                    "scans on the finder thread, last on " + SeedSession.structures().lastScanThread());

                // The open Seed Map switches to the map by itself once the seed is confirmed.
                context.waitFor(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen screen && screen.map() != null
                    && screen.map().worldSeed() == SEED, MultiplayerSeedClientGameTest.TIMEOUT_TICKS);
                awaitMapDrawn(context, "crack_seed_confirmed");
                closeScreen(context);
                recorded = observations;
            }

            // Final reconnect: the seed is remembered (and verified again), the Observations stay.
            try (var connection = server.connect()) {
                VersionedClientTests.chunks(connection).waitForChunksRender();
                SeedStatus again = awaitStatus(context, s -> s.state() == SeedState.CONFIRMED, "seed confirmed after reconnect");
                assertThat(again.worldSeed().equals(OptionalLong.of(SEED)) && again.source().equals(Optional.of(SeedSource.CRACK)),
                    "cracked seed remembered: " + again);
                List<StructureObservation> kept = crack(context).observations();
                assertThat(kept.containsAll(recorded), "Observations kept: " + kept);
                assertThat(!crack(context).status().computing(), "nothing computed once the seed is confirmed");
            }
        }
        LOGGER.info("[ChunkBaseModCrackTest] done in {} s", seconds(started));
    }

    static SeedMapScreen screen(Minecraft mc) {
        if (VersionedScreens.current(mc) instanceof SeedMapScreen screen) {
            return screen;
        }
        throw new AssertionError("expected: the Seed Map screen, got " + VersionedScreens.current(mc));
    }

    /**
     * Clicks the seed cracker's button with the mouse: "Crack the seed" / "Cancel" if {@code compute}, else "Start the
     * seed cracker" / "Stop". It must be shown and enabled.
     */
    static void clickCrackButton(ClientGameTestContext context, boolean compute) {
        double[] at = context.computeOnClient(mc -> {
            Button button = (compute ? screen(mc).crackComputeButton() : screen(mc).crackStartStopButton())
                .orElseThrow(() -> new AssertionError("expected: the seed cracker's buttons"));
            assertThat(button.visible && button.active, button.getMessage().getString() + " shown and enabled");
            int screenHeight = screen(mc).height;
            assertThat(button.getY() >= 0 && button.getY() + button.getHeight() <= screenHeight,
                button.getMessage().getString() + " on screen: y " + button.getY() + " of " + screenHeight);
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(button.getX() + button.getWidth() / 2.0) * scale, (button.getY() + button.getHeight() / 2.0) * scale};
        });
        TestInput input = context.getInput();
        input.setCursorPos(at[0], at[1]);
        context.waitTick();
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    /** Waits until the Crack recorded the structure (or the seed is confirmed). */
    static void awaitRecorded(ClientGameTestContext context, Target target) {
        try {
            context.waitFor(mc -> SeedSession.status().state() == SeedState.CONFIRMED
                || crack(context).observations().contains(target.observation()), VISIT_TIMEOUT_TICKS);
        } catch (AssertionError | RuntimeException e) {
            throw new AssertionError("structure not recognised: " + target + ", recorded " + crack(context).observations()
                + ", chunks scanned " + SeedSession.structures().chunksScanned(), e);
        }
    }

    /** Teleports the player to the structure and waits until the Crack recorded it (or the seed is confirmed). */
    static void visit(ClientGameTestContext context, TestDedicatedServerContext server,
                              ChunkWaits chunks, Target target) {
        long started = System.nanoTime();
        server.runCommand("tp @a " + target.x() + " " + target.y() + " " + target.z());
        chunks.waitForChunksDownload();
        awaitRecorded(context, target);
        LOGGER.info("[ChunkBaseModCrackTest] {} recognised in {} s, Crack {}", target.observation(), seconds(started),
            crack(context).status().progress());
    }

    static CrackSession crack(ClientGameTestContext context) {
        return SeedSession.crack().orElseThrow(() -> new AssertionError("expected: the Crack of the server"));
    }

    /**
     * The lifting structures the server (of any World Seed) starts in the regions around the origin, {@link #PER_KIND} of each, the
     * kinds interleaved so that every visit adds bits; on the server thread.
     */
    static List<Target> liftingStarts(MinecraftServer server) {
        return liftingStarts(server.overworld());
    }

    /** {@link #liftingStarts(MinecraftServer)} in {@code level}, a level generated like the Overworld. */
    static List<Target> liftingStarts(ServerLevel level) {
        Registry<StructureSet> sets = level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET);
        Map<StructureObservation.Kind, List<Target>> perKind = new EnumMap<>(StructureObservation.Kind.class);
        for (Map.Entry<StructureObservation.Kind, net.minecraft.resources.ResourceKey<StructureSet>> set
            : StructureFindersGameTest.SETS.entrySet()) {
            if (!set.getKey().lifting()) {
                continue;
            }
            RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement) sets.getOrThrow(set.getValue()).value().placement();
            List<Target> found = new ArrayList<>();
            for (int ring = 0; ring <= REGION_RADIUS && found.size() < PER_KIND; ring++) {
                for (int rz = -ring; rz <= ring && found.size() < PER_KIND; rz++) {
                    for (int rx = -ring; rx <= ring && found.size() < PER_KIND; rx++) {
                        if (Math.max(Math.abs(rx), Math.abs(rz)) != ring) {
                            continue;
                        }
                        ChunkPos chunk = placement.getPotentialStructureChunk(level.getSeed(), rx * placement.spacing(), rz * placement.spacing());
                        starts(level, chunk).stream().filter(t -> t.observation().kind() == set.getKey()).findFirst().ifPresent(found::add);
                    }
                }
            }
            assertThat(found.size() == PER_KIND, PER_KIND + " " + set.getKey() + " near the origin, found " + found);
            perKind.put(set.getKey(), found);
        }
        List<Target> interleaved = new ArrayList<>();
        for (int i = 0; i < PER_KIND; i++) {
            for (List<Target> targets : perKind.values()) {
                interleaved.add(targets.get(i));
            }
        }
        return interleaved;
    }

    private static List<Target> starts(ServerLevel level, ChunkPos chunk) {
        Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        List<Target> targets = new ArrayList<>();
        level.getChunk(chunk.x(), chunk.z(), ChunkStatus.STRUCTURE_STARTS).getAllStarts().forEach((structure, start) -> {
            if (start.isValid()) {
                structures.getResourceKey(structure).map(StructureFindersGameTest.STRUCTURES::get).ifPresent(kind -> {
                    BoundingBox box = start.getBoundingBox();
                    targets.add(new Target(new StructureObservation(kind, start.getChunkPos().x(), start.getChunkPos().z()),
                        box.getCenter().getX(), box.getCenter().getY() + 16, box.getCenter().getZ()));
                });
            }
        });
        return targets;
    }

    /** The Observations that name no structure the server started of that kind in that chunk. */
    static List<StructureObservation> notStarted(MinecraftServer server, List<StructureObservation> observations) {
        return notStarted(server.overworld(), observations);
    }

    /** {@link #notStarted(MinecraftServer, List)} in {@code level}. */
    static List<StructureObservation> notStarted(ServerLevel level, List<StructureObservation> observations) {
        Set<StructureObservation> real = observations.stream()
            .flatMap(o -> starts(level, new ChunkPos(o.chunkX(), o.chunkZ())).stream().map(Target::observation))
            .collect(Collectors.toSet());
        return observations.stream().filter(o -> !real.contains(o)).sorted(Comparator.comparing(StructureObservation::toString)).toList();
    }

    static String seconds(long since) {
        return String.format("%.1f", (System.nanoTime() - since) / 1e9);
    }
}
