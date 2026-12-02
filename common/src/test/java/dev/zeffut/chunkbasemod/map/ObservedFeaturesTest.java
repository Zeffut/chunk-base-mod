package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.crack.StructureObservation.Kind;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ObservedFeaturesTest {

    private static final PlayedWorld WORLD = PlayedWorld.server("play.example.net");
    private static final Feature PYRAMID = new Feature(FeatureKind.DESERT_PYRAMID, Identifier.parse("minecraft:desert_pyramid"), 12, -40, 200, -632, true);
    private static final Feature ESTIMATED_PYRAMID = new Feature(FeatureKind.DESERT_PYRAMID, Identifier.parse("minecraft:desert_pyramid"), 12, -40, 199, -633, false);
    private static final Feature TEMPLE = new Feature(FeatureKind.JUNGLE_TEMPLE, Identifier.parse("minecraft:jungle_temple"), 3, 9, 56, 152, true);
    private static final Feature END_CITY = new Feature(FeatureKind.END_CITY, Identifier.parse("minecraft:end_city"), 70, 3, 1128, 56, true);
    private static final Executor NOW = Runnable::run;

    @TempDir
    Path dir;

    private ObservedFeatures open(Executor saver) {
        return ObservedFeatures.open(WORLD, new SeedProfiles(dir), saver);
    }

    @Test
    void aStructureSeenInGameMarksItsFeatureObservedEstimatedOrCheckedAndOnlyThatOne() {
        ObservedFeatures observed = open(NOW);
        assertFalse(observed.isObserved(PYRAMID), "Predicted until seen");

        assertTrue(observed.observe(new StructureObservation(Kind.DESERT_PYRAMID, 12, -40)));

        assertTrue(observed.isObserved(PYRAMID));
        assertTrue(observed.isObserved(ESTIMATED_PYRAMID), "the estimated Feature shares the start chunk");
        assertFalse(observed.isObserved(new Feature(FeatureKind.DESERT_PYRAMID, Identifier.parse("minecraft:desert_pyramid"), 13, -40, 216, -632, true)),
            "another chunk");
        assertFalse(observed.isObserved(new Feature(FeatureKind.VILLAGE, Identifier.parse("minecraft:village_desert"), 12, -40, 200, -632, true)),
            "another kind in the same chunk");
    }

    @Test
    void theCracksKindsNameTheMapsFeatureKindsAndEndCitiesAreInTheEnd() {
        ObservedFeatures observed = open(NOW);
        observed.observe(new StructureObservation(Kind.JUNGLE_PYRAMID, 3, 9));
        observed.observe(new StructureObservation(Kind.END_CITY, 70, 3));

        assertTrue(observed.isObserved(TEMPLE), "a jungle pyramid is the map's jungle temple");
        assertTrue(observed.isObserved(END_CITY));
        assertFalse(observed.isObserved(new Feature(FeatureKind.SHIPWRECK, Identifier.parse("minecraft:shipwreck"), 70, 3, 1128, 56, true)),
            "an Overworld Feature in the end city's chunk");
    }

    @Test
    void observationsAreKeptInTheSeedProfileAndComeBackWithoutTheSeedBeingKnown() {
        open(NOW).observe(new StructureObservation(Kind.DESERT_PYRAMID, 12, -40));

        ObservedFeatures reopened = open(NOW);
        assertTrue(reopened.isObserved(PYRAMID), "read back by a new instance");
        assertFalse(ObservedFeatures.open(PlayedWorld.server("other.example.net"), new SeedProfiles(dir), NOW).isObserved(PYRAMID),
            "another world's Seed Profile is not");
        assertEquals(List.of(new SeedProfiles.FeatureMark(FeatureKind.DESERT_PYRAMID.dimension(), "desert_pyramid", 12, -40)),
            new SeedProfiles(dir).observed(WORLD));
    }

    @Test
    void aStructureSeenAgainIsNotANewObservation() {
        List<Runnable> saves = new ArrayList<>();
        ObservedFeatures observed = open(saves::add);

        assertTrue(observed.observe(new StructureObservation(Kind.IGLOO, -5, 8)));
        assertFalse(observed.observe(new StructureObservation(Kind.IGLOO, -5, 8)), "seen again");
        saves.forEach(Runnable::run);

        assertEquals(1, new SeedProfiles(dir).observed(WORLD).size());
    }

    @Test
    void observationsMadeBeforeASaveRunAreWrittenTogetherInOneWrite() {
        List<Runnable> saves = new ArrayList<>();
        ObservedFeatures observed = open(saves::add);

        observed.observe(new StructureObservation(Kind.IGLOO, -5, 8));
        observed.observe(new StructureObservation(Kind.SHIPWRECK, 40, 41));
        observed.observe(new StructureObservation(Kind.BURIED_TREASURE, 1, 2));

        assertEquals(1, saves.size(), "one write queued for the three");
        assertEquals(List.of(), new SeedProfiles(dir).observed(WORLD), "nothing written before the save runs");
        saves.getFirst().run();
        assertEquals(3, new SeedProfiles(dir).observed(WORLD).size());

        observed.observe(new StructureObservation(Kind.OCEAN_MONUMENT, 30, 30));
        assertEquals(2, saves.size(), "a later Observation queues another write");
        saves.get(1).run();
        assertEquals(4, new SeedProfiles(dir).observed(WORLD).size());
    }
}
