package dev.zeffut.chunkbasemod.world;

import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.jspecify.annotations.Nullable;

/**
 * The Feature Kinds, each in its dimension: the Overworld's (tickets 06 and 07), then the Nether's and the End's
 * (ticket 08). Each one is a vanilla structure set: the set's placement says where it may start, and its structures
 * (several for villages, ruined portals...) are tried in the set's weighted order, as the game does. Strongholds are
 * placed on the set's concentric rings, the same way.
 *
 * <p>Fortresses and bastion remnants share one set ({@code nether_complexes}): the game draws one of the two per
 * placement chunk, so each of these kinds keeps the chunks where the draw gives its own structure. The Nether's ruined
 * portals come from the Overworld's set, where only {@code ruined_portal_nether} can generate in Nether biomes.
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
    STRONGHOLD("stronghold", "strongholds", 64, 1536),

    /** Draws 2 in 5 of the {@code nether_complexes} chunks (spacing 27 chunks); starts at y = 64. */
    FORTRESS("fortress", "nether_complexes", "fortress", VanillaDimensions.NETHER, 64, 680),
    /** Draws 3 in 5 of the {@code nether_complexes} chunks, never in basalt deltas (a fortress then); starts at y = 33. */
    BASTION_REMNANT("bastion_remnant", "nether_complexes", "bastion_remnant", VanillaDimensions.NETHER, 33, 560),
    /** The Nether's ruined portals: spacing 40 chunks, a portal at nearly every placement chunk. */
    NETHER_RUINED_PORTAL("ruined_portal_nether", "ruined_portals", "ruined_portal_nether", VanillaDimensions.NETHER, 64, 40 * 16),
    /** Spacing 20 chunks, but only on the outer islands' higher ground (y 60 and more): about half the chunks. */
    END_CITY("end_city", "end_cities", null, VanillaDimensions.END, 64, 28 * 16);

    private final String id;
    private final ResourceKey<StructureSet> structureSet;
    private final @Nullable ResourceKey<Structure> structure;
    private final ResourceKey<Level> dimension;
    private final int probeY;
    private final int typicalSpacing;

    FeatureKind(String id, String structureSet, int probeY, int typicalSpacing) {
        this(id, structureSet, null, VanillaDimensions.OVERWORLD, probeY, typicalSpacing);
    }

    FeatureKind(String id, String structureSet, @Nullable String structure, ResourceKey<Level> dimension, int probeY, int typicalSpacing) {
        this.id = id;
        this.structureSet = ResourceKey.create(Registries.STRUCTURE_SET, Identifier.withDefaultNamespace(structureSet));
        this.structure = structure == null ? null : ResourceKey.create(Registries.STRUCTURE, Identifier.withDefaultNamespace(structure));
        this.dimension = dimension;
        this.probeY = probeY;
        this.typicalSpacing = typicalSpacing;
    }

    /** The dimension where Features of this kind generate. */
    public ResourceKey<Level> dimension() {
        return dimension;
    }

    /**
     * The one structure of the set this kind keeps, when the set draws between several kinds (fortress or bastion);
     * empty when every structure of the set is this kind (villages of all biomes...).
     */
    public Optional<ResourceKey<Structure>> structure() {
        return Optional.ofNullable(structure);
    }

    /** The id used in the settings file, translation keys and icon textures, e.g. {@code ancient_city}. */
    public String id() {
        return id;
    }

    /** The vanilla structure set of this kind. */
    public ResourceKey<StructureSet> structureSet() {
        return structureSet;
    }

    /** True if a start of {@code drawn}, the structure the set drew for a chunk, is a Feature of this kind. */
    boolean keeps(Holder<Structure> drawn) {
        return structure == null || drawn.is(structure);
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
