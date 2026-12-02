package dev.zeffut.chunkbasemod.world;

import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SlimeChunksTest {

    private static final long[] SEEDS = {8675309L, -4530634556500121041L, 0L, 1L};

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void slimeChunksFollowTheGamesRuleOverAnArea() {
        int slime = 0, total = 0;
        for (long seed : SEEDS) {
            // Far coordinates too, where the int products of the rule overflow.
            for (int[] origin : new int[][] {{-200, -200}, {29_000, -31_000}, {-1_874_000, 1_874_000}}) {
                for (int z = origin[1]; z < origin[1] + 200; z++) {
                    for (int x = origin[0]; x < origin[0] + 200; x++) {
                        boolean expected = WorldgenRandom.seedSlimeChunk(x, z, seed, 987234911L).nextInt(10) == 0;
                        assertEquals(expected, SlimeChunks.isSlimeChunk(seed, x, z), "seed " + seed + " chunk " + x + "," + z);
                        assertEquals(publishedRule(seed, x, z), expected, "the vanilla function is the published rule");
                        slime += expected ? 1 : 0;
                        total++;
                    }
                }
            }
        }
        double share = (double) slime / total;
        assertTrue(share > 0.09 && share < 0.11, "about one chunk in ten: " + share);
    }

    @Test
    void aRegionHoldsExactlyItsSlimeChunks() {
        long seed = 8675309L;
        FeatureRegion region = new FeatureRegion(-3, 2);

        SlimeChunks.Region chunks = SlimeChunks.inRegion(seed, region);

        assertEquals(region, chunks.region());
        int count = 0;
        for (int cz = region.minChunkZ(); cz < region.minChunkZ() + FeatureRegion.SIZE_CHUNKS; cz++) {
            for (int cx = region.minChunkX(); cx < region.minChunkX() + FeatureRegion.SIZE_CHUNKS; cx++) {
                assertEquals(SlimeChunks.isSlimeChunk(seed, cx, cz), chunks.isSlimeChunk(cx, cz));
                count += chunks.isSlimeChunk(cx, cz) ? 1 : 0;
            }
        }
        assertEquals(count, chunks.count());
        assertEquals(false, chunks.isSlimeChunk(region.minChunkX() - 1, region.minChunkZ()), "outside the region");
    }

    /** The slime chunk rule as players have long written it, with java.util.Random: an independent statement of it. */
    private static boolean publishedRule(long seed, int x, int z) {
        Random random = new Random(seed + (int) (x * x * 0x4c1906) + (int) (x * 0x5ac0db) + (long) (z * z) * 0x4307a7L
            + (int) (z * 0x5f24f) ^ 0x3ad8025fL);
        return random.nextInt(10) == 0;
    }
}
