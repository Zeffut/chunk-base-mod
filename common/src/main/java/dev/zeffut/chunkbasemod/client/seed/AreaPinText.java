package dev.zeffut.chunkbasemod.client.seed;

import dev.zeffut.chunkbasemod.pin.AreaPins;
import dev.zeffut.chunkbasemod.pin.Pins;
import dev.zeffut.chunkbasemod.pin.WaypointExport;
import dev.zeffut.chunkbasemod.world.BlockArea;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.network.chat.Component;

/**
 * The player's texts of "Pin an area" (ticket 37), the same on the Seed Map and in the {@code pins area} command: the
 * names of the Pins and of their group, what a survey found, and what pinning did.
 */
public final class AreaPinText {

    /** Kinds named one by one in a group's name; more are "Structures". */
    private static final int NAMED_KINDS = 3;

    /** Pins named after their Feature Kind ("Ancient city"), their group "Ancient city ×12", in the game's language. */
    public static final AreaPins.Naming NAMING = new AreaPins.Naming() {
        @Override
        public String pin(FeatureKind kind) {
            return kindName(kind).getString();
        }

        @Override
        public String group(Set<FeatureKind> kinds, int count) {
            return Component.translatable("chunkbasemod.area.group", groupKinds(kinds), count).getString();
        }
    };

    private AreaPinText() {
    }

    /**
     * Where new Pins went (ticket 34, review item F21): "sent to JourneyMap, Xaero's Minimap", or why they went to no
     * Map Mod (none installed, export turned off, not ready yet).
     */
    public static Component export(WaypointExport.Report report) {
        if (!report.sentTo().isEmpty()) {
            return Wording.counted("chunkbasemod.export.sent", report.sentTo().size(), String.join(", ", report.sentTo()));
        }
        return Component.translatable("chunkbasemod.export.none." + report.notSent().orElse(WaypointExport.NotSent.NOT_READY).name()
            .toLowerCase(Locale.ROOT));
    }

    /** "Ancient city". */
    public static Component kindName(FeatureKind kind) {
        return Component.translatable("chunkbasemod.feature." + kind.id());
    }

    /** "Ancient city", "Village, Pillager outpost", or "Structures" past three kinds. */
    private static Component groupKinds(Set<FeatureKind> kinds) {
        if (kinds.isEmpty() || kinds.size() > NAMED_KINDS) {
            return Component.translatable("chunkbasemod.area.structures");
        }
        List<String> names = kinds.stream().sorted().map(kind -> kindName(kind).getString()).toList();
        return Component.literal(String.join(", ", names));
    }

    /**
     * "12 Ancient cities", "1 Ancient city", "20 structures" (several kinds): {@code count} Features of {@code kinds},
     * the count first.
     */
    public static Component counted(Set<FeatureKind> kinds, long count) {
        if (kinds.size() == 1) {
            FeatureKind kind = kinds.iterator().next();
            return Component.translatable("chunkbasemod.area.count", count,
                Component.translatable((count == 1 ? "chunkbasemod.feature." : "chunkbasemod.layer.") + kind.id()));
        }
        return Wording.counted("chunkbasemod.area.count.structures", count);
    }

    /** "X -2500 Z -2500 to X 2500 Z 2500". */
    public static Component area(BlockArea area) {
        return Component.translatable("chunkbasemod.area.corners", area.minX(), area.minZ(), area.maxX(), area.maxZ());
    }

    /** "Area too large: 10 000 blocks per side at most." */
    public static Component tooLarge() {
        return Component.translatable("chunkbasemod.area.too_large", AreaPins.MAX_SIDE);
    }

    /**
     * What pinning did: "Pinned 12 Ancient cities as “Ancient city ×12” (3 already had a pin)", nothing past the limit,
     * or nothing new; {@code export} (where the Pins went) is added after a creation.
     */
    public static Component result(Set<FeatureKind> kinds, Pins.GroupResult result, Component export) {
        return switch (result) {
            case Pins.GroupResult.Created created -> {
                Component made = Component.translatable("chunkbasemod.area.pinned", counted(kinds, created.pins().size()), created.group().name());
                if (created.alreadyPinned() > 0) {
                    made = Component.translatable("chunkbasemod.area.pinned.skipped", made,
                        Wording.counted("chunkbasemod.area.already_pinned", created.alreadyPinned()));
                }
                yield Component.translatable("chunkbasemod.toast.with_export", made, export);
            }
            case Pins.GroupResult.TooMany tooMany -> Component.translatable("chunkbasemod.area.too_many", counted(kinds, tooMany.count()),
                tooMany.limit());
            case Pins.GroupResult.NothingNew nothing -> nothing.found() == 0
                ? none(kinds)
                : Wording.counted("chunkbasemod.area.all_pinned", nothing.found(), counted(kinds, nothing.found()));
        };
    }

    /** "No ancient city in this area.", "None of the checked structures in this area." */
    private static Component none(Set<FeatureKind> kinds) {
        return kinds.size() == 1 ? Component.translatable("chunkbasemod.area.none.kind", kindName(kinds.iterator().next()))
            : Component.translatable("chunkbasemod.area.none.kinds");
    }
}
