/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), finder/structure/MonumentFinder.java,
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
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Finds an ocean monument by the top of its central tower (four pillars, a prismarine ring, sea lanterns), which is
 * the same in every orientation. Vanilla 26.3 builds the monument at y 39 centred on the north-west corner of its start
 * chunk, so that top lies at y 56 with its corner in the chunk north-west of the start chunk.
 *
 * <p>Changes from SeedcrackerX: one finder for every chunk, the start chunk returned instead of stored, and the
 * biome check is the game's monument tag at the start chunk instead of an ocean at the searched chunk.
 */
final class MonumentFinder {

    private static final Vec3i SIZE = new Vec3i(8, 5, 8);
    private static final int TOP_Y = 56;
    private static final List<BlockPos> SEARCH_POSITIONS = new ArrayList<>();

    static {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                SEARCH_POSITIONS.add(new BlockPos(x, TOP_Y, z));
            }
        }
    }

    private final PieceFinder finder = new PieceFinder(Direction.NORTH, SIZE);

    MonumentFinder() {
        buildStructure(finder);
    }

    /** Whether a monument starts in chunk {@code start}. */
    boolean startsIn(LevelReader level, BiomeLookup biomes, ChunkPos start) {
        return biomes.allows(start, BiomeTags.HAS_OCEAN_MONUMENT)
            && !finder.findInChunk(level, new ChunkPos(start.x() - 1, start.z() - 1), SEARCH_POSITIONS).isEmpty();
    }

    StructureObservation.Kind kind() {
        return StructureObservation.Kind.OCEAN_MONUMENT;
    }

    private static void buildStructure(PieceFinder finder) {
        BlockState prismarine = Blocks.PRISMARINE.defaultBlockState();
        BlockState prismarineBricks = Blocks.PRISMARINE_BRICKS.defaultBlockState();
        BlockState seaLantern = Blocks.SEA_LANTERN.defaultBlockState();

        //4 bottom pillars.
        for (int i = 0; i < 4; i++) {
            int x = i >= 2 ? 7 : 0;
            int z = i % 2 == 0 ? 0 : 7;

            for (int y = 0; y < 3; y++) {
                finder.addBlock(prismarineBricks, x, y, z);
            }
        }

        //First bend.
        for (int i = 0; i < 4; i++) {
            int x = i >= 2 ? 6 : 1;
            int z = i % 2 == 0 ? 1 : 6;
            finder.addBlock(prismarineBricks, x, 3, z);
        }

        //Prismarine ring.
        for (int x = 2; x <= 5; x++) {
            for (int z = 2; z <= 5; z++) {
                if (x == 2 || x == 5 || z == 2 || z == 5) {
                    finder.addBlock(prismarine, x, 4, z);
                }
            }
        }

        //Second bend.
        for (int i = 0; i < 4; i++) {
            int x = i >= 2 ? 5 : 2;
            int z = i % 2 == 0 ? 2 : 5;
            finder.addBlock(prismarineBricks, x, 4, z);
            finder.addBlock(seaLantern, x, 3, z);
        }
    }
}
