package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.nio.file.Path;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompletedFeaturesTest {

    private static final PlayedWorld WORLD = PlayedWorld.server("play.example.net");
    private static final Feature VILLAGE = new Feature(FeatureKind.VILLAGE, Identifier.parse("minecraft:village_plains"), -17, 21, -268, 349, true);
    private static final Feature NEXT_VILLAGE = new Feature(FeatureKind.VILLAGE, Identifier.parse("minecraft:village_plains"), 17, 21, 280, 349, true);

    @TempDir
    Path dir;

    private CompletedFeatures open() {
        return CompletedFeatures.open(WORLD, new SeedProfiles(dir));
    }

    @Test
    void aMarkedFeatureIsCompletedAndStaysSoAfterARestartAndOnlyThatOne() {
        CompletedFeatures completed = open();
        assertFalse(completed.isCompleted(VILLAGE));

        completed.setCompleted(VILLAGE, true);

        assertTrue(completed.isCompleted(VILLAGE));
        assertTrue(open().isCompleted(VILLAGE), "read back by a new instance");
        assertFalse(open().isCompleted(NEXT_VILLAGE), "another Feature of the same kind is not");
        assertFalse(CompletedFeatures.open(PlayedWorld.server("other.example.net"), new SeedProfiles(dir)).isCompleted(VILLAGE),
            "another world's Seed Profile is not");
    }

    @Test
    void theMarkHoldsForTheEstimatedAndTheCheckedFeatureAndUnmarkingIsKeptToo() {
        Feature estimated = new Feature(FeatureKind.VILLAGE, Identifier.parse("minecraft:village_plains"), -17, 21, -264, 344, false);
        CompletedFeatures completed = open();
        completed.setCompleted(estimated, true);

        assertTrue(open().isCompleted(VILLAGE), "the checked Feature, shown at another block, is the same Feature");

        completed.setCompleted(VILLAGE, false);
        assertFalse(completed.isCompleted(estimated));
        assertFalse(open().isCompleted(VILLAGE), "unmarked after a restart too");
    }

    @Test
    void aFeatureIsKnownByItsDimensionAndKindToo() {
        Feature fortress = new Feature(FeatureKind.FORTRESS, Identifier.parse("minecraft:fortress"), -17, 21, -268, 349, true);
        Feature outpost = new Feature(FeatureKind.PILLAGER_OUTPOST, Identifier.parse("minecraft:pillager_outpost"), -17, 21, -268, 349, true);
        open().setCompleted(VILLAGE, true);

        assertFalse(open().isCompleted(fortress), "same chunk in the Nether");
        assertFalse(open().isCompleted(outpost), "same chunk, another kind");
    }
}
