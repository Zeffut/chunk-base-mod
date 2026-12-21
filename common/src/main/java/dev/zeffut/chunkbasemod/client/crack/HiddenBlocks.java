package dev.zeffut.chunkbasemod.client.crack;

import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Blocks a server keeps from the client until the player sees them (ticket 40), and whether this server does it.
 *
 * <p>AntiPie (anti "pie chart" plugin) removes the block entities of chests, spawners, vaults, signs... from the chunk
 * packets while they are out of sight, and sends the chunk again once the player sees them; the blocks themselves
 * stay, so the finders, which only read blocks, still see the structures. Anti-xray plugins (Paper's anti-xray,
 * Orebfuscator, RayTraceAntiXray) send other blocks in place of some hidden ones (chests, mossy cobblestone...) and
 * the real ones by block updates once exposed: such an update gets the chunk's structures looked for again.
 *
 * <p>The client tells that the server hides blocks once {@link #CHUNKS_TO_TELL} chunks came with a chest, spawner or
 * vault but without its block entity (vanilla always sends it). Used on the client thread.
 */
public final class HiddenBlocks {

    /** Chunks with a block entity missing before the server is said to hide blocks: one odd chunk is no proof. */
    static final int CHUNKS_TO_TELL = 3;

    /** Blocks of structures whose block entity a hiding plugin removes. */
    private static final Set<Block> WITH_BLOCK_ENTITY = Set.of(Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL,
        Blocks.SPAWNER, Blocks.TRIAL_SPAWNER, Blocks.VAULT);
    /** Blocks the finders read that anti-xray plugins hide by default (with the chests). */
    private static final Set<Block> ANTI_XRAY = Set.of(Blocks.MOSSY_COBBLESTONE);

    private int chunksMissing;

    /** What {@link #missingBlockEntity(ChunkView)} reads of a received chunk. */
    public interface ChunkView {

        /** False only if no block of the chunk can match {@code wanted} (its palettes do not hold one). */
        boolean mayHold(Predicate<BlockState> wanted);

        /** The positions to look at. */
        Iterable<BlockPos> positions();

        BlockState state(BlockPos pos);

        boolean hasBlockEntity(BlockPos pos);
    }

    /** Whether a block update to {@code state} may show a block the server hid: its chunk is then scanned again. */
    public static boolean reveals(BlockState state) {
        return WITH_BLOCK_ENTITY.contains(state.getBlock()) || ANTI_XRAY.contains(state.getBlock());
    }

    /** Whether the chunk holds a chest, spawner or vault (...) without its block entity. */
    public static boolean missingBlockEntity(ChunkView chunk) {
        Predicate<BlockState> withBlockEntity = state -> WITH_BLOCK_ENTITY.contains(state.getBlock());
        if (!chunk.mayHold(withBlockEntity)) {
            return false;
        }
        for (BlockPos pos : chunk.positions()) {
            if (withBlockEntity.test(chunk.state(pos)) && !chunk.hasBlockEntity(pos)) {
                return true;
            }
        }
        return false;
    }

    /** A received chunk was checked: {@code missing} if it lacked a block entity. */
    public void chunkChecked(boolean missing) {
        if (missing) {
            chunksMissing++;
        }
    }

    /** Whether the server visibly hides blocks. */
    public boolean serverHides() {
        return chunksMissing >= CHUNKS_TO_TELL;
    }

    /** Whether received chunks are still worth checking (not once the server is known to hide blocks). */
    public boolean wantsChecks() {
        return !serverHides();
    }

    /** Forgets what was seen (another world). */
    public void clear() {
        chunksMissing = 0;
    }
}
