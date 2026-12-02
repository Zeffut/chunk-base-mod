package dev.zeffut.chunkbasemod.fabric.gametest.mixin;

import dev.zeffut.chunkbasemod.fabric.gametest.SpoofedHashedSeed;
import dev.zeffut.chunkbasemod.fabric.seed.SeedSession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Test only (gametest source set, never in the mod's jar): plays an anti-seedcrack server by altering the Hashed Seed
 * of every Login and Respawn packet before Chunk Base Mod reads it, while {@link SpoofedHashedSeed} is on.
 */
@Mixin(value = SeedSession.class, remap = false)
abstract class SpoofedHashedSeedMixin {

    @ModifyVariable(method = "hashedSeedReceived", at = @At("HEAD"), argsOnly = true)
    private static long chunkbasemodGametest$spoof(long hashedSeed) {
        return SpoofedHashedSeed.apply(hashedSeed);
    }
}
