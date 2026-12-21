package dev.zeffut.chunkbasemod.client.seed;

import dev.zeffut.chunkbasemod.client.crack.PlayedDimension;
import dev.zeffut.chunkbasemod.seed.SeedResolution;
import dev.zeffut.chunkbasemod.seed.SeedState;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;

/**
 * Collects biome Observations from the Overworld chunks the client has loaded around the player: once a second, a
 * few not yet sampled chunks, one quart each (an array lookup, no generation, no network), up to
 * {@link SeedResolution#MAX_BIOMES}, and on past them while the World Seed is not Confirmed: Seed Resolution then only keeps biomes seen
 * less often than others, which tell World Seeds apart when the Crack needs the biomes for the upper bits of the
 * World Seed (ticket 19). Nothing is collected in singleplayer, where the seed needs no check.
 */
public final class BiomeObserver {

    private static final int INTERVAL_TICKS = 20;
    private static final int RADIUS_CHUNKS = 8;
    /** Chunks between two samples, so that Observations spread over different biomes. */
    private static final int SPACING_CHUNKS = 2;
    private static final int PER_PASS = 4;
    private static final int SAMPLE_Y = 64;
    /** Chunks remembered as sampled; forgotten past this (a chunk sampled again is ignored by Seed Resolution). */
    private static final int MAX_SAMPLED = 1 << 14;

    private @Nullable SeedResolution resolution;
    private final Set<Long> sampled = new HashSet<>();
    private int ticks;

    public void tick(Minecraft minecraft) {
        Optional<SeedResolution> current = SeedSession.current();
        if (current.isEmpty() || SeedSession.isSingleplayer()) {
            return;
        }
        if (current.get() != resolution) {
            resolution = current.get();
            sampled.clear();
        }
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level == null || player == null || !PlayedDimension.overworld(level)
            || sampled.size() >= SeedResolution.MAX_BIOMES && resolution.status().state() == SeedState.CONFIRMED
            || ++ticks % INTERVAL_TICKS != 0) {
            return;
        }
        if (sampled.size() > MAX_SAMPLED) {
            sampled.clear();
        }
        int centreX = Math.floorDiv(player.getBlockX() >> 4, SPACING_CHUNKS);
        int centreZ = Math.floorDiv(player.getBlockZ() >> 4, SPACING_CHUNKS);
        int reach = RADIUS_CHUNKS / SPACING_CHUNKS;
        int added = 0;
        // Rings outwards from the player, so the nearest (surely loaded) chunks come first.
        for (int ring = 0; ring <= reach && added < PER_PASS; ring++) {
            for (int dx = -ring; dx <= ring && added < PER_PASS; dx++) {
                for (int dz = -ring; dz <= ring && added < PER_PASS; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == ring
                        && observe(level, (centreX + dx) * SPACING_CHUNKS, (centreZ + dz) * SPACING_CHUNKS)) {
                        added++;
                    }
                }
            }
        }
    }

    private boolean observe(ClientLevel level, int chunkX, int chunkZ) {
        long key = ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
        if (sampled.contains(key)) {
            return false;
        }
        LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        if (chunk == null || chunk.isEmpty()) {
            return false;
        }
        int blockX = (chunkX << 4) + 8, blockZ = (chunkZ << 4) + 8;
        int blockY = Mth.clamp(SAMPLE_Y, level.getMinY(), level.getMaxY());
        // The stored (noise) biome of the quart, the same value the World Model computes; not BiomeManager's
        // per-block "fiddled" biome.
        Holder<Biome> biome = chunk.getNoiseBiome(QuartPos.fromBlock(blockX), QuartPos.fromBlock(blockY), QuartPos.fromBlock(blockZ));
        Optional<ResourceKey<Biome>> id = biome.unwrapKey();
        if (id.isEmpty()) {
            return false;
        }
        sampled.add(key);
        if (resolution.observeBiome(blockX, blockY, blockZ, id.get())) {
            SeedSession.biomeObserved();
        }
        return true;
    }
}
