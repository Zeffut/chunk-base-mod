package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import dev.zeffut.chunkbasemod.world.WorldModel;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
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
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import org.slf4j.Logger;

/**
 * Known-answer test of the strongholds (ticket 07): for fixed World Seeds, the World Model's stronghold chunks (its own
 * client-side registries) are the server's ring positions ({@code ChunkGeneratorStructureState#getRingPositionsFor},
 * what {@code /locate} and the STRUCTURE_STARTS step use, normal world preset, server registries), all 128 of them in
 * ring order; and the server really starts a stronghold in each chunk of the first ring and the start of the second,
 * where the World Model's checked Features put one too. Timings prefixed {@code [ChunkBaseModStrongholds]}.
 */
public class StrongholdsKnownAnswerGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long[] SEEDS = {8675309L, -4530634556500121041L};
    /** First ring (3 strongholds), then the first 3 of the second ring (6). */
    private static final int GENERATED = 6;

    @GameTest(maxTicks = 2400)
    public void strongholdsAreTheServersRingPositions(GameTestHelper helper) {
        RegistryAccess registries = helper.getLevel().getServer().registryAccess();
        StringBuilder failures = new StringBuilder();
        for (long seed : SEEDS) {
            long t0 = System.nanoTime();
            WorldModel model = WorldModel.create(seed, Level.OVERWORLD);
            long t1 = System.nanoTime();
            List<ChunkPos> ours = model.strongholdChunks();
            long t2 = System.nanoTime();

            LevelStem stem = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow();
            NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) stem.generator();
            RandomState randomState = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
            ChunkGeneratorStructureState state = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
            ConcentricRingsStructurePlacement placement = (ConcentricRingsStructurePlacement)
                registries.lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(BuiltinStructureSets.STRONGHOLDS).value().placement();
            List<ChunkPos> server = state.getRingPositionsFor(placement);

            LOGGER.info("[ChunkBaseModStrongholds] seed {}: {} strongholds, first ring {}, second ring starts {}; model {} ms, ring positions {} ms",
                seed, ours.size(), ours.subList(0, Math.min(3, ours.size())), ours.subList(Math.min(3, ours.size()), Math.min(GENERATED, ours.size())),
                (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000);
            if (!ours.equals(server)) {
                failures.append("seed ").append(seed).append(": ours ").append(ours).append(" server ").append(server).append("; ");
                continue;
            }

            LevelHeightAccessor height = LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
            StructureManager structures = new StructureManager(helper.getLevel(), new WorldOptions(seed, true, false), null);
            for (ChunkPos chunk : ours.subList(0, GENERATED)) {
                ProtoChunk proto = new ProtoChunk(chunk, UpgradeData.EMPTY, height, PalettedContainerFactory.create(registries), null);
                generator.createStructures(registries, state, structures, proto, helper.getLevel().getServer().getStructureTemplateManager(), Level.OVERWORLD);
                boolean generated = proto.getAllStarts().keySet().stream()
                    .map(structure -> registries.lookupOrThrow(Registries.STRUCTURE).getKey(structure))
                    .anyMatch(Identifier.withDefaultNamespace("stronghold")::equals);
                List<Feature> checked = model.features(FeatureKind.STRONGHOLD, FeatureRegion.ofChunk(chunk.x(), chunk.z()));
                boolean ourCheck = checked.stream().anyMatch(f -> f.checked() && f.chunkX() == chunk.x() && f.chunkZ() == chunk.z());
                LOGGER.info("[ChunkBaseModStrongholds] seed {}: stronghold chunk {} (block {}, {}): server start {}, our check {}",
                    seed, chunk, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(), generated, ourCheck);
                if (!generated || !ourCheck) {
                    failures.append("seed ").append(seed).append(": chunk ").append(chunk).append(" server ").append(generated)
                        .append(" ours ").append(ourCheck).append("; ");
                }
            }
        }
        helper.assertTrue(failures.isEmpty(), failures.toString());
        helper.succeed();
    }
}
