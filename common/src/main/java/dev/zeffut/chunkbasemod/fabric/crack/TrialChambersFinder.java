/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), finder/structure/TrialChambersFinder.java,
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
package dev.zeffut.chunkbasemod.fabric.crack;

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
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.block.entity.vault.VaultState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * Finds trial chambers by their start piece, one of the two chamber ends with an ominous vault ({@code chamber/end}).
 * Vanilla's jigsaw puts the start piece's template at the corner of the start chunk, rotated around it, between
 * y -40 and -20: each orientation puts the piece's corner at a known offset from that corner.
 *
 * <p>Changes from SeedcrackerX: one finder for every chunk, searched below y {@value #MAX_SEARCH_Y} only, the start chunk
 * returned instead of stored, and the biome check is the game's trial chambers tag (which leaves out the deep dark).
 */
final class TrialChambersFinder {

    private static final Vec3i SIZE = new Vec3i(19, 20, 19);
    /** Above the highest start piece (start heights -40 to -20). */
    private static final int MAX_SEARCH_Y = 16;

    private final List<JigsawFinder> finders = new ArrayList<>();

    TrialChambersFinder() {
        Direction.Plane.HORIZONTAL.forEach(direction -> {
            JigsawFinder end1 = new JigsawFinder(direction, SIZE);
            buildEnd1(end1);
            this.finders.add(end1);

            JigsawFinder end2 = new JigsawFinder(direction, SIZE);
            buildEnd2(end2);
            this.finders.add(end2);
        });
    }

    /** Whether trial chambers start in chunk {@code start}. */
    boolean startsIn(LevelReader level, BiomeLookup biomes, ChunkPos start) {
        if (!biomes.allows(start, BiomeTags.HAS_TRIAL_CHAMBERS)) {
            return false;
        }
        Map<Direction, List<BlockPos>> positions =
            JigsawFinder.getSearchPositions(0, 0, 0, 0, SIZE, level.getMinY(), Math.min(MAX_SEARCH_Y, level.getMaxY()));
        for (JigsawFinder finder : finders) {
            if (!finder.findInChunk(level, start, positions.get(finder.facing)).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    StructureObservation.Kind kind() {
        return StructureObservation.Kind.TRIAL_CHAMBERS;
    }

    private static void buildOminousVault(JigsawFinder finder, int x, int y, int z) {
        var air = Blocks.AIR.defaultBlockState();
        var polishedTuff = Blocks.POLISHED_TUFF.defaultBlockState();
        var polishedTuffSlabTop = Blocks.POLISHED_TUFF_SLAB.defaultBlockState()
            .setValue(SlabBlock.TYPE, SlabType.TOP);
        var ominousVault = Blocks.VAULT.defaultBlockState()
            .setValue(VaultBlock.FACING, Direction.NORTH)
            .setValue(VaultBlock.OMINOUS, true)
            .setValue(VaultBlock.STATE, VaultState.INACTIVE);
        var tuffBricks = Blocks.TUFF_BRICKS.defaultBlockState();
        var chiseledTuff = Blocks.CHISELED_TUFF.defaultBlockState();
        var redGlazedTerracotta = Blocks.GLAZED_TERRACOTTA.red().defaultBlockState();
        var waxedCopperBulbOn = Blocks.COPPER_BULB.waxed().unaffected().defaultBlockState()
            .setValue(CopperBulbBlock.LIT, true);
        var redCandle3 = Blocks.DYED_CANDLE.red().defaultBlockState()
            .setValue(CandleBlock.CANDLES, 3)
            .setValue(CandleBlock.LIT, true);
        var redCandle4 = Blocks.DYED_CANDLE.red().defaultBlockState()
            .setValue(CandleBlock.CANDLES, 4)
            .setValue(CandleBlock.LIT, true);
        var waxedOxidizedCopperGrate = Blocks.COPPER_GRATE.waxed().oxidized().defaultBlockState();

        finder.fillWithOutline(x, y, z, x + 2, y, z + 1, waxedOxidizedCopperGrate, waxedOxidizedCopperGrate, false);
        finder.addBlock(redCandle3, x, y + 1, z);
        finder.addBlock(redCandle4, x + 2, y + 1, z);
        finder.fillWithOutline(x, y + 1, z + 1, x + 2, y + 3, z + 1, polishedTuff, polishedTuff, false);
        finder.fillWithOutline(x, y + 2, z + 1, x + 2, y + 2, z + 1, polishedTuffSlabTop, polishedTuffSlabTop, false);
        finder.addBlock(ominousVault, x + 1, y + 1, z + 1);
        finder.addBlock(air, x + 1, y + 2, z + 1);
        finder.addBlock(waxedCopperBulbOn, x + 1, y + 3, z + 1);

        finder.fillWithOutline(x, y, z + 2, x + 2, y, z + 2, polishedTuff, polishedTuff, false);
        finder.fillWithOutline(x, y + 1, z + 2, x + 2, y + 3, z + 2, tuffBricks, tuffBricks, false);
        finder.addBlock(waxedCopperBulbOn, x + 1, y + 1, z + 2);
        finder.fillWithOutline(x, y + 2, z + 2, x + 2, y + 2, z + 2, redGlazedTerracotta, redGlazedTerracotta, false);
        finder.addBlock(chiseledTuff, x + 1, y + 2, z + 2);
    }

    private static void buildEnd1(JigsawFinder finder) {
        var air = Blocks.AIR.defaultBlockState();
        var tuffBricks = Blocks.TUFF_BRICKS.defaultBlockState();
        var waxedOxidizedCutCopper = Blocks.CUT_COPPER.waxed().oxidized().defaultBlockState();
        var waxedCopperBlock = Blocks.COPPER_BLOCK.waxed().unaffected().defaultBlockState();
        var chiseledTuff = Blocks.CHISELED_TUFF.defaultBlockState();
        var chiseledTuffBricks = Blocks.CHISELED_TUFF_BRICKS.defaultBlockState();
        var polishedTuff = Blocks.POLISHED_TUFF.defaultBlockState();

        // Sides
        finder.fillWithOutline(0, 0, 0, 0, 18, 18, tuffBricks, tuffBricks, false);
        finder.fillWithOutline(18, 0, 0, 18, 18, 18, tuffBricks, tuffBricks, false);

        // Top
        finder.fillWithOutline(0, 19, 0, 18, 19, 18, tuffBricks, tuffBricks, false);

        // Bottom
        finder.fillWithOutline(0, 0, 0, 18, 1, 18, tuffBricks, tuffBricks, false);

        // Wall
        finder.fillWithOutline(6, 6, 11, 12, 18, 12, tuffBricks, tuffBricks, false);

        // Base
        finder.fillWithOutline(6, 3, 11, 12, 3, 12, waxedOxidizedCutCopper, waxedOxidizedCutCopper, false);

        // Copper rings
        finder.fillWithOutline(6, 10, 11, 12, 10, 12, waxedCopperBlock, waxedCopperBlock, false);
        finder.fillWithOutline(6, 15, 11, 12, 15, 12, waxedCopperBlock, waxedCopperBlock, false);

        // Chiseled tuff line
        finder.fillWithOutline(6, 5, 12, 12, 5, 12, chiseledTuff, chiseledTuff, false);
        finder.fillWithOutline(6, 5, 11, 7, 5, 12, waxedCopperBlock, waxedCopperBlock, false);
        finder.fillWithOutline(11, 5, 11, 12, 5, 11, waxedCopperBlock, waxedCopperBlock, false);
        finder.fillWithOutline(7, 5, 12, 12, 5, 12, chiseledTuffBricks, chiseledTuffBricks, false);
        finder.addBlock(chiseledTuff, 8, 5, 12);
        finder.addBlock(chiseledTuff, 10, 5, 12);

        // Chiseled tuff brick rings
        finder.fillWithOutline(6, 7, 11, 12, 7, 12, chiseledTuffBricks, chiseledTuffBricks, false);
        finder.fillWithOutline(6, 12, 11, 12, 12, 12, chiseledTuffBricks, chiseledTuffBricks, false);
        finder.fillWithOutline(6, 17, 11, 12, 17, 12, chiseledTuffBricks, chiseledTuffBricks, false);

        // Carve
        finder.fillWithOutline(8, 3, 11, 10, 17, 11, air, air, false);
        finder.fillWithOutline(8, 18, 11, 10, 18, 12, polishedTuff, polishedTuff, false);

        // Vault
        buildOminousVault(finder, 8, 13, 10);
    }

    private static void buildEnd2(JigsawFinder finder) {
        var water = Blocks.WATER.defaultBlockState();
        var tuffBricks = Blocks.TUFF_BRICKS.defaultBlockState();
        var waxedOxidizedCopper = Blocks.COPPER_BLOCK.waxed().oxidized().defaultBlockState();
        var waxedCopperGrate = Blocks.COPPER_GRATE.waxed().unaffected().defaultBlockState();
        var diamondChest = Blocks.CHEST.defaultBlockState()
            .setValue(ChestBlock.FACING, Direction.SOUTH)
            .setValue(ChestBlock.TYPE, ChestType.SINGLE);

        // Sides
        finder.fillWithOutline(0, 0, 0, 0, 18, 18, tuffBricks, tuffBricks, false);
        finder.fillWithOutline(18, 0, 0, 18, 18, 18, tuffBricks, tuffBricks, false);

        // Top
        finder.fillWithOutline(0, 19, 0, 18, 19, 18, tuffBricks, tuffBricks, false);

        // Bottom
        finder.fillWithOutline(0, 0, 0, 18, 0, 18, tuffBricks, tuffBricks, false);
        finder.fillWithOutline(8, 0, 13, 10, 0, 17, waxedOxidizedCopper, waxedOxidizedCopper, false);

        // Water
        finder.fillWithOutline(4, 2, 8, 14, 2, 9, water, water, false);
        finder.fillWithOutline(3, 2, 11, 4, 2, 15, water, water, false);
        finder.fillWithOutline(14, 2, 11, 15, 2, 15, water, water, false);

        // Grates
        finder.fillWithOutline(8, 3, 11, 10, 5, 11, waxedCopperGrate, waxedCopperGrate, false);
        finder.fillWithOutline(7, 3, 13, 7, 5, 16, waxedCopperGrate, waxedCopperGrate, false);
        finder.fillWithOutline(11, 3, 13, 11, 5, 16, waxedCopperGrate, waxedCopperGrate, false);

        // Diamond Chest
        finder.addBlock(diamondChest, 9, 3, 6);

        // Vault
        buildOminousVault(finder, 8, 1, 15);
    }
}
