package dev.zeffut.chunkbasemod.world;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;

/**
 * The chunks where the strongholds start: the concentric rings of the stronghold set, each position moved to a nearby
 * preferred biome. The same computation as the game's {@code ChunkGeneratorStructureState#generateRingPositions}
 * (Minecraft 26.1.2 to 26.3: same random draws, same biome search), done here on the calling thread (ticket 41).
 *
 * <p>Why not ask the game: its structure state computes the rings lazily, together with the placements of every
 * structure, and marks that work done only once it completes. A mod that breaks it (ModernFix's
 * {@code perf.cache_strongholds}, with a state built without a server: its executor comes back null) makes every
 * later call run it again, append every placement once more and throw again: gigabytes of repeated placements and no
 * stronghold. The World Model never runs that lazy work.
 */
final class StrongholdRings {

    /** Half a chunk: the search starts at the middle of the ring position's chunk. */
    private static final int CHUNK_MIDDLE = 8;
    /** The radius, in blocks, of the search for a preferred biome around each ring position. */
    private static final int BIOME_SEARCH_RADIUS = 112;

    private StrongholdRings() {
    }

    /**
     * The ring positions of {@code placement} for a world whose concentric rings seed is {@code ringsSeed} (the World
     * Seed in a normal world), in the game's order: the first ring, then the next ones.
     */
    static List<ChunkPos> positions(ConcentricRingsStructurePlacement placement, long ringsSeed, BiomeSource biomeSource,
                                    RandomState randomState) {
        int count = placement.count();
        if (count == 0) {
            return List.of();
        }
        int distance = placement.distance();
        int spread = placement.spread();
        HolderSet<Biome> preferredBiomes = placement.preferredBiomes();
        RandomSource random = RandomSource.create();
        random.setSeed(ringsSeed);
        double angle = random.nextDouble() * Math.PI * 2.0;
        int positionInCircle = 0;
        int circle = 0;
        List<ChunkPos> positions = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double dist = 4 * distance + distance * circle * 6 + (random.nextDouble() - 0.5) * (distance * 2.5);
            int initialX = (int) Math.round(Math.cos(angle) * dist);
            int initialZ = (int) Math.round(Math.sin(angle) * dist);
            RandomSource biomeSearch = random.fork();
            Pair<BlockPos, Holder<Biome>> closest = VersionedWorldgen.findBiomeHorizontal(biomeSource,
                SectionPos.sectionToBlockCoord(initialX, CHUNK_MIDDLE), 0, SectionPos.sectionToBlockCoord(initialZ, CHUNK_MIDDLE),
                BIOME_SEARCH_RADIUS, preferredBiomes::contains, biomeSearch, randomState);
            if (closest != null) {
                BlockPos position = closest.getFirst();
                positions.add(new ChunkPos(SectionPos.blockToSectionCoord(position.getX()), SectionPos.blockToSectionCoord(position.getZ())));
            } else {
                positions.add(new ChunkPos(initialX, initialZ));
            }
            angle += Math.PI * 2 / spread;
            if (++positionInCircle == spread) {
                circle++;
                positionInCircle = 0;
                spread += 2 * spread / (circle + 1);
                spread = Math.min(spread, count - i);
                angle += random.nextDouble() * Math.PI * 2.0;
            }
        }
        return List.copyOf(positions);
    }
}
