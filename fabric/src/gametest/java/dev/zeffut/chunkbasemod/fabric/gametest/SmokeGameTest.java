package dev.zeffut.chunkbasemod.fabric.gametest;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * Trivial GameTest proving the integration-test harness runs on a real headless server.
 * Prior art for the known-answer World Model tests.
 */
public class SmokeGameTest {

    @GameTest
    public void harnessRuns(GameTestHelper helper) {
        helper.succeed();
    }
}
