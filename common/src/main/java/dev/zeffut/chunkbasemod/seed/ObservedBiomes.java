package dev.zeffut.chunkbasemod.seed;

import dev.zeffut.chunkbasemod.crack.BiomeCheck;
import dev.zeffut.chunkbasemod.world.OverworldBiomes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/**
 * Biome Observations frozen for the Crack's biome check (ticket 19), with Seed Resolution's own rule: a World Seed
 * fits when it predicts all but at most {@link SeedResolution#MAX_MISMATCH_SHARE} of them. Each World Seed tried
 * builds only the Overworld's biomes ({@link OverworldBiomes}, about 0.1 ms) and stops at the first mismatch past
 * that share. The Observations are tried rarest biome first, then the others in turn, so that a wrong World Seed is
 * told apart within a few of them.
 */
final class ObservedBiomes implements BiomeCheck.Snapshot {

    private final List<SeedResolution.BiomeObservation> ordered;
    private final int allowedMismatches;

    ObservedBiomes(List<SeedResolution.BiomeObservation> observations) {
        this.ordered = mixed(observations);
        this.allowedMismatches = (int) Math.floor(observations.size() * SeedResolution.MAX_MISMATCH_SHARE);
    }

    @Override
    public int observations() {
        return ordered.size();
    }

    @Override
    public boolean fits(long worldSeed) {
        OverworldBiomes biomes = OverworldBiomes.of(worldSeed);
        int mismatches = 0;
        for (SeedResolution.BiomeObservation seen : ordered) {
            if (!biomes.biomeAt(seen.x(), seen.y(), seen.z()).equals(seen.biome()) && ++mismatches > allowedMismatches) {
                return false;
            }
        }
        return true;
    }

    /** One Observation of each biome in turn, rarest biome first. */
    private static List<SeedResolution.BiomeObservation> mixed(List<SeedResolution.BiomeObservation> observations) {
        Map<ResourceKey<Biome>, Deque<SeedResolution.BiomeObservation>> perBiome = new LinkedHashMap<>();
        observations.forEach(o -> perBiome.computeIfAbsent(o.biome(), b -> new ArrayDeque<>()).add(o));
        List<Deque<SeedResolution.BiomeObservation>> queues = new ArrayList<>(perBiome.values());
        queues.sort(Comparator.comparingInt(Deque::size));
        List<SeedResolution.BiomeObservation> mixed = new ArrayList<>(observations.size());
        while (mixed.size() < observations.size()) {
            for (Deque<SeedResolution.BiomeObservation> queue : queues) {
                if (!queue.isEmpty()) {
                    mixed.add(queue.poll());
                }
            }
        }
        return List.copyOf(mixed);
    }
}
