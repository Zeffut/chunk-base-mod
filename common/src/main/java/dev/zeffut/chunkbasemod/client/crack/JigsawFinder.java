/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), finder/structure/JigsawFinder.java,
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

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

/**
 * A piece placed from a structure template rotated around a pivot (igloo): the rotation of vanilla's
 * {@code StructureTemplate} instead of the mirror-and-rotate of hand-built pieces.
 *
 * <p>Change from SeedcrackerX: the search positions are computed for a height range instead of read from the
 * shared chunk position list.
 */
class JigsawFinder extends PieceFinder {

    JigsawFinder(Direction facing, Vec3i size) {
        super(facing, size);
    }

    /**
     * Per orientation, the positions (relative to the start chunk's corner, for every height in [minY, maxY)) where
     * the piece's corner lands when its template is placed at the corner and rotated around ({@code xRotation},
     * {@code zRotation}).
     */
    static Map<Direction, List<BlockPos>> getSearchPositions(int xRotation, int zRotation, int xOffset, int zOffset, Vec3i size,
                                                            int minY, int maxY) {
        Map<Direction, List<BlockPos>> positions = new EnumMap<>(Direction.class);

        for (Direction direction : Direction.Plane.HORIZONTAL) {
            List<BlockPos> list = new ArrayList<>();
            //this was painful and my hope is to never do it again
            int x = switch (direction) {
                case EAST -> xRotation - size.getZ() + 1 + zRotation - zOffset;
                case SOUTH -> xRotation - size.getX() + 1 + xRotation - xOffset;
                case WEST -> xRotation - zRotation + zOffset;
                default -> xOffset;
            };
            int z = switch (direction) {
                case EAST -> zRotation - xRotation + xOffset;
                case SOUTH -> zRotation - size.getZ() + 1 + zRotation - zOffset;
                case WEST -> zRotation - size.getX() + 1 + xRotation - xOffset;
                default -> zOffset;
            };
            for (int y = minY; y < maxY; y++) {
                list.add(new BlockPos(x, y, z));
            }
            positions.put(direction, list);
        }
        return positions;
    }

    @Override
    void setOrientation(Direction facing) {
        this.facing = facing;
        this.mirror = Mirror.NONE;
        if (facing == null) {
            this.rotation = Rotation.NONE;
        } else {
            switch (facing) {
                case SOUTH -> this.rotation = Rotation.CLOCKWISE_180;
                case WEST -> this.rotation = Rotation.COUNTERCLOCKWISE_90;
                case EAST -> this.rotation = Rotation.CLOCKWISE_90;
                default -> this.rotation = Rotation.NONE;
            }
        }
    }

    @Override
    protected int applyXTransform(int x, int z) {
        if (this.facing == null) {
            return x;
        }
        return switch (this.facing) {
            case EAST -> -z + this.getLayout().getX() - 1;
            case SOUTH -> -x + this.getLayout().getX() - 1;
            case WEST -> z;
            default -> x;
        };
    }

    @Override
    protected int applyZTransform(int x, int z) {
        if (this.facing == null) {
            return z;
        }
        return switch (this.facing) {
            case EAST -> x;
            case SOUTH -> -z + this.getLayout().getZ() - 1;
            case WEST -> -x + this.getLayout().getZ() - 1;
            default -> z;
        };
    }
}
