/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), finder/structure/PieceFinder.java and
 * finder/Finder.java, master of 2026-10-12. Authors: KaptainWutax, 19MisterX98.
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
package dev.zeffut.chunkbasemod.fabric.crack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * One orientation of a structure piece, rebuilt block by block the way vanilla's piece code places it, then searched
 * for in the world: a match means the piece's corner is at the search position. Built once, then read-only, so one
 * instance serves every chunk and thread. Only blocks are compared, not their states (states change once placed).
 *
 * <p>Changes from SeedcrackerX: the piece is searched for in any {@link BlockGetter} at a given chunk instead of
 * holding a world and chunk, and the debug placement is dropped.
 */
class PieceFinder {

    private final BoundingBox boundingBox;
    protected final Map<BlockPos, BlockState> structure = new LinkedHashMap<>();

    protected Direction facing;
    protected int width;
    protected int height;
    protected int depth;
    protected Mirror mirror;
    protected Rotation rotation;

    PieceFinder(Direction facing, Vec3i size) {
        this.setOrientation(facing);
        this.width = size.getX();
        this.height = size.getY();
        this.depth = size.getZ();

        if (this.facing.getAxis() == Direction.Axis.Z) {
            this.boundingBox = new BoundingBox(0, 0, 0, size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        } else {
            this.boundingBox = new BoundingBox(0, 0, 0, size.getZ() - 1, size.getY() - 1, size.getX() - 1);
        }
    }

    Vec3i getLayout() {
        if (this.facing.getAxis() != Direction.Axis.Z) {
            return new Vec3i(this.depth, this.height, this.width);
        }
        return new Vec3i(this.width, this.height, this.depth);
    }

    /** The search positions (relative to the chunk's corner) where the whole piece is found. */
    List<BlockPos> findInChunk(BlockGetter level, ChunkPos chunkPos, List<BlockPos> searchPositions) {
        List<BlockPos> result = new ArrayList<>();
        if (this.structure.isEmpty()) {
            return result;
        }
        BlockPos origin = chunkPos.getWorldPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (BlockPos center : searchPositions) {
            boolean found = true;
            for (Map.Entry<BlockPos, BlockState> entry : this.structure.entrySet()) {
                pos.set(origin.getX() + center.getX() + entry.getKey().getX(), origin.getY() + center.getY() + entry.getKey().getY(),
                    origin.getZ() + center.getZ() + entry.getKey().getZ());
                BlockState state = level.getBlockState(pos);
                // Blockstate may change when it gets placed in the world, that's why it's using the block here.
                if (entry.getValue() != null && !state.getBlock().equals(entry.getValue().getBlock())) {
                    found = false;
                    break;
                }
            }
            if (found) {
                result.add(origin.offset(center));
            }
        }
        return result;
    }

    void setOrientation(Direction facing) {
        this.facing = facing;

        if (facing == null) {
            this.rotation = Rotation.NONE;
            this.mirror = Mirror.NONE;
        } else {
            switch (facing) {
                case SOUTH:
                    this.mirror = Mirror.LEFT_RIGHT;
                    this.rotation = Rotation.NONE;
                    break;
                case WEST:
                    this.mirror = Mirror.LEFT_RIGHT;
                    this.rotation = Rotation.CLOCKWISE_90;
                    break;
                case EAST:
                    this.mirror = Mirror.NONE;
                    this.rotation = Rotation.CLOCKWISE_90;
                    break;
                default:
                    this.mirror = Mirror.NONE;
                    this.rotation = Rotation.NONE;
            }
        }
    }

    protected int applyXTransform(int x, int z) {
        if (this.facing == null) {
            return x;
        }
        return switch (this.facing) {
            case NORTH, SOUTH -> this.boundingBox.minX() + x;
            case WEST -> this.boundingBox.maxX() - z;
            case EAST -> this.boundingBox.minX() + z;
            default -> x;
        };
    }

    protected int applyYTransform(int y) {
        return this.facing == null ? y : y + this.boundingBox.minY();
    }

    protected int applyZTransform(int x, int z) {
        if (this.facing == null) {
            return z;
        }
        return switch (this.facing) {
            case NORTH -> this.boundingBox.maxZ() - z;
            case SOUTH -> this.boundingBox.minZ() + z;
            case WEST, EAST -> this.boundingBox.minZ() + x;
            default -> z;
        };
    }

    protected BlockState getBlockAt(int ox, int oy, int oz) {
        int x = this.applyXTransform(ox, oz);
        int y = this.applyYTransform(oy);
        int z = this.applyZTransform(ox, oz);
        BlockPos pos = new BlockPos(x, y, z);

        return !this.boundingBox.isInside(pos)
            ? Blocks.AIR.defaultBlockState()
            : this.structure.getOrDefault(pos, Blocks.AIR.defaultBlockState());
    }

    void fillWithOutline(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, BlockState outline, BlockState inside, boolean onlyReplaceAir) {
        for (int y = minY; y <= maxY; ++y) {
            for (int x = minX; x <= maxX; ++x) {
                for (int z = minZ; z <= maxZ; ++z) {
                    if (!onlyReplaceAir || !this.getBlockAt(x, y, z).isAir()) {
                        if (y != minY && y != maxY && x != minX && x != maxX && z != minZ && z != maxZ) {
                            this.addBlock(inside, x, y, z);
                        } else {
                            this.addBlock(outline, x, y, z);
                        }
                    }
                }
            }
        }
    }

    void addBlock(BlockState state, int x, int y, int z) {
        BlockPos pos = new BlockPos(this.applyXTransform(x, z), this.applyYTransform(y), this.applyZTransform(x, z));

        if (this.boundingBox.isInside(pos)) {
            if (state == null) {
                this.structure.remove(pos);
                return;
            }
            if (this.mirror != Mirror.NONE) {
                state = state.mirror(this.mirror);
            }
            if (this.rotation != Rotation.NONE) {
                state = state.rotate(this.rotation);
            }
            this.structure.put(pos, state);
        }
    }
}
