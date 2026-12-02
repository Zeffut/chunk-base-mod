package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import dev.zeffut.chunkbasemod.world.WorldModel;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.slf4j.Logger;

/**
 * Known-answer test of the Overworld Features (ticket 06): for fixed World Seeds and a 4096 x 4096 area, the checked
 * Features of every Feature Kind are exactly the structure starts the server really generates. The reference is the
 * server's own STRUCTURE_STARTS chunk step ({@code createStructures} on a ProtoChunk, normal world preset, server
 * registries and server template manager); the World Model uses its own client-side registries and templates.
 *
 * <p>Also logs how good the fast prediction is (missing / extra before the exact check) and the time each stage
 * takes, prefixed {@code [ChunkBaseModFeatures]} in {@code fabric/build/run/gameTest/logs/latest.log}.
 */
public class FeaturesKnownAnswerGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long[] SEEDS = {8675309L, -4530634556500121041L};
    /** Regions -4..3 on both axes: blocks [-2048, 2048). */
    private static final int MIN_REGION = -4, REGIONS = 8;

    @GameTest(maxTicks = 2400)
    public void checkedFeaturesEqualGeneratedStructureStarts(GameTestHelper helper) {
        RegistryAccess serverRegistries = helper.getLevel().getServer().registryAccess();
        StructureTemplateManager serverTemplates = helper.getLevel().getServer().getStructureTemplateManager();
        StringBuilder failures = new StringBuilder();

        for (long seed : SEEDS) {
            long t0 = System.nanoTime();
            WorldModel model = WorldModel.create(seed, Level.OVERWORLD);
            long modelNs = System.nanoTime() - t0;
            Set<String> predicted = new TreeSet<>(), checked = new TreeSet<>();
            Map<FeatureKind, int[]> perKind = new EnumMap<>(FeatureKind.class);
            long predictNs = 0, checkNs = 0;
            for (FeatureKind kind : FeatureKind.values()) {
                for (int rz = MIN_REGION; rz < MIN_REGION + REGIONS; rz++) {
                    for (int rx = MIN_REGION; rx < MIN_REGION + REGIONS; rx++) {
                        FeatureRegion region = new FeatureRegion(rx, rz);
                        long a = System.nanoTime();
                        for (Feature feature : model.predictFeatures(kind, region)) {
                            helper.assertTrue(!feature.checked() && feature.kind() == kind && region.containsChunk(feature.chunkX(), feature.chunkZ()),
                                "predicted feature out of place: " + feature);
                            predicted.add(id(feature));
                        }
                        long b = System.nanoTime();
                        for (Feature feature : model.features(kind, region)) {
                            helper.assertTrue(feature.checked() && feature.kind() == kind && region.containsChunk(feature.chunkX(), feature.chunkZ()),
                                "checked feature out of place: " + feature);
                            checked.add(id(feature));
                            perKind.computeIfAbsent(kind, k -> new int[1])[0]++;
                        }
                        predictNs += b - a;
                        checkNs += System.nanoTime() - b;
                    }
                }
            }

            Set<String> generated = new Reference(serverRegistries, serverTemplates, seed, helper).starts();
            Set<String> missing = minus(generated, checked), extra = minus(checked, generated);
            Set<String> predictedMissing = minus(generated, predicted), predictedExtra = minus(predicted, generated);
            LOGGER.info("[ChunkBaseModFeatures] seed {}: {} generated starts, {} checked (missing {} {}, extra {} {}); per kind {}",
                seed, generated.size(), checked.size(), missing.size(), missing, extra.size(), extra, counts(perKind));
            LOGGER.info("[ChunkBaseModFeatures] seed {}: prediction {} features, missing {} {}, extra {} {}",
                seed, predicted.size(), predictedMissing.size(), predictedMissing, predictedExtra.size(), predictedExtra);
            Set<String> placesGenerated = places(generated), placesPredicted = places(predicted);
            LOGGER.info("[ChunkBaseModFeatures] seed {}: prediction by kind and chunk (variant ignored): {} places, missing {}, extra {}",
                seed, placesGenerated.size(), minus(placesGenerated, placesPredicted).size(), minus(placesPredicted, placesGenerated).size());
            LOGGER.info("[ChunkBaseModFeatures] seed {}: model {} ms, prediction {} ms, exact check {} ms for {} regions x {} kinds (one thread)",
                seed, modelNs / 1_000_000, predictNs / 1_000_000, checkNs / 1_000_000, REGIONS * REGIONS, FeatureKind.values().length);
            if (generated.isEmpty() || !missing.isEmpty() || !extra.isEmpty()) {
                failures.append("seed ").append(seed).append(": missing ").append(missing).append(" extra ").append(extra).append("; ");
            }
            for (String kind : new String[] {"village", "ancient_city", "trial_chambers", "monument"}) {
                if (generated.stream().noneMatch(s -> s.startsWith("minecraft:" + kind))) {
                    failures.append("seed ").append(seed).append(": the area has no ").append(kind).append(", pick another; ");
                }
            }
        }
        helper.assertTrue(failures.isEmpty(), failures.toString());
        helper.succeed();
    }

    private static String id(Feature feature) {
        return feature.structure() + "@" + feature.chunkX() + "," + feature.chunkZ();
    }

    /** "kind@chunk" of each "structure@chunk": the Feature Kind is the structure set, whatever the variant. */
    private static Set<String> places(Set<String> starts) {
        Set<String> places = new TreeSet<>();
        for (String start : starts) {
            String structure = start.substring(0, start.indexOf('@'));
            String kind = structure.startsWith("minecraft:village_") ? "village"
                : structure.startsWith("minecraft:ruined_portal") ? "ruined_portal"
                : structure.startsWith("minecraft:mineshaft") ? "mineshaft"
                : structure.startsWith("minecraft:shipwreck") ? "shipwreck"
                : structure.startsWith("minecraft:ocean_ruin") ? "ocean_ruin" : structure;
            places.add(kind + start.substring(start.indexOf('@')));
        }
        return places;
    }

    private static Set<String> minus(Set<String> a, Set<String> b) {
        Set<String> out = new TreeSet<>(a);
        out.removeAll(b);
        return out;
    }

    private static String counts(Map<FeatureKind, int[]> perKind) {
        StringBuilder out = new StringBuilder();
        perKind.forEach((kind, n) -> out.append(kind.id()).append('=').append(n[0]).append(' '));
        return out.toString().trim();
    }

    /** The server's real worldgen for a seed: STRUCTURE_STARTS step on a ProtoChunk wherever a Feature Kind's set may place. */
    private static final class Reference {
        private final RegistryAccess registries;
        private final StructureTemplateManager templates;
        private final NoiseBasedChunkGenerator generator;
        private final ChunkGeneratorStructureState structureState;
        private final LevelHeightAccessor height;
        private final StructureManager structureManager;
        private final Set<Holder<StructureSet>> featureSets = new HashSet<>();

        Reference(RegistryAccess registries, StructureTemplateManager templates, long seed, GameTestHelper helper) {
            this.registries = registries;
            this.templates = templates;
            LevelStem stem = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow();
            this.generator = (NoiseBasedChunkGenerator) stem.generator();
            RandomState randomState = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
            this.structureState = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
            this.height = LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
            this.structureManager = new StructureManager(helper.getLevel(), new WorldOptions(seed, true, false), null);
            for (FeatureKind kind : FeatureKind.values()) {
                featureSets.add(registries.lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(kind.structureSet()));
            }
        }

        /** "structure@chunkX,chunkZ" of every start of a Feature Kind's set in the test area. */
        Set<String> starts() {
            Set<String> starts = new TreeSet<>();
            int minChunk = MIN_REGION * FeatureRegion.SIZE_CHUNKS, size = REGIONS * FeatureRegion.SIZE_CHUNKS;
            for (int cz = minChunk; cz < minChunk + size; cz++) {
                for (int cx = minChunk; cx < minChunk + size; cx++) {
                    final int x = cx, z = cz;
                    if (featureSets.stream().noneMatch(set -> set.value().placement().isStructureChunk(structureState, x, z))) {
                        continue;
                    }
                    ProtoChunk chunk = new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, height, PalettedContainerFactory.create(registries), null);
                    generator.createStructures(registries, structureState, structureManager, chunk, templates, Level.OVERWORLD);
                    chunk.getAllStarts().forEach((structure, start) -> {
                        Identifier id = registries.lookupOrThrow(Registries.STRUCTURE).getKey(structure);
                        boolean ofAFeatureKind = featureSets.stream().anyMatch(set -> set.value().structures().stream()
                            .anyMatch(entry -> entry.structure().value() == structure));
                        if (ofAFeatureKind) {
                            starts.add(id + "@" + start.getChunkPos().x() + "," + start.getChunkPos().z());
                        }
                    });
                }
            }
            return starts;
        }
    }
}
