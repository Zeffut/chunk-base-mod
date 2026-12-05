package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.NearestBiome;
import dev.zeffut.chunkbasemod.world.WorldModel;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The nearest biome search of the Seed Map (ticket 30), through its facade, against the vanilla biome source itself
 * ({@link WorldModel#biomeAt}, one block at a time, at the map's height): no sample of the search grid closer than the
 * answer is in the chosen biomes, and the answer's block is.
 */
class SeedMapBiomeSearchTest {

    private static final long SEED = 8675309L;
    private static final int STEP = NearestBiome.STEP;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static ResourceKey<Biome> biome(String path) {
        return ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(path));
    }

    @Test
    void theNearestBlockOfAnyChosenBiomeIsFound_andNoCloserSampleIsInThem() throws Exception {
        Set<ResourceKey<Biome>> wanted = Set.of(biome("cherry_grove"), biome("mushroom_fields"));
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        WorldModel vanilla = WorldModel.create(SEED, Level.OVERWORLD);
        double fromX = 130, fromZ = -270;

        NearestBiome found = map.nearestBiome(wanted, fromX, fromZ, 4000, NearestBiome.Exclusions.none()).get(60, TimeUnit.SECONDS);

        NearestBiome.Spot spot = found.spot().orElseThrow(() -> new AssertionError("a cherry grove or mushroom fields within 4 000 blocks"));
        assertTrue(wanted.contains(vanilla.biomeAt(spot.blockX(), SeedMap.SAMPLE_Y, spot.blockZ())), "the block found is in a chosen biome");
        assertEquals(vanilla.biomeAt(spot.blockX(), SeedMap.SAMPLE_Y, spot.blockZ()), spot.biome());
        assertEquals(Math.hypot(spot.blockX() - fromX, spot.blockZ() - fromZ), found.distance(), 1e-9);
        int reach = (int) Math.ceil(found.distance());
        for (int gx = Math.floorDiv((int) fromX - reach, STEP); gx <= Math.floorDiv((int) fromX + reach, STEP) + 1; gx++) {
            for (int gz = Math.floorDiv((int) fromZ - reach, STEP); gz <= Math.floorDiv((int) fromZ + reach, STEP) + 1; gz++) {
                int x = gx * STEP, z = gz * STEP;
                if (Math.hypot(x - fromX, z - fromZ) < found.distance()) {
                    assertFalse(wanted.contains(vanilla.biomeAt(x, SeedMap.SAMPLE_Y, z)), "a chosen biome closer, at " + x + ", " + z);
                }
            }
        }
    }

    @Test
    void nextGivesAPatchFurtherAway_thatIsNotJoinedToTheFirst() throws Exception {
        Set<ResourceKey<Biome>> wanted = Set.of(biome("desert"));
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        WorldModel vanilla = WorldModel.create(SEED, Level.OVERWORLD);

        NearestBiome first = map.nearestBiome(wanted, 0, 0, 6000, NearestBiome.Exclusions.none()).get(60, TimeUnit.SECONDS);
        NearestBiome second = map.nearestBiome(wanted, 0, 0, 6000, first.excluding()).get(60, TimeUnit.SECONDS);

        NearestBiome.Spot a = first.spot().orElseThrow(), b = second.spot().orElseThrow(() -> new AssertionError("a second desert"));
        assertTrue(second.distance() >= first.distance(), first.distance() + " then " + second.distance());
        assertEquals(biome("desert"), vanilla.biomeAt(b.blockX(), SeedMap.SAMPLE_Y, b.blockZ()));
        // Flood fill of the first desert on the search grid, by the vanilla biome source: the second is not in it.
        Set<Long> patch = flood(vanilla, wanted, Math.round(a.blockX() / (double) STEP), Math.round(a.blockZ() / (double) STEP));
        assertFalse(patch.contains(key(Math.round(b.blockX() / (double) STEP), Math.round(b.blockZ() / (double) STEP))),
            "the second desert is another patch: " + a + " then " + b);
        NearestBiome third = map.nearestBiome(wanted, 0, 0, 6000, second.excluding()).get(60, TimeUnit.SECONDS);
        assertTrue(third.spot().isPresent() && third.distance() >= second.distance(), "and a third further: " + third);
        assertFalse(third.spot().equals(first.spot()), "previous patches stay excluded");
    }

    @Test
    void nothingWhenNoChosenBiomeIsWithinTheRadius() throws Exception {
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);

        NearestBiome found = map.nearestBiome(Set.of(biome("crimson_forest")), 0, 0, 1500, NearestBiome.Exclusions.none())
            .get(60, TimeUnit.SECONDS);

        assertTrue(found.spot().isEmpty());
        assertEquals(Double.POSITIVE_INFINITY, found.distance());
        assertEquals(1500, found.maxRadius());
    }

    @Test
    void aNewBiomeSearchCancelsThePreviousOne() throws Exception {
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        CompletableFuture<NearestBiome> first = map.nearestBiome(Set.of(biome("crimson_forest")), 0, 0, 30_000, NearestBiome.Exclusions.none());

        CompletableFuture<NearestBiome> second = map.nearestBiome(Set.of(biome("plains"), biome("forest")), 0, 0, 2000, NearestBiome.Exclusions.none());

        assertTrue(second.get(60, TimeUnit.SECONDS).spot().isPresent());
        assertTrue(first.isCancelled(), "the first search was dropped");
    }

    /** The chosen-biome samples joined to (gx, gz) on the search grid, within the patch radius. */
    private static Set<Long> flood(WorldModel vanilla, Set<ResourceKey<Biome>> wanted, long gx, long gz) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<long[]> queue = new ArrayDeque<>();
        queue.add(new long[] {gx, gz});
        seen.add(key(gx, gz));
        long limit = NearestBiome.PATCH_RADIUS / STEP;
        while (!queue.isEmpty()) {
            long[] at = queue.poll();
            for (long[] d : new long[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long x = at[0] + d[0], z = at[1] + d[1];
                if (Math.abs(x - gx) > limit || Math.abs(z - gz) > limit || seen.contains(key(x, z))) {
                    continue;
                }
                if (wanted.contains(vanilla.biomeAt((int) x * STEP, SeedMap.SAMPLE_Y, (int) z * STEP))) {
                    seen.add(key(x, z));
                    queue.add(new long[] {x, z});
                }
            }
        }
        return seen;
    }

    private static long key(long gx, long gz) {
        return gx << 32 ^ (gz & 0xFFFFFFFFL);
    }
}
