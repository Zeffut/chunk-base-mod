package dev.zeffut.seedatlas.fabric.gametest;

import dev.zeffut.seedatlas.Constants;
import dev.zeffut.seedatlas.crack.Crack;
import dev.zeffut.seedatlas.crack.CrackProgress;
import dev.zeffut.seedatlas.crack.CrackState;
import dev.zeffut.seedatlas.crack.StructureObservation;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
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
 * Known-answer test of the Crack (ticket 15): for fixed World Seeds, the structures the server really generates
 * (BIOMES then STRUCTURE_STARTS chunk steps on ProtoChunks, normal world preset, same seed) and the Hashed Seed the
 * server computes ({@link BiomeManager#obfuscateSeed}) are given to the Crack, which must find exactly that World
 * Seed. Structures are collected region by region around the origin, as a player exploring would see them.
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
    private static final Map<ResourceKey<Structure>, StructureObservation.Kind> STRUCTURES = Map.of(
        BuiltinStructures.DESERT_PYRAMID, StructureObservation.Kind.DESERT_PYRAMID,
        BuiltinStructures.JUNGLE_TEMPLE, StructureObservation.Kind.JUNGLE_PYRAMID,
        BuiltinStructures.SWAMP_HUT, StructureObservation.Kind.SWAMP_HUT,
        BuiltinStructures.IGLOO, StructureObservation.Kind.IGLOO,
        BuiltinStructures.SHIPWRECK, StructureObservation.Kind.SHIPWRECK,
        BuiltinStructures.SHIPWRECK_BEACHED, StructureObservation.Kind.SHIPWRECK);

    @GameTest(maxTicks = 20 * 60 * 15)
    public void crackFindsSeed8675309(GameTestHelper helper) {
        crackKnownAnswer(helper, 8675309L);
    }

    @GameTest(maxTicks = 20 * 60 * 15)
    public void crackFindsNegativeSeed(GameTestHelper helper) {
        crackKnownAnswer(helper, -4530634556500121041L);
    }

    private static void crackKnownAnswer(GameTestHelper helper, long worldSeed) {
        List<StructureObservation> generated = new Server(helper, worldSeed).generatedStructures();
        Map<StructureObservation.Kind, Integer> perKind = new EnumMap<>(StructureObservation.Kind.class);
        generated.forEach(o -> perKind.merge(o.kind(), 1, Integer::sum));
        helper.assertTrue(perKind.size() == StructureObservation.Kind.values().length,
            "seed " + worldSeed + ": not every Feature Kind generated near the origin: " + perKind);

        List<List<Long>> proposed = new CopyOnWriteArrayList<>();
        Crack crack = Crack.start(proposed::add);
        long started = System.nanoTime();
        generated.forEach(crack::observe);
        crack.hashedSeed(BiomeManager.obfuscateSeed(worldSeed));
        CrackProgress fed = crack.progress();
        Constants.LOG.info("[SeedAtlasCrack] seed {}: {} generated structures {} ({} lifting bits), crack started",
            worldSeed, generated.size(), perKind, String.format("%.1f", fed.liftingBits()));

        long[] reported = {0};
        helper.succeedWhen(() -> {
            CrackProgress progress = crack.progress();
            if (progress.state() == CrackState.FAILED || progress.state() == CrackState.CANCELLED) {
                crack.close();
                helper.fail("seed " + worldSeed + ": crack ended " + progress);
            }
            helper.assertTrue(progress.state() == CrackState.FOUND, "crack still " + progress);
            if (reported[0]++ == 0) {
                Constants.LOG.info("[SeedAtlasCrack] seed {}: {} in {} s, proposed {}", worldSeed, progress,
                    String.format("%.1f", (System.nanoTime() - started) / 1e9), proposed);
            }
            crack.close();
            helper.assertTrue(proposed.equals(List.of(List.of(worldSeed))), "seed " + worldSeed + ": proposed " + proposed);
        });
    }

    /** The server's real worldgen for a seed: normal preset overworld generator, real chunk steps on ProtoChunks. */
    private static final class Server {
        private final RegistryAccess registries;
        private final NoiseBasedChunkGenerator generator;
        private final RandomState randomState;
        private final ChunkGeneratorStructureState structureState;
        private final LevelHeightAccessor height;
        private final StructureManager structureManager;
        private final StructureTemplateManager templates;
        private final long seed;

        Server(GameTestHelper helper, long seed) {
            this.seed = seed;
            this.registries = helper.getLevel().getServer().registryAccess();
            LevelStem stem = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow();
            this.generator = (NoiseBasedChunkGenerator) stem.generator();
            this.randomState = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
            this.structureState = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
            this.height = LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
            this.structureManager = new StructureManager(helper.getLevel(), new WorldOptions(seed, true, false), null);
            this.templates = helper.getLevel().getServer().getStructureTemplateManager();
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

        /** The STRUCTURE_STARTS step on a fresh chunk, as ChunkMap runs it. */
        private List<StructureObservation> startsIn(ChunkPos pos) {
            ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, PalettedContainerFactory.create(registries), null);
            generator.createStructures(registries, structureState, structureManager, chunk, templates, Level.OVERWORLD);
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
