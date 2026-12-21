package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which Feature Kinds the Seed Map asks for and draws at a zoom (ticket 35, review item F5). A kind is drawn over the
 * whole view or not at all: before, the view asked for the 1 024 regions nearest its centre, so a large window zoomed
 * out showed the structures in a disc and none beyond, as if there were none.
 * <ul>
 *   <li>No kind beyond {@link #MAX_BLOCKS_PER_PIXEL}, and a kind only while its Features are usually at least
 *   {@link #MIN_ICON_SPACING} GUI pixels apart, so icons do not pile up;</li>
 *   <li>the kinds left are asked for every region of the view, the sparsest first (then in the map's order), as long as
 *   the (kind, region) pairs of the view stay within {@link #PAIRS}, the work and cache of a frame (ticket 26's worst
 *   case, unchanged);</li>
 *   <li>once computed, if the icons of the view would still be too many to draw in a frame, the densest kinds are left
 *   out whole ({@link #drawn}).</li>
 * </ul>
 * The kinds left out are "too dense at this zoom": the Layer sidebar says to zoom in to see them.
 */
public final class FeatureBudget {

    /** No Feature beyond this zoom: thousands of regions, and icons would cover the map. */
    public static final double MAX_BLOCKS_PER_PIXEL = 32;
    /** A Feature Kind is drawn while its Features are usually at least this many GUI pixels apart. */
    public static final double MIN_ICON_SPACING = 16;
    /** (Feature Kind, region) pairs a view asks for at most: what ticket 26 measured as the worst case, and the cache's capacity. */
    public static final int PAIRS = SeedMap.FEATURE_CAPACITY;

    /**
     * The kinds a view asks for, in priority order (sparsest first), and the shown kinds it leaves out.
     *
     * @param asked     drawn over the whole view, once computed
     * @param tooDense  shown in the sidebar but not drawn at this zoom
     */
    public record Choice(List<FeatureKind> asked, Set<FeatureKind> tooDense) {
    }

    /**
     * What a view asks for: the {@link Choice} of kinds, and the regions of the view (nearest its centre first) when
     * some kind is asked, none otherwise.
     */
    public record View(Choice choice, List<FeatureRegion> regions) {
    }

    private FeatureBudget() {
    }

    /**
     * The kinds of {@code shown} the view of the block rectangle [minX, maxX) x [minZ, maxZ) asks for at
     * {@code blocksPerPixel}, with its regions. The regions are counted first and listed only when some kind is
     * asked, so at most {@link #PAIRS} of them: far out, a view holds millions, and listing and sorting them every
     * frame froze the game (ticket 41).
     */
    public static View view(Collection<FeatureKind> shown, double blocksPerPixel, double minX, double minZ, double maxX, double maxZ) {
        long count = FeatureRegion.count(minX, minZ, maxX, maxZ);
        Choice choice = choose(shown, blocksPerPixel, (int) Math.min(count, Integer.MAX_VALUE));
        List<FeatureRegion> regions = choice.asked().isEmpty() ? List.of() : FeatureRegion.covering(minX, minZ, maxX, maxZ);
        return new View(choice, regions);
    }

    /** True if the icons of {@code kind} are far enough apart at {@code blocksPerPixel} to be drawn at all. */
    public static boolean spacedEnough(FeatureKind kind, double blocksPerPixel) {
        return blocksPerPixel <= MAX_BLOCKS_PER_PIXEL && kind.typicalSpacing() / blocksPerPixel >= MIN_ICON_SPACING;
    }

    /** The kinds of {@code shown} a view of {@code regions} regions asks for at {@code blocksPerPixel}. */
    public static Choice choose(Collection<FeatureKind> shown, double blocksPerPixel, int regions) {
        List<FeatureKind> candidates = new ArrayList<>(shown.stream().filter(kind -> spacedEnough(kind, blocksPerPixel)).toList());
        candidates.sort(Comparator.comparingInt(FeatureKind::typicalSpacing).reversed().thenComparing(Comparator.naturalOrder()));
        int fitting = regions <= 0 ? candidates.size() : Math.min(candidates.size(), PAIRS / regions);
        List<FeatureKind> asked = List.copyOf(candidates.subList(0, fitting));
        Set<FeatureKind> tooDense = shown.isEmpty() ? EnumSet.noneOf(FeatureKind.class) : EnumSet.copyOf(shown);
        tooDense.removeAll(asked);
        return new Choice(asked, tooDense);
    }

    /**
     * The kinds of {@code asked} (in priority order) whose icons are drawn, given how many Features of each the view
     * holds: whole kinds, in order, while the total stays within {@code maxIcons}; the first that does not fit and
     * those after it are left out.
     */
    public static Set<FeatureKind> drawn(List<FeatureKind> asked, Map<FeatureKind, Integer> counts, int maxIcons) {
        Set<FeatureKind> drawn = EnumSet.noneOf(FeatureKind.class);
        int total = 0;
        for (FeatureKind kind : asked) {
            total += counts.getOrDefault(kind, 0);
            if (total > maxIcons) {
                break;
            }
            drawn.add(kind);
        }
        return drawn;
    }

    /**
     * The share of the block rectangle [minX, maxX) x [minZ, maxZ) the (distinct) {@code regions} cover: 1 when every
     * region of the view is asked for (tests and measurements).
     */
    public static double coverage(Collection<FeatureRegion> regions, double minX, double minZ, double maxX, double maxZ) {
        double covered = 0;
        for (FeatureRegion region : regions) {
            double x0 = Math.max(minX, region.minBlockX()), x1 = Math.min(maxX, region.minBlockX() + FeatureRegion.BLOCK_SPAN);
            double z0 = Math.max(minZ, region.minBlockZ()), z1 = Math.min(maxZ, region.minBlockZ() + FeatureRegion.BLOCK_SPAN);
            if (x1 > x0 && z1 > z0) {
                covered += (x1 - x0) * (z1 - z0);
            }
        }
        return covered / ((maxX - minX) * (maxZ - minZ));
    }
}
