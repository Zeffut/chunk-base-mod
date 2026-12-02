package dev.zeffut.seedatlas.map;

import dev.zeffut.seedatlas.seed.PlayedWorld;
import dev.zeffut.seedatlas.seed.SeedProfiles;
import dev.zeffut.seedatlas.seed.SeedProfiles.CompletedMark;
import dev.zeffut.seedatlas.world.Feature;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The Features the player marked Completed in one played world (its Seed Profile): mark, unmark, ask. A Feature is
 * known by its dimension, its Feature Kind and its start chunk, so the mark holds for the estimated Feature and for the
 * checked one alike (they share the start chunk, not the block shown). Each change is saved to the Seed Profile at once
 * (format 4, see {@link SeedProfiles}).
 */
public final class CompletedFeatures {

    private final PlayedWorld world;
    private final SeedProfiles profiles;
    private final Set<CompletedMark> marks;

    private CompletedFeatures(PlayedWorld world, SeedProfiles profiles, List<CompletedMark> marks) {
        this.world = world;
        this.profiles = profiles;
        this.marks = new LinkedHashSet<>(marks);
    }

    /** The Completed Features remembered for {@code world}. */
    public static CompletedFeatures open(PlayedWorld world, SeedProfiles profiles) {
        return new CompletedFeatures(world, profiles, profiles.completed(world));
    }

    /** True if the player marked {@code feature} Completed. */
    public synchronized boolean isCompleted(Feature feature) {
        return marks.contains(CompletedMark.of(feature));
    }

    /** Marks {@code feature} Completed, or unmarks it; saved at once. */
    public synchronized void setCompleted(Feature feature, boolean completed) {
        CompletedMark mark = CompletedMark.of(feature);
        boolean changed = completed ? marks.add(mark) : marks.remove(mark);
        if (changed) {
            profiles.saveCompleted(world, List.copyOf(marks));
        }
    }
}
