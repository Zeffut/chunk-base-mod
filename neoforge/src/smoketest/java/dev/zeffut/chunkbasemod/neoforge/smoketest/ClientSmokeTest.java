package dev.zeffut.chunkbasemod.neoforge.smoketest;

import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.ChunkBaseModClient;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.ClientCommandHandler;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Dev-only client smoke test of the NeoForge build ({@code ./gradlew :neoforge:runClientSmoke}, never shipped): from
 * the title screen it creates a singleplayer world of a known seed, checks the mod's hooks (Seed Session joined with
 * the singleplayer World Seed, key mapping, client commands), opens the Seed Map, takes a screenshot and quits. It
 * logs one {@code CHUNKBASEMOD_SMOKE PASS} or {@code CHUNKBASEMOD_SMOKE FAIL} line, which Gradle checks.
 */
@Mod(value = "chunkbasemod_smoketest", dist = Dist.CLIENT)
public final class ClientSmokeTest {

    private static final Logger LOG = LogUtils.getLogger();
    private static final long SEED = 20261203L;
    private static final String WORLD = "chunkbasemod-smoke";
    /** Ticks before giving up (the game ticks 20 times a second once a world runs, less while loading). */
    private static final int TIMEOUT_TICKS = 20 * 60 * 5;

    private enum Step { TITLE, LOADING, IN_WORLD, SEED_MAP, SCREENSHOT, DONE }

    private Step step = Step.TITLE;
    private int ticks;
    private int stepTicks;
    private final List<String> failures = new ArrayList<>();

    public ClientSmokeTest() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
    }

    private void tick(Minecraft minecraft) {
        if (step == Step.DONE) {
            return;
        }
        ticks++;
        stepTicks++;
        try {
            run(minecraft);
        } catch (RuntimeException e) {
            LOG.error("Chunk Base Mod smoke test: step {} threw", step, e);
            failures.add(step + " threw " + e);
            finish(minecraft);
            return;
        }
        if (ticks > TIMEOUT_TICKS && step != Step.DONE) {
            failures.add("timed out at step " + step);
            finish(minecraft);
        }
    }

    private void run(Minecraft minecraft) {
        switch (step) {
            case TITLE -> {
                if (minecraft.gui.screen() instanceof TitleScreen title) {
                    LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT,
                        true, WorldDataConfiguration.DEFAULT);
                    minecraft.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(SEED, true, false),
                        WorldPresets::createNormalWorldDimensions, title);
                    next(Step.LOADING);
                }
            }
            case LOADING -> {
                if (minecraft.level != null && minecraft.player != null && minecraft.gui.screen() == null) {
                    next(Step.IN_WORLD);
                }
            }
            case IN_WORLD -> {
                // A few seconds in the world: chunks arrive (packet mixin), biomes are observed, the session settles.
                if (stepTicks < 60) {
                    return;
                }
                SeedStatus status = SeedSession.status();
                check(status.worldSeed().equals(OptionalLong.of(SEED)), "singleplayer World Seed resolved, got " + status);
                check(ChunkBaseModClient.openSeedMapKey().getName().equals("key.chunkbasemod.open_seed_map"), "Seed Map key registered");
                check(SeedSession.pins().isPresent(), "Pins opened on join");
                check(ClientCommandHandler.runCommand("chunkbasemod status"), "/chunkbasemod is a client command");
                check(ClientCommandHandler.runCommand("cbm status"), "/cbm is a client command");
                check(ClientCommandHandler.runCommand("cbm help"), "/cbm help lists the commands");
                // /cbm map opens the Seed Map at the next tick (ticket 32).
                check(ClientCommandHandler.runCommand("cbm map"), "/cbm map is a client command");
                next(Step.SEED_MAP);
            }
            case SEED_MAP -> {
                // Time for the first tiles to be drawn.
                if (stepTicks < 100) {
                    return;
                }
                check(minecraft.gui.screen() instanceof SeedMapScreen, "Seed Map screen open, got " + minecraft.gui.screen());
                Screenshot.grab(minecraft.gameDirectory, "neoforge_seed_map.png", minecraft.gameRenderer.mainRenderTarget(), 1,
                    message -> LOG.info("Chunk Base Mod smoke test: {}", message.getString()));
                next(Step.SCREENSHOT);
            }
            case SCREENSHOT -> {
                // The screenshot is written off the render thread.
                if (stepTicks >= 40) {
                    finish(minecraft);
                }
            }
            case DONE -> {
            }
        }
    }

    private void check(boolean ok, String what) {
        LOG.info("Chunk Base Mod smoke test: {} {}", ok ? "ok" : "FAILED", what);
        if (!ok) {
            failures.add(what);
        }
    }

    private void next(Step next) {
        LOG.info("Chunk Base Mod smoke test: {} -> {} after {} ticks", step, next, ticks);
        step = next;
        stepTicks = 0;
    }

    private void finish(Minecraft minecraft) {
        step = Step.DONE;
        if (failures.isEmpty()) {
            LOG.info("CHUNKBASEMOD_SMOKE PASS");
        } else {
            LOG.error("CHUNKBASEMOD_SMOKE FAIL {}", failures);
        }
        minecraft.stop();
    }
}
