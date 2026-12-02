package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.crack.CrackState;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.fabric.crack.StructureObserver;
import dev.zeffut.chunkbasemod.fabric.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.fabric.seed.SeedSession;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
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
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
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
 * Acceptance test of the built-in Crack (ticket 16) on a real dedicated server with a default Overworld of a known
 * World Seed, the player never told the seed. The structures to visit are picked from vanilla's own structure
 * generation on that server (the STRUCTURE_STARTS of the lifting structures' potential start chunks, nearest regions
 * first); the player, in spectator, is teleported to each in turn. The structures recognised in the received chunks
 * are recorded for the Crack, survive a reconnect in the Seed Profile, and the Crack finds the World Seed, which Seed
 * Resolution confirms with source CRACK and the Seed Map draws. Opt-in, opens a game window:
 * {@code ./gradlew :fabric:runClientGameTest}.
 */
public class CrackClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    private static final int PER_KIND = 3;
    private static final int REGION_RADIUS = 16;
    /** Visits before the mid-test reconnect: four structures carry fewer than the 40 bits the lifting needs. */
    private static final int BEFORE_RECONNECT = 4;
    private static final int VISIT_TIMEOUT_TICKS = 20 * 60;
    private static final int CRACK_TIMEOUT_TICKS = 20 * 60 * 5;

    /** A structure the server started: its Observation and where to stand to receive its chunks. */
    record Target(StructureObservation observation, int x, int y, int z) {
    }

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

            long picking = System.nanoTime();
            List<Target> targets = server.computeOnServer(CrackClientGameTest::liftingStarts);
            LOGGER.info("[ChunkBaseModCrackTest] {} structures picked from the server's generation in {} s: {}", targets.size(),
                seconds(picking), targets.stream().map(Target::observation).toList());

            // First session: a few structures, recorded and kept in the Seed Profile, too few bits to crack.
            List<StructureObservation> recorded;
            long firstSession = System.nanoTime();
            try (TestDedicatedServerConnection connection = server.connect()) {
                connection.waitForChunksRender();
                server.runCommand("gamemode spectator @a");
                assertThat(SeedSession.status().state() == SeedState.UNKNOWN, "no seed on a new server");
                assertThat(SeedSession.crack().isPresent(), "the Crack runs in multiplayer");
                for (Target target : targets.subList(0, BEFORE_RECONNECT)) {
                    visit(context, server, connection, target);
                }
                recorded = crack(context).observations();
                assertThat(recorded.containsAll(targets.subList(0, BEFORE_RECONNECT).stream().map(Target::observation).toList()),
                    "the visited structures recorded: " + recorded);
                assertThat(crack(context).status().progress().state() == CrackState.NEED_MORE_DATA,
                    "not enough bits yet: " + crack(context).status());
            }
            LOGGER.info("[ChunkBaseModCrackTest] first session: {} structures recorded in {} s", recorded.size(), seconds(firstSession));

            // Reconnect: the Observations come back from the Seed Profile and the Crack goes on until it confirms the seed.
            long secondSession = System.nanoTime();
            try (TestDedicatedServerConnection connection = server.connect()) {
                connection.waitForChunksRender();
                List<StructureObservation> reloaded = crack(context).observations();
                assertThat(reloaded.containsAll(recorded), "Observations kept across the reconnect: " + reloaded + " vs " + recorded);
                int visited = BEFORE_RECONNECT;
                for (Target target : targets.subList(BEFORE_RECONNECT, targets.size())) {
                    if (SeedSession.status().state() == SeedState.CONFIRMED) {
                        break;
                    }
                    visit(context, server, connection, target);
                    visited++;
                }
                long cracking = System.nanoTime();
                SeedStatus confirmed;
                try {
                    context.waitFor(mc -> SeedSession.status().state() == SeedState.CONFIRMED, CRACK_TIMEOUT_TICKS);
                } catch (AssertionError | RuntimeException e) {
                    throw new AssertionError("seed never confirmed: " + SeedSession.status() + ", Crack " + crack(context).status(), e);
                }
                confirmed = SeedSession.status();
                LOGGER.info("[ChunkBaseModCrackTest] {} after {} visits, {} Observations ({}), {} s after the last visit, second session {} s",
                    confirmed, visited, crack(context).observations().size(), crack(context).status().perKind(), seconds(cracking),
                    seconds(secondSession));
                assertThat(confirmed.worldSeed().equals(OptionalLong.of(SEED)), "the server's World Seed: " + confirmed);
                assertThat(confirmed.source().equals(Optional.of(SeedSource.CRACK)), "found by the Crack: " + confirmed);

                // Every Observation is a structure the server really started there, found off the render thread.
                List<StructureObservation> observations = crack(context).observations();
                List<StructureObservation> wrong = server.computeOnServer(s -> notStarted(s, observations));
                assertThat(wrong.isEmpty(), "every Observation a real start chunk, wrong: " + wrong);
                assertThat(StructureObserver.THREAD_NAME.equals(SeedSession.structures().lastScanThread()),
                    "scans on the finder thread, last on " + SeedSession.structures().lastScanThread());

                openSeedMap(context);
                assertThat(context.computeOnClient(mc -> mc.gui.screen() instanceof SeedMapScreen screen
                    && screen.map() != null && screen.map().worldSeed() == SEED), "the Seed Map uses the cracked seed");
                awaitMapDrawn(context, "crack_seed_confirmed");
                closeScreen(context);
                recorded = observations;
            }

            // Final reconnect: the seed is remembered (and verified again), the Observations stay.
            try (TestDedicatedServerConnection connection = server.connect()) {
                connection.waitForChunksRender();
                SeedStatus again = awaitStatus(context, s -> s.state() == SeedState.CONFIRMED, "seed confirmed after reconnect");
                assertThat(again.worldSeed().equals(OptionalLong.of(SEED)) && again.source().equals(Optional.of(SeedSource.CRACK)),
                    "cracked seed remembered: " + again);
                List<StructureObservation> kept = crack(context).observations();
                assertThat(kept.containsAll(recorded), "Observations kept: " + kept);
            }
        }
        LOGGER.info("[ChunkBaseModCrackTest] done in {} s", seconds(started));
    }

    /** Teleports the player to the structure and waits until the Crack recorded it (or the seed is confirmed). */
    static void visit(ClientGameTestContext context, TestDedicatedServerContext server,
                              TestDedicatedServerConnection connection, Target target) {
        long started = System.nanoTime();
        server.runCommand("tp @a " + target.x() + " " + target.y() + " " + target.z());
        connection.waitForChunksDownload();
        try {
            context.waitFor(mc -> SeedSession.status().state() == SeedState.CONFIRMED
                || crack(context).observations().contains(target.observation()), VISIT_TIMEOUT_TICKS);
        } catch (AssertionError | RuntimeException e) {
            throw new AssertionError("structure not recognised: " + target + ", recorded " + crack(context).observations()
                + ", chunks scanned " + SeedSession.structures().chunksScanned(), e);
        }
        LOGGER.info("[ChunkBaseModCrackTest] {} recognised in {} s, Crack {}", target.observation(), seconds(started),
            crack(context).status().progress());
    }

    static CrackSession crack(ClientGameTestContext context) {
        return SeedSession.crack().orElseThrow(() -> new AssertionError("expected: the Crack running"));
    }

    /**
     * The lifting structures the server starts in the regions around the origin, {@link #PER_KIND} of each, the
     * kinds interleaved so that every visit adds bits; on the server thread.
     */
    static List<Target> liftingStarts(MinecraftServer server) {
        ServerLevel level = server.overworld();
        Registry<StructureSet> sets = server.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET);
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
                        ChunkPos chunk = placement.getPotentialStructureChunk(SEED, rx * placement.spacing(), rz * placement.spacing());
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
        Set<StructureObservation> real = observations.stream()
            .flatMap(o -> starts(server.overworld(), new ChunkPos(o.chunkX(), o.chunkZ())).stream().map(Target::observation))
            .collect(Collectors.toSet());
        return observations.stream().filter(o -> !real.contains(o)).sorted(Comparator.comparing(StructureObservation::toString)).toList();
    }

    static String seconds(long since) {
        return String.format("%.1f", (System.nanoTime() - since) / 1e9);
    }
}
