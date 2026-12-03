/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), finder/structure/JunglePyramidFinder.java, master of
 * 2026-10-12. Authors: KaptainWutax, 19MisterX98.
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
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RedstoneSide;

/**
 * Finds a jungle pyramid by its fixed blocks, in the four orientations vanilla's piece can take. The piece is unchanged
 * from SeedcrackerX; the biome check uses the game's own structure biome tag instead of SeedFinding's biomes.
 */
final class JunglePyramidFinder extends AbstractTempleFinder {

    JunglePyramidFinder() {
        super(new Vec3i(12, 10, 15), BiomeTags.HAS_JUNGLE_TEMPLE, StructureObservation.Kind.JUNGLE_PYRAMID);
    }

    @Override
    void buildStructure(PieceFinder finder) {
        BlockState eastStairs = Blocks.COBBLESTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        BlockState westStairs = Blocks.COBBLESTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
        BlockState southStairs = Blocks.COBBLESTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH);
        BlockState northStairs = Blocks.COBBLESTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
        finder.addBlock(northStairs, 5, 9, 6);
        finder.addBlock(northStairs, 6, 9, 6);
        finder.addBlock(southStairs, 5, 9, 8);
        finder.addBlock(southStairs, 6, 9, 8);
        finder.addBlock(northStairs, 4, 0, 0);
        finder.addBlock(northStairs, 5, 0, 0);
        finder.addBlock(northStairs, 6, 0, 0);
        finder.addBlock(northStairs, 7, 0, 0);
        finder.addBlock(northStairs, 4, 1, 8);
        finder.addBlock(northStairs, 4, 2, 9);
        finder.addBlock(northStairs, 4, 3, 10);
        finder.addBlock(northStairs, 7, 1, 8);
        finder.addBlock(northStairs, 7, 2, 9);
        finder.addBlock(northStairs, 7, 3, 10);
        finder.addBlock(eastStairs, 4, 4, 5);
        finder.addBlock(westStairs, 7, 4, 5);
        finder.addBlock((Blocks.TRIPWIRE_HOOK.defaultBlockState().setValue(TripWireHookBlock.FACING, Direction.EAST)).setValue(TripWireHookBlock.ATTACHED, true), 1, -3, 8);
        finder.addBlock((Blocks.TRIPWIRE_HOOK.defaultBlockState().setValue(TripWireHookBlock.FACING, Direction.WEST)).setValue(TripWireHookBlock.ATTACHED, true), 4, -3, 8);
        finder.addBlock(((Blocks.TRIPWIRE.defaultBlockState().setValue(TripWireBlock.EAST, true)).setValue(TripWireBlock.WEST, true)).setValue(TripWireBlock.ATTACHED, true), 2, -3, 8);
        finder.addBlock(((Blocks.TRIPWIRE.defaultBlockState().setValue(TripWireBlock.EAST, true)).setValue(TripWireBlock.WEST, true)).setValue(TripWireBlock.ATTACHED, true), 3, -3, 8);
        BlockState blockState_5 = (Blocks.REDSTONE_WIRE.defaultBlockState().setValue(BlockStateProperties.SOUTH_REDSTONE, RedstoneSide.SIDE)).setValue(BlockStateProperties.SOUTH_REDSTONE, RedstoneSide.SIDE);
        finder.addBlock(Blocks.REDSTONE_WIRE.defaultBlockState().setValue(BlockStateProperties.SOUTH_REDSTONE, RedstoneSide.SIDE), 5, -3, 7);
        finder.addBlock(blockState_5, 5, -3, 6);
        finder.addBlock(blockState_5, 5, -3, 5);
        finder.addBlock(blockState_5, 5, -3, 4);
        finder.addBlock(blockState_5, 5, -3, 3);
        finder.addBlock(blockState_5, 5, -3, 2);
        finder.addBlock((Blocks.REDSTONE_WIRE.defaultBlockState().setValue(BlockStateProperties.NORTH_REDSTONE, RedstoneSide.SIDE)).setValue(BlockStateProperties.WEST_REDSTONE, RedstoneSide.SIDE), 5, -3, 1);
        finder.addBlock(Blocks.REDSTONE_WIRE.defaultBlockState().setValue(BlockStateProperties.EAST_REDSTONE, RedstoneSide.SIDE), 4, -3, 1);
        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 3, -3, 1);

        finder.addBlock(Blocks.VINE.defaultBlockState().setValue(VineBlock.SOUTH, true), 3, -2, 2);
        finder.addBlock((Blocks.TRIPWIRE_HOOK.defaultBlockState().setValue(TripWireHookBlock.FACING, Direction.NORTH)).setValue(TripWireHookBlock.ATTACHED, true), 7, -3, 1);
        finder.addBlock((Blocks.TRIPWIRE_HOOK.defaultBlockState().setValue(TripWireHookBlock.FACING, Direction.SOUTH)).setValue(TripWireHookBlock.ATTACHED, true), 7, -3, 5);
        finder.addBlock(((Blocks.TRIPWIRE.defaultBlockState().setValue(TripWireBlock.NORTH, true)).setValue(TripWireBlock.SOUTH, true)).setValue(TripWireBlock.ATTACHED, true), 7, -3, 2);
        finder.addBlock(((Blocks.TRIPWIRE.defaultBlockState().setValue(TripWireBlock.NORTH, true)).setValue(TripWireBlock.SOUTH, true)).setValue(TripWireBlock.ATTACHED, true), 7, -3, 3);
        finder.addBlock(((Blocks.TRIPWIRE.defaultBlockState().setValue(TripWireBlock.NORTH, true)).setValue(TripWireBlock.SOUTH, true)).setValue(TripWireBlock.ATTACHED, true), 7, -3, 4);
        finder.addBlock(Blocks.REDSTONE_WIRE.defaultBlockState().setValue(BlockStateProperties.EAST_REDSTONE, RedstoneSide.SIDE), 8, -3, 6);
        finder.addBlock((Blocks.REDSTONE_WIRE.defaultBlockState().setValue(BlockStateProperties.WEST_REDSTONE, RedstoneSide.SIDE)).setValue(BlockStateProperties.SOUTH_REDSTONE, RedstoneSide.SIDE), 9, -3, 6);
        finder.addBlock((Blocks.REDSTONE_WIRE.defaultBlockState().setValue(BlockStateProperties.NORTH_REDSTONE, RedstoneSide.SIDE)).setValue(BlockStateProperties.SOUTH_REDSTONE, RedstoneSide.UP), 9, -3, 5);
        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 9, -3, 4);
        finder.addBlock(Blocks.REDSTONE_WIRE.defaultBlockState().setValue(BlockStateProperties.NORTH_REDSTONE, RedstoneSide.SIDE), 9, -2, 4);

        finder.addBlock(Blocks.VINE.defaultBlockState().setValue(VineBlock.EAST, true), 8, -1, 3);
        finder.addBlock(Blocks.VINE.defaultBlockState().setValue(VineBlock.EAST, true), 8, -2, 3);

        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 9, -3, 2);
        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 8, -3, 1);
        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 4, -3, 5);
        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 5, -2, 5);
        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 5, -1, 5);
        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 6, -3, 5);
        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 7, -2, 5);
        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 7, -1, 5);
        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 8, -3, 5);
        finder.addBlock(Blocks.CHISELED_STONE_BRICKS.defaultBlockState(), 8, -2, 11);
        finder.addBlock(Blocks.CHISELED_STONE_BRICKS.defaultBlockState(), 9, -2, 11);
        finder.addBlock(Blocks.CHISELED_STONE_BRICKS.defaultBlockState(), 10, -2, 11);
        BlockState blockState_6 = (Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACING, Direction.NORTH)).setValue(LeverBlock.FACE, AttachFace.WALL);
        finder.addBlock(blockState_6, 8, -2, 12);
        finder.addBlock(blockState_6, 9, -2, 12);
        finder.addBlock(blockState_6, 10, -2, 12);
        finder.addBlock(Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 10, -2, 9);
        finder.addBlock(Blocks.REDSTONE_WIRE.defaultBlockState().setValue(BlockStateProperties.NORTH_REDSTONE, RedstoneSide.SIDE), 8, -2, 9);
        finder.addBlock(Blocks.REDSTONE_WIRE.defaultBlockState().setValue(BlockStateProperties.SOUTH_REDSTONE, RedstoneSide.SIDE), 8, -2, 10);
        finder.addBlock(Blocks.REDSTONE_WIRE.defaultBlockState(), 10, -1, 9);
        finder.addBlock(Blocks.STICKY_PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.UP), 9, -2, 8);
        finder.addBlock(Blocks.STICKY_PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.WEST), 10, -2, 8);
        finder.addBlock(Blocks.STICKY_PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.WEST), 10, -1, 8);
        finder.addBlock(Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING, Direction.NORTH), 10, -2, 10);
    }
}
