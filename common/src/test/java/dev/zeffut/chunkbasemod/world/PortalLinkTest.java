package dev.zeffut.chunkbasemod.world;

import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PortalLinkTest {

    @Test
    void anOverworldPointIsEightTimesCloserToTheOriginInTheNether() {
        assertEquals(Optional.of(new PortalLink(Level.NETHER, 100, -25)), PortalLink.from(Level.OVERWORLD, 800, -200));
    }

    @Test
    void overworldBlocksBetweenTwoNetherBlocksRoundDownLikeThePlayerPosition() {
        // The game scales the position (block 7 is x 7.0 to 7.99) then takes the block it is in: 7 / 8 is block 0, -1 / 8 block -1.
        assertEquals(Optional.of(new PortalLink(Level.NETHER, 0, -1)), PortalLink.from(Level.OVERWORLD, 7, -1));
        assertEquals(Optional.of(new PortalLink(Level.NETHER, -2, 1)), PortalLink.from(Level.OVERWORLD, -9, 15));
    }

    @Test
    void aNetherPointIsEightTimesFartherOutInTheOverworld() {
        assertEquals(Optional.of(new PortalLink(Level.OVERWORLD, 800, -200)), PortalLink.from(Level.NETHER, 100, -25));
        assertEquals(Optional.of(new PortalLink(Level.OVERWORLD, -8, 0)), PortalLink.from(Level.NETHER, -1, 0));
    }

    @Test
    void theEndHasNoPortalLinkedPoint() {
        assertEquals(Optional.empty(), PortalLink.from(Level.END, 1000, 1000));
    }
}
