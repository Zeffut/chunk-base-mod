package dev.zeffut.chunkbasemod.fabric.seed;

import dev.zeffut.chunkbasemod.crack.CrackProgress;
import dev.zeffut.chunkbasemod.crack.CrackRequirements;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.crack.CrackState;
import dev.zeffut.chunkbasemod.crack.CrackStatus;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * How the Crack reads to the player, shared by the Seed Map (its Crack panel and status panel) and
 * {@code /chunkbasemod crack status}: its state, the requirements of each path (ticket 25), the progress of a
 * computation and what to do next.
 */
public final class CrackStatusText {

    /** Requirements met: a path is ready. */
    public static final int READY_COLOUR = SeedStatusText.CONFIRMED_COLOUR;

    private CrackStatusText() {
    }

    /** A line and its colour. */
    public record Line(Component text, int colour) {
    }

    /** Everything, for the chat and the status panel: the title, the requirements, the search and the hint. */
    public static List<Line> lines(CrackStatus status) {
        List<Line> lines = new ArrayList<>();
        lines.add(title(status));
        lines.addAll(requirements(status));
        lines.addAll(computation(status));
        lines.add(hint(status));
        return lines;
    }

    /** While computing: the Structure Seeds left and the search running, if any. */
    public static List<Line> computation(CrackStatus status) {
        List<Line> lines = new ArrayList<>();
        CrackProgress progress = status.progress();
        if (progress.structureSeedCandidates() > 0) {
            lines.add(new Line(Component.translatable("chunkbasemod.crack.candidates", progress.structureSeedCandidates()),
                SeedStatusText.NEUTRAL_COLOUR));
        }
        if (progress.search().known()) {
            lines.add(new Line(search(progress.search()), SeedStatusText.NEUTRAL_COLOUR));
        }
        return lines;
    }

    /** "Seed cracker: off", "collecting structures", "computing…"... */
    public static Line title(CrackStatus status) {
        String state = status.computing() ? status.progress().state().name().toLowerCase(Locale.ROOT)
            : status.progress().state() == CrackState.FOUND ? "found"
            : status.collecting() ? "collecting" : "off";
        return new Line(Component.translatable("chunkbasemod.crack.title", Component.translatable("chunkbasemod.crack.state." + state)),
            colour(status));
    }

    /**
     * The requirements of each path, as a checklist: the lifting path (lifting structures and their bits, the filters
     * apart, the Hashed Seed) and the End pillars path (the pillars, the bits of any structures).
     */
    public static List<Line> requirements(CrackStatus status) {
        CrackRequirements requirements = status.requirements();
        List<Line> lines = new ArrayList<>();
        lines.add(new Line(Component.translatable("chunkbasemod.crack.lifting", bits(requirements.liftingBits()),
            CrackProgress.LIFTING_BITS_NEEDED, mark(requirements.liftingReady())), pathColour(requirements.liftingReady())));
        Map<StructureObservation.Kind, Integer> lifting = only(status.perKind(), true);
        Component structures = lifting.isEmpty() ? Component.translatable("chunkbasemod.crack.lifting.none") : list(lifting);
        lines.add(new Line(requirements.liftingReady()
            ? Component.translatable("chunkbasemod.crack.lifting.structures", structures)
            : Component.translatable("chunkbasemod.crack.lifting.to_go", structures, requirements.liftingStructuresToGo()),
            SeedStatusText.NEUTRAL_COLOUR));
        Map<StructureObservation.Kind, Integer> filters = only(status.perKind(), false);
        lines.add(new Line(filters.isEmpty() ? Component.translatable("chunkbasemod.crack.filters.none")
            : Component.translatable("chunkbasemod.crack.filters", list(filters), bits(requirements.filterBits())),
            SeedStatusText.NEUTRAL_COLOUR));
        lines.add(new Line(Component.translatable(requirements.hashedSeed() ? "chunkbasemod.crack.hashed_seed.received"
            : "chunkbasemod.crack.hashed_seed.missing"), SeedStatusText.NEUTRAL_COLOUR));
        lines.add(new Line(Component.translatable("chunkbasemod.crack.pillars_path", mark(requirements.pillarsReady())),
            pathColour(requirements.pillarsReady())));
        lines.add(new Line(pillars(status.progress()), SeedStatusText.NEUTRAL_COLOUR));
        lines.add(new Line(requirements.anyBits() >= CrackProgress.PILLAR_BITS_NEEDED
            ? Component.translatable("chunkbasemod.crack.any_bits", bits(requirements.anyBits()), CrackProgress.PILLAR_BITS_NEEDED)
            : Component.translatable("chunkbasemod.crack.any_bits.to_go", bits(requirements.anyBits()), CrackProgress.PILLAR_BITS_NEEDED,
                requirements.pillarStructuresToGo()), SeedStatusText.NEUTRAL_COLOUR));
        return lines;
    }

    /** What to do next, in its colour. */
    public static Line hint(CrackStatus status) {
        return new Line(Component.translatable("chunkbasemod.crack.hint." + status.hint().name().toLowerCase(Locale.ROOT)),
            status.hint() == CrackStatus.Hint.RESET ? SeedStatusText.REJECTED_COLOUR
                : status.hint() == CrackStatus.Hint.READY ? READY_COLOUR : SeedStatusText.WARNING_COLOUR);
    }

    /** Why the Crack cannot compute now: no path has its requirements, or the World Seed is known or being checked. */
    public static Component computeRefusal(CrackSession.Compute result, CrackStatus status) {
        return result == CrackSession.Compute.SEED_KNOWN ? Component.translatable("chunkbasemod.crack.compute.refused.seed_known")
            : Component.translatable("chunkbasemod.crack.compute.refused.need_more_data",
                Math.min(status.requirements().liftingStructuresToGo(), status.requirements().pillarsSeen()
                    ? status.requirements().pillarStructuresToGo() : Integer.MAX_VALUE));
    }

    /** The answer to {@link CrackSession#compute()} in chat. */
    public static Component compute(CrackSession.Compute result, CrackStatus status) {
        return switch (result) {
            case STARTED -> Component.translatable("chunkbasemod.command.crack.computing");
            case ALREADY_COMPUTING -> Component.translatable("chunkbasemod.command.crack.already_computing");
            case NEED_MORE_DATA, SEED_KNOWN -> computeRefusal(result, status);
        };
    }

    /** "Searching: 42% · 0:31 elapsed · about 0:43 left". */
    public static Component search(CrackProgress.Search search) {
        String percent = String.format(Locale.ROOT, "%.0f%%", 100 * search.fraction());
        return search.eta()
            .map(eta -> Component.translatable("chunkbasemod.crack.search", percent, time(search.elapsed()), time(eta)))
            .orElseGet(() -> Component.translatable("chunkbasemod.crack.search.starting", percent, time(search.elapsed())));
    }

    /** "1:05", or "1:02:05" past an hour. */
    static String time(Duration duration) {
        long seconds = Math.max(0, duration.toSeconds());
        return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
            : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** "Structures: 2 desert pyramids, 1 shipwreck" (or none yet). */
    public static Component structures(Map<StructureObservation.Kind, Integer> perKind) {
        if (perKind.isEmpty()) {
            return Component.translatable("chunkbasemod.crack.structures.none");
        }
        return Component.translatable("chunkbasemod.crack.structures", list(perKind));
    }

    private static Map<StructureObservation.Kind, Integer> only(Map<StructureObservation.Kind, Integer> perKind, boolean lifting) {
        Map<StructureObservation.Kind, Integer> kept = new EnumMap<>(StructureObservation.Kind.class);
        perKind.forEach((kind, count) -> {
            if (kind.lifting() == lifting) {
                kept.put(kind, count);
            }
        });
        return kept;
    }

    private static Component list(Map<StructureObservation.Kind, Integer> perKind) {
        MutableComponent list = Component.empty();
        boolean first = true;
        for (Map.Entry<StructureObservation.Kind, Integer> entry : perKind.entrySet()) {
            if (!first) {
                list.append(", ");
            }
            first = false;
            list.append(Component.translatable("chunkbasemod.crack.kind." + entry.getKey().name().toLowerCase(Locale.ROOT), entry.getValue()));
        }
        return list;
    }

    /** "Pillars: seen (pillar seed 1234)", not seen yet, or misread. */
    public static Component pillars(CrackProgress progress) {
        if (!progress.pillarsSeen()) {
            return Component.translatable("chunkbasemod.crack.pillars.none");
        }
        if (progress.pillarSeeds().isEmpty()) {
            return Component.translatable("chunkbasemod.crack.pillars.wrong");
        }
        return Component.translatable("chunkbasemod.crack.pillars", pillarSeeds(progress));
    }

    private static String pillarSeeds(CrackProgress progress) {
        return String.join(", ", progress.pillarSeeds().stream().map(String::valueOf).toList());
    }

    private static String bits(double bits) {
        return String.format(Locale.ROOT, "%.1f", bits);
    }

    private static Component mark(boolean ready) {
        return Component.translatable(ready ? "chunkbasemod.crack.path.ready" : "chunkbasemod.crack.path.not_ready");
    }

    private static int pathColour(boolean ready) {
        return ready ? READY_COLOUR : SeedStatusText.NEUTRAL_COLOUR;
    }

    /** The chat message of a key step. */
    public static Component milestone(CrackSession.Milestone milestone, CrackStatus status) {
        String key = "chunkbasemod.crack.milestone." + milestone.name().toLowerCase(Locale.ROOT);
        return switch (milestone) {
            case FIRST_STRUCTURE -> Component.translatable(key, structures(status.perKind()));
            case ENOUGH_BITS -> Component.translatable(key, status.progress().observations());
            case PILLARS -> Component.translatable(key, pillarSeeds(status.progress()));
            default -> Component.translatable(key);
        };
    }

    private static int colour(CrackStatus status) {
        if (!status.collecting() && !status.computing()) {
            return SeedStatusText.NEUTRAL_COLOUR;
        }
        CrackState state = status.progress().state();
        return state == CrackState.FOUND ? SeedStatusText.CONFIRMED_COLOUR
            : state == CrackState.FAILED ? SeedStatusText.REJECTED_COLOUR : SeedStatusText.WARNING_COLOUR;
    }
}
