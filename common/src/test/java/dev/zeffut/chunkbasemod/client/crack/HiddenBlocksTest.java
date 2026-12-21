package dev.zeffut.chunkbasemod.client.crack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The blocks a hiding plugin keeps from the client, and how the client tells (ticket 40): AntiPie sends chests,
 * spawners, vaults... without their block entity until the player sees them; anti-xray plugins send other blocks in
 * their place and the real ones by a block update later.
 */
class HiddenBlocksTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theBlocksAHidingPluginRevealsLaterAreTheOnesThatStartAStructureScanAgain() {
        for (BlockState state : new BlockState[] {Blocks.CHEST.defaultBlockState(), Blocks.TRAPPED_CHEST.defaultBlockState(),
            Blocks.SPAWNER.defaultBlockState(), Blocks.TRIAL_SPAWNER.defaultBlockState(), Blocks.VAULT.defaultBlockState(),
            Blocks.BARREL.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState()}) {
            assertTrue(HiddenBlocks.reveals(state), state + " may have been hidden");
        }
        for (BlockState state : new BlockState[] {Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(),
            Blocks.SAND.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState(), Blocks.WATER.defaultBlockState()}) {
            assertFalse(HiddenBlocks.reveals(state), state + ": players place and break them all the time");
        }
    }

    /** A chunk section as a map of its non-air blocks, and the positions holding a block entity. */
    private static final class Section implements HiddenBlocks.ChunkView {
        final Map<BlockPos, BlockState> blocks = new HashMap<>();
        final Set<BlockPos> blockEntities = new HashSet<>();

        @Override
        public boolean mayHold(java.util.function.Predicate<BlockState> wanted) {
            return blocks.values().stream().anyMatch(wanted);
        }

        @Override
        public Iterable<BlockPos> positions() {
            return blocks.keySet();
        }

        @Override
        public BlockState state(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public boolean hasBlockEntity(BlockPos pos) {
            return blockEntities.contains(pos);
        }
    }

    @Test
    void aChestWithoutItsBlockEntityIsHidden_withItOrWithoutChestsNothingIs() {
        Section plain = new Section();
        plain.blocks.put(new BlockPos(1, 2, 3), Blocks.STONE.defaultBlockState());
        assertFalse(HiddenBlocks.missingBlockEntity(plain));

        Section sent = new Section();
        sent.blocks.put(new BlockPos(1, 2, 3), Blocks.CHEST.defaultBlockState());
        sent.blockEntities.add(new BlockPos(1, 2, 3));
        assertFalse(HiddenBlocks.missingBlockEntity(sent));

        Section stripped = new Section();
        stripped.blocks.put(new BlockPos(1, 2, 3), Blocks.CHEST.defaultBlockState());
        stripped.blocks.put(new BlockPos(4, 2, 3), Blocks.SPAWNER.defaultBlockState());
        stripped.blockEntities.add(new BlockPos(1, 2, 3));
        assertTrue(HiddenBlocks.missingBlockEntity(stripped), "the spawner came without its block entity");
    }

    @Test
    void theServerHidesBlocksOnceAFewChunksCameWithoutTheirBlockEntities() {
        HiddenBlocks hidden = new HiddenBlocks();
        for (int i = 1; i < HiddenBlocks.CHUNKS_TO_TELL; i++) {
            hidden.chunkChecked(true);
            hidden.chunkChecked(false);
            assertFalse(hidden.serverHides(), "one odd chunk is no proof");
        }
        hidden.chunkChecked(true);
        assertTrue(hidden.serverHides());
        assertFalse(hidden.wantsChecks(), "nothing more to check once known");

        hidden.clear();
        assertFalse(hidden.serverHides());
        assertTrue(hidden.wantsChecks());
    }
}
