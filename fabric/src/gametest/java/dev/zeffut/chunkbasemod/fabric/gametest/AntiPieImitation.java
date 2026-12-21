package dev.zeffut.chunkbasemod.fabric.gametest;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only switch: while on, the server plays the AntiPie plugin (ticket 40, see the ticket for what the real one
 * does): the chunk packets leave out the block entities of chests, spawners, vaults... farther than
 * {@link #ALWAYS_VISIBLE} blocks from every player (the blocks themselves stay), and {@link #reveal(MinecraftServer)}
 * sends a chunk again once a player comes that close to one it hid, as AntiPie does once the block is seen (its line of
 * sight test left out). The packet side is {@code AntiPieChunkPacketMixin}.
 */
public final class AntiPieImitation {

    /** AntiPie's default {@code alwaysVisibleDistance}. */
    static final double ALWAYS_VISIBLE = 5.0;

    /** AntiPie's default protected block entities that vanilla structures hold, by id (their fields differ by version). */
    private static final Set<String> PROTECTED = Set.of("chest", "trapped_chest", "ender_chest", "mob_spawner", "trial_spawner",
        "vault", "brushable_block", "decorated_pot", "sign", "hanging_sign", "banner", "skull", "bell", "lectern", "campfire");

    private static volatile boolean on;
    /** The positions of the block entities left out of the chunk packets and not revealed since. */
    private static final Set<BlockPos> HIDDEN = ConcurrentHashMap.newKeySet();
    private static final AtomicInteger LEFT_OUT = new AtomicInteger();
    private static final AtomicInteger REVEALED = new AtomicInteger();

    private AntiPieImitation() {
    }

    public static void set(boolean imitated) {
        on = imitated;
        HIDDEN.clear();
        LEFT_OUT.set(0);
        REVEALED.set(0);
    }

    /** The block entities of {@code chunk} its chunk packet carries (called while the packet is built). */
    public static Map<BlockPos, BlockEntity> sent(LevelChunk chunk) {
        Map<BlockPos, BlockEntity> all = chunk.getBlockEntities();
        if (!on || !(chunk.getLevel() instanceof ServerLevel level)) {
            return all;
        }
        Map<BlockPos, BlockEntity> sent = new LinkedHashMap<>();
        all.forEach((pos, blockEntity) -> {
            if (protects(blockEntity.getType()) && level.players().stream().noneMatch(player -> near(player, pos))) {
                HIDDEN.add(pos.immutable());
                LEFT_OUT.incrementAndGet();
            } else {
                HIDDEN.remove(pos);
                sent.put(pos, blockEntity);
            }
        });
        return sent;
    }

    /** Sends again (on the server thread) the chunks holding a hidden block entity a player came near; how many. */
    public static int reveal(MinecraftServer server) {
        int revealed = 0;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = (ServerLevel) player.level();
            for (BlockPos pos : Set.copyOf(HIDDEN)) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                if (near(player, pos) && chunk != null && chunk.getBlockEntities().containsKey(pos)) {
                    player.connection.send(new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null));
                    revealed++;
                }
            }
        }
        REVEALED.addAndGet(revealed);
        return revealed;
    }

    /** A hidden block entity within 32 blocks (horizontally) of a player of {@code level}, if any (on the server thread). */
    public static Optional<BlockPos> anyHidden(ServerLevel level) {
        return level.players().stream().findFirst().flatMap(player -> HIDDEN.stream()
            .filter(pos -> Math.abs(pos.getX() - player.getBlockX()) <= 32 && Math.abs(pos.getZ() - player.getBlockZ()) <= 32)
            .filter(pos -> {
                LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                return chunk != null && chunk.getBlockEntities().containsKey(pos);
            })
            .findFirst());
    }

    /** Block entities left out of chunk packets since {@link #set(boolean)}. */
    public static int leftOut() {
        return LEFT_OUT.get();
    }

    private static boolean protects(BlockEntityType<?> type) {
        Identifier id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type);
        return id != null && id.getNamespace().equals("minecraft") && PROTECTED.contains(id.getPath());
    }

    private static boolean near(ServerPlayer player, BlockPos pos) {
        return player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= ALWAYS_VISIBLE * ALWAYS_VISIBLE;
    }
}
