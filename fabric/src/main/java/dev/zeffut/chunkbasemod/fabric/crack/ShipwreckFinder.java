/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), finder/structure/ShipwreckFinder.java and
 * finder/BlockFinder.java, master of 2026-10-12. Authors: KaptainWutax, 19MisterX98. The chest analysis comes from
 * casual-mod by skyrising (https://github.com/skyrising/casual-mod, ShipwreckFinder.java), as credited there.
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

import dev.zeffut.chunkbasemod.crack.StructureObservation;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Finds shipwrecks by their single chests: the stairs and trapdoors around a chest tell which ship template it is and
 * how it is rotated, hence where the template's origin is; vanilla places that origin at the corner of the start
 * chunk, so only an origin on a chunk corner counts.
 *
 * <p>Changes from SeedcrackerX: chests are looked for only in chunk sections whose palette may hold one (instead of
 * reading every block of nine chunks), the block entity is not read (off the client thread it is not safe to), the
 * biome check is the game's shipwreck tags at the start chunk, and the start chunk is returned instead of stored.
 */
final class ShipwreckFinder {

    /** The shipwrecks whose chests are in chunk ({@code chunkX}, {@code chunkZ}), as Observations of their start chunk. */
    void findInChunk(LevelReader level, BiomeLookup biomes, int chunkX, int chunkZ, java.util.function.Consumer<StructureObservation> found) {
        ChunkAccess chunk = level.getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        if (chunk == null) {
            return;
        }
        LevelChunkSection[] sections = chunk.getSections();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(state -> state.is(Blocks.CHEST))) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (state.is(Blocks.CHEST) && state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
                            pos.set((chunkX << 4) + x, baseY + y, (chunkZ << 4) + z);
                            onChestFound(level, pos.immutable(), state)
                                .filter(start -> biomes.allows(start, BiomeTags.HAS_SHIPWRECK) || biomes.allows(start, BiomeTags.HAS_SHIPWRECK_BEACHED))
                                .ifPresent(start -> found.accept(new StructureObservation(StructureObservation.Kind.SHIPWRECK, start.x(), start.z())));
                        }
                    }
                }
            }
        }
    }

    /**
     * Source: https://github.com/skyrising/casual-mod/blob/master/src/main/java/de/skyrising/casual/ShipwreckFinder.java
     * The start chunk of the shipwreck this chest belongs to, if the blocks around it say so.
     */
    private static Optional<ChunkPos> onChestFound(LevelReader world, BlockPos pos, BlockState chest) {
        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos(pos.getX(), pos.getY(), pos.getZ());
        Direction chestFacing = chest.getValue(ChestBlock.FACING);

        int[] stairs = new int[4];
        int totalStairs = 0;
        int[] trapdoors = new int[4];
        int totalTrapdoors = 0;
        for (int y = -1; y <= 2; y++) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    mutablePos.set(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
                    BlockState neighborState = world.getBlockState(mutablePos);
                    Block neighborBlock = neighborState.getBlock();
                    if (neighborBlock == Blocks.VOID_AIR) return Optional.empty();

                    if (neighborBlock instanceof StairBlock) {
                        stairs[y + 1]++;
                        totalStairs++;
                    } else if (neighborBlock instanceof TrapDoorBlock) {
                        trapdoors[y + 1]++;
                        totalTrapdoors++;
                    }
                }
            }
        }
        int chestX = 4;
        int chestY = 2;
        int chestZ = 0;
        Direction direction = chestFacing;

        if (trapdoors[3] > 4) { // with_mast[_degraded]
            chestZ = 9;
        } else if (totalTrapdoors == 0 && stairs[3] == 3) { // upsidedown_backhalf[_degraded]
            if (stairs[0] == 0) {
                chestX = 2;
                chestZ = 12;
                direction = chestFacing.getOpposite();
            } else { // upsidedown front
                chestX = 3;
                chestY = 5;
                chestZ = 17;
                direction = chestFacing.getClockWise();
            }
        } else if (totalTrapdoors == 0) { // rightsideup that have backhalf
            boolean sideways = false;
            if (stairs[0] == 4) {
                if (totalStairs > 4) {
                    chestX = 6;
                    chestY = 4;
                    chestZ = 12;
                    direction = chestFacing.getOpposite();
                } else { // sideways backhalf
                    chestX = 6;
                    chestY = 3;
                    chestZ = 8;
                    sideways = true;
                    direction = chestFacing.getOpposite();
                }
            } else if (stairs[0] == 3 && totalStairs > 5) {
                chestX = 5;
                chestZ = 6;
                direction = chestFacing.getCounterClockWise();
            } else if (totalStairs == 3 && stairs[0] == 1 && stairs[2] == 1 && stairs[3] == 1) { // upsidedown full
                chestX = 3;
                chestY = 5;
                chestZ = 17;
                direction = chestFacing.getClockWise();
            }

            mutablePos.set(pos);
            mutablePos.move(0, -chestY, 0);
            mutablePos.move(direction.getClockWise(), chestX - 4);
            mutablePos.move(direction, -chestZ - 1);

            if (world.getBlockState(mutablePos).is(BlockTags.MINEABLE_WITH_AXE)) {
                chestZ += sideways ? 11 : 12;
            }
        } else if (totalTrapdoors == 2 && trapdoors[3] == 2 && stairs[3] == 3) { // rightsideup_fronthalf[_degraded]
            chestZ = 8;
        } else if (totalTrapdoors == 2 && totalStairs == 4 && stairs[0] == 2) { //sideways-fronthalf
            chestX = 5;
            chestY = 3;
            chestZ = 8;
        }

        if (chestZ != 0) {
            mutablePos.set(pos);
            mutablePos.move(direction, 15 - chestZ);
            mutablePos.move(direction.getClockWise(), chestX - 4);
            mutablePos.move(-4, -chestY, -15);

            if ((mutablePos.getX() & 0xf) == 0 && (mutablePos.getZ() & 0xf) == 0) {
                return Optional.of(ChunkPos.containing(mutablePos));
            }
        }
        return Optional.empty();
    }
}
