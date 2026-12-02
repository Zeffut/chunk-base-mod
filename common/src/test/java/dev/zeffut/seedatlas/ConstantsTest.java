package dev.zeffut.seedatlas;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConstantsTest {

    @Test
    void modIdMatchesFabricModJson() {
        assertEquals("seedatlas", Constants.MOD_ID);
    }
}
