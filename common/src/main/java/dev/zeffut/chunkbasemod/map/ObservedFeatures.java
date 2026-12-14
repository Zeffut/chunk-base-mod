package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.SeedProfiles.FeatureMark;
import dev.zeffut.chunkbasemod.world.Feature;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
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
 *
 * <p>Each Observation keeps the World Fingerprint it was made in, if one is given (ticket 39), so that the Features of
 * a former world can be set aside ({@link #setAside}) and put back ({@link #restore}).
 */
public final class ObservedFeatures {

    private final PlayedWorld world;
    private final SeedProfiles profiles;
    private final Executor saver;
    private final Set<FeatureMark> marks;
    private final Map<FeatureMark, Long> fingerprints;
    private boolean savePending;

    private ObservedFeatures(PlayedWorld world, SeedProfiles profiles, Executor saver, List<FeatureMark> marks,
                             Map<FeatureMark, Long> fingerprints) {
        this.world = world;
        this.profiles = profiles;
        this.saver = saver;
        this.marks = new LinkedHashSet<>(marks);
        this.fingerprints = new HashMap<>(fingerprints);
    }

    /** The Observed Features remembered for {@code world}; new ones are written by {@code saver}. */
    public static ObservedFeatures open(PlayedWorld world, SeedProfiles profiles, Executor saver) {
        return new ObservedFeatures(world, profiles, saver, profiles.observed(world), profiles.observedFingerprints(world));
    }

    /** Every Observed Feature, in the order they were seen. */
    public synchronized List<FeatureMark> all() {
        return List.copyOf(marks);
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
        return observe(observation, OptionalLong.empty());
    }

    /** As {@link #observe(StructureObservation)}, the Feature seen in the world of {@code fingerprint} (if known). */
    public boolean observe(StructureObservation observation, OptionalLong fingerprint) {
        FeatureKind kind = featureKind(observation.kind());
        FeatureMark mark = new FeatureMark(kind.dimension(), kind.id(), observation.chunkX(), observation.chunkZ());
        synchronized (this) {
            if (!marks.add(mark)) {
                return false;
            }
            fingerprint.ifPresent(f -> fingerprints.put(mark, f));
        }
        queueSave();
        return true;
    }

    /**
     * Takes out the Observed Features not seen in the world {@code keep} (all of them if empty), here and in the Seed
     * Profile; returns them and the fingerprints of those that had one, for a Set-Aside World.
     */
    public SetAside setAside(OptionalLong keep) {
        List<FeatureMark> taken = new ArrayList<>();
        Map<FeatureMark, Long> takenFingerprints = new HashMap<>();
        synchronized (this) {
            for (FeatureMark mark : marks) {
                Long fingerprint = fingerprints.get(mark);
                if (keep.isEmpty() || fingerprint == null || fingerprint != keep.getAsLong()) {
                    taken.add(mark);
                    if (fingerprint != null) {
                        takenFingerprints.put(mark, fingerprint);
                    }
                }
            }
            taken.forEach(mark -> {
                marks.remove(mark);
                fingerprints.remove(mark);
            });
        }
        if (!taken.isEmpty()) {
            queueSave();
        }
        return new SetAside(taken, takenFingerprints);
    }

    /** Puts back Observed Features set aside (the Undo), with their fingerprints; those seen again since stay as they are. */
    public void restore(List<FeatureMark> setAside, Map<FeatureMark, Long> setAsideFingerprints) {
        synchronized (this) {
            for (FeatureMark mark : setAside) {
                if (marks.add(mark) && setAsideFingerprints.containsKey(mark)) {
                    fingerprints.put(mark, setAsideFingerprints.get(mark));
                }
            }
        }
        queueSave();
    }

    /** Observed Features taken out by {@link #setAside}, with the fingerprints of those that had one. */
    public record SetAside(List<FeatureMark> marks, Map<FeatureMark, Long> fingerprints) {
        public SetAside {
            marks = List.copyOf(marks);
            fingerprints = Map.copyOf(fingerprints);
        }
    }

    /** Queues a save unless one is queued already, which will write the latest Observations too. */
    private void queueSave() {
        synchronized (this) {
            if (savePending) {
                return;
            }
            savePending = true;
        }
        saver.execute(this::save);
    }

    private void save() {
        List<FeatureMark> snapshot;
        Map<FeatureMark, Long> fingerprintsSnapshot;
        synchronized (this) {
            savePending = false;
            snapshot = List.copyOf(marks);
            fingerprintsSnapshot = Map.copyOf(fingerprints);
        }
        profiles.saveObserved(world, snapshot, fingerprintsSnapshot);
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
