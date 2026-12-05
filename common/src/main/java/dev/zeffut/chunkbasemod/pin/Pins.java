package dev.zeffut.chunkbasemod.pin;

import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.SeedProfiles.StoredPin;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The Pins of one played world (its Seed Profile, ADR-0004: the source of truth): create, edit (name and colour),
 * delete, restore a deleted one (the undo of the Seed Map, ticket 34), list, and tell where a Pin was exported. Each
 * change is saved to the Seed Profile at once (format 3, see {@link SeedProfiles}), propagated to the Map Mods by the
 * {@link WaypointExport} (whose Waypoint handles are saved with the Pin, so they outlive a restart), then told to the
 * listeners. A Map Mod failing never stops the change.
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
        if (find(pin.id()).isPresent()) {
            return false;
        }
        int place = Math.min(formerPlaces.getOrDefault(pin.id(), pins.size()), pins.size());
        formerPlaces.remove(pin.id());
        pins.add(place, new StoredPin(pin, export.created(world, pin)));
        save();
        tell(new PinChange.Created(pin));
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
