package dev.zeffut.chunkbasemod.client.seed;

import dev.zeffut.chunkbasemod.crack.CrackProgress;
import dev.zeffut.chunkbasemod.crack.CrackRequirements;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.crack.CrackState;
import dev.zeffut.chunkbasemod.crack.CrackStatus;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.map.ObservedFeatures;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.WorldChange;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/**
 * How the Crack reads to the player, shared by the Seed Map (its Crack panel and status panel) and
 * {@code /chunkbasemod crack status}: its state, the structures found, where each method stands (ticket 25, in the
 * player's words since ticket 33: a percentage and what is left to find, the bits and seed hash only in the details),
 * the progress of a computation and what to do next. Structures are named as on the map (one name per language).
 */
public final class CrackStatusText {

    /** Requirements met: a path is ready. */
    public static final int READY_COLOUR = SeedStatusText.CONFIRMED_COLOUR;

    private CrackStatusText() {
    }

    /** A line and its colour. */
    public record Line(Component text, int colour) {
    }

    /**
     * Everything, for the chat: the title, the structures found, each method (its details shown when the mouse is on
     * its title), the search and the hint.
     */
    public static List<Line> lines(CrackStatus status) {
        List<Line> lines = new ArrayList<>();
        lines.add(title(status));
        lines.add(found(status));
        for (Route route : routes(status)) {
            lines.add(new Line(route.title().text().copy().withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(details(route)))),
                route.title().colour()));
            route.items().forEach(item -> lines.add(new Line(Component.literal("  ").append(item.text()), item.colour())));
        }
        lines.addAll(computation(status));
        lines.add(hint(status));
        return lines;
    }

    /** A method's details as one text: its title, then its numbers, greyed (a tooltip). */
    public static Component details(Route route) {
        MutableComponent text = Component.translatable("chunkbasemod.crack.details.title", route.title().text());
        route.details().forEach(line -> text.append("\n").append(line.copy().withStyle(ChatFormatting.GRAY)));
        return text;
    }

    /** While computing: the possible seeds left and the search running, if any. */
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
     * A method of the Crack as the player reads it (ticket 33): its title with a percentage, or "ready", what is still
     * to do in plain words, and the technical numbers apart, for the details.
     *
     * @param title    "Structures method: 72%", or "ready ✔", in the method's colour
     * @param fraction how far the method is, from 0 to 1 (1 only once ready)
     * @param ready    the method has what it needs: the Crack can compute
     * @param items    what is still to find or see, or what is done
     * @param details  the numbers behind it (bits, seed hash, pillar seed...), for the players who want them
     */
    public record Route(Line title, double fraction, boolean ready, List<Line> items, List<Component> details) {
    }

    /**
     * The two methods: the structures method (the lifting structures' bits, then the seed hash or the biomes) and the
     * End pillars method, half the pillars and half the bits of structures of any kind.
     */
    public static List<Route> routes(CrackStatus status) {
        return List.of(structuresRoute(status), pillarsRoute(status));
    }

    private static Route structuresRoute(CrackStatus status) {
        CrackRequirements requirements = status.requirements();
        boolean ready = requirements.liftingReady();
        double fraction = ready ? 1 : Math.min(0.999, requirements.liftingBits() / CrackProgress.LIFTING_BITS_NEEDED);
        List<Line> items = new ArrayList<>();
        if (!ready) {
            MutableComponent among = Component.empty();
            boolean first = true;
            for (StructureObservation.Kind kind : StructureObservation.Kind.values()) {
                if (kind.lifting()) {
                    if (!first) {
                        among.append(", ");
                    }
                    first = false;
                    among.append(Component.translatable("chunkbasemod.layer." + ObservedFeatures.featureKind(kind).id()));
                }
            }
            items.add(new Line(Wording.counted("chunkbasemod.crack.route.structures.to_find", requirements.liftingStructuresToGo(), among),
                SeedStatusText.NEUTRAL_COLOUR));
        }
        if (!requirements.hashedSeed()) {
            items.add(new Line(Component.translatable("chunkbasemod.crack.route.structures.no_hash"), SeedStatusText.NEUTRAL_COLOUR));
        }
        List<Component> details = new ArrayList<>();
        details.add(Component.translatable("chunkbasemod.crack.details.lifting", bits(requirements.liftingBits()),
            CrackProgress.LIFTING_BITS_NEEDED));
        if (requirements.filterStructures() > 0) {
            details.add(Component.translatable("chunkbasemod.crack.details.filters", bits(requirements.filterBits())));
        }
        details.add(Component.translatable(requirements.hashedSeed() ? "chunkbasemod.crack.details.hash.received"
            : "chunkbasemod.crack.details.hash.missing"));
        if (status.progress().structureSeedCandidates() > 0) {
            details.add(Component.translatable("chunkbasemod.crack.details.candidates", status.progress().structureSeedCandidates()));
        }
        return new Route(routeTitle("chunkbasemod.crack.route.structures", ready, fraction), fraction, ready, items, details);
    }

    private static Route pillarsRoute(CrackStatus status) {
        CrackRequirements requirements = status.requirements();
        boolean ready = requirements.pillarsReady();
        double structures = Math.min(1, requirements.anyBits() / CrackProgress.PILLAR_BITS_NEEDED);
        double fraction = ready ? 1 : Math.min(0.999, (requirements.pillarsFit() ? 0.5 : 0) + 0.5 * structures);
        List<Line> items = new ArrayList<>();
        String pillars = !requirements.pillarsSeen() ? "chunkbasemod.crack.route.pillars.missing"
            : requirements.pillarsFit() ? "chunkbasemod.crack.route.pillars.seen" : "chunkbasemod.crack.route.pillars.misread";
        items.add(new Line(Component.translatable(pillars), requirements.pillarsSeen() && !requirements.pillarsFit()
            ? SeedStatusText.REJECTED_COLOUR : SeedStatusText.NEUTRAL_COLOUR));
        items.add(new Line(structures >= 1 ? Component.translatable("chunkbasemod.crack.route.pillars.structures_enough")
            : Wording.counted("chunkbasemod.crack.route.pillars.to_find", requirements.pillarStructuresToGo()), SeedStatusText.NEUTRAL_COLOUR));
        List<Component> details = new ArrayList<>();
        details.add(pillarDetails(status.progress()));
        details.add(Component.translatable("chunkbasemod.crack.details.any_bits", bits(requirements.anyBits()),
            CrackProgress.PILLAR_BITS_NEEDED));
        return new Route(routeTitle("chunkbasemod.crack.route.pillars", ready, fraction), fraction, ready, items, details);
    }

    private static Line routeTitle(String key, boolean ready, double fraction) {
        return new Line(Component.translatable(key, ready ? Component.translatable("chunkbasemod.crack.route.ready")
            : Wording.percentText(fraction)), pathColour(ready));
    }

    /** "Found: 2 Desert pyramids, Igloo", the structures recorded under the map's names, or none yet. */
    public static Line found(CrackStatus status) {
        return new Line(status.perKind().isEmpty() ? Component.translatable("chunkbasemod.crack.found.none")
            : Component.translatable("chunkbasemod.crack.found", list(status.perKind())), SeedStatusText.NEUTRAL_COLOUR);
    }

    /**
     * Said when the server visibly hides blocks until the player sees them (AntiPie, ticket 40): the structures are
     * still recognised, and which ones to visit.
     */
    public static Line hiddenBlocks() {
        return new Line(Component.translatable("chunkbasemod.crack.hidden_blocks"), SeedStatusText.NEUTRAL_COLOUR);
    }

    /** What to do next, in its colour. */
    public static Line hint(CrackStatus status) {
        return new Line(Component.translatable("chunkbasemod.crack.hint." + status.hint().name().toLowerCase(Locale.ROOT)),
            status.hint() == CrackStatus.Hint.RESET ? SeedStatusText.REJECTED_COLOUR
                : status.hint() == CrackStatus.Hint.READY ? READY_COLOUR : SeedStatusText.WARNING_COLOUR);
    }

    /** Why the Crack cannot compute now: no method has what it needs, or the world seed is known or being checked. */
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
        Component percent = Wording.percentText(search.fraction());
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

    /** "2 Desert pyramids, Igloo": the map's name of each kind, with how many in its plural name when more than one. */
    private static Component list(Map<StructureObservation.Kind, Integer> perKind) {
        MutableComponent list = Component.empty();
        boolean first = true;
        for (Map.Entry<StructureObservation.Kind, Integer> entry : perKind.entrySet()) {
            if (!first) {
                list.append(", ");
            }
            first = false;
            String id = ObservedFeatures.featureKind(entry.getKey()).id();
            list.append(entry.getValue() == 1 ? Component.translatable("chunkbasemod.feature." + id)
                : Component.translatable("chunkbasemod.crack.found.count", entry.getValue(), Component.translatable("chunkbasemod.layer." + id)));
        }
        return list;
    }

    /** "End pillars: pillar seed 1234", not seen, or misread (the details). */
    private static Component pillarDetails(CrackProgress progress) {
        if (!progress.pillarsSeen()) {
            return Component.translatable("chunkbasemod.crack.details.pillars.none");
        }
        if (progress.pillarSeeds().isEmpty()) {
            return Component.translatable("chunkbasemod.crack.details.pillars.wrong");
        }
        return Component.translatable("chunkbasemod.crack.details.pillars",
            String.join(", ", progress.pillarSeeds().stream().map(String::valueOf).toList()));
    }

    private static String bits(double bits) {
        return String.format(Locale.ROOT, "%.1f", bits);
    }

    private static int pathColour(boolean ready) {
        return ready ? READY_COLOUR : SeedStatusText.NEUTRAL_COLOUR;
    }

    /** The chat message of a key step. */
    public static Component milestone(CrackSession.Milestone milestone, CrackStatus status) {
        String key = "chunkbasemod.crack.milestone." + milestone.name().toLowerCase(Locale.ROOT);
        return switch (milestone) {
            case FIRST_STRUCTURE -> Component.translatable(key, list(status.perKind()));
            case ENOUGH_BITS -> Wording.counted(key, status.progress().observations());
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

    /**
     * What was set aside (ticket 39), for the chat and the Crack panel: "This server's world changed (reset?): the
     * structures recorded before were set aside." or, after "Keep only this world's structures", how many structures
     * of other worlds were.
     */
    public static Component setAside(WorldChange.Outcome outcome) {
        return outcome.reason() == SeedProfiles.SetAsideWorld.Reason.WORLD_CHANGED
            ? Component.translatable("chunkbasemod.world_change.changed")
            : Wording.counted("chunkbasemod.world_change.other_worlds", outcome.structures());
    }

    /** What Undo put back: the structures, and the pins if any. */
    public static Component putBack(WorldChange.Outcome outcome) {
        Component structures = Wording.counted("chunkbasemod.world_change.undone", outcome.structures());
        return outcome.pins() == 0 ? structures : Component.empty().append(structures).append(" ")
            .append(Wording.counted("chunkbasemod.world_change.undone_pins", outcome.pins()));
    }
}
