package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.SeedProfiles.FeatureMark;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * The Features the player saw in game in one played world (its Seed Profile): a Feature is Predicted until a structure
 * recognised in the chunks the client received names it, then Observed. Like a Completed Feature, it is known by its
 * dimension, its Feature Kind and its start chunk, the chunk the structure finders report: so an Observation made
 * before the World Seed was known marks its Feature as soon as the Seed Map predicts it, estimated or checked.
 *
 * <p>{@link #observe} is called from the structure finder thread, the rest from any thread. Observations are saved to
 * the Seed Profile (format 5, see {@link SeedProfiles}) on the given executor, one write for all the Observations made
 * before it runs, never on the caller's thread.
 */
public final class ObservedFeatures {

    private final PlayedWorld world;
    private final SeedProfiles profiles;
    private final Executor saver;
    private final Set<FeatureMark> marks;
    private boolean savePending;

    private ObservedFeatures(PlayedWorld world, SeedProfiles profiles, Executor saver, List<FeatureMark> marks) {
        this.world = world;
        this.profiles = profiles;
        this.saver = saver;
        this.marks = new LinkedHashSet<>(marks);
    }

    /** The Observed Features remembered for {@code world}; new ones are written by {@code saver}. */
    public static ObservedFeatures open(PlayedWorld world, SeedProfiles profiles, Executor saver) {
        return new ObservedFeatures(world, profiles, saver, profiles.observed(world));
    }

    /** True if the player saw {@code feature} in game. */
    public synchronized boolean isObserved(Feature feature) {
        return marks.contains(FeatureMark.of(feature));
    }

    /**
     * Records that the structure {@code observation} names was seen; true if it was not yet. A new Observation queues
     * a save unless one is queued already, which will write it too.
     */
    public boolean observe(StructureObservation observation) {
        FeatureKind kind = featureKind(observation.kind());
        FeatureMark mark = new FeatureMark(kind.dimension(), kind.id(), observation.chunkX(), observation.chunkZ());
        synchronized (this) {
            if (!marks.add(mark)) {
                return false;
            }
            if (savePending) {
                return true;
            }
            savePending = true;
        }
        saver.execute(this::save);
        return true;
    }

    private void save() {
        List<FeatureMark> snapshot;
        synchronized (this) {
            savePending = false;
            snapshot = List.copyOf(marks);
        }
        profiles.saveObserved(world, snapshot);
    }

    /** The Seed Map's Feature Kind of a structure the finders recognise: its name too, on the map and in the cracker. */
    public static FeatureKind featureKind(StructureObservation.Kind kind) {
        return switch (kind) {
            case DESERT_PYRAMID -> FeatureKind.DESERT_PYRAMID;
            case JUNGLE_PYRAMID -> FeatureKind.JUNGLE_TEMPLE;
            case SWAMP_HUT -> FeatureKind.SWAMP_HUT;
            case IGLOO -> FeatureKind.IGLOO;
            case SHIPWRECK -> FeatureKind.SHIPWRECK;
            case BURIED_TREASURE -> FeatureKind.BURIED_TREASURE;
            case OCEAN_MONUMENT -> FeatureKind.OCEAN_MONUMENT;
            case TRIAL_CHAMBERS -> FeatureKind.TRIAL_CHAMBERS;
            case END_CITY -> FeatureKind.END_CITY;
        };
    }
}
