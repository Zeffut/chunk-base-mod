package dev.zeffut.chunkbasemod.fabric.seed;

import dev.zeffut.chunkbasemod.crack.CrackProgress;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.crack.CrackState;
import dev.zeffut.chunkbasemod.crack.CrackStatus;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** How the Crack reads to the player, shared by the Seed Map's status panel and {@code /chunkbasemod crack status}. */
public final class CrackStatusText {

    private CrackStatusText() {
    }

    /** A line and its colour. */
    public record Line(Component text, int colour) {
    }

    /**
     * "Crack: looking for structures", structures per kind, bits, the End's pillars and the bits of any structures
     * they need, candidates, and what to do next.
     */
    public static List<Line> lines(CrackStatus status) {
        List<Line> lines = new ArrayList<>();
        CrackProgress progress = status.progress();
        Component state = status.paused() ? Component.translatable("chunkbasemod.crack.state.paused")
            : Component.translatable("chunkbasemod.crack.state." + progress.state().name().toLowerCase(Locale.ROOT));
        lines.add(new Line(Component.translatable("chunkbasemod.crack.title", state), colour(status)));
        lines.add(new Line(structures(status.perKind()), SeedStatusText.NEUTRAL_COLOUR));
        lines.add(new Line(Component.translatable("chunkbasemod.crack.bits", String.format(Locale.ROOT, "%.1f", progress.liftingBits()),
            CrackProgress.LIFTING_BITS_NEEDED), SeedStatusText.NEUTRAL_COLOUR));
        if (progress.filterBits() > 0) {
            lines.add(new Line(Component.translatable("chunkbasemod.crack.filter_bits", String.format(Locale.ROOT, "%.1f", progress.filterBits())),
                SeedStatusText.NEUTRAL_COLOUR));
        }
        lines.add(new Line(pillars(progress), SeedStatusText.NEUTRAL_COLOUR));
        if (progress.structureSeedCandidates() > 0) {
            lines.add(new Line(Component.translatable("chunkbasemod.crack.candidates", progress.structureSeedCandidates()),
                SeedStatusText.NEUTRAL_COLOUR));
        }
        if (progress.biomeToCheck() > 0) {
            lines.add(new Line(Component.translatable("chunkbasemod.crack.biome_check", progress.biomeChecked(),
                progress.biomeToCheck() / 65536), SeedStatusText.NEUTRAL_COLOUR));
        }
        lines.add(new Line(Component.translatable("chunkbasemod.crack.hint." + status.hint().name().toLowerCase(Locale.ROOT)),
            status.hint() == CrackStatus.Hint.RESET ? SeedStatusText.REJECTED_COLOUR : SeedStatusText.WARNING_COLOUR));
        return lines;
    }

    /** "Structures: 2 desert pyramids, 1 shipwreck" (or none yet). */
    public static Component structures(Map<StructureObservation.Kind, Integer> perKind) {
        if (perKind.isEmpty()) {
            return Component.translatable("chunkbasemod.crack.structures.none");
        }
        MutableComponent list = Component.empty();
        boolean first = true;
        for (Map.Entry<StructureObservation.Kind, Integer> entry : perKind.entrySet()) {
            if (!first) {
                list.append(", ");
            }
            first = false;
            list.append(Component.translatable("chunkbasemod.crack.kind." + entry.getKey().name().toLowerCase(Locale.ROOT), entry.getValue()));
        }
        return Component.translatable("chunkbasemod.crack.structures", list);
    }

    /** "End pillars: pillar seed 1234, structure bits 35.6 / 32", or not seen yet. */
    public static Component pillars(CrackProgress progress) {
        if (!progress.pillarsSeen()) {
            return Component.translatable("chunkbasemod.crack.pillars.none");
        }
        if (progress.pillarSeeds().isEmpty()) {
            return Component.translatable("chunkbasemod.crack.pillars.wrong");
        }
        return Component.translatable("chunkbasemod.crack.pillars", pillarSeeds(progress),
            String.format(Locale.ROOT, "%.1f", progress.baseBits()), CrackProgress.PILLAR_BITS_NEEDED);
    }

    private static String pillarSeeds(CrackProgress progress) {
        return String.join(", ", progress.pillarSeeds().stream().map(String::valueOf).toList());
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
        if (status.paused()) {
            return SeedStatusText.NEUTRAL_COLOUR;
        }
        CrackState state = status.progress().state();
        return state == CrackState.FOUND ? SeedStatusText.CONFIRMED_COLOUR
            : state == CrackState.FAILED ? SeedStatusText.REJECTED_COLOUR : SeedStatusText.WARNING_COLOUR;
    }
}
