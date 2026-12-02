package dev.zeffut.chunkbasemod.fabric.gametest;

/**
 * Test-only switch: while on, the Hashed Seed of the Login and Respawn packets reaches Chunk Base Mod altered (see
 * {@code SpoofedHashedSeedMixin}), as on a server with anti-seedcrack protection.
 */
public final class SpoofedHashedSeed {

    /** XORed into every Hashed Seed received while on. */
    public static final long MASK = 0x5EED_A71A5L;

    private static volatile boolean on;

    private SpoofedHashedSeed() {
    }

    public static void set(boolean spoofed) {
        on = spoofed;
    }

    public static long apply(long hashedSeed) {
        return on ? hashedSeed ^ MASK : hashedSeed;
    }
}
