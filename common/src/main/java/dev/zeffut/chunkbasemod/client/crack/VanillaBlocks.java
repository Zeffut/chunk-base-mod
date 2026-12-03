package dev.zeffut.chunkbasemod.client.crack;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Blocks the finders look for, by their vanilla id: the same in every supported Minecraft version, while their Java
 * fields are not (from Minecraft 26.2 on, the dyed and waxed blocks are grouped in collections such as
 * {@code Blocks.DYED_TERRACOTTA.orange()}, 26.1.2 has one field per block such as {@code Blocks.ORANGE_TERRACOTTA}).
 * ADR-0008.
 */
final class VanillaBlocks {

    private VanillaBlocks() {
    }

    /** The default state of the vanilla block {@code id}, e.g. {@code orange_terracotta}. */
    static BlockState defaultState(String id) {
        Block block = BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(id))
            .orElseThrow(() -> new IllegalStateException("No vanilla block " + id));
        return block.defaultBlockState();
    }
}
