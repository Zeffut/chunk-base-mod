package dev.zeffut.chunkbasemod.pin;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles.StoredPin;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * Waypoint Export: the registry of {@link WaypointExporter}s (one per Map Mod, ADR-0004) and the propagation of each
 * Pin change to them. {@link Pins} calls it and keeps, with each Pin, the handles of the Waypoints made from it.
 *
 * <ul>
 *   <li>A new Pin goes to every adapter that is usable (registered, not disabled, {@link WaypointExporter#isAvailable})
 *   and whose Map Mod receives Pins in the settings ({@link Settings#receivesPins}, on by default).</li>
 *   <li>A renamed Pin updates the Waypoints it has, in the usable adapters.</li>
 *   <li>A deleted Pin deletes the Waypoints it has, in the usable adapters, even those no longer receiving Pins.</li>
 *   <li>On request ({@link Pins#reexport}), every Pin is given again to one adapter, if usable and receiving Pins: for
 *   a Map Mod that keeps Waypoints only in memory (Xaero's third-party waypoints), or that became ready late.</li>
 *   <li>On request ({@link Pins#followDeletions}), one adapter, if usable and receiving Pins, says which of its
 *   Waypoints the player deleted inside the Map Mod (ticket 38): their Pins are deleted too.</li>
 * </ul>
 *
 * <p>Errors are isolated: an adapter that throws (an exception or a linkage error, typically after a Map Mod update) is
 * logged once and disabled until the game restarts; the Pin change and the other adapters go on. A Waypoint it could
 * not create is simply missing; one it could not update or delete keeps its handle (for an update) or is left behind
 * in the Map Mod (for a delete).
 */
public final class WaypointExport {

    private final Supplier<Settings> settings;
    private final List<WaypointExporter> exporters = new CopyOnWriteArrayList<>();
    private final Set<String> disabled = ConcurrentHashMap.newKeySet();

    /** {@code settings}: read at each export, for whether each Map Mod receives Pins. */
    public WaypointExport(Supplier<Settings> settings) {
        this.settings = settings;
    }

    /** Adds an adapter (replacing one of the same id). Call it only when its Map Mod is loaded. */
    public void register(WaypointExporter exporter) {
        exporters.removeIf(existing -> existing.id().equals(exporter.id()));
        exporters.add(exporter);
        disabled.remove(exporter.id());
    }

    /** Every registered adapter, in registration order (the rows of the Settings tab). */
    public List<WaypointExporter> registered() {
        return List.copyOf(exporters);
    }

    /** True if adapter {@code id} failed this session and is no longer called. */
    public boolean disabled(String id) {
        return disabled.contains(id);
    }

    /** The adapters that can export now: registered, not disabled, and available. */
    public List<WaypointExporter> usable() {
        return exporters.stream().filter(this::usable).toList();
    }

    private boolean usable(WaypointExporter exporter) {
        return !disabled(exporter.id()) && call(exporter, "check the availability of", exporter::isAvailable).orElse(false);
    }

    /** Why a Pin has no Waypoint in any Map Mod. */
    public enum NotSent {
        /** No Map Mod adapter is registered: no supported Map Mod is installed. */
        NO_MAP_MOD,
        /** Every installed Map Mod has the export of Pins turned off in the settings. */
        TURNED_OFF,
        /** A Map Mod receives Pins but could not take this one (no world ready in it yet, or it failed). */
        NOT_READY
    }

    /**
     * Where a Pin went (ticket 34, review item F21): the names of the Map Mods holding a Waypoint of it, in
     * registration order, and, when there is none, why.
     */
    public record Report(List<String> sentTo, Optional<NotSent> notSent) {
        public Report {
            sentTo = List.copyOf(sentTo);
        }
    }

    /** The report of a Pin whose Waypoint handles, by exporter id, are {@code waypoints}. */
    Report report(Map<String, String> waypoints) {
        List<String> sentTo = exporters.stream().filter(exporter -> waypoints.containsKey(exporter.id()))
            .map(WaypointExporter::displayName).toList();
        if (!sentTo.isEmpty()) {
            return new Report(sentTo, Optional.empty());
        }
        if (exporters.isEmpty()) {
            return new Report(List.of(), Optional.of(NotSent.NO_MAP_MOD));
        }
        Settings current = settings.get();
        boolean anyReceives = exporters.stream().anyMatch(exporter -> current.get(Settings.receivesPins(exporter.id())));
        return new Report(List.of(), Optional.of(anyReceives ? NotSent.NOT_READY : NotSent.TURNED_OFF));
    }

    /** Exports a new Pin to every usable Map Mod that receives Pins; returns the handles made, by exporter id. */
    Map<String, String> created(PlayedWorld world, Pin pin) {
        Map<String, String> made = new LinkedHashMap<>();
        Settings current = settings.get();
        for (WaypointExporter exporter : exporters) {
            if (current.get(Settings.receivesPins(exporter.id())) && usable(exporter)) {
                call(exporter, "export", () -> exporter.create(world, pin)).ifPresent(handle -> made.put(exporter.id(), handle));
            }
        }
        return made;
    }

    /** Updates the Waypoints of a renamed Pin; returns its Waypoints' handles afterwards. */
    Map<String, String> renamed(PlayedWorld world, Pin pin, Map<String, String> waypoints) {
        Map<String, String> updated = new LinkedHashMap<>(waypoints);
        for (WaypointExporter exporter : exporters) {
            String handle = waypoints.get(exporter.id());
            if (handle != null && usable(exporter)) {
                call(exporter, "update", () -> exporter.update(world, pin, handle)).ifPresent(next -> updated.put(exporter.id(), next));
            }
        }
        return updated;
    }

    /**
     * Gives {@code pin} again to the adapter {@code id}, if usable and receiving Pins: an update of its Waypoint if it
     * has one ({@link WaypointExporter#update} remakes a Waypoint the Map Mod lost), a new Waypoint otherwise. Returns
     * the Pin's Waypoints' handles afterwards.
     */
    Map<String, String> reexported(PlayedWorld world, Pin pin, Map<String, String> waypoints, String id) {
        Map<String, String> after = new LinkedHashMap<>(waypoints);
        for (WaypointExporter exporter : exporters) {
            if (exporter.id().equals(id) && settings.get().get(Settings.receivesPins(id)) && usable(exporter)) {
                String handle = waypoints.get(id);
                call(exporter, "export again", () -> handle != null ? exporter.update(world, pin, handle) : exporter.create(world, pin))
                    .ifPresent(next -> after.put(id, next));
            }
        }
        return after;
    }

    /** Deletes the Waypoints of a deleted Pin. */
    void deleted(PlayedWorld world, Pin pin, Map<String, String> waypoints) {
        for (WaypointExporter exporter : exporters) {
            String handle = waypoints.get(exporter.id());
            if (handle != null && usable(exporter)) {
                call(exporter, "delete", () -> {
                    exporter.delete(world, pin, handle);
                    return true;
                });
            }
        }
    }

    /**
     * The Pins, among {@code pins}, whose Waypoint in the adapter {@code id} the player deleted in that Map Mod
     * ({@link WaypointExporter#deletedByPlayer}, ticket 38), in their order; none unless that adapter is registered,
     * usable and receives Pins. An adapter failing here is disabled like anywhere else, and deletes nothing.
     */
    List<StoredPin> deletedByPlayer(PlayedWorld world, List<StoredPin> pins, String id) {
        if (!settings.get().get(Settings.receivesPins(id))) {
            return List.of();
        }
        Optional<WaypointExporter> exporter = exporters.stream().filter(candidate -> candidate.id().equals(id)).findFirst();
        if (exporter.isEmpty() || !usable(exporter.get())) {
            return List.of();
        }
        List<StoredPin> deleted = new ArrayList<>();
        for (StoredPin stored : pins) {
            String handle = stored.waypoints().get(id);
            if (handle == null) {
                continue;
            }
            Optional<Boolean> gone = call(exporter.get(), "check for the player's deletion of", () -> exporter.get().deletedByPlayer(world, stored.pin(), handle));
            if (gone.isEmpty()) {
                return List.of();
            }
            if (gone.get()) {
                deleted.add(stored);
            }
        }
        return deleted;
    }

    private interface Call<T> {
        T run() throws Exception;
    }

    /** Runs {@code call}; on any failure, logs it, disables {@code exporter} for the session and returns none. */
    private <T> Optional<T> call(WaypointExporter exporter, String what, Call<T> call) {
        try {
            return Optional.ofNullable(call.run());
        } catch (Exception | LinkageError e) {
            if (disabled.add(exporter.id())) {
                Constants.LOG.error("Chunk Base Mod: could not {} a Waypoint with {} ({}); Waypoint export to it is off until the game restarts",
                    what, exporter.displayName(), exporter.id(), e);
            }
            return Optional.empty();
        }
    }
}
