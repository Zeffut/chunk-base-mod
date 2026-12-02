package dev.zeffut.chunkbasemod.seed;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Optional;
import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A World Seed typed by the player, with the command or in the Seed Map (story 3, ticket 22): read the way the world
 * creation screen reads it (a number as is, any other text hashed), then proposed to Seed Resolution as MANUAL.
 */
class TypedSeedTest {

    private static final PlayedWorld SERVER = PlayedWorld.server("play.example.net:25565");

    @TempDir
    Path configDir;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private SeedResolution start() {
        return SeedResolution.start(SERVER, new SeedProfiles(configDir), Runnable::run);
    }

    private static void assertTyped(SeedResolution resolution, long expected) {
        SeedStatus status = resolution.status();
        assertEquals(OptionalLong.of(expected), status.worldSeed());
        assertEquals(Optional.of(SeedSource.MANUAL), status.source());
    }

    @Test
    void aNumberIsTheWorldSeedItself() {
        SeedResolution resolution = start();

        assertEquals(OptionalLong.of(8675309L), resolution.manualSeed("8675309"));
        assertTyped(resolution, 8675309L);
    }

    @Test
    void aNegativeNumberIsTheWorldSeedItself() {
        SeedResolution resolution = start();

        assertEquals(OptionalLong.of(-4172144997902289642L), resolution.manualSeed("-4172144997902289642"));
        assertTyped(resolution, -4172144997902289642L);
    }

    @Test
    void textIsHashedLikeTheWorldCreationScreen() {
        SeedResolution resolution = start();

        // "hello".hashCode(), as the world creation screen turns a text seed into a number.
        assertEquals(OptionalLong.of(99162322L), resolution.manualSeed("hello"));
        assertTyped(resolution, 99162322L);
    }

    @Test
    void aNumberTooLargeForALongIsReadAsText() {
        SeedResolution resolution = start();

        // "99999999999999999999".hashCode()
        assertEquals(OptionalLong.of(1260560192L), resolution.manualSeed("99999999999999999999"));
    }

    @Test
    void surroundingSpacesAreIgnored() {
        SeedResolution resolution = start();

        assertEquals(OptionalLong.of(42L), resolution.manualSeed("  42 \t"));
        assertTyped(resolution, 42L);
    }

    @Test
    void anEmptyOrBlankSeedChangesNothing() {
        SeedResolution resolution = start();
        resolution.manualSeed(7L);

        assertEquals(OptionalLong.empty(), resolution.manualSeed(""));
        assertEquals(OptionalLong.empty(), resolution.manualSeed("   "));
        assertTyped(resolution, 7L);
    }
}
