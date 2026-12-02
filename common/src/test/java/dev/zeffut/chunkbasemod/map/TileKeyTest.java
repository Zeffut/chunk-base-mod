package dev.zeffut.chunkbasemod.map;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TileKeyTest {

    @Test
    void tileContainingABlockCoversIt_includingNegativeCoordinates() {
        // 128 samples per tile side, 4 blocks per sample -> 512 blocks per tile.
        assertEquals(new TileKey(4, 0, 0), TileKey.containing(0, 0, 4));
        assertEquals(new TileKey(4, 0, 0), TileKey.containing(511, 511, 4));
        assertEquals(new TileKey(4, 1, -1), TileKey.containing(512, -1, 4));
        assertEquals(new TileKey(4, -1, -2), TileKey.containing(-512, -513, 4));
        assertEquals(new TileKey(16, -1, 0), TileKey.containing(-1, 2047, 16));
    }

    @Test
    void sampleStepIsAPowerOfTwoNoCoarserThanOnePixel_clampedBetweenQuartAndCoarsestZoom() {
        // Biomes are stored per quart (4 blocks): sampling finer than 4 adds nothing.
        assertEquals(4, TileKey.sampleStepFor(0.25));
        assertEquals(4, TileKey.sampleStepFor(4));
        assertEquals(4, TileKey.sampleStepFor(7.9));
        assertEquals(8, TileKey.sampleStepFor(8));
        assertEquals(32, TileKey.sampleStepFor(40));
        assertEquals(TileKey.MAX_SAMPLE_STEP, TileKey.sampleStepFor(100_000));
    }

    @Test
    void coveringAViewportListsEveryOverlappingTileOnce_centreTileFirst() {
        // Viewport [-100, 600) x [-600, 10) at step 4: tile columns -1..1, rows -2..0.
        List<TileKey> tiles = TileKey.covering(-100, -600, 600, 10, 4);

        assertEquals(9, tiles.size());
        assertEquals(9, new HashSet<>(tiles).size());
        assertEquals(Set.of(-1, 0, 1), Set.copyOf(tiles.stream().map(TileKey::tileX).toList()));
        assertEquals(Set.of(-2, -1, 0), Set.copyOf(tiles.stream().map(TileKey::tileZ).toList()));
        // Centre of the viewport is (250, -295), inside tile (0, -1): it is computed first.
        assertEquals(new TileKey(4, 0, -1), tiles.getFirst());
    }

    @Test
    void viewportEdgeOnATileBoundaryDoesNotPullInTheNextTile() {
        assertEquals(List.of(new TileKey(8, 0, 0)), TileKey.covering(0, 0, 1024, 1024, 8));
    }
}
