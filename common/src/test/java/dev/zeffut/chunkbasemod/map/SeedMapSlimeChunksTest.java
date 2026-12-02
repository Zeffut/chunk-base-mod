package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.FeatureRegion;
import dev.zeffut.chunkbasemod.world.SlimeChunks;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class SeedMapSlimeChunksTest {

    private static final long SEED = 8675309L;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theSlimeChunksOfTheAskedRegionsArriveFromTheBackground() {
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        List<FeatureRegion> regions = List.of(new FeatureRegion(0, 0), new FeatureRegion(-1, 2), new FeatureRegion(5, -4));

        SeedMap.SlimeChunkView view = await(map, regions);

        assertEquals(Set.copyOf(regions), view.regions().stream().map(SlimeChunks.Region::region).collect(Collectors.toSet()));
        for (SlimeChunks.Region region : view.regions()) {
            FeatureRegion r = region.region();
            for (int cz = r.minChunkZ(); cz < r.minChunkZ() + FeatureRegion.SIZE_CHUNKS; cz += 3) {
                for (int cx = r.minChunkX(); cx < r.minChunkX() + FeatureRegion.SIZE_CHUNKS; cx += 3) {
                    assertEquals(SlimeChunks.isSlimeChunk(SEED, cx, cz), region.isSlimeChunk(cx, cz));
                }
            }
        }
    }

    @Test
    void onlyTheAskedRegionsAreReturned() {
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        await(map, List.of(new FeatureRegion(0, 0), new FeatureRegion(1, 0)));

        SeedMap.SlimeChunkView view = await(map, List.of(new FeatureRegion(1, 0)));

        assertEquals(List.of(new FeatureRegion(1, 0)), view.regions().stream().map(SlimeChunks.Region::region).toList());
        assertTrue(map.slimeChunks(List.of()).regions().isEmpty());
    }

    private static SeedMap.SlimeChunkView await(SeedMap map, List<FeatureRegion> regions) {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (System.nanoTime() < deadline) {
            SeedMap.SlimeChunkView view = map.slimeChunks(regions);
            if (view.waiting() == 0) {
                return view;
            }
            Thread.onSpinWait();
        }
        return fail("slime chunks never arrived");
    }
}
