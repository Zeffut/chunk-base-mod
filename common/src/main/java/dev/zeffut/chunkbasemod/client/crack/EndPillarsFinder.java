/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), finder/decorator/EndPillarsFinder.java,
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

import dev.zeffut.chunkbasemod.crack.PillarObservation;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;

/**
 * Reads the heights of the End's ten obsidian pillars: vanilla 26.3 puts a bedrock block (under the end crystal) on
 * top of spike {@code i}, at the column {@code floor(42 cos(2(-π + iπ/10)))}, {@code floor(42 sin(...))} and at
 * height 76, 79... or 103. The crystals may be destroyed, the bedrock stays.
 *
 * <p>Changes from SeedcrackerX: only the ten top columns are read (instead of a search of every pillar chunk), the
 * heights must be ten distinct heights of vanilla's, and the origin is a parameter (the End's is (0, 0); tests build
 * an island elsewhere). Only meant for the End. Stateless: safe on any thread that may read {@code level}.
 */
public final class EndPillarsFinder {

    private static final int DISTANCE = 42;
    private static final int LOWEST = 76;
    private static final int STEP = 3;

    /** The top columns of the spikes, relative to the island's origin, in vanilla's spike order. */
    private static final List<int[]> COLUMNS = new ArrayList<>();

    static {
        for (int i = 0; i < PillarObservation.PILLARS; i++) {
            COLUMNS.add(new int[]{Mth.floor(DISTANCE * Math.cos(2.0 * (-Math.PI + Math.PI / 10.0 * i))),
                Mth.floor(DISTANCE * Math.sin(2.0 * (-Math.PI + Math.PI / 10.0 * i)))});
        }
    }

    /** Whether chunk ({@code chunkX}, {@code chunkZ}) of the End holds the top of a pillar. */
    public static boolean pillarChunk(int chunkX, int chunkZ) {
        for (int[] column : COLUMNS) {
            if (column[0] >> 4 == chunkX && column[1] >> 4 == chunkZ) {
                return true;
            }
        }
        return false;
    }

    /** The End's pillars, once every pillar's chunk is loaded. */
    public Optional<PillarObservation> find(LevelReader level) {
        return find(level, 0, 0);
    }

    /** The pillars of an island built around block ({@code originX}, {@code originZ}), if all ten tops are there. */
    public Optional<PillarObservation> find(LevelReader level, int originX, int originZ) {
        List<Integer> heights = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int[] column : COLUMNS) {
            int found = -1;
            for (int i = 0; i < PillarObservation.PILLARS; i++) {
                int y = LOWEST + STEP * i;
                if (level.getBlockState(pos.set(originX + column[0], y, originZ + column[1])).is(Blocks.BEDROCK)) {
                    if (found >= 0) {
                        return Optional.empty();
                    }
                    found = y;
                }
            }
            if (found < 0) {
                return Optional.empty();
            }
            heights.add(found);
        }
        try {
            return Optional.of(new PillarObservation(heights));
        } catch (IllegalArgumentException e) {
            // Two pillars of the same height: not vanilla's.
            return Optional.empty();
        }
    }
}
