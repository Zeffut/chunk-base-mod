package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.NearestFeature;
import dev.zeffut.chunkbasemod.world.WorldModel;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The nearest Feature among several Feature Kinds (ticket 30), through the Seed Map facade, against the World Model's
 * own nearest Feature of each kind on its own (real vanilla generation).
 */
class SeedMapNearestOfKindsTest {

    private static final long SEED = 8675309L;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theNearestFeatureOfAnyChosenKindIsTheClosestOfEachKindsNearest() throws Exception {
        Set<FeatureKind> kinds = EnumSet.of(FeatureKind.DESERT_PYRAMID, FeatureKind.SWAMP_HUT, FeatureKind.IGLOO);
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        WorldModel model = WorldModel.create(SEED, Level.OVERWORLD);
        double x = -1700, z = 2300;

        NearestFeature found = map.nearest(kinds, x, z, 3000, feature -> false).get(120, TimeUnit.SECONDS);

        Optional<Feature> expected = kinds.stream().map(kind -> model.nearestFeature(kind, x, z, 3000)).filter(n -> n.feature().isPresent())
            .min(Comparator.comparingDouble(NearestFeature::distance)).flatMap(NearestFeature::feature);
        assertTrue(expected.isPresent(), "one of them within 3 000 blocks");
        assertEquals(expected, found.feature());
        long kindsFound = kinds.stream().filter(kind -> model.nearestFeature(kind, x, z, 3000).feature().isPresent()).count();
        assertTrue(kindsFound >= 2, "the test needs at least two kinds in range: " + kindsFound);
    }

    @Test
    void aSkippedFeatureLeavesTheNextNearestOfAnyChosenKind() throws Exception {
        Set<FeatureKind> kinds = EnumSet.of(FeatureKind.VILLAGE, FeatureKind.PILLAGER_OUTPOST);
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        Feature first = map.nearest(kinds, 0, 0, 2000, feature -> false).get(120, TimeUnit.SECONDS).feature().orElseThrow();

        NearestFeature second = map.nearest(kinds, 0, 0, 2000, first::equals).get(120, TimeUnit.SECONDS);

        assertTrue(second.feature().isPresent() && !second.feature().get().equals(first));
        assertTrue(kinds.contains(second.feature().get().kind()));
        assertTrue(second.distance() >= Math.hypot(first.blockX(), first.blockZ()));
    }
}
