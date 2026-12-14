package dev.zeffut.chunkbasemod.pin;

import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.SeedProfiles.StoredPin;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The Pins of one played world (its Seed Profile, ADR-0004: the source of truth): create, edit (name and colour),
 * delete, restore a deleted one (the undo of the Seed Map, ticket 34), list, and tell where a Pin was exported. Each
 * change is saved to the Seed Profile at once (format 3, see {@link SeedProfiles}), propagated to the Map Mods by the
 * {@link WaypointExport} (whose Waypoint handles are saved with the Pin, so they outlive a restart), then told to the
 * listeners. A Map Mod failing never stops the change.
 *
 * <p>Pins made together ("Pin an area", ticket 37) form a {@link Pin.Group}: {@link #createGroup} makes them at once
 * (never twice at the same place, nothing past a limit), {@link #deleteGroup} deletes them at once and
 * {@link #restoreAll} puts them back.
 *
 * <p>A Pin follows its Waypoint deleted by the player inside a Map Mod ({@link #followDeletions}, ticket 38), on the
 * Map Mod's clear sign only.
 */
public final class Pins {

    private final PlayedWorld world;
    private final SeedProfiles profiles;
    private final WaypointExport export;
    private final List<StoredPin> pins;
    private final List<Consumer<PinChange>> listeners = new CopyOnWriteArrayList<>();
    /** Where each Pin deleted this session was in the list, by id: a restored Pin goes back there. */
    private final Map<String, Integer> formerPlaces = new HashMap<>();

    private Pins(PlayedWorld world, SeedProfiles profiles, WaypointExport export, List<StoredPin> pins) {
        this.world = world;
        this.profiles = profiles;
        this.export = export;
        this.pins = new ArrayList<>(pins);
    }

    /** The Pins remembered for {@code world}, exported through {@code export}. */
    public static Pins open(PlayedWorld world, SeedProfiles profiles, WaypointExport export) {
        return new Pins(world, profiles, export, profiles.pins(world));
    }

    /** The world these Pins belong to. */
    public PlayedWorld world() {
        return world;
    }

    /** Every Pin, in the order they were made. */
    public synchronized List<Pin> all() {
        return pins.stream().map(StoredPin::pin).toList();
    }

    /** The Pins of {@code dimension}, in the order they were made. */
    public synchronized List<Pin> in(ResourceKey<Level> dimension) {
        return pins.stream().map(StoredPin::pin).filter(pin -> pin.dimension().equals(dimension)).toList();
    }

    /** The Pin {@code id}, if it exists. */
    public synchronized Optional<Pin> get(String id) {
        return find(id).map(StoredPin::pin);
    }

    /** Makes a Pin, with the colour {@link #suggestedColour}. */
    public synchronized Pin create(String name, ResourceKey<Level> dimension, int x, int y, int z, Optional<Pin.FeatureRef> feature) {
        return create(name, suggestedColour(), dimension, x, y, z, feature);
    }

    /** Makes a Pin of {@code colour} (RGB). */
    public synchronized Pin create(String name, int colour, ResourceKey<Level> dimension, int x, int y, int z, Optional<Pin.FeatureRef> feature) {
        Pin pin = new Pin(UUID.randomUUID().toString(), name, colour, dimension, x, y, z, feature);
        pins.add(new StoredPin(pin, export.created(world, pin)));
        save();
        tell(new PinChange.Created(pin));
        return pin;
    }

    /** A Pin to make in a group: its name, place and Feature. */
    public record Draft(String name, ResourceKey<Level> dimension, int x, int y, int z, Optional<Pin.FeatureRef> feature) {
    }

    /** What {@link #createGroup} did. */
    public sealed interface GroupResult {
        /**
         * The group made, its Pins in the order of the drafts.
         *
         * @param alreadyPinned drafts left out because a Pin was already at their place
         */
        record Created(Pin.Group group, List<Pin> pins, int alreadyPinned) implements GroupResult {
        }

        /** Nothing made: {@code count} Pins to make, more than {@code limit}. */
        record TooMany(int count, int limit) implements GroupResult {
        }

        /** Nothing made: of {@code found} drafts, {@code alreadyPinned} were at the place of a Pin (all of them, or none found). */
        record NothingNew(int found, int alreadyPinned) implements GroupResult {
        }
    }

    /** True if a Pin of {@code dimension} is at block ({@code x}, {@code z}), whatever its height. */
    public synchronized boolean isPinned(ResourceKey<Level> dimension, int x, int z) {
        return pins.stream().map(StoredPin::pin).anyMatch(pin -> pin.dimension().equals(dimension) && pin.x() == x && pin.z() == z);
    }

    /**
     * Makes a Pin Group of the {@code drafts} whose place has no Pin yet (and only one per place), all of the colour
     * {@link #suggestedColour}, named {@code groupName} of how many there are; nothing if there are none, or more than
     * {@code limit}. Saved once, then each Pin is exported and told to the listeners as a creation.
     */
    public synchronized GroupResult createGroup(List<Draft> drafts, IntFunction<String> groupName, int limit) {
        Set<String> places = new HashSet<>();
        pins.forEach(stored -> places.add(place(stored.pin().dimension(), stored.pin().x(), stored.pin().z())));
        List<Draft> fresh = new ArrayList<>();
        for (Draft draft : drafts) {
            if (places.add(place(draft.dimension(), draft.x(), draft.z()))) {
                fresh.add(draft);
            }
        }
        int alreadyPinned = drafts.size() - fresh.size();
        if (fresh.isEmpty()) {
            return new GroupResult.NothingNew(drafts.size(), alreadyPinned);
        }
        if (fresh.size() > limit) {
            return new GroupResult.TooMany(fresh.size(), limit);
        }
        Pin.Group group = new Pin.Group(UUID.randomUUID().toString(), groupName.apply(fresh.size()));
        int colour = suggestedColour();
        List<Pin> made = new ArrayList<>();
        for (Draft draft : fresh) {
            Pin pin = new Pin(UUID.randomUUID().toString(), draft.name(), colour, draft.dimension(), draft.x(), draft.y(), draft.z(),
                draft.feature(), Optional.of(group));
            pins.add(new StoredPin(pin, export.created(world, pin)));
            made.add(pin);
        }
        save();
        made.forEach(pin -> tell(new PinChange.Created(pin)));
        return new GroupResult.Created(group, List.copyOf(made), alreadyPinned);
    }

    private static String place(ResourceKey<Level> dimension, int x, int z) {
        return dimension.identifier() + " " + x + " " + z;
    }

    /** The Pin Groups that still have Pins, in the order they were made. */
    public synchronized List<Pin.Group> groups() {
        Map<String, Pin.Group> groups = new LinkedHashMap<>();
        pins.forEach(stored -> stored.pin().group().ifPresent(group -> groups.putIfAbsent(group.id(), group)));
        return List.copyOf(groups.values());
    }

    /** The Pins of the group {@code groupId}, in the order they were made. */
    public synchronized List<Pin> inGroup(String groupId) {
        return pins.stream().map(StoredPin::pin).filter(pin -> pin.group().map(group -> group.id().equals(groupId)).orElse(false)).toList();
    }

    /**
     * Deletes every Pin of the group {@code groupId} and their Waypoints, saved once; returns them (for
     * {@link #restoreAll}), none if the group has no Pin.
     */
    public synchronized List<Pin> deleteGroup(String groupId) {
        return deleteAll(pins.stream().filter(stored -> stored.pin().group().map(group -> group.id().equals(groupId)).orElse(false)).toList());
    }

    /**
     * Deletes the Pins whose Waypoint the player deleted inside the Map Mod {@code exporterId} (ticket 38: the Pin
     * follows its Waypoint), each with its Waypoints in the other Map Mods, saved once; returns them (for
     * {@link #restoreAll}, the Undo), none if there are none. Only on the adapter's clear sign of a deletion, while it is
     * usable and receives Pins ({@link WaypointExport}): in doubt, the Pins stay. A Pin deleted in Chunk Base Mod has no
     * Waypoint left to follow, so deleting never loops.
     */
    public synchronized List<Pin> followDeletions(String exporterId) {
        return deleteAll(export.deletedByPlayer(world, List.copyOf(pins), exporterId));
    }

    /**
     * Sets aside every Pin, with the world they belong to (ticket 39: the server's world changed): their Waypoints are
     * deleted from the Map Mods, the Pins removed, saved once; returns them (for {@link #restoreAll}, the Undo).
     */
    public synchronized List<Pin> setAsideAll() {
        return deleteAll(List.copyOf(pins));
    }

    /** Deletes {@code deleted} (Pins of the list) and their Waypoints, saved once, told one by one; returns them. */
    private List<Pin> deleteAll(List<StoredPin> deleted) {
        if (deleted.isEmpty()) {
            return List.of();
        }
        for (StoredPin stored : deleted) {
            formerPlaces.put(stored.pin().id(), pins.indexOf(stored));
        }
        pins.removeAll(deleted);
        save();
        for (StoredPin stored : deleted) {
            export.deleted(world, stored.pin(), stored.waypoints());
            tell(new PinChange.Deleted(stored.pin()));
        }
        return deleted.stream().map(StoredPin::pin).toList();
    }

    /**
     * Puts back {@code deleted} (a group, or Pins that followed their Waypoints deleted in a Map Mod, a moment ago), as
     * {@link #restore} does each; returns how many came back.
     */
    public synchronized int restoreAll(List<Pin> deleted) {
        List<Pin> restored = deleted.stream().filter(this::putBack).toList();
        if (!restored.isEmpty()) {
            save();
            restored.forEach(pin -> tell(new PinChange.Created(pin)));
        }
        return restored.size();
    }

    /** Renames the Pin {@code id}, keeping its colour; none if it does not exist. */
    public synchronized Optional<Pin> rename(String id, String name) {
        return find(id).flatMap(stored -> edit(id, name, stored.pin().colour()));
    }

    /**
     * Gives the Pin {@code id} a new name and colour (its Waypoints follow, where the Map Mod can show a colour); none
     * if it does not exist.
     */
    public synchronized Optional<Pin> edit(String id, String name, int colour) {
        Optional<StoredPin> stored = find(id);
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        Pin edited = stored.get().pin().edited(name, colour);
        pins.set(pins.indexOf(stored.get()), new StoredPin(edited, export.renamed(world, edited, stored.get().waypoints())));
        save();
        tell(new PinChange.Edited(stored.get().pin(), edited));
        return Optional.of(edited);
    }

    /** Deletes the Pin {@code id}; false if it does not exist. */
    public synchronized boolean delete(String id) {
        Optional<StoredPin> stored = find(id);
        if (stored.isEmpty()) {
            return false;
        }
        formerPlaces.put(id, pins.indexOf(stored.get()));
        pins.remove(stored.get());
        save();
        export.deleted(world, stored.get().pin(), stored.get().waypoints());
        tell(new PinChange.Deleted(stored.get().pin()));
        return true;
    }

    /**
     * Puts back {@code pin}, deleted a moment ago (the Undo of the Seed Map): the same Pin (id, name, colour, place),
     * where it was in the list (at the end if it was not deleted this session), exported again as a new Pin. False,
     * and nothing done, if a Pin of its id exists.
     */
    public synchronized boolean restore(Pin pin) {
        if (!putBack(pin)) {
            return false;
        }
        save();
        tell(new PinChange.Created(pin));
        return true;
    }

    /** Puts {@code pin} back in the list and exports it, unsaved and untold; false if a Pin of its id exists. */
    private boolean putBack(Pin pin) {
        if (find(pin.id()).isPresent()) {
            return false;
        }
        int place = Math.min(formerPlaces.getOrDefault(pin.id(), pins.size()), pins.size());
        formerPlaces.remove(pin.id());
        pins.add(place, new StoredPin(pin, export.created(world, pin)));
        return true;
    }

    /**
     * Where the Pin {@code id} was exported: the names of the Map Mods holding a Waypoint of it, or why none does
     * (ticket 34, review item F21); none if the Pin does not exist.
     */
    public synchronized Optional<WaypointExport.Report> exportReport(String id) {
        return find(id).map(stored -> export.report(stored.waypoints()));
    }

    /**
     * Gives every Pin again to the Map Mod adapter {@code exporterId}, if it is usable and receives Pins (see
     * {@link WaypointExport}): for a Map Mod whose Waypoints live only in memory, once it is ready in a new session.
     * The handles it returns are saved; no change is told to the listeners (the Pins are the same).
     */
    public synchronized void reexport(String exporterId) {
        boolean changed = false;
        for (int i = 0; i < pins.size(); i++) {
            StoredPin stored = pins.get(i);
            Map<String, String> waypoints = export.reexported(world, stored.pin(), stored.waypoints(), exporterId);
            if (!waypoints.equals(stored.waypoints())) {
                pins.set(i, new StoredPin(stored.pin(), waypoints));
                changed = true;
            }
        }
        if (changed) {
            save();
        }
    }

    /** Called after each change, on the thread that made it (the client thread in game). */
    public void onChange(Consumer<PinChange> listener) {
        listeners.add(listener);
    }

    private void tell(PinChange change) {
        listeners.forEach(listener -> listener.accept(change));
    }

    private Optional<StoredPin> find(String id) {
        return pins.stream().filter(stored -> stored.pin().id().equals(id)).findFirst();
    }

    /**
     * The colour offered to a new Pin: the one of {@link Pin#COLOURS} after the last Pin's, so neighbouring Pins differ
     * (the first after a colour outside the palette).
     */
    public synchronized int suggestedColour() {
        if (pins.isEmpty()) {
            return Pin.COLOURS.getFirst();
        }
        int last = Pin.COLOURS.indexOf(pins.getLast().pin().colour());
        return Pin.COLOURS.get((last + 1) % Pin.COLOURS.size());
    }

    private void save() {
        profiles.savePins(world, List.copyOf(pins));
    }
}
