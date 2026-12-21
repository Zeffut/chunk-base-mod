package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Which Feature Kinds the Seed Map draws at a zoom (ticket 35, review item F5): a kind is drawn over the whole view or
 * not at all, never in a disc around the centre. The sparsest kinds come first; the densest are left out (and said so,
 * "zoom in") when the view would ask for more work or icons than a frame allows.
 */
class FeatureBudgetTest {

    private static final Set<FeatureKind> OVERWORLD_DEFAULTS = EnumSet.of(FeatureKind.STRONGHOLD, FeatureKind.VILLAGE,
        FeatureKind.PILLAGER_OUTPOST, FeatureKind.DESERT_PYRAMID, FeatureKind.JUNGLE_TEMPLE, FeatureKind.SWAMP_HUT, FeatureKind.IGLOO,
        FeatureKind.SHIPWRECK, FeatureKind.BURIED_TREASURE, FeatureKind.OCEAN_MONUMENT, FeatureKind.WOODLAND_MANSION,
        FeatureKind.ANCIENT_CITY, FeatureKind.TRAIL_RUINS, FeatureKind.TRIAL_CHAMBERS);

    @Test
    void closeInEveryShownKindIsAskedForTheWholeView() {
        // 854 x 480 at GUI scale 2, opening zoom: 427 x 240 GUI pixels, 2 blocks each: a handful of regions.
        FeatureBudget.Choice choice = FeatureBudget.choose(OVERWORLD_DEFAULTS, 2, 6);

        assertEquals(OVERWORLD_DEFAULTS, EnumSet.copyOf(choice.asked()));
        assertEquals(Set.of(), choice.tooDense());
    }

    @Test
    void aKindIsLeftOutWhereItsIconsWouldPileUp() {
        // Buried treasures are about 160 blocks apart: under 16 GUI pixels beyond 10 blocks per pixel.
        FeatureBudget.Choice choice = FeatureBudget.choose(OVERWORLD_DEFAULTS, 12, 40);

        assertTrue(choice.tooDense().contains(FeatureKind.BURIED_TREASURE));
        assertTrue(choice.asked().contains(FeatureKind.VILLAGE));
    }

    @Test
    void beyondTheFarthestZoomNoKindIsDrawn() {
        FeatureBudget.Choice choice = FeatureBudget.choose(OVERWORLD_DEFAULTS, 40, 100);

        assertEquals(List.of(), choice.asked());
        assertEquals(OVERWORLD_DEFAULTS, choice.tooDense());
    }

    @Test
    void aLargeFarViewAsksForWholeKinds_sparsestFirst_withinTheWorkOfAFrame() {
        // The review's window (1030 x 890 GUI pixels) at 29.1 blocks per pixel: 3 009 regions in view.
        int regions = 3009;

        FeatureBudget.Choice choice = FeatureBudget.choose(OVERWORLD_DEFAULTS, 29.1, regions);

        assertEquals(List.of(FeatureKind.STRONGHOLD, FeatureKind.WOODLAND_MANSION, FeatureKind.PILLAGER_OUTPOST, FeatureKind.VILLAGE,
            FeatureKind.TRAIL_RUINS), choice.asked(), "sparsest first, then the map's order");
        assertTrue(choice.asked().size() * regions <= FeatureBudget.PAIRS, "within the work of a frame");
        assertTrue(choice.tooDense().contains(FeatureKind.TRIAL_CHAMBERS));
        assertTrue(choice.tooDense().contains(FeatureKind.DESERT_PYRAMID));
    }

    @Test
    void aKindHiddenInTheSidebarLeavesRoomForAnother() {
        Set<FeatureKind> shown = EnumSet.copyOf(OVERWORLD_DEFAULTS);
        shown.remove(FeatureKind.VILLAGE);

        FeatureBudget.Choice choice = FeatureBudget.choose(shown, 29.1, 3009);

        assertTrue(choice.asked().contains(FeatureKind.TRIAL_CHAMBERS), "trial chambers take the villages' place: " + choice.asked());
    }

    @Test
    void tooManyIconsLeaveOutTheDensestKindsWhole() {
        List<FeatureKind> asked = List.of(FeatureKind.STRONGHOLD, FeatureKind.WOODLAND_MANSION, FeatureKind.VILLAGE, FeatureKind.TRIAL_CHAMBERS);
        Map<FeatureKind, Integer> counts = Map.of(FeatureKind.STRONGHOLD, 20, FeatureKind.WOODLAND_MANSION, 80,
            FeatureKind.VILLAGE, 2000, FeatureKind.TRIAL_CHAMBERS, 2500);

        Set<FeatureKind> drawn = FeatureBudget.drawn(asked, counts, 3000);

        assertEquals(EnumSet.of(FeatureKind.STRONGHOLD, FeatureKind.WOODLAND_MANSION, FeatureKind.VILLAGE), drawn);
    }

    @Test
    void theRegionsOfALargeViewAreAllAsked() {
        // 30 000 x 25 900 blocks: every region of the view, not the 1 024 nearest the centre.
        List<FeatureRegion> regions = FeatureRegion.covering(-15_000, -12_950, 15_000, 12_950);

        assertTrue(regions.size() > 1024, "more regions than the old cap: " + regions.size());
        assertEquals(1.0, FeatureBudget.coverage(regions, -15_000, -12_950, 15_000, 12_950), 1e-9);
        assertTrue(FeatureBudget.coverage(regions.subList(0, 1024), -15_000, -12_950, 15_000, 12_950) < 0.4,
            "the old cap covered a disc: " + FeatureBudget.coverage(regions.subList(0, 1024), -15_000, -12_950, 15_000, 12_950));
    }

    @Test
    void aViewAsksForTheRegionsOfTheKindsItDraws_nearestTheCentreFirst() {
        FeatureBudget.View view = FeatureBudget.view(OVERWORLD_DEFAULTS, 29.1, -15_000, -12_950, 15_000, 12_950);

        List<FeatureRegion> all = FeatureRegion.covering(-15_000, -12_950, 15_000, 12_950);
        assertEquals(FeatureBudget.choose(OVERWORLD_DEFAULTS, 29.1, all.size()), view.choice());
        assertEquals(all, view.regions());
    }

    @Test
    void aViewDrawingNoKindAsksForNoRegion() {
        // Ticket 41: the widest zoom of a 1920 x 1080 window at GUI scale 1, 983 040 x 552 960 blocks, about 2 million
        // regions. No kind is drawn this far out; listing and sorting the regions anyway took 400 ms of every frame.
        double halfX = 1920 * MapCamera.MAX_BLOCKS_PER_PIXEL / 2, halfZ = 1080 * MapCamera.MAX_BLOCKS_PER_PIXEL / 2;
        long start = System.nanoTime();
        FeatureBudget.View view = FeatureBudget.view(OVERWORLD_DEFAULTS, MapCamera.MAX_BLOCKS_PER_PIXEL, -halfX, -halfZ, halfX, halfZ);
        long nanos = System.nanoTime() - start;

        assertEquals(List.of(), view.choice().asked());
        assertEquals(OVERWORLD_DEFAULTS, view.choice().tooDense());
        assertEquals(List.of(), view.regions());
        assertTrue(nanos < 5_000_000, "decided without listing the regions: " + nanos / 1e6 + " ms");
    }

    @Test
    void aViewWithTooManyRegionsForAnyKindAsksForNoRegion() {
        // Close enough for strongholds to be spaced out, but more regions than a frame's work for even one kind.
        double half = Math.sqrt(FeatureBudget.PAIRS + 1.0) * FeatureRegion.BLOCK_SPAN / 2 + FeatureRegion.BLOCK_SPAN;
        FeatureBudget.View view = FeatureBudget.view(Set.of(FeatureKind.STRONGHOLD), 30, -half, -half, half, half);

        assertEquals(List.of(), view.choice().asked());
        assertEquals(List.of(), view.regions());
    }
}
