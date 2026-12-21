package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.BiFunction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The Seed Maps opened for the World Seed shown, one per dimension, kept while that seed stays: their tiles and
 * Features stay computed between openings, dimension switches and status changes. A status change of the same seed
 * (Confirmed and Candidate alternate on a server whose worlds send different Hashed Seeds, ticket 41) keeps them;
 * only another World Seed drops them.
 */
final class OpenMaps {

    private final BiFunction<Long, ResourceKey<Level>, SeedMap> opener;
    private final Map<ResourceKey<Level>, SeedMap> maps = new HashMap<>();
    private OptionalLong seed = OptionalLong.empty();

    /** Maps opened with {@code opener} (the World Seed, the dimension): {@link SeedMap#open} in the game. */
    OpenMaps(BiFunction<Long, ResourceKey<Level>, SeedMap> opener) {
        this.opener = opener;
    }

    /** A map is drawn for a Confirmed seed, and for a Candidate with a warning; never for a Rejected one. */
    static boolean usable(SeedStatus status) {
        return status.worldSeed().isPresent()
            && (status.state() == SeedState.CONFIRMED || status.state() == SeedState.CANDIDATE);
    }

    /**
     * True if a screen showing {@code shown} (none: the no-seed message) must make way for another one under
     * {@code status}: a map appears or goes, or the World Seed changed. Never for a status change of the same seed.
     */
    static boolean needsAnother(SeedStatus status, @Nullable SeedMap shown) {
        boolean usable = usable(status);
        return usable != (shown != null) || usable && status.worldSeed().getAsLong() != shown.worldSeed();
    }

    /** The map of {@code dimension} for {@code status}'s World Seed, reused if already opened (and not failed); none if not usable. */
    synchronized Optional<SeedMap> mapFor(SeedStatus status, ResourceKey<Level> dimension) {
        return usable(status) ? Optional.of(mapFor(status.worldSeed().getAsLong(), dimension)) : Optional.empty();
    }

    /** The map of {@code dimension} for {@code worldSeed}, reused if already opened (and not failed). */
    synchronized SeedMap mapFor(long worldSeed, ResourceKey<Level> dimension) {
        if (seed.isEmpty() || seed.getAsLong() != worldSeed) {
            maps.clear();
            seed = OptionalLong.of(worldSeed);
        }
        SeedMap map = maps.get(dimension);
        if (map == null || map.hasFailed()) {
            map = opener.apply(worldSeed, dimension);
            maps.put(dimension, map);
        }
        return map;
    }
}
