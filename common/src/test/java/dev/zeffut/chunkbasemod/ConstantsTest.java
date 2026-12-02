package dev.zeffut.chunkbasemod;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConstantsTest {

    @Test
    void modIdMatchesFabricModJson() {
        assertEquals("chunkbasemod", Constants.MOD_ID);
    }
}
