package dev.zeffut.chunkbasemod.seed;

import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.map.ObservedFeatures;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.Pins;
import dev.zeffut.chunkbasemod.seed.SeedProfiles.SetAsideWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles.StoredSeed;
import dev.zeffut.chunkbasemod.seed.SeedProfiles.WorldFingerprint;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import net.minecraft.world.level.biome.BiomeManager;

/**
 * A server whose world changed (ticket 39: reset, new map): the World Fingerprint of one multiplayer session, and the
 * Set-Aside Worlds of its Seed Profile (ADR-0003, amendment of ticket 39).
 *
 * <p>The World Fingerprint is the Hashed Seed the server sends, while it is reliable ({@link WorldFingerprint}): never
 * found spoofed, and not a new one at every connection. Once per session, as soon as Seed Resolution has verified the
 * remembered seed against the Hashed Seed ({@link #check()}): if the server sends a Hashed Seed it never sent before,
 * its fingerprint is reliable, <em>and</em> the remembered World Seed is rejected because it does not match that Hashed
 * Seed, the world changed. Everything the profile held of the former world is then set aside together, kept in the
 * profile, never deleted: the Crack's Observations and pillars not made in the new world (those of an unknown world
 * included), the Observed Features likewise, the Pins (their Waypoints deleted from the Map Mods) and the remembered
 * seed. The Crack starts over on the new world alone. A new Hashed Seed without that proof only adds to the Hashed
 * Seeds seen: from {@value WorldFingerprint#UNSTABLE_AFTER} of them, or once Seed Resolution finds the Hashed Seed
 * spoofed, the fingerprint is unreliable and nothing is ever set aside on its account (the Crack then counts every
 * Observation).
 *
 * <p>{@link #keepOnlyThisWorld()} sets aside the Crack's Observations and the Observed Features of every other world
 * (the way out of a failed Crack mixing worlds); {@link #undo()} puts back the latest Set-Aside World. Undoing a world
 * change also marks the fingerprint unreliable: the player says it is the same world.
 *
 * <p>Used on one thread (the client thread in game).
 */
public final class WorldChange {

    /** Hashed Seeds kept in the profile, the latest ones. */
    private static final int HASHED_SEEDS_KEPT = 8;

    private final PlayedWorld world;
    private final SeedProfiles profiles;
    private final SeedResolution resolution;
    private final CrackSession crack;
    private final ObservedFeatures observed;
    private final Pins pins;
    private boolean checked;
    /** Seed Resolution found the Hashed Seed spoofed in this session (the profile then says so). */
    private boolean spoofSeen;
    private Optional<Outcome> notice = Optional.empty();

    /**
     * What was set aside, or put back.
     *
     * @param structures       Crack Observations (the pillars count as one)
     * @param observedFeatures Observed Features
     * @param pins             Pins
     * @param seed             whether the remembered World Seed was part of it
     */
    public record Outcome(SetAsideWorld.Reason reason, int structures, int observedFeatures, int pins, boolean seed) {

        static Outcome of(SetAsideWorld world) {
            return new Outcome(world.reason(), world.crack().observations().size() + (world.crack().pillars().isPresent() ? 1 : 0),
                world.observed().size(), world.pins().size(), world.seed().isPresent());
        }
    }

    private WorldChange(PlayedWorld world, SeedProfiles profiles, SeedResolution resolution, CrackSession crack,
                        ObservedFeatures observed, Pins pins) {
        this.world = world;
        this.profiles = profiles;
        this.resolution = resolution;
        this.crack = crack;
        this.observed = observed;
        this.pins = pins;
    }

    /** The World Fingerprint of a multiplayer session of {@code resolution}'s world, over its Crack, Features and Pins. */
    public static WorldChange open(SeedProfiles profiles, SeedResolution resolution, CrackSession crack, ObservedFeatures observed,
                                   Pins pins) {
        return new WorldChange(resolution.world(), profiles, resolution, crack, observed, pins);
    }

    /**
     * Called at every tick of the session: once Seed Resolution has settled with a Hashed Seed, decides once whether
     * the world changed, and sets the former one aside if so (returned, also kept as {@link #notice()}); and marks the
     * fingerprint unreliable whenever Seed Resolution finds the Hashed Seed spoofed.
     */
    public Optional<Outcome> check() {
        SeedStatus status = resolution.status();
        if (!spoofSeen && status.reason().equals(Optional.of(SeedStatus.Reason.HASHED_SEED_SPOOFED))) {
            spoofSeen = true;
            WorldFingerprint fingerprint = profiles.fingerprint(world);
            if (!fingerprint.unreliable()) {
                saveFingerprint(new WorldFingerprint(fingerprint.hashedSeeds(), true));
            }
        }
        OptionalLong hashedSeed = crack.currentFingerprint();
        if (checked || hashedSeed.isEmpty() || !resolution.settled()) {
            return Optional.empty();
        }
        checked = true;
        long current = hashedSeed.getAsLong();
        WorldFingerprint fingerprint = profiles.fingerprint(world);
        Optional<StoredSeed> stored = profiles.seed(world);
        List<Long> seen = new ArrayList<>(fingerprint.hashedSeeds());
        if (seen.isEmpty()) {
            // A profile from before ticket 39: its confirmed seed matched the Hashed Seed of its world.
            stored.filter(seed -> seed.state() == SeedState.CONFIRMED).ifPresent(seed -> seen.add(BiomeManager.obfuscateSeed(seed.worldSeed())));
        }
        Optional<Outcome> outcome = Optional.empty();
        if (seen.contains(current)) {
            seen.remove(Long.valueOf(current));
        } else if (!seen.isEmpty() && new WorldFingerprint(seen, fingerprint.unreliable()).reliable() && rejectedByHashedSeed(stored, status)) {
            outcome = Optional.of(setAsideFormerWorld(OptionalLong.of(seen.getLast()), stored, current));
            seen.clear();
        }
        seen.add(current);
        while (seen.size() > HASHED_SEEDS_KEPT) {
            seen.removeFirst();
        }
        saveFingerprint(new WorldFingerprint(seen, fingerprint.unreliable()));
        outcome.ifPresent(set -> notice = Optional.of(set));
        return outcome;
    }

    /** The remembered seed is the one verified, and was rejected because it does not match the Hashed Seed. */
    private static boolean rejectedByHashedSeed(Optional<StoredSeed> stored, SeedStatus status) {
        return stored.isPresent() && status.state() == SeedState.REJECTED
            && status.reason().equals(Optional.of(SeedStatus.Reason.HASHED_SEED_MISMATCH))
            && status.worldSeed().equals(OptionalLong.of(stored.get().worldSeed()));
    }

    private Outcome setAsideFormerWorld(OptionalLong formerFingerprint, Optional<StoredSeed> stored, long current) {
        SeedProfiles.StoredCrack structures = crack.setAside(OptionalLong.of(current));
        ObservedFeatures.SetAside features = observed.setAside(OptionalLong.of(current));
        List<Pin> setAsidePins = pins.setAsideAll();
        SetAsideWorld former = new SetAsideWorld(SetAsideWorld.Reason.WORLD_CHANGED, formerFingerprint, stored, structures,
            features.marks(), features.fingerprints(), setAsidePins);
        profiles.addSetAside(world, former);
        resolution.forget();
        return Outcome.of(former);
    }

    /**
     * Sets aside the Crack's Observations and the Observed Features not made in the current world (the Hashed Seed
     * of this session), and trusts the current fingerprint again; none if there is no Hashed Seed or nothing of
     * another world.
     */
    public Optional<Outcome> keepOnlyThisWorld() {
        OptionalLong current = crack.currentFingerprint();
        if (current.isEmpty()) {
            return Optional.empty();
        }
        SeedProfiles.StoredCrack structures = crack.setAside(current);
        ObservedFeatures.SetAside features = observed.setAside(current);
        SetAsideWorld others = new SetAsideWorld(SetAsideWorld.Reason.OTHER_WORLDS, OptionalLong.empty(), Optional.empty(), structures,
            features.marks(), features.fingerprints(), List.of());
        if (others.isEmpty()) {
            return Optional.empty();
        }
        profiles.addSetAside(world, others);
        saveFingerprint(new WorldFingerprint(List.of(current.getAsLong()), profiles.fingerprint(world).unreliable()));
        notice = Optional.of(Outcome.of(others));
        return notice;
    }

    /**
     * Puts back the latest Set-Aside World: its Observations and Observed Features (with their fingerprints), its Pins
     * (exported again), its seed if none is remembered since. After a world change, the fingerprint is marked
     * unreliable. None if there is nothing to put back.
     */
    public Optional<Outcome> undo() {
        Optional<SetAsideWorld> last = profiles.takeLastSetAside(world);
        if (last.isEmpty()) {
            return Optional.empty();
        }
        SetAsideWorld back = last.get();
        crack.restore(back.crack());
        observed.restore(back.observed(), back.observedFingerprints());
        if (!back.pins().isEmpty()) {
            pins.restoreAll(back.pins());
        }
        back.seed().filter(seed -> profiles.seed(world).isEmpty()).ifPresent(seed -> {
            profiles.saveSeed(world, seed);
            if (resolution.status().state() != SeedState.CONFIRMED) {
                resolution.propose(seed.source(), List.of(seed.worldSeed()));
            }
        });
        if (back.reason() == SetAsideWorld.Reason.WORLD_CHANGED) {
            saveFingerprint(new WorldFingerprint(profiles.fingerprint(world).hashedSeeds(), true));
        }
        notice = Optional.empty();
        return Optional.of(Outcome.of(back));
    }

    /** What was set aside in this session, until it is put back. */
    public Optional<Outcome> notice() {
        return notice;
    }

    /** Whether a Set-Aside World can be put back. */
    public boolean canUndo() {
        return !profiles.setAside(world).isEmpty();
    }

    private void saveFingerprint(WorldFingerprint fingerprint) {
        profiles.saveFingerprint(world, fingerprint);
        crack.fingerprintsReliable(fingerprint.reliable());
    }
}
