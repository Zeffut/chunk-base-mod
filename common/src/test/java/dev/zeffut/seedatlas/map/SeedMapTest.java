package dev.zeffut.seedatlas.map;

import dev.zeffut.seedatlas.world.WorldModel;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

class SeedMapTest {

    private static final long SEED = 8675309L;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void aTileShowsTheBiomeOfEachOfItsSamplesInThePaletteColour() {
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        TileKey key = new TileKey(16, -3, 2);

        BiomeTile tile = awaitTile(map, key);

        WorldModel model = WorldModel.create(SEED, Level.OVERWORLD);
        for (int[] s : new int[][] {{0, 0}, {127, 127}, {5, 90}, {64, 3}}) {
            int blockX = key.minBlockX() + s[0] * 16, blockZ = key.minBlockZ() + s[1] * 16;
            var biome = model.biomeAt(blockX, SeedMap.SAMPLE_Y, blockZ);
            assertEquals(biome, tile.biomeAt(s[0], s[1]));
            assertEquals(BiomePalette.argb(biome.identifier().toString()), tile.argb()[s[1] * TileKey.SIZE + s[0]]);
        }
    }

    private static BiomeTile awaitTile(SeedMap map, TileKey key) {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (System.nanoTime() < deadline) {
            Optional<BiomeTile> tile = map.tile(key);
            if (tile.isPresent()) {
                return tile.get();
            }
            Thread.onSpinWait();
        }
        return fail("tile never ready");
    }
}
