/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), finder/structure/IglooFinder.java,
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
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Finds the top of an igloo (snow walls, ice windows, crafting table). Vanilla places its template at the corner of
 * the start chunk rotated around the pivot (3, 5) (26.3's {@code IglooPieces}), so each orientation puts the piece's
 * corner at a known offset from that corner: a match there gives the start chunk, whatever the rotation.
 *
 * <p>Changes from SeedcrackerX: one finder for every chunk, the start chunk returned instead of stored, and a loose
 * biome check (SeedcrackerX had none).
 */
final class IglooFinder {

    private static final Vec3i SIZE = new Vec3i(7, 5, 8);
    private static final int PIVOT_X = 3, PIVOT_Z = 5;

    private final List<JigsawFinder> finders = new ArrayList<>();

    IglooFinder() {
        Direction.Plane.HORIZONTAL.forEach(direction -> {
            JigsawFinder finder = new JigsawFinder(direction, SIZE);
            buildStructure(finder);
            this.finders.add(finder);
        });
    }

    /** Whether an igloo starts in chunk {@code start}. */
    boolean startsIn(LevelReader level, BiomeLookup biomes, ChunkPos start) {
        if (!biomes.allows(start, BiomeTags.HAS_IGLOO)) {
            return false;
        }
        Map<Direction, List<BlockPos>> positions =
            JigsawFinder.getSearchPositions(PIVOT_X, PIVOT_Z, 0, 0, SIZE, level.getMinY(), level.getMaxY());
        for (JigsawFinder finder : finders) {
            if (!finder.findInChunk(level, start, positions.get(finder.facing)).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    StructureObservation.Kind kind() {
        return StructureObservation.Kind.IGLOO;
    }

    private static void buildStructure(JigsawFinder finder) {
        BlockState snow = Blocks.SNOW_BLOCK.defaultBlockState();
        BlockState ice = Blocks.ICE.defaultBlockState();
        BlockState workBench = Blocks.CRAFTING_TABLE.defaultBlockState();

        finder.addBlock(workBench, 1, 1, 5);
        for (int y = 0; y < 3; y++) {
            finder.addBlock(snow, 2, y, 0);
            finder.addBlock(snow, 2, y, 1);
            finder.addBlock(snow, 1, y, 2);
            finder.addBlock(snow, 0, y, 3);
            finder.addBlock(snow, 0, y, 4);
            finder.addBlock(ice, 0, 1, 4);
            finder.addBlock(snow, 0, y, 5);
            finder.addBlock(snow, 1, y, 6);
            finder.addBlock(snow, 2, y, 7);

            finder.addBlock(snow, 3, y, 7);

            finder.addBlock(snow, 4, y, 0);
            finder.addBlock(snow, 4, y, 1);
            finder.addBlock(snow, 5, y, 2);
            finder.addBlock(snow, 6, y, 3);
            finder.addBlock(snow, 6, y, 4);
            finder.addBlock(ice, 6, 1, 4);
            finder.addBlock(snow, 6, y, 5);
            finder.addBlock(snow, 5, y, 6);
            finder.addBlock(snow, 4, y, 7);
        }
    }
}
