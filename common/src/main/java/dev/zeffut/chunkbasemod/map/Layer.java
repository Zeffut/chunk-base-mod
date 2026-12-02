package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.VanillaDimensions;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The Layers of the Seed Map: the biomes, the slime chunks, the world spawn, then one per Feature Kind. Each Layer
 * belongs to the dimensions it makes sense in ({@link #in}): the biomes everywhere, the slime chunks, the world spawn
 * and the Overworld's structures in the Overworld, the fortresses, bastion remnants and ruined portals in the Nether,
 * the end cities in the End. Each one can be shown or hidden by default in
 * the settings ({@code layer.<id>.default} in the settings file) and toggled for the session from the map's sidebar;
 * a new Layer gets its setting and its rows with no other change.
 *
 * <p>Shown by default: the biomes, the world spawn, the strongholds and the other structures players usually hunt.
 * Hidden by default: the slime chunks, a tint over the biomes that only farm builders want, and mineshafts, ocean
 * ruins and ruined portals, so dense that they would bury the others under icons. In the Nether and the End every
 * structure is shown by default: there are few of them, far apart, and they are what players go there for.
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
    TRIAL_CHAMBERS(FeatureKind.TRIAL_CHAMBERS, true),
    FORTRESS(FeatureKind.FORTRESS, true),
    BASTION_REMNANT(FeatureKind.BASTION_REMNANT, true),
    NETHER_RUINED_PORTAL(FeatureKind.NETHER_RUINED_PORTAL, true),
    END_CITY(FeatureKind.END_CITY, true);

    private static final Set<ResourceKey<Level>> MAPPED = Set.of(VanillaDimensions.OVERWORLD, VanillaDimensions.NETHER, VanillaDimensions.END);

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

    /** The Layers of the Seed Map of {@code dimension}, in sidebar order; none for a dimension without a map. */
    public static List<Layer> in(ResourceKey<Level> dimension) {
        return Arrays.stream(values()).filter(layer -> layer.isIn(dimension)).toList();
    }

    /**
     * The Layers of the Feature Kinds of {@code dimension}, in sidebar order: what the sidebar's "All" and "None" act
     * on (story 18). The biomes, the slime chunks and the world spawn are not Feature Kinds and keep their state.
     */
    public static List<Layer> featureKindsIn(ResourceKey<Level> dimension) {
        return in(dimension).stream().filter(layer -> layer.featureKind != null).toList();
    }

    /** True if this Layer has something to draw on the Seed Map of {@code dimension}. */
    public boolean isIn(ResourceKey<Level> dimension) {
        if (featureKind != null) {
            return featureKind.dimension().equals(dimension);
        }
        return this == BIOMES ? MAPPED.contains(dimension) : VanillaDimensions.OVERWORLD.equals(dimension);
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
