/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), finder/structure/AbstractTempleFinder.java,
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
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;

/**
 * A hand-built single-piece structure (desert pyramid, jungle pyramid, swamp hut): vanilla places its piece at the
 * corner of its start chunk, at the surface, in one of four orientations. Searched at the chunk corner for heights 0
 * to 200, as SeedcrackerX does.
 *
 * <p>Changes from SeedcrackerX: one finder serves every chunk (pieces built once), the biome check is the game's
 * structure biome tag at the start chunk, and a match yields the start chunk as a {@link StructureObservation}
 * instead of feeding SeedcrackerX's data storage and renderers.
 */
abstract class AbstractTempleFinder {

    private static final int MIN_SEARCH_Y = 0;
    private static final int MAX_SEARCH_Y = 200;

    private final List<PieceFinder> finders = new ArrayList<>();
    private final TagKey<Biome> biomes;
    private final StructureObservation.Kind kind;

    AbstractTempleFinder(Vec3i size, TagKey<Biome> biomes, StructureObservation.Kind kind) {
        this.biomes = biomes;
        this.kind = kind;
        Direction.Plane.HORIZONTAL.forEach(direction -> {
            PieceFinder finder = new PieceFinder(direction, size);
            buildStructure(finder);
            this.finders.add(finder);
        });
    }

    abstract void buildStructure(PieceFinder finder);

    StructureObservation.Kind kind() {
        return kind;
    }

    /** Whether this structure starts in chunk {@code start}: the right biome there and the piece at its corner. */
    boolean startsIn(LevelReader level, BiomeLookup biomeLookup, ChunkPos start) {
        if (!biomeLookup.allows(start, biomes)) {
            return false;
        }
        List<BlockPos> searchPositions = searchPositions(level);
        for (PieceFinder finder : finders) {
            if (!finder.findInChunk(level, start, searchPositions).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static List<BlockPos> searchPositions(LevelReader level) {
        List<BlockPos> positions = new ArrayList<>();
        for (int y = Math.max(MIN_SEARCH_Y, level.getMinY()); y <= Math.min(MAX_SEARCH_Y, level.getMaxY()); y++) {
            positions.add(new BlockPos(0, y, 0));
        }
        return positions;
    }
}
