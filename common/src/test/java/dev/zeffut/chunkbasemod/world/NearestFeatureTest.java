package dev.zeffut.chunkbasemod.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NearestFeatureTest {

    private static final long SEED = 8675309L;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theNearestVillageIsTheNearestOfEveryCheckedVillageOfTheSearchedRegions() {
        WorldModel model = WorldModel.create(SEED, Level.OVERWORLD);
        for (int[] from : new int[][] {{0, 0}, {-1700, 2300}}) {
            NearestFeature nearest = model.nearestFeature(FeatureKind.VILLAGE, from[0], from[1], 1500);

            Feature found = nearest.feature().orElseThrow(() -> new AssertionError("a village within 1500 blocks of " + from[0] + "," + from[1]));
            assertTrue(found.checked(), "only checked Features");
            Optional<Feature> bruteForce = closest(nearest.searched().stream().flatMap(r -> model.features(FeatureKind.VILLAGE, r).stream()).toList(),
                from[0], from[1], 1500);
            assertEquals(bruteForce, nearest.feature(), "nearest among the searched regions");
            assertEquals(Math.hypot(found.blockX() - from[0], found.blockZ() - from[1]), nearest.distance(), 1e-9);
        }
    }

    @Test
    void stoppingEarlyMissesNoCloserVillageOfAnyRegionWithinReach() {
        WorldModel model = WorldModel.create(SEED, Level.OVERWORLD);
        int x = 300, z = -900, radius = 1200;

        NearestFeature nearest = model.nearestFeature(FeatureKind.VILLAGE, x, z, radius);

        // Every region whose Features could be within the radius, whatever the search looked at.
        List<Feature> all = new ArrayList<>();
        int reach = radius + NearestFeature.SLACK;
        for (FeatureRegion region : FeatureRegion.covering(x - reach, z - reach, x + reach, z + reach)) {
            all.addAll(model.features(FeatureKind.VILLAGE, region));
        }
        assertEquals(closest(all, x, z, radius), nearest.feature());
        assertTrue(nearest.searched().size() < FeatureRegion.covering(x - reach, z - reach, x + reach, z + reach).size(),
            "the search stops before looking at every region within reach");
    }

    @Test
    void noEndCityNearTheMainIsland_soNoneIsFoundWithinTheRadius() {
        WorldModel model = WorldModel.create(SEED, Level.END);

        NearestFeature nearest = model.nearestFeature(FeatureKind.END_CITY, 0, 0, 600);

        assertFalse(nearest.feature().isPresent());
        assertEquals(600, nearest.maxRadius());
    }

    @Test
    void aCloserFeatureOneRingFurtherOutWinsOverTheFirstOneFound() {
        // From near the east edge of region (0, 0): a village in its far west corner, a closer one just across the edge.
        Feature far = village(0, 0, 10, 10);
        Feature closer = village(1, 0, 530, 300);
        Map<FeatureRegion, List<Feature>> layout = Map.of(new FeatureRegion(0, 0), List.of(far), new FeatureRegion(1, 0), List.of(closer));

        NearestFeature nearest = NearestFeature.search(region -> layout.getOrDefault(region, List.of()), 500, 300, 5000, null, () -> false);

        assertEquals(Optional.of(closer), nearest.feature());
        assertEquals(30, nearest.distance(), 1e-9);
    }

    @Test
    void aFeatureShownOutsideItsStartRegionIsStillFound() {
        // The structure starts in region (2, 0) but its centre lies 100 blocks into region (1, 0), near the start.
        Feature spilling = village(2, 0, 1024 - 100, 50);
        Feature other = village(0, 0, 300, 50);
        Map<FeatureRegion, List<Feature>> layout = Map.of(new FeatureRegion(2, 0), List.of(spilling), new FeatureRegion(0, 0), List.of(other));

        NearestFeature nearest = NearestFeature.search(region -> layout.getOrDefault(region, List.of()), 700, 50, 5000, null, () -> false);

        assertEquals(Optional.of(spilling), nearest.feature());
    }

    @Test
    void featuresBeyondTheRadiusAreIgnored_andTheSearchStopsAtTheRadius() {
        Map<FeatureRegion, List<Feature>> layout = Map.of(new FeatureRegion(3, 0), List.of(village(3, 0, 1600, 0)));

        NearestFeature nearest = NearestFeature.search(region -> layout.getOrDefault(region, List.of()), 0, 0, 1000, null, () -> false);

        assertFalse(nearest.feature().isPresent());
        assertTrue(nearest.searched().stream().allMatch(r -> Math.abs(r.regionX()) <= 3 && Math.abs(r.regionZ()) <= 3),
            "no region beyond the radius: " + nearest.searched());
    }

    private static Feature village(int regionX, int regionZ, int blockX, int blockZ) {
        FeatureRegion region = new FeatureRegion(regionX, regionZ);
        return new Feature(FeatureKind.VILLAGE, Identifier.withDefaultNamespace("village_plains"), region.minChunkX(), region.minChunkZ(),
            blockX, blockZ, true);
    }

    private static Optional<Feature> closest(List<Feature> features, double x, double z, int radius) {
        return features.stream()
            .filter(f -> Math.hypot(f.blockX() - x, f.blockZ() - z) <= radius)
            .min(Comparator.comparingDouble(f -> Math.hypot(f.blockX() - x, f.blockZ() - z)));
    }
}
