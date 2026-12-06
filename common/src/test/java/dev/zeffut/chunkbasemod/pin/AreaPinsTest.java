package dev.zeffut.chunkbasemod.pin;

import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.world.BlockArea;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import dev.zeffut.chunkbasemod.world.WorldModel;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins in bulk (ticket 37), through the facades: the checked Features of the chosen Feature Kinds in an area (the same
 * as the map's icons, real vanilla generation), pinned as one Pin Group, without pinning a place twice, nothing past the
 * limit, the group deleted at once and put back.
 */
class AreaPinsTest {

    private static final long SEED = 8675309L;
    private static final PlayedWorld WORLD = PlayedWorld.server("play.example.net");
    private static final AreaPins.Naming NAMING = new AreaPins.Naming() {
        @Override
        public String pin(FeatureKind kind) {
            return kind.id();
        }

        @Override
        public String group(Set<FeatureKind> kinds, int count) {
            return String.join("+", kinds.stream().map(FeatureKind::id).toList()) + " x" + count;
        }
    };

    private static SeedMap map;
    private static WorldModel model;

    @TempDir
    Path dir;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        map = SeedMap.open(SEED, Level.OVERWORLD);
        model = WorldModel.create(SEED, Level.OVERWORLD);
    }

    /** Waypoints made, in memory. */
    private static final class Exporter implements WaypointExporter {
        final List<String> created = new ArrayList<>(), deleted = new ArrayList<>();

        @Override
        public String id() {
            return "test";
        }

        @Override
        public String displayName() {
            return "Test";
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public String create(PlayedWorld world, Pin pin) {
            created.add(pin.id());
            return "wp-" + pin.id();
        }

        @Override
        public String update(PlayedWorld world, Pin pin, String handle) {
            return handle;
        }

        @Override
        public void delete(PlayedWorld world, Pin pin, String handle) {
            deleted.add(pin.id());
        }
    }

    private Pins open(Exporter exporter) {
        WaypointExport export = new WaypointExport(() -> Settings.DEFAULTS);
        export.register(exporter);
        return Pins.open(WORLD, new SeedProfiles(dir), export);
    }

    private static AreaPins.Survey survey(Set<FeatureKind> kinds, BlockArea area) throws Exception {
        return AreaPins.survey(map, kinds, area).get(180, TimeUnit.SECONDS);
    }

    /** The checked Features of {@code kinds} whose block is in {@code area}, straight from the World Model. */
    private static List<Feature> expected(Set<FeatureKind> kinds, BlockArea area) {
        List<Feature> features = new ArrayList<>();
        for (FeatureKind kind : kinds) {
            for (FeatureRegion region : area.regions()) {
                model.features(kind, region).stream().filter(f -> area.contains(f.blockX(), f.blockZ())).forEach(features::add);
            }
        }
        features.sort(Comparator.comparing(Feature::kind).thenComparingInt(Feature::blockZ).thenComparingInt(Feature::blockX));
        return features;
    }

    @Test
    void anAreaHoldsTheCheckedFeaturesOfTheChosenKindsWhoseBlockIsInsideItWhateverTheOrderOfItsCorners() throws Exception {
        Set<FeatureKind> kinds = EnumSet.of(FeatureKind.VILLAGE, FeatureKind.PILLAGER_OUTPOST);
        BlockArea area = BlockArea.of(1200, 900, -1100, -800);
        assertEquals(new BlockArea(-1100, -800, 1200, 900), area);
        assertEquals(area, BlockArea.of(-1100, 900, 1200, -800));

        AreaPins.Survey survey = survey(kinds, area);

        assertEquals(expected(kinds, area), survey.features());
        assertTrue(survey.features().size() >= 3, "a few villages and outposts: " + survey.features().size());
        assertTrue(survey.features().stream().allMatch(f -> f.checked() && kinds.contains(f.kind()) && area.contains(f.blockX(), f.blockZ())));
        assertEquals(survey.features(), survey(kinds, BlockArea.of(-1100, -800, 1200, 900)).features());
        Map<FeatureKind, Integer> counts = survey.counts();
        assertEquals(survey.features().size(), counts.values().stream().mapToInt(Integer::intValue).sum());
        assertEquals(List.of(), survey(EnumSet.of(FeatureKind.FORTRESS), area).features(), "a Nether kind has nothing in the Overworld");
    }

    @Test
    void anAreaTooLargeIsRefused() {
        assertTrue(BlockArea.of(0, 0, AreaPins.MAX_SIDE - 1, 10).sideAtMost(AreaPins.MAX_SIDE));
        assertFalse(BlockArea.of(0, 0, AreaPins.MAX_SIDE, 10).sideAtMost(AreaPins.MAX_SIDE));
        assertThrows(IllegalArgumentException.class, () -> AreaPins.survey(map, Set.of(FeatureKind.VILLAGE), BlockArea.of(-6000, 0, 6000, 10)));
    }

    @Test
    void pinningAnAreaMakesOnePinGroupOnItsFeaturesExportedAndKeptAfterARestart() throws Exception {
        Exporter exporter = new Exporter();
        Pins pins = open(exporter);
        AreaPins.Survey survey = survey(EnumSet.of(FeatureKind.VILLAGE), BlockArea.of(-1500, -1500, 1500, 1500));
        int found = survey.features().size();
        assertTrue(found >= 3, "villages found: " + found);

        Pins.GroupResult.Created created = assertInstanceOf(Pins.GroupResult.Created.class, AreaPins.pin(pins, survey, NAMING));

        assertEquals("village x" + found, created.group().name());
        assertEquals(0, created.alreadyPinned());
        assertEquals(found, created.pins().size());
        for (int i = 0; i < found; i++) {
            Feature feature = survey.features().get(i);
            Pin pin = created.pins().get(i);
            assertEquals("village", pin.name());
            assertEquals(List.of(feature.blockX(), feature.blockZ(), Pin.DEFAULT_Y), List.of(pin.x(), pin.z(), pin.y()));
            assertEquals(Level.OVERWORLD, pin.dimension());
            assertEquals(Optional.of(new Pin.FeatureRef("village", feature.blockX(), feature.blockZ())), pin.feature());
            assertEquals(Optional.of(created.group()), pin.group());
        }
        assertEquals(1, created.pins().stream().map(Pin::colour).distinct().count(), "one colour for the group");
        assertEquals(created.pins(), pins.all());
        assertEquals(created.pins().stream().map(Pin::id).toList(), exporter.created, "each one exported");
        assertEquals(List.of(created.group()), pins.groups());
        assertEquals(created.pins(), open(new Exporter()).all(), "kept after a restart, group included");
    }

    @Test
    void placesAlreadyPinnedAreNotPinnedAgain() throws Exception {
        Pins pins = open(new Exporter());
        AreaPins.Survey survey = survey(EnumSet.of(FeatureKind.VILLAGE), BlockArea.of(-1500, -1500, 1500, 1500));
        Feature first = survey.features().getFirst();
        Pin mine = pins.create("Mine", Level.OVERWORLD, first.blockX(), 70, first.blockZ(), Optional.empty());

        Pins.GroupResult.Created created = assertInstanceOf(Pins.GroupResult.Created.class, AreaPins.pin(pins, survey, NAMING));
        assertEquals(1, created.alreadyPinned());
        assertEquals(survey.features().size() - 1, created.pins().size());
        assertEquals("village x" + (survey.features().size() - 1), created.group().name());
        assertTrue(created.pins().stream().noneMatch(pin -> pin.x() == first.blockX() && pin.z() == first.blockZ()));

        Pins.GroupResult again = AreaPins.pin(pins, survey, NAMING);
        assertEquals(new Pins.GroupResult.NothingNew(survey.features().size(), survey.features().size()), again);
        assertEquals(survey.features().size(), pins.all().size());
        assertTrue(pins.all().contains(mine));
    }

    @Test
    void pastTheLimitNothingIsMadeAndTheCountIsTold() throws Exception {
        assertEquals(256, AreaPins.LIMIT);
        Exporter exporter = new Exporter();
        Pins pins = open(exporter);
        AreaPins.Survey survey = survey(EnumSet.of(FeatureKind.VILLAGE), BlockArea.of(-1500, -1500, 1500, 1500));
        int found = survey.features().size();

        assertEquals(new Pins.GroupResult.TooMany(found, found - 1), AreaPins.pin(pins, survey, NAMING, found - 1));
        assertEquals(List.of(), pins.all());
        assertEquals(List.of(), exporter.created);
        assertEquals(List.of(), open(new Exporter()).all());

        assertInstanceOf(Pins.GroupResult.Created.class, AreaPins.pin(pins, survey, NAMING, found));
    }

    @Test
    void aPinGroupIsDeletedAtOnceAndPutBack() throws Exception {
        Exporter exporter = new Exporter();
        Pins pins = open(exporter);
        Pin mine = pins.create("Mine", Level.OVERWORLD, 1, 64, 2, Optional.empty());
        AreaPins.Survey survey = survey(EnumSet.of(FeatureKind.VILLAGE), BlockArea.of(-1500, -1500, 1500, 1500));
        Pins.GroupResult.Created created = assertInstanceOf(Pins.GroupResult.Created.class, AreaPins.pin(pins, survey, NAMING));
        Pin after = pins.create("After", Level.OVERWORLD, 3, 64, 4, Optional.empty());
        assertEquals(created.pins(), pins.inGroup(created.group().id()));

        List<Pin> deleted = pins.deleteGroup(created.group().id());

        assertEquals(created.pins(), deleted);
        assertEquals(List.of(mine, after), pins.all());
        assertEquals(List.of(), pins.groups());
        assertEquals(created.pins().stream().map(Pin::id).toList(), exporter.deleted, "their Waypoints are deleted");
        assertEquals(List.of(mine, after), open(new Exporter()).all());
        assertEquals(List.of(), pins.deleteGroup(created.group().id()));

        assertEquals(created.pins().size(), pins.restoreAll(deleted));
        List<Pin> back = new ArrayList<>(List.of(mine));
        back.addAll(created.pins());
        back.add(after);
        assertEquals(back, pins.all(), "put back where they were");
        assertEquals(List.of(created.group()), pins.groups());
    }
}
