package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.world.BiomeGrid;
import dev.zeffut.chunkbasemod.world.WorldModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Known-answer test of the World Model (ticket 03): for fixed World Seeds, the biome the World Model predicts equals
 * the biome the server really generates. The GameTest world is flat, so the reference is the server's own BIOMES
 * chunk step ({@code createBiomes} on a ProtoChunk) with the normal world preset and the same seed.
 */
public class WorldModelKnownAnswerGameTest {

    private static final long[] SEEDS = {8675309L, -4530634556500121041L};
    private static final int POSITIONS_PER_SEED = 24;
    private static final int[] HEIGHTS = {64, 0, 120};
    private static final int MAP_Y = 64;

    @GameTest(maxTicks = 1200)
    public void predictedBiomesEqualGeneratedBiomes(GameTestHelper helper) {
        RegistryAccess serverRegistries = helper.getLevel().getServer().registryAccess();
        List<String> mismatches = new ArrayList<>();
        int checked = 0;

        for (long seed : SEEDS) {
            WorldModel model = WorldModel.create(seed, Level.OVERWORLD);
            Reference reference = new Reference(serverRegistries, seed, helper);
            Random random = new Random(seed);
            for (int i = 0; i < POSITIONS_PER_SEED; i++) {
                ChunkPos chunk = new ChunkPos(random.nextInt(4000) - 2000, random.nextInt(4000) - 2000);
                ProtoChunk generated = reference.generateBiomes(chunk);

                // Point queries (tooltip path), at several heights.
                int x = chunk.getMinBlockX() + random.nextInt(16), z = chunk.getMinBlockZ() + random.nextInt(16);
                for (int y : HEIGHTS) {
                    checked++;
                    compare(mismatches, seed, "biomeAt", x, y, z, generated.getNoiseBiome(x >> 2, y >> 2, z >> 2), model.biomeAt(x, y, z));
                }

                // Grid query (tile path): the chunk's 4 x 4 quarts at the map height.
                BiomeGrid grid = model.sampleBiomes(chunk.getMinBlockX(), chunk.getMinBlockZ(), 4, 4, MAP_Y);
                for (int sz = 0; sz < 4; sz++) {
                    for (int sx = 0; sx < 4; sx++) {
                        int bx = chunk.getMinBlockX() + sx * 4, bz = chunk.getMinBlockZ() + sz * 4;
                        checked++;
                        compare(mismatches, seed, "grid", bx, MAP_Y, bz, generated.getNoiseBiome(bx >> 2, MAP_Y >> 2, bz >> 2), grid.biomeAt(sx, sz));
                    }
                }
            }
        }

        helper.assertTrue(mismatches.isEmpty(), mismatches.size() + "/" + checked + " biome mismatches: "
            + mismatches.subList(0, Math.min(10, mismatches.size())));
        helper.succeed();
    }

    private static void compare(List<String> mismatches, long seed, String path, int x, int y, int z,
                                Holder<Biome> generated, ResourceKey<Biome> predicted) {
        ResourceKey<Biome> expected = generated.unwrapKey().orElseThrow();
        if (!expected.equals(predicted)) {
            mismatches.add(path + " seed " + seed + " at " + x + "," + y + "," + z + ": generated " + expected.identifier()
                + ", predicted " + predicted.identifier());
        }
    }

    /** The server's real worldgen for a seed: normal preset overworld generator, BIOMES step on a ProtoChunk. */
    private static final class Reference {
        private final RegistryAccess registries;
        private final NoiseBasedChunkGenerator generator;
        private final RandomState randomState;
        private final LevelHeightAccessor height;
        private final MinecraftServer server;
        private final StructureManager structureManager;

        Reference(RegistryAccess registries, long seed, GameTestHelper helper) {
            this.registries = registries;
            LevelStem stem = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow();
            this.generator = (NoiseBasedChunkGenerator) stem.generator();
            this.randomState = VersionedVanilla.randomState(registries, generator, seed);
            this.height = LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
            this.server = helper.getLevel().getServer();
            this.structureManager = new StructureManager(helper.getLevel(), new WorldOptions(seed, true, false), null);
        }

        ProtoChunk generateBiomes(ChunkPos pos) {
            ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, PalettedContainerFactory.create(registries), null);
            GeneratedBiomes.fill(server, generator, randomState, structureManager, chunk);
            chunk.setPersistedStatus(ChunkStatus.BIOMES);
            return chunk;
        }
    }
}
