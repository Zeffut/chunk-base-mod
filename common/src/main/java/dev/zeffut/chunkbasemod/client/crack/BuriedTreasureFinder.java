/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), finder/structure/BuriedTreasureFinder.java and
 * finder/BlockFinder.java,
 * master of 2026-10-12. Authors: KaptainWutax, 19MisterX98.
 *
 * MIT License
 *
 * Copyright (c) 2020 KaptainWutax
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package dev.zeffut.chunkbasemod.client.crack;

import dev.zeffut.chunkbasemod.crack.StructureObservation;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Finds a buried treasure by its chest: vanilla 26.3's {@code BuriedTreasureStructure} puts its piece at block (9, 9)
 * of the start chunk, and the piece sinks the chest from the ocean floor onto the first sandstone, stone, andesite,
 * granite or diorite below. A dry chest at (9, 9) on such a block is the start chunk itself.
 *
 * <p>Changes from SeedcrackerX: only the (9, 9) column is read instead of the whole chunk, the block entity is not
 * read, the biome check is the game's buried treasure tag at the start chunk, copper ore is accepted under the chest
 * (ores replace stone after the treasure is placed, copper among them since 1.17), and the start chunk is returned
 * instead of stored.
 */
final class BuriedTreasureFinder {

    /** Block (9, 9) of the start chunk: {@code chunkPos.getBlockX(9)}, {@code chunkPos.getBlockZ(9)}. */
    private static final int CHEST_X = 9, CHEST_Z = 9;

    private static final List<Block> CHEST_HOLDERS = List.of(
        Blocks.SANDSTONE, Blocks.STONE, Blocks.ANDESITE, Blocks.GRANITE, Blocks.DIORITE,
        // Population can turn stone, andesite, granite and diorite into ores...
        Blocks.COAL_ORE, Blocks.IRON_ORE, Blocks.GOLD_ORE, Blocks.COPPER_ORE,
        // Ocean can turn stone into gravel.
        Blocks.GRAVEL);

    /** Whether a buried treasure starts in chunk {@code start}. */
    boolean startsIn(LevelReader level, BiomeLookup biomes, ChunkPos start) {
        if (!biomes.allows(start, BiomeTags.HAS_BURIED_TREASURE)) {
            return false;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(start.getBlockX(CHEST_X), 0, start.getBlockZ(CHEST_Z));
        BlockState below = level.getBlockState(pos.setY(level.getMinY()));
        for (int y = level.getMinY() + 1; y <= level.getMaxY(); y++) {
            BlockState state = level.getBlockState(pos.setY(y));
            if (state.is(Blocks.CHEST) && !state.getValue(ChestBlock.WATERLOGGED) && CHEST_HOLDERS.contains(below.getBlock())) {
                return true;
            }
            below = state;
        }
        return false;
    }

    StructureObservation.Kind kind() {
        return StructureObservation.Kind.BURIED_TREASURE;
    }
}
