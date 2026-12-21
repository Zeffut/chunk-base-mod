package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ticket 41: on a server whose worlds send different Hashed Seeds, the status of the same World Seed alternates
 * between Confirmed and Candidate at each world change. The map, its tiles and Features, must stay; only another
 * World Seed opens new maps.
 */
class OpenMapsTest {

    private static final long SEED = 2048000552393630338L;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static SeedStatus status(SeedState state, long seed, Optional<SeedStatus.Reason> reason) {
        return new SeedStatus(state, OptionalLong.of(seed), Optional.of(SeedSource.MANUAL), reason, 20, 0);
    }

    @Test
    void confirmedAndCandidateOfTheSameSeedKeepTheMap() {
        List<Long> opened = new ArrayList<>();
        OpenMaps maps = new OpenMaps((seed, dimension) -> {
            opened.add(seed);
            return SeedMap.open(seed, dimension);
        });
        SeedStatus confirmed = status(SeedState.CONFIRMED, SEED, Optional.empty());
        SeedStatus candidate = status(SeedState.CANDIDATE, SEED, Optional.of(SeedStatus.Reason.HASHED_SEED_SPOOFED));

        SeedMap first = maps.mapFor(confirmed, Level.OVERWORLD).orElseThrow();
        assertFalse(OpenMaps.needsAnother(candidate, first), "the open screen keeps its map when the status turns Candidate");
        SeedMap asCandidate = maps.mapFor(candidate, Level.OVERWORLD).orElseThrow();
        assertFalse(OpenMaps.needsAnother(confirmed, asCandidate), "nor when it turns Confirmed again");
        SeedMap again = maps.mapFor(confirmed, Level.OVERWORLD).orElseThrow();

        assertSame(first, asCandidate);
        assertSame(first, again);
        assertEquals(List.of(SEED), opened, "one map opened");
    }

    @Test
    void aRejectedSeedShowsNoMap_andComingBackReusesIt() {
        OpenMaps maps = new OpenMaps(SeedMap::open);
        SeedMap first = maps.mapFor(status(SeedState.CONFIRMED, SEED, Optional.empty()), Level.OVERWORLD).orElseThrow();
        SeedStatus rejected = status(SeedState.REJECTED, SEED, Optional.of(SeedStatus.Reason.HASHED_SEED_MISMATCH));

        assertTrue(OpenMaps.needsAnother(rejected, first), "a Rejected seed shows the message instead");
        assertEquals(Optional.empty(), maps.mapFor(rejected, Level.OVERWORLD));
        assertSame(first, maps.mapFor(status(SeedState.CANDIDATE, SEED, Optional.empty()), Level.OVERWORLD).orElseThrow());
    }

    @Test
    void anotherSeedOpensAnotherMap() {
        OpenMaps maps = new OpenMaps(SeedMap::open);
        SeedMap first = maps.mapFor(status(SeedState.CONFIRMED, SEED, Optional.empty()), Level.OVERWORLD).orElseThrow();
        SeedStatus other = status(SeedState.CONFIRMED, SEED + 1, Optional.empty());

        assertTrue(OpenMaps.needsAnother(other, first));
        assertNotSame(first, maps.mapFor(other, Level.OVERWORLD).orElseThrow());
    }
}
