package dev.zeffut.chunkbasemod.fabric.gametest.mixin;

import dev.zeffut.chunkbasemod.fabric.gametest.AntiPieImitation;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Test only (gametest source set, never in the mod's jar): plays the AntiPie plugin on the test server while
 * {@link AntiPieImitation} is on, by leaving out of every chunk packet the block entities it hides.
 */
@Mixin(ClientboundLevelChunkPacketData.class)
abstract class AntiPieChunkPacketMixin {

    @Redirect(method = "<init>(Lnet/minecraft/world/level/chunk/LevelChunk;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunk;getBlockEntities()Ljava/util/Map;"))
    private Map<BlockPos, BlockEntity> chunkbasemodGametest$hideBlockEntities(LevelChunk chunk) {
        return AntiPieImitation.sent(chunk);
    }
}
