package dev.zeffut.chunkbasemod.client.map;

import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The scale bar of the Seed Map (ticket 32, F20): a round length in blocks that fits the room it has. */
class ScaleBarTest {

    @Test
    void atTheOpeningZoomItIsTheLongestRoundLengthThatFits() {
        // 2 blocks per pixel: 200 blocks would take 100 pixels, 100 blocks take 50.
        assertEquals(Optional.of(new ScaleBar(100, 50)), ScaleBar.fitting(2, 80));
    }

    @Test
    void roundLengthsGoOneTwoFive() {
        assertEquals(Optional.of(new ScaleBar(200, 100)), ScaleBar.fitting(2, 120));
        assertEquals(Optional.of(new ScaleBar(500, 50)), ScaleBar.fitting(10, 60));
        assertEquals(Optional.of(new ScaleBar(1000, 100)), ScaleBar.fitting(10, 100));
    }

    @Test
    void zoomedInFullyItCountsAFewBlocks() {
        // 8 pixels per block.
        assertEquals(Optional.of(new ScaleBar(10, 80)), ScaleBar.fitting(1.0 / 8, 80));
        assertEquals(Optional.of(new ScaleBar(5, 40)), ScaleBar.fitting(1.0 / 8, 79));
    }

    @Test
    void zoomedOutFullyItCountsTensOfThousandsOfBlocks_roundedToWholePixels() {
        assertEquals(Optional.of(new ScaleBar(20000, 39)), ScaleBar.fitting(512, 60));
    }

    @Test
    void withoutRoomForAReadableBarThereIsNone() {
        assertTrue(ScaleBar.fitting(2, 6).isEmpty());
    }
}
