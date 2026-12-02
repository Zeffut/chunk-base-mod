package dev.zeffut.seedatlas.world;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/**
 * The Overworld Feature Kinds (ticket 06). Each one is a vanilla structure set: the set's placement says where it may
 * start, and its structures (several for villages, ruined portals...) are tried in the set's weighted order, as the
 * game does. Strongholds (ticket 07) are placed on the set's concentric rings, the same way.
 */
public enum FeatureKind {

    VILLAGE("village", "villages", 64, 34 * 16),
    PILLAGER_OUTPOST("pillager_outpost", "pillager_outposts", 64, 1145),
    DESERT_PYRAMID("desert_pyramid", "desert_pyramids", 64, 32 * 16),
    JUNGLE_TEMPLE("jungle_temple", "jungle_temples", 64, 32 * 16),
    SWAMP_HUT("swamp_hut", "swamp_huts", 64, 32 * 16),
    IGLOO("igloo", "igloos", 64, 32 * 16),
    SHIPWRECK("shipwreck", "shipwrecks", 64, 24 * 16),
    OCEAN_RUIN("ocean_ruin", "ocean_ruins", 64, 20 * 16),
    BURIED_TREASURE("buried_treasure", "buried_treasures", 64, 160),
    OCEAN_MONUMENT("ocean_monument", "ocean_monuments", 64, 32 * 16),
    WOODLAND_MANSION("woodland_mansion", "woodland_mansions", 64, 80 * 16),
    RUINED_PORTAL("ruined_portal", "ruined_portals", 64, 40 * 16),
    MINESHAFT("mineshaft", "mineshafts", 50, 253),
    ANCIENT_CITY("ancient_city", "ancient_cities", -27, 24 * 16),
    TRAIL_RUINS("trail_ruins", "trail_ruins", 64, 34 * 16),
    TRIAL_CHAMBERS("trial_chambers", "trial_chambers", -30, 34 * 16),
    /** 128 strongholds on concentric rings around (0, 0): the closest are 1 400 to 2 700 blocks out, thousands apart. */
    STRONGHOLD("stronghold", "strongholds", 64, 1536);

    private final String id;
    private final ResourceKey<StructureSet> structureSet;
    private final int probeY;
    private final int typicalSpacing;

    FeatureKind(String id, String structureSet, int probeY, int typicalSpacing) {
        this.id = id;
        this.structureSet = ResourceKey.create(Registries.STRUCTURE_SET, Identifier.withDefaultNamespace(structureSet));
        this.probeY = probeY;
        this.typicalSpacing = typicalSpacing;
    }

    /** The id used in the settings file, translation keys and icon textures, e.g. {@code ancient_city}. */
    public String id() {
        return id;
    }

    /** The vanilla structure set of this kind. */
    public ResourceKey<StructureSet> structureSet() {
        return structureSet;
    }

    /**
     * Height at which the fast prediction checks the biome: where the structure usually starts (deep for ancient
     * cities and trial chambers, surface level for the others).
     */
    int probeY() {
        return probeY;
    }

    /**
     * Rough distance in blocks between two Features of this kind (placement spacing, thinned by its frequency), so
     * the map can leave out kinds whose icons would pile up at a far zoom.
     */
    public int typicalSpacing() {
        return typicalSpacing;
    }
}
