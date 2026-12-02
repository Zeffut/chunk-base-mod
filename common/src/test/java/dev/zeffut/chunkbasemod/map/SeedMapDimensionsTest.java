package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.FeatureRegion;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class SeedMapDimensionsTest {

    private static final long SEED = 8675309L;
    private static final Set<ResourceKey<Biome>> NETHER = Set.of(Biomes.NETHER_WASTES, Biomes.CRIMSON_FOREST, Biomes.WARPED_FOREST,
        Biomes.SOUL_SAND_VALLEY, Biomes.BASALT_DELTAS);
    private static final Set<ResourceKey<Biome>> OUTER_END = Set.of(Biomes.END_HIGHLANDS, Biomes.END_MIDLANDS, Biomes.SMALL_END_ISLANDS,
        Biomes.END_BARRENS);

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void aNetherTileShowsSeveralNetherBiomesAndNothingElse() {
        BiomeTile tile = awaitTile(SeedMap.open(SEED, Level.NETHER), new TileKey(16, 0, 0));

        Set<ResourceKey<Biome>> seen = biomes(tile);

        assertTrue(NETHER.containsAll(seen), "only Nether biomes: " + seen);
        assertTrue(seen.size() >= 3, "a 2048-block tile crosses several Nether biomes: " + seen);
    }

    @Test
    void theEndMapShowsTheCentralIslandThenTheOuterIslandsBiomes() {
        SeedMap map = SeedMap.open(SEED, Level.END);

        assertEquals(Set.of(Biomes.THE_END), biomes(awaitTile(map, new TileKey(4, 0, 0))), "within 1024 blocks of 0, 0");
        Set<ResourceKey<Biome>> outer = biomes(awaitTile(map, new TileKey(16, 1, 1)));
        assertTrue(OUTER_END.containsAll(outer) && outer.contains(Biomes.END_HIGHLANDS), "2048 to 4096 blocks out: " + outer);
    }

    @Test
    void slimeChunksAndTheWorldSpawnAreOverworldOnly() {
        SeedMap map = SeedMap.open(SEED, Level.NETHER);
        awaitTile(map, new TileKey(64, 0, 0));

        assertEquals(Optional.empty(), map.worldSpawn());
        assertEquals(new SeedMap.SlimeChunkView(List.of(), 0), map.slimeChunks(List.of(new FeatureRegion(0, 0))));
    }

    private static Set<ResourceKey<Biome>> biomes(BiomeTile tile) {
        Set<ResourceKey<Biome>> seen = new HashSet<>();
        for (int z = 0; z < TileKey.SIZE; z++) {
            for (int x = 0; x < TileKey.SIZE; x++) {
                seen.add(tile.biomeAt(x, z));
            }
        }
        return seen;
    }

    private static BiomeTile awaitTile(SeedMap map, TileKey key) {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (System.nanoTime() < deadline) {
            if (map.hasFailed()) {
                fail("the World Model could not be built");
            }
            Optional<BiomeTile> tile = map.tile(key);
            if (tile.isPresent()) {
                return tile.get();
            }
            Thread.onSpinWait();
        }
        return fail("tile never ready");
    }
}
