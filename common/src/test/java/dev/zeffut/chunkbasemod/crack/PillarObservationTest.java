package dev.zeffut.chunkbasemod.crack;

import com.seedfinding.mccore.rand.seed.PillarSeed;
import java.lang.reflect.Proxy;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The End's ten obsidian pillars as vanilla 26.3 builds them ({@link EndSpikeFeature}, whose spikes are cached by a
 * 16-bit key drawn from the World Seed): their heights, read in vanilla's spike order, give back that key, the pillar
 * seed of SeedcrackerX.
 */
class PillarObservationTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** The pillars vanilla 26.3 builds in a world of {@code worldSeed}: the heights of their bedrock, spike by spike. */
    static PillarObservation vanillaPillars(long worldSeed) {
        // getSpikesForLevel only reads the level's seed.
        WorldGenLevel level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class},
            (proxy, method, args) -> {
                if (method.getName().equals("getSeed")) {
                    return worldSeed;
                }
                throw new UnsupportedOperationException(method.getName());
            });
        return new PillarObservation(EndSpikeFeature.getSpikesForLevel(level).stream().map(EndSpikeFeature.EndSpike::getHeight).toList());
    }

    @ParameterizedTest
    @ValueSource(longs = {8675309L, -4530634556500121041L, 0L, 1L, Long.MAX_VALUE})
    void vanillaPillarHeightsGiveBackThePillarSeedOfTheWorld(long worldSeed) {
        PillarObservation pillars = vanillaPillars(worldSeed);

        // Vanilla's cache key, and SeedFinding's pillar seed of the Structure Seed (the lower 48 bits).
        long vanillaKey = RandomSource.create(worldSeed).nextLong() & 0xFFFF;
        assertEquals(vanillaKey, PillarSeed.fromStructureSeed(worldSeed & ((1L << 48) - 1)));
        assertTrue(pillars.pillarSeeds().contains((int) vanillaKey), pillars + " -> " + pillars.pillarSeeds());
        assertTrue(pillars.pillarSeeds().size() <= 2, "pillar seeds " + pillars.pillarSeeds());
    }

    @Test
    void onlyTenDistinctPillarHeightsOfVanillaAreAccepted() {
        List<Integer> heights = vanillaPillars(8675309L).heights();
        assertEquals(10, heights.size());

        assertThrows(IllegalArgumentException.class, () -> new PillarObservation(heights.subList(0, 9)));
        List<Integer> repeated = new java.util.ArrayList<>(heights);
        repeated.set(0, repeated.get(1));
        assertThrows(IllegalArgumentException.class, () -> new PillarObservation(repeated));
        List<Integer> offGrid = new java.util.ArrayList<>(heights);
        offGrid.set(0, offGrid.get(0) + 1);
        assertThrows(IllegalArgumentException.class, () -> new PillarObservation(offGrid));
    }
}
