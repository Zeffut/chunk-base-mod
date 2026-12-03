/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), finder/structure/EndCityFinder.java,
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
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Finds an end city by its base floor (end stone brick walls, purpur pillars at the corners, purple glass windows, a
 * doorway), in the four orientations. Vanilla 26.3 places the base floor's template at block (7, 7) of the start chunk
 * and rotates it around that block: since 1.19, one block diagonally inside the floor's corner lies in the start chunk
 * whatever the rotation.
 *
 * <p>Changes from SeedcrackerX: the floor's corners are looked for only on purpur blocks of the chunk sections whose
 * palette may hold some (instead of every position of four chunks), one finder serves every chunk, and the start chunk
 * is returned instead of stored. Only meant for the End.
 */
final class EndCityFinder {

    private static final Vec3i SIZE = new Vec3i(8, 4, 8);

    private final List<PieceFinder> finders = new ArrayList<>();

    EndCityFinder() {
        Direction.Plane.HORIZONTAL.forEach(direction -> {
            PieceFinder finder = new PieceFinder(direction, SIZE);
            buildStructure(finder);
            this.finders.add(finder);
        });
    }

    /**
     * The end cities whose base floor corner is in chunk ({@code chunkX}, {@code chunkZ}), as Observations of their
     * start chunk.
     */
    void findInChunk(LevelReader level, BiomeLookup biomes, int chunkX, int chunkZ, Consumer<StructureObservation> found) {
        ChunkAccess chunk = level.getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        if (chunk == null) {
            return;
        }
        ChunkPos chunkPos = new ChunkPos(chunkX, chunkZ);
        LevelChunkSection[] sections = chunk.getSections();
        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(state -> state.is(Blocks.PURPUR_BLOCK))) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (!section.getBlockState(x, y, z).is(Blocks.PURPUR_BLOCK)) {
                            continue;
                        }
                        List<BlockPos> corner = List.of(new BlockPos(x, baseY + y, z));
                        for (PieceFinder finder : finders) {
                            for (BlockPos pos : finder.findInChunk(level, chunkPos, corner)) {
                                // Minecraft 1.19 moved end cities by 1 block.
                                ChunkPos start = ChunkPos.containing(pos.offset(1, 0, 1));
                                if (biomes.allows(start, BiomeTags.HAS_END_CITY)) {
                                    found.accept(new StructureObservation(StructureObservation.Kind.END_CITY, start.x(), start.z()));
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static void buildStructure(PieceFinder finder) {
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState endstoneBricks = Blocks.END_STONE_BRICKS.defaultBlockState();
        BlockState purpur = Blocks.PURPUR_BLOCK.defaultBlockState();
        BlockState purpurPillar = Blocks.PURPUR_PILLAR.defaultBlockState();
        BlockState purpleGlass = VanillaBlocks.defaultState("magenta_stained_glass");

        //Walls
        finder.fillWithOutline(0, 0, 0, 7, 4, 7, endstoneBricks, null, false);

        //Wall sides
        finder.fillWithOutline(0, 0, 0, 0, 3, 0, purpurPillar, purpurPillar, false);
        finder.fillWithOutline(7, 0, 0, 7, 3, 0, purpurPillar, purpurPillar, false);
        finder.fillWithOutline(0, 0, 7, 0, 3, 7, purpurPillar, purpurPillar, false);
        finder.fillWithOutline(7, 0, 7, 7, 3, 7, purpurPillar, purpurPillar, false);

        //Floor
        finder.fillWithOutline(0, 0, 0, 7, 0, 7, purpur, purpur, false);

        //Doorway
        finder.fillWithOutline(3, 1, 0, 4, 3, 0, air, air, false);

        //Windows
        finder.fillWithOutline(0, 2, 2, 0, 3, 2, purpleGlass, purpleGlass, false);
        finder.fillWithOutline(0, 2, 5, 0, 3, 5, purpleGlass, purpleGlass, false);
        finder.fillWithOutline(7, 2, 2, 7, 3, 2, purpleGlass, purpleGlass, false);
        finder.fillWithOutline(7, 2, 5, 7, 3, 5, purpleGlass, purpleGlass, false);
    }
}
