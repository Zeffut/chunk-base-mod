package dev.zeffut.chunkbasemod.pin;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * A point the player chose on the Seed Map, owned by Chunk Base Mod (ADR-0004): the Pins of a Seed Profile are the source
 * of truth, the Waypoints of the Map Mods are only exported copies.
 *
 * @param id        stable identifier, unique within its Seed Profile (also how Waypoints are tied back to it)
 * @param name      shown on the map, in the Pins panel and in the Map Mods
 * @param colour    RGB, {@code 0xRRGGBB}
 * @param dimension the dimension the coordinates are in
 * @param y         the height given to Map Mods; the Seed Map does not know the ground height, so it is
 *                  {@link #DEFAULT_Y} unless known
 * @param feature   the Feature the Pin was put on, if any
 * @param group     the Pin Group it was made in, when made with others ("Pin an area", ticket 37)
 */
public record Pin(String id, String name, int colour, ResourceKey<Level> dimension, int x, int y, int z, Optional<FeatureRef> feature,
                  Optional<Group> group) {

    /** Height of a Pin whose ground height is unknown: sea level, a sensible target for a Map Mod's waypoint. */
    public static final int DEFAULT_Y = 64;

    /**
     * The palette of Pins: distinct, readable on the biome colours, Chunk Base Mod's own; red, blue, yellow, green,
     * purple, orange, teal, pink (the names of {@code chunkbasemod.pin.colour.<index>}). New Pins are suggested them in
     * turn; the player picks one in the naming and edit dialog (ticket 34). A Pin may hold any other RGB colour.
     */
    public static final List<Integer> COLOURS = List.of(0xE04040, 0x40A0F0, 0xF0C020, 0x50D060, 0xC060E0, 0xF08030, 0x40D0C0, 0xF070B0);

    public Pin {
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
        Objects.requireNonNull(dimension);
        Objects.requireNonNull(feature);
        Objects.requireNonNull(group);
        colour &= 0xFFFFFF;
    }

    /** A Pin made on its own, in no group. */
    public Pin(String id, String name, int colour, ResourceKey<Level> dimension, int x, int y, int z, Optional<FeatureRef> feature) {
        this(id, name, colour, dimension, x, y, z, feature, Optional.empty());
    }

    /** This Pin under another name. */
    public Pin withName(String newName) {
        return new Pin(id, newName, colour, dimension, x, y, z, feature, group);
    }

    /** This Pin under another name and colour. */
    public Pin edited(String newName, int newColour) {
        return new Pin(id, newName, newColour, dimension, x, y, z, feature, group);
    }

    /**
     * The Feature a Pin was put on: its kind ({@code village}, {@code world_spawn}..., the ids of Feature Kinds and
     * Layers, kept as text so a kind of a later version survives) and the block it was shown at.
     */
    public record FeatureRef(String kind, int blockX, int blockZ) {
        public FeatureRef {
            Objects.requireNonNull(kind);
        }
    }

    /**
     * A Pin Group: Pins made together by one "Pin an area" (ticket 37), deleted at once from the Pins panel.
     *
     * @param id   unique within its Seed Profile
     * @param name what the Pins panel shows, e.g. "Ancient city ×12"
     */
    public record Group(String id, String name) {
        public Group {
            Objects.requireNonNull(id);
            Objects.requireNonNull(name);
        }
    }
}
