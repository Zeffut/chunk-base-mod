package dev.zeffut.chunkbasemod.pin;

import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.world.BlockArea;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * Pins in bulk (ticket 37): every checked Feature of some Feature Kinds in a {@link BlockArea}, the same as the Seed
 * Map's icons, pinned as one {@link Pin.Group}, from the map ("Pin an area") or a command
 * ({@code /chunkbasemod pins area}). The survey runs in the background; pinning is one {@link Pins#createGroup}: a place
 * already pinned is left out, and nothing is made past {@link #LIMIT}.
 */
public final class AreaPins {

    /** Most Pins one area makes: past it, nothing is made and the player is told to draw a smaller area. */
    public static final int LIMIT = 256;
    /** Longest side of an area, in blocks: a larger one is refused (it would take long, and hold far more than the limit). */
    public static final int MAX_SIDE = 10_000;

    private AreaPins() {
    }

    /** How the Pins and their group are named (the player's language in game). */
    public interface Naming {
        /** The name of a Pin on a Feature of {@code kind}. */
        String pin(FeatureKind kind);

        /** The name of a group of {@code count} Pins on Features of {@code kinds}. */
        String group(Set<FeatureKind> kinds, int count);
    }

    /**
     * What an area holds.
     *
     * @param features the checked Features of {@code kinds} whose block is in {@code area}, by kind, then Z, then X
     */
    public record Survey(ResourceKey<Level> dimension, Set<FeatureKind> kinds, BlockArea area, List<Feature> features) {
        public Survey {
            kinds = kinds.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(kinds));
            features = List.copyOf(features);
        }

        /** How many Features of each kind, in the order of the kinds (only the kinds found). */
        public Map<FeatureKind, Integer> counts() {
            Map<FeatureKind, Integer> counts = new EnumMap<>(FeatureKind.class);
            features.forEach(feature -> counts.merge(feature.kind(), 1, Integer::sum));
            return counts;
        }

        /** How many of the Features have a Pin at their place already. */
        public int alreadyPinned(Pins pins) {
            return (int) features.stream().filter(f -> pins.isPinned(dimension, f.blockX(), f.blockZ())).count();
        }
    }

    /**
     * Surveys {@code area} of {@code map}'s dimension for the checked Features of {@code kinds}, in the background;
     * cancelling the future stops it.
     *
     * @throws IllegalArgumentException if a side of the area is longer than {@link #MAX_SIDE}
     */
    public static CompletableFuture<Survey> survey(SeedMap map, Set<FeatureKind> kinds, BlockArea area) {
        if (!area.sideAtMost(MAX_SIDE)) {
            throw new IllegalArgumentException("area larger than " + MAX_SIDE + " blocks: " + area);
        }
        Set<FeatureKind> wanted = kinds.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(kinds));
        CompletableFuture<List<Feature>> features = map.featuresIn(wanted, area);
        CompletableFuture<Survey> survey = features.thenApply(found -> new Survey(map.dimension(), wanted, area, found));
        // Cancelling the survey cancels the search under it.
        survey.whenComplete((done, error) -> {
            if (survey.isCancelled()) {
                features.cancel(false);
            }
        });
        return survey;
    }

    /** Pins the Features of {@code survey} as one group, at most {@link #LIMIT}. */
    public static Pins.GroupResult pin(Pins pins, Survey survey, Naming naming) {
        return pin(pins, survey, naming, LIMIT);
    }

    /** Pins the Features of {@code survey} as one group, at most {@code limit}. */
    public static Pins.GroupResult pin(Pins pins, Survey survey, Naming naming, int limit) {
        List<Pins.Draft> drafts = new ArrayList<>(survey.features().size());
        for (Feature feature : survey.features()) {
            drafts.add(new Pins.Draft(naming.pin(feature.kind()), survey.dimension(), feature.blockX(), Pin.DEFAULT_Y, feature.blockZ(),
                Optional.of(new Pin.FeatureRef(feature.kind().id(), feature.blockX(), feature.blockZ()))));
        }
        Set<FeatureKind> kinds = survey.counts().keySet();
        return pins.createGroup(drafts, count -> naming.group(kinds.isEmpty() ? survey.kinds() : kinds, count), limit);
    }
}
