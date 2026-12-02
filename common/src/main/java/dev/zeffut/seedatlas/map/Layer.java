package dev.zeffut.seedatlas.map;

import dev.zeffut.seedatlas.world.FeatureKind;
import java.util.Optional;

/**
 * The Layers of the Seed Map: the biomes, the slime chunks, the world spawn, then one per Feature Kind. Each one can be shown or hidden by default in
 * the settings ({@code layer.<id>.default} in the settings file) and toggled for the session from the map's sidebar;
 * a new Layer gets its setting and its rows with no other change.
 *
 * <p>Shown by default: the biomes, the world spawn, the strongholds and the other structures players usually hunt.
 * Hidden by default: the slime chunks, a tint over the biomes that only farm builders want, and mineshafts, ocean
 * ruins and ruined portals, so dense that they would bury the others under icons.
 */
public enum Layer {

    BIOMES("biomes", null, true),
    SLIME_CHUNKS("slime_chunks", null, false),
    WORLD_SPAWN("world_spawn", null, true),
    STRONGHOLD(FeatureKind.STRONGHOLD, true),
    VILLAGE(FeatureKind.VILLAGE, true),
    PILLAGER_OUTPOST(FeatureKind.PILLAGER_OUTPOST, true),
    DESERT_PYRAMID(FeatureKind.DESERT_PYRAMID, true),
    JUNGLE_TEMPLE(FeatureKind.JUNGLE_TEMPLE, true),
    SWAMP_HUT(FeatureKind.SWAMP_HUT, true),
    IGLOO(FeatureKind.IGLOO, true),
    SHIPWRECK(FeatureKind.SHIPWRECK, true),
    OCEAN_RUIN(FeatureKind.OCEAN_RUIN, false),
    BURIED_TREASURE(FeatureKind.BURIED_TREASURE, true),
    OCEAN_MONUMENT(FeatureKind.OCEAN_MONUMENT, true),
    WOODLAND_MANSION(FeatureKind.WOODLAND_MANSION, true),
    RUINED_PORTAL(FeatureKind.RUINED_PORTAL, false),
    MINESHAFT(FeatureKind.MINESHAFT, false),
    ANCIENT_CITY(FeatureKind.ANCIENT_CITY, true),
    TRAIL_RUINS(FeatureKind.TRAIL_RUINS, true),
    TRIAL_CHAMBERS(FeatureKind.TRIAL_CHAMBERS, true);

    private final String id;
    private final FeatureKind featureKind;
    private final boolean shownByDefault;

    Layer(FeatureKind featureKind, boolean shownByDefault) {
        this(featureKind.id(), featureKind, shownByDefault);
    }

    Layer(String id, FeatureKind featureKind, boolean shownByDefault) {
        this.id = id;
        this.featureKind = featureKind;
        this.shownByDefault = shownByDefault;
    }

    /** The Layer drawing the Features of {@code kind}. */
    public static Layer of(FeatureKind kind) {
        for (Layer layer : values()) {
            if (layer.featureKind == kind) {
                return layer;
            }
        }
        throw new IllegalArgumentException("No Layer for " + kind);
    }

    /** The id used in the settings file and the translation keys, e.g. {@code biomes} or {@code ancient_city}. */
    public String id() {
        return id;
    }

    /** The Feature Kind this Layer draws, or empty for the biomes, the slime chunks and the world spawn. */
    public Optional<FeatureKind> featureKind() {
        return Optional.ofNullable(featureKind);
    }

    /** Whether the Layer is shown when the Seed Map opens, unless the settings file says otherwise. */
    public boolean shownByDefault() {
        return shownByDefault;
    }
}
