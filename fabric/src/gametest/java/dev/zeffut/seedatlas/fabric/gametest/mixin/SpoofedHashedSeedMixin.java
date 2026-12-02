package dev.zeffut.seedatlas.fabric.gametest.mixin;

import dev.zeffut.seedatlas.fabric.gametest.SpoofedHashedSeed;
import dev.zeffut.seedatlas.fabric.seed.SeedSession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Test only (gametest source set, never in the mod's jar): plays an anti-seedcrack server by altering the Hashed Seed
 * of every Login and Respawn packet before Seed Atlas reads it, while {@link SpoofedHashedSeed} is on.
 */
@Mixin(value = SeedSession.class, remap = false)
abstract class SpoofedHashedSeedMixin {

    @ModifyVariable(method = "hashedSeedReceived", at = @At("HEAD"), argsOnly = true)
    private static long seedatlasGametest$spoof(long hashedSeed) {
        return SpoofedHashedSeed.apply(hashedSeed);
    }
}
