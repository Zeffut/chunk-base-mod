package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.crack.Crack;
import dev.zeffut.chunkbasemod.crack.CrackProgress;
import dev.zeffut.chunkbasemod.crack.CrackState;
import dev.zeffut.chunkbasemod.crack.PillarObservation;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.SeedResolution;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Known-answer test of the Crack (tickets 15 and 17): for fixed World Seeds, the structures the server really
 * generates (BIOMES then STRUCTURE_STARTS chunk steps on ProtoChunks, normal world preset, same seed) and the Hashed
 * Seed the server computes ({@link BiomeManager#obfuscateSeed}) are given to the Crack, which must find exactly that
 * World Seed. Structures are collected region by region around the origin, as a player exploring would see them. The
 * filters (buried treasures, ocean monuments, trial chambers in the Overworld, end cities in the End) must narrow
 * down the Structure Seeds a few lifting structures leave, and keep the World Seed found exact. With the End's pillars
 * as vanilla computes them for the seed (ticket 18), real structures under the lifting's 40 bits but past 32 give the
 * exact World Seed through the 2^32 search. With a spoofed Hashed Seed, or none (ticket 19), the biomes the server
 * generates (BIOMES chunk step) at the points a player would see give the upper 16 bits instead, exactly.
 */
public class CrackKnownAnswerGameTest {

    /** Regions searched per Feature Kind (structures are biome-bound, so some regions have none). */
    private static final int REGION_RADIUS = 16;
    /** Structures of one kind kept at most: a player crack has a handful, not hundreds. */
    private static final int MAX_PER_KIND = 3;

    private static final Map<StructureObservation.Kind, ResourceKey<StructureSet>> SETS = new EnumMap<>(Map.of(
        StructureObservation.Kind.DESERT_PYRAMID, BuiltinStructureSets.DESERT_PYRAMIDS,
        StructureObservation.Kind.JUNGLE_PYRAMID, BuiltinStructureSets.JUNGLE_TEMPLES,
        StructureObservation.Kind.SWAMP_HUT, BuiltinStructureSets.SWAMP_HUTS,
        StructureObservation.Kind.IGLOO, BuiltinStructureSets.IGLOOS,
        StructureObservation.Kind.SHIPWRECK, BuiltinStructureSets.SHIPWRECKS));
    private static final Map<StructureObservation.Kind, ResourceKey<StructureSet>> FILTER_SETS = new EnumMap<>(Map.of(
        StructureObservation.Kind.BURIED_TREASURE, BuiltinStructureSets.BURIED_TREASURES,
        StructureObservation.Kind.OCEAN_MONUMENT, BuiltinStructureSets.OCEAN_MONUMENTS,
        StructureObservation.Kind.TRIAL_CHAMBERS, BuiltinStructureSets.TRIAL_CHAMBERS,
        StructureObservation.Kind.END_CITY, BuiltinStructureSets.END_CITIES));
    private static final Map<ResourceKey<Structure>, StructureObservation.Kind> STRUCTURES = Map.ofEntries(
        Map.entry(BuiltinStructures.DESERT_PYRAMID, StructureObservation.Kind.DESERT_PYRAMID),
        Map.entry(BuiltinStructures.JUNGLE_TEMPLE, StructureObservation.Kind.JUNGLE_PYRAMID),
        Map.entry(BuiltinStructures.SWAMP_HUT, StructureObservation.Kind.SWAMP_HUT),
        Map.entry(BuiltinStructures.IGLOO, StructureObservation.Kind.IGLOO),
        Map.entry(BuiltinStructures.SHIPWRECK, StructureObservation.Kind.SHIPWRECK),
        Map.entry(BuiltinStructures.SHIPWRECK_BEACHED, StructureObservation.Kind.SHIPWRECK),
        Map.entry(BuiltinStructures.BURIED_TREASURE, StructureObservation.Kind.BURIED_TREASURE),
        Map.entry(BuiltinStructures.OCEAN_MONUMENT, StructureObservation.Kind.OCEAN_MONUMENT),
        Map.entry(BuiltinStructures.TRIAL_CHAMBERS, StructureObservation.Kind.TRIAL_CHAMBERS),
        Map.entry(BuiltinStructures.END_CITY, StructureObservation.Kind.END_CITY));
    /** Filter structures of one kind kept. */
    private static final int FILTERS_PER_KIND = 2;
    /** Buried treasures are searched chunk by chunk in this radius around the origin. */
    private static final int TREASURE_RADIUS = 96;
    /**
     * Wall-clock time a Crack has to find the World Seed. Alone, each takes seconds to a minute; all of them run at once
     * on shared cores, possibly beside another heavy build, so the margin is wide. Ticks are no budget: unthrottled,
     * the 18,000 ticks of 15 game minutes went by in 6 s.
     */
    private static final Duration DEADLINE = Duration.ofMinutes(10);

    @GameTest(maxTicks = WallClock.NO_TICK_LIMIT)
    public void crackFindsSeed8675309(GameTestHelper helper) {
        crackKnownAnswer(helper, 8675309L);
    }

    @GameTest(maxTicks = WallClock.NO_TICK_LIMIT)
    public void crackFindsNegativeSeed(GameTestHelper helper) {
        crackKnownAnswer(helper, -4530634556500121041L);
    }

    @GameTest(maxTicks = WallClock.NO_TICK_LIMIT)
    public void filtersNarrowDownSeed8675309(GameTestHelper helper) {
        filtersKnownAnswer(helper, 8675309L);
    }

    @GameTest(maxTicks = WallClock.NO_TICK_LIMIT)
    public void filtersNarrowDownNegativeSeed(GameTestHelper helper) {
        filtersKnownAnswer(helper, -4530634556500121041L);
    }

    @GameTest(maxTicks = WallClock.NO_TICK_LIMIT)
    public void pillarsCrackSeed8675309(GameTestHelper helper) {
        pillarsKnownAnswer(helper, 8675309L);
    }

    @GameTest(maxTicks = WallClock.NO_TICK_LIMIT)
    public void pillarsCrackNegativeSeed(GameTestHelper helper) {
        pillarsKnownAnswer(helper, -4530634556500121041L);
    }

    @GameTest(maxTicks = WallClock.NO_TICK_LIMIT)
    public void biomesCrackSeed8675309WithASpoofedHashedSeed(GameTestHelper helper) {
        biomesKnownAnswer(helper, 8675309L, OptionalLong.of(BiomeManager.obfuscateSeed(8675309L) ^ 0x5EED));
    }

    @GameTest(maxTicks = WallClock.NO_TICK_LIMIT)
    public void biomesCrackNegativeSeedWithoutHashedSeed(GameTestHelper helper) {
        biomesKnownAnswer(helper, -4530634556500121041L, OptionalLong.empty());
    }

    /**
     * The structures really generated around the origin, a wrong Hashed Seed or none, and 32 biome Observations the
     * server's BIOMES step generates on a 160-block grid around the origin (as a player exploring sees them): the
     * Crack must propose exactly the World Seed, and Seed Resolution then holds it as a Candidate (Hashed Seed spoofed)
     * or Confirmed (no Hashed Seed).
     */
    private static void biomesKnownAnswer(GameTestHelper helper, long worldSeed, OptionalLong hashedSeed) {
        Server overworld = new Server(helper, worldSeed, LevelStem.OVERWORLD);
        // With the Overworld's filters too: fewer Structure Seeds to check, so the test stays short under load.
        List<StructureObservation> generated = new ArrayList<>(overworld.generatedStructures());
        generated.addAll(overworld.filterStructures());
        SeedResolution resolution;
        try {
            Path profiles = Files.createTempDirectory("chunkbasemod-biomes-crack");
            resolution = SeedResolution.start(PlayedWorld.server("spoofed.example.net"), new SeedProfiles(profiles), Runnable::run);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        hashedSeed.ifPresent(resolution::hashedSeed);
        for (int i = 0; i < 32; i++) {
            int x = (i % 8) * 160 - 600 + 8, z = (i / 8) * 160 - 600 + 8, y = 64;
            resolution.observeBiome(x, y, z, overworld.generatedBiome(x, y, z));
        }

        List<List<Long>> proposed = new CopyOnWriteArrayList<>();
        Crack crack = Crack.start(seeds -> {
            proposed.add(seeds);
            resolution.propose(SeedSource.CRACK, seeds);
        }, Math.max(1, Runtime.getRuntime().availableProcessors() / 2), resolution.biomeCheck());
        long started = System.nanoTime();
        generated.forEach(crack::observe);
        hashedSeed.ifPresent(crack::hashedSeed);

        WallClock.succeedWithin(helper, DEADLINE, () -> {
            CrackProgress progress = crack.progress();
            if (progress.state() == CrackState.FAILED || progress.state() == CrackState.CANCELLED) {
                crack.close();
                throw WallClock.stop(helper, "seed " + worldSeed + ": crack ended " + progress);
            }
            helper.assertTrue(progress.state() == CrackState.FOUND, "crack still " + progress);
            // The Seed Candidate is proposed, and verified, just after the Crack says FOUND.
            helper.assertTrue(resolution.status().worldSeed().isPresent(), "not proposed yet " + resolution.status());
        }, () -> {
            CrackProgress progress = crack.progress();
            Constants.LOG.info("[ChunkBaseModCrack] seed {}, Hashed Seed {}: biome check of {} Structure Seeds ({} World Seeds) in {} s,"
                    + " proposed {}, resolution {}", worldSeed, hashedSeed, progress.structureSeedCandidates(), progress.biomeToCheck(),
                String.format("%.1f", (System.nanoTime() - started) / 1e9), proposed, resolution.status());
            crack.close();
            helper.assertTrue(proposed.equals(List.of(List.of(worldSeed))), "seed " + worldSeed + ": proposed " + proposed);
            SeedStatus status = resolution.status();
            helper.assertTrue(status.worldSeed().equals(OptionalLong.of(worldSeed)), "resolution " + status);
            helper.assertTrue(hashedSeed.isPresent()
                    ? status.state() == SeedState.CANDIDATE && status.reason().equals(Optional.of(SeedStatus.Reason.HASHED_SEED_SPOOFED))
                    : status.state() == SeedState.CONFIRMED,
                "resolution " + status);
        });
    }

    /**
     * The pillars of the seed and the first structures really generated around the origin, taken until they carry
     * 32 bits, under the lifting's 40: only the pillars path can find the World Seed, and it must be exactly it.
     */
    private static void pillarsKnownAnswer(GameTestHelper helper, long worldSeed) {
        List<StructureObservation> few = new ArrayList<>();
        for (StructureObservation o : new Server(helper, worldSeed, LevelStem.OVERWORLD).generatedStructures()) {
            if (CrackProgress.liftingBits(few) >= CrackProgress.PILLAR_BITS_NEEDED) {
                break;
            }
            few.add(o);
        }
        helper.assertTrue(CrackProgress.liftingBits(few) < CrackProgress.LIFTING_BITS_NEEDED, "seed " + worldSeed + ": " + few);
        PillarObservation pillars = new PillarObservation(EndPillarsFinderGameTest.vanillaSpikes(worldSeed).stream()
            .map(spike -> spike.getHeight()).toList());

        List<List<Long>> proposed = new CopyOnWriteArrayList<>();
        Crack crack = Crack.start(proposed::add);
        few.forEach(crack::observe);
        crack.hashedSeed(BiomeManager.obfuscateSeed(worldSeed));
        long started = System.nanoTime();
        crack.observe(pillars);
        Constants.LOG.info("[ChunkBaseModCrack] seed {}: pillars {} (pillar seeds {}) and {} structures ({} bits)", worldSeed,
            pillars.heights(), crack.progress().pillarSeeds(), few, String.format("%.1f", crack.progress().baseBits()));

        WallClock.succeedWithin(helper, DEADLINE, () -> {
            CrackProgress progress = crack.progress();
            if (progress.state() == CrackState.FAILED || progress.state() == CrackState.CANCELLED) {
                crack.close();
                throw WallClock.stop(helper, "seed " + worldSeed + ": crack ended " + progress);
            }
            helper.assertTrue(progress.state() == CrackState.FOUND, "crack still " + progress);
        }, () -> {
            Constants.LOG.info("[ChunkBaseModCrack] seed {}: pillars path {} in {} s, proposed {}", worldSeed, crack.progress(),
                String.format("%.1f", (System.nanoTime() - started) / 1e9), proposed);
            crack.close();
            helper.assertTrue(proposed.equals(List.of(List.of(worldSeed))), "seed " + worldSeed + ": proposed " + proposed);
        });
    }

    /**
     * One lifting structure of each kind leaves thousands of Structure Seeds; the same structures with the filters
     * really generated around the origin leave fewer, and the World Seed found is still exactly the right one.
     */
    private static void filtersKnownAnswer(GameTestHelper helper, long worldSeed) {
        Server overworld = new Server(helper, worldSeed, LevelStem.OVERWORLD);
        List<StructureObservation> lifting = new ArrayList<>();
        Set<StructureObservation.Kind> kinds = EnumSet.noneOf(StructureObservation.Kind.class);
        for (StructureObservation o : overworld.generatedStructures()) {
            if (kinds.add(o.kind())) {
                lifting.add(o);
            }
        }
        List<StructureObservation> filters = new ArrayList<>(overworld.filterStructures());
        filters.addAll(new Server(helper, worldSeed, LevelStem.END).filterStructures());
        Map<StructureObservation.Kind, Integer> filterKinds = new EnumMap<>(StructureObservation.Kind.class);
        filters.forEach(o -> filterKinds.merge(o.kind(), 1, Integer::sum));
        helper.assertTrue(filterKinds.size() == FILTER_SETS.size(), "seed " + worldSeed + ": not every filter generated: " + filterKinds);

        List<List<Long>> proposedWithout = new CopyOnWriteArrayList<>();
        List<List<Long>> proposedWith = new CopyOnWriteArrayList<>();
        Crack without = Crack.start(proposedWithout::add);
        Crack with = Crack.start(proposedWith::add);
        long hashedSeed = BiomeManager.obfuscateSeed(worldSeed);
        lifting.forEach(without::observe);
        without.hashedSeed(hashedSeed);
        filters.forEach(with::observe);
        lifting.forEach(with::observe);
        with.hashedSeed(hashedSeed);
        long started = System.nanoTime();

        WallClock.succeedWithin(helper, DEADLINE, () -> {
            CrackProgress a = without.progress(), b = with.progress();
            for (CrackProgress p : List.of(a, b)) {
                if (p.state() == CrackState.FAILED || p.state() == CrackState.CANCELLED) {
                    without.close();
                    with.close();
                    throw WallClock.stop(helper, "seed " + worldSeed + ": crack ended " + p);
                }
            }
            helper.assertTrue(a.structureSeedCandidates() > 0 && a.state() != CrackState.RUNNING, "lifting only still " + a);
            helper.assertTrue(b.state() == CrackState.FOUND, "with filters still " + b);
        }, () -> {
            CrackProgress a = without.progress(), b = with.progress();
            Constants.LOG.info("[ChunkBaseModCrack] seed {}: lifting {} -> {} Structure Seeds ({}); with filters {} -> {} ({}), in {} s",
                worldSeed, lifting, a.structureSeedCandidates(), a.state(), filterKinds, b.structureSeedCandidates(), b.state(),
                String.format("%.1f", (System.nanoTime() - started) / 1e9));
            without.close();
            with.close();
            helper.assertTrue(b.structureSeedCandidates() < a.structureSeedCandidates(),
                "seed " + worldSeed + ": filters left " + b.structureSeedCandidates() + " of " + a.structureSeedCandidates());
            helper.assertTrue(proposedWith.equals(List.of(List.of(worldSeed))), "seed " + worldSeed + ": proposed " + proposedWith);
        });
    }

    private static void crackKnownAnswer(GameTestHelper helper, long worldSeed) {
        List<StructureObservation> generated = new Server(helper, worldSeed, LevelStem.OVERWORLD).generatedStructures();
        Map<StructureObservation.Kind, Integer> perKind = new EnumMap<>(StructureObservation.Kind.class);
        generated.forEach(o -> perKind.merge(o.kind(), 1, Integer::sum));
        helper.assertTrue(perKind.size() == SETS.size(),
            "seed " + worldSeed + ": not every Feature Kind generated near the origin: " + perKind);

        List<List<Long>> proposed = new CopyOnWriteArrayList<>();
        Crack crack = Crack.start(proposed::add);
        long started = System.nanoTime();
        generated.forEach(crack::observe);
        crack.hashedSeed(BiomeManager.obfuscateSeed(worldSeed));
        CrackProgress fed = crack.progress();
        Constants.LOG.info("[ChunkBaseModCrack] seed {}: {} generated structures {} ({} lifting bits), crack started",
            worldSeed, generated.size(), perKind, String.format("%.1f", fed.liftingBits()));

        WallClock.succeedWithin(helper, DEADLINE, () -> {
            CrackProgress progress = crack.progress();
            if (progress.state() == CrackState.FAILED || progress.state() == CrackState.CANCELLED) {
                crack.close();
                throw WallClock.stop(helper, "seed " + worldSeed + ": crack ended " + progress);
            }
            helper.assertTrue(progress.state() == CrackState.FOUND, "crack still " + progress);
        }, () -> {
            Constants.LOG.info("[ChunkBaseModCrack] seed {}: {} in {} s, proposed {}", worldSeed, crack.progress(),
                String.format("%.1f", (System.nanoTime() - started) / 1e9), proposed);
            crack.close();
            helper.assertTrue(proposed.equals(List.of(List.of(worldSeed))), "seed " + worldSeed + ": proposed " + proposed);
        });
    }

    /** The server's real worldgen for a seed: a dimension of the normal preset, real chunk steps on ProtoChunks. */
    private static final class Server {
        private final RegistryAccess registries;
        private final NoiseBasedChunkGenerator generator;
        private final RandomState randomState;
        private final ChunkGeneratorStructureState structureState;
        private final LevelHeightAccessor height;
        private final MinecraftServer server;
        private final StructureManager structureManager;
        private final StructureTemplateManager templates;
        private final ResourceKey<Level> dimension;
        private final long seed;

        Server(GameTestHelper helper, long seed, ResourceKey<LevelStem> stemKey) {
            this.seed = seed;
            this.registries = helper.getLevel().getServer().registryAccess();
            LevelStem stem = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value()
                .createWorldDimensions().dimensions().get(stemKey);
            this.dimension = stemKey == LevelStem.END ? Level.END : Level.OVERWORLD;
            this.generator = (NoiseBasedChunkGenerator) stem.generator();
            this.randomState = VersionedVanilla.randomState(registries, generator, seed);
            this.structureState = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
            this.height = LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
            this.server = helper.getLevel().getServer();
            this.structureManager = new StructureManager(helper.getLevel(), new WorldOptions(seed, true, false), null);
            this.templates = VersionedVanilla.templates(helper.getLevel().getServer());
        }

        /**
         * The lifting structures that really start in the regions around the origin, nearest regions first, at most
         * {@link #MAX_PER_KIND} of each kind.
         */
        List<StructureObservation> generatedStructures() {
            Set<StructureObservation> found = new LinkedHashSet<>();
            for (Map.Entry<StructureObservation.Kind, ResourceKey<StructureSet>> set : SETS.entrySet()) {
                RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement)
                    registries.lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(set.getValue()).value().placement();
                int kept = 0;
                for (int ring = 0; ring <= REGION_RADIUS && kept < MAX_PER_KIND; ring++) {
                    for (int rz = -ring; rz <= ring && kept < MAX_PER_KIND; rz++) {
                        for (int rx = -ring; rx <= ring && kept < MAX_PER_KIND; rx++) {
                            if (Math.max(Math.abs(rx), Math.abs(rz)) != ring) {
                                continue;
                            }
                            ChunkPos start = placement.getPotentialStructureChunk(seed, rx * placement.spacing(), rz * placement.spacing());
                            for (StructureObservation seen : startsIn(start)) {
                                if (seen.kind() == set.getKey() && found.add(seen)) {
                                    kept++;
                                }
                            }
                        }
                    }
                }
            }
            return new ArrayList<>(found);
        }

        /**
         * The filter structures of this dimension that really start around the origin, nearest first, at most
         * {@link #FILTERS_PER_KIND} of each kind: buried treasures chunk by chunk, the others region by region (end
         * cities from the third ring on, on the End's outer islands).
         */
        List<StructureObservation> filterStructures() {
            Set<StructureObservation> found = new LinkedHashSet<>();
            for (Map.Entry<StructureObservation.Kind, ResourceKey<StructureSet>> set : FILTER_SETS.entrySet()) {
                boolean end = set.getKey() == StructureObservation.Kind.END_CITY;
                if (end != (dimension == Level.END)) {
                    continue;
                }
                RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement)
                    registries.lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(set.getValue()).value().placement();
                boolean chunkByChunk = placement.spacing() == 1;
                int radius = chunkByChunk ? TREASURE_RADIUS : REGION_RADIUS;
                int kept = 0;
                for (int ring = end ? 3 : 0; ring <= radius && kept < FILTERS_PER_KIND; ring++) {
                    for (int rz = -ring; rz <= ring && kept < FILTERS_PER_KIND; rz++) {
                        for (int rx = -ring; rx <= ring && kept < FILTERS_PER_KIND; rx++) {
                            if (Math.max(Math.abs(rx), Math.abs(rz)) != ring) {
                                continue;
                            }
                            ChunkPos start = placement.getPotentialStructureChunk(seed, rx * placement.spacing(), rz * placement.spacing());
                            if (!placement.applyAdditionalChunkRestrictions(start.x(), start.z(), seed)) {
                                continue;
                            }
                            for (StructureObservation seen : startsIn(start)) {
                                if (seen.kind() == set.getKey() && found.add(seen)) {
                                    kept++;
                                }
                            }
                        }
                    }
                }
            }
            return new ArrayList<>(found);
        }

        /** The biome the BIOMES step generates at a block, on a fresh chunk, as ChunkMap runs it. */
        ResourceKey<Biome> generatedBiome(int x, int y, int z) {
            ProtoChunk chunk = new ProtoChunk(new ChunkPos(x >> 4, z >> 4), UpgradeData.EMPTY, height,
                PalettedContainerFactory.create(registries), null);
            GeneratedBiomes.fill(server, generator, randomState, structureManager, chunk);
            chunk.setPersistedStatus(ChunkStatus.BIOMES);
            return chunk.getNoiseBiome(x >> 2, y >> 2, z >> 2).unwrapKey().orElseThrow();
        }

        /** The STRUCTURE_STARTS step on a fresh chunk, as ChunkMap runs it. */
        private List<StructureObservation> startsIn(ChunkPos pos) {
            ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, PalettedContainerFactory.create(registries), null);
            generator.createStructures(registries, structureState, structureManager, chunk, templates, dimension);
            chunk.setPersistedStatus(ChunkStatus.STRUCTURE_STARTS);
            List<StructureObservation> starts = new ArrayList<>();
            chunk.getAllStarts().forEach((structure, start) -> {
                if (!start.isValid()) {
                    return;
                }
                registries.lookupOrThrow(Registries.STRUCTURE).getResourceKey(structure).map(STRUCTURES::get).ifPresent(kind ->
                    starts.add(new StructureObservation(kind, start.getChunkPos().x(), start.getChunkPos().z())));
            });
            return starts;
        }
    }
}
