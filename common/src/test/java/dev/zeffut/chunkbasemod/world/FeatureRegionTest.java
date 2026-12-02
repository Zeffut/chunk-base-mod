package dev.zeffut.chunkbasemod.world;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FeatureRegionTest {

    @Test
    void aRegionIs32By32ChunksAlignedOnChunkZero() {
        FeatureRegion region = new FeatureRegion(-1, 2);

        assertEquals(-32, region.minChunkX());
        assertEquals(64, region.minChunkZ());
        assertEquals(-512, region.minBlockX());
        assertEquals(1024, region.minBlockZ());
        assertEquals(512, FeatureRegion.BLOCK_SPAN);
    }

    @Test
    void theRegionOfAChunkContainsIt_includingNegativeChunks() {
        assertEquals(new FeatureRegion(0, 0), FeatureRegion.ofChunk(0, 31));
        assertEquals(new FeatureRegion(-1, 0), FeatureRegion.ofChunk(-1, 0));
        assertEquals(new FeatureRegion(-1, -2), FeatureRegion.ofChunk(-32, -33));
        assertTrue(new FeatureRegion(-1, -2).containsChunk(-32, -33));
        assertTrue(!new FeatureRegion(-1, -2).containsChunk(0, -33));
    }

    @Test
    void theRegionsCoveringABlockRectangleAreListedFromItsCentreOutwards() {
        // Blocks [-10, 600) x [0, 100): regions x -1..1, z 0.
        List<FeatureRegion> regions = FeatureRegion.covering(-10, 0, 600, 100);

        assertEquals(3, regions.size());
        assertEquals(new FeatureRegion(0, 0), regions.getFirst(), "the region under the centre comes first");
        assertTrue(regions.containsAll(List.of(new FeatureRegion(-1, 0), new FeatureRegion(1, 0))));
    }

    @Test
    void aRectangleEndingOnARegionEdgeDoesNotTakeTheNextRegion() {
        assertEquals(List.of(new FeatureRegion(0, 0)), FeatureRegion.covering(0, 0, 512, 512));
    }
}
