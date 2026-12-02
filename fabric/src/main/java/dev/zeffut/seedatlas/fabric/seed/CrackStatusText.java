package dev.zeffut.seedatlas.fabric.seed;

import dev.zeffut.seedatlas.crack.CrackProgress;
import dev.zeffut.seedatlas.crack.CrackSession;
import dev.zeffut.seedatlas.crack.CrackState;
import dev.zeffut.seedatlas.crack.CrackStatus;
import dev.zeffut.seedatlas.crack.StructureObservation;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** How the Crack reads to the player, shared by the Seed Map's status panel and {@code /seedatlas crack status}. */
public final class CrackStatusText {

    private CrackStatusText() {
    }

    /** A line and its colour. */
    public record Line(Component text, int colour) {
    }

    /** "Crack: looking for structures", structures per kind, bits, candidates, and what to do next. */
    public static List<Line> lines(CrackStatus status) {
        List<Line> lines = new ArrayList<>();
        CrackProgress progress = status.progress();
        Component state = status.paused() ? Component.translatable("seedatlas.crack.state.paused")
            : Component.translatable("seedatlas.crack.state." + progress.state().name().toLowerCase(Locale.ROOT));
        lines.add(new Line(Component.translatable("seedatlas.crack.title", state), colour(status)));
        lines.add(new Line(structures(status.perKind()), SeedStatusText.NEUTRAL_COLOUR));
        lines.add(new Line(Component.translatable("seedatlas.crack.bits", String.format(Locale.ROOT, "%.1f", progress.liftingBits()),
            CrackProgress.LIFTING_BITS_NEEDED), SeedStatusText.NEUTRAL_COLOUR));
        if (progress.filterBits() > 0) {
            lines.add(new Line(Component.translatable("seedatlas.crack.filter_bits", String.format(Locale.ROOT, "%.1f", progress.filterBits())),
                SeedStatusText.NEUTRAL_COLOUR));
        }
        if (progress.structureSeedCandidates() > 0) {
            lines.add(new Line(Component.translatable("seedatlas.crack.candidates", progress.structureSeedCandidates()),
                SeedStatusText.NEUTRAL_COLOUR));
        }
        lines.add(new Line(Component.translatable("seedatlas.crack.hint." + status.hint().name().toLowerCase(Locale.ROOT)),
            status.hint() == CrackStatus.Hint.RESET ? SeedStatusText.REJECTED_COLOUR : SeedStatusText.WARNING_COLOUR));
        return lines;
    }

    /** "Structures: 2 desert pyramids, 1 shipwreck" (or none yet). */
    public static Component structures(Map<StructureObservation.Kind, Integer> perKind) {
        if (perKind.isEmpty()) {
            return Component.translatable("seedatlas.crack.structures.none");
        }
        MutableComponent list = Component.empty();
        boolean first = true;
        for (Map.Entry<StructureObservation.Kind, Integer> entry : perKind.entrySet()) {
            if (!first) {
                list.append(", ");
            }
            first = false;
            list.append(Component.translatable("seedatlas.crack.kind." + entry.getKey().name().toLowerCase(Locale.ROOT), entry.getValue()));
        }
        return Component.translatable("seedatlas.crack.structures", list);
    }

    /** The chat message of a key step. */
    public static Component milestone(CrackSession.Milestone milestone, CrackStatus status) {
        String key = "seedatlas.crack.milestone." + milestone.name().toLowerCase(Locale.ROOT);
        return switch (milestone) {
            case FIRST_STRUCTURE -> Component.translatable(key, structures(status.perKind()));
            case ENOUGH_BITS -> Component.translatable(key, status.progress().observations());
            default -> Component.translatable(key);
        };
    }

    private static int colour(CrackStatus status) {
        if (status.paused()) {
            return SeedStatusText.NEUTRAL_COLOUR;
        }
        CrackState state = status.progress().state();
        return state == CrackState.FOUND ? SeedStatusText.CONFIRMED_COLOUR
            : state == CrackState.FAILED ? SeedStatusText.REJECTED_COLOUR : SeedStatusText.WARNING_COLOUR;
    }
}
