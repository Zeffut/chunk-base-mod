package dev.zeffut.chunkbasemod.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The Overworld's biomes alone, built per World Seed for checking thousands of seeds, give the same biomes as the
 * World Model (itself checked against the server's real generation by WorldModelKnownAnswerGameTest).
 */
class OverworldBiomesTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theBiomesOfAWorldSeedAreThoseOfTheWorldModel() throws Exception {
        Random random = new Random(42);
        List<Long> seeds = new ArrayList<>(List.of(8675309L, -4530634556500121041L));
        for (int i = 0; i < 6; i++) {
            seeds.add(random.nextLong());
        }
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> checks = new ArrayList<>();
            for (long seed : seeds) {
                // Built on several threads at once, as the Crack does.
                checks.add(pool.submit(() -> {
                    WorldModel model = WorldModel.create(seed, Level.OVERWORLD);
                    OverworldBiomes biomes = OverworldBiomes.of(seed);
                    Random points = new Random(seed);
                    for (int p = 0; p < 40; p++) {
                        int x = points.nextInt(8000) - 4000, y = points.nextInt(320) - 64, z = points.nextInt(8000) - 4000;
                        assertEquals(model.biomeAt(x, y, z), biomes.biomeAt(x, y, z), "seed " + seed + " at " + x + "," + y + "," + z);
                    }
                    return null;
                }));
            }
            for (Future<?> check : checks) {
                check.get();
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
