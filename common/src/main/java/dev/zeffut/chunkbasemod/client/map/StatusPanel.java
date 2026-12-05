package dev.zeffut.chunkbasemod.client.map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Which lines the status panel of the Seed Map shows (ticket 35, review item F6), without Minecraft: the seed line
 * always; the marked point (or selected Feature) and its portal counterpart while there is one; the warnings and the
 * other details only unfolded (folded, the warnings are counted on the seed line). Lines go in that order, each kind
 * in the order given, and never more than fit above the tools: the seed line stays whatever the room, the rest is cut
 * from the end.
 */
final class StatusPanel {

    /** What a line is, in display order. */
    enum Kind {
        /** The seed and its status, short: always shown. */
        HEADER,
        /** The marked point or selected Feature, and where a Nether portal there leads: shown while there is one. */
        POINT,
        /** Something that may make the map wrong (not the default generation, an unconfirmed seed): unfolded only. */
        WARNING,
        /** The rest (status in full, structures being computed, a closed tool's result...): unfolded only. */
        DETAIL
    }

    record Line<T>(Kind kind, T text) {
    }

    /**
     * The lines shown.
     *
     * @param foldedWarnings warnings left out because the panel is folded (counted on the seed line)
     * @param foldedDetails  other details left out because the panel is folded
     * @param clipped        lines left out for want of room above the tools
     */
    record Shown<T>(List<Line<T>> lines, int foldedWarnings, int foldedDetails, int clipped) {
        /** True if unfolding would show more. */
        boolean foldable() {
            return foldedWarnings + foldedDetails > 0;
        }
    }

    private StatusPanel() {
    }

    /** The lines of {@code all} shown, {@code expanded} or not, in at most {@code maxLines} lines (the seed line always). */
    static <T> Shown<T> shown(List<Line<T>> all, boolean expanded, int maxLines) {
        List<Line<T>> ordered = new ArrayList<>(all);
        ordered.sort(Comparator.comparing(Line::kind));
        List<Line<T>> lines = new ArrayList<>();
        int foldedWarnings = 0, foldedDetails = 0;
        for (Line<T> line : ordered) {
            boolean folded = !expanded && (line.kind() == Kind.WARNING || line.kind() == Kind.DETAIL);
            if (!folded) {
                lines.add(line);
            } else if (line.kind() == Kind.WARNING) {
                foldedWarnings++;
            } else {
                foldedDetails++;
            }
        }
        int kept = Math.min(lines.size(), Math.max(1, maxLines));
        int clipped = lines.size() - kept;
        return new Shown<>(List.copyOf(lines.subList(0, kept)), foldedWarnings, foldedDetails, clipped);
    }
}
