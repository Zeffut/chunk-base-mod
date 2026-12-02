package dev.zeffut.seedatlas.map;

import java.util.Map;

/**
 * Colours of the biome Layer. Hand-picked for Seed Atlas, close to what the player sees in game (grass and foliage
 * tints, water colours, sand, snow, terracotta). Biomes not listed (modded or new) get a stable colour from their id.
 */
public final class BiomePalette {

    private static final Map<String, Integer> RGB = Map.ofEntries(
        // Overworld: flat and temperate
        Map.entry("minecraft:the_void", 0x000000),
        Map.entry("minecraft:plains", 0x91BD59),
        Map.entry("minecraft:sunflower_plains", 0xA3C964),
        Map.entry("minecraft:meadow", 0x83BB6D),
        Map.entry("minecraft:cherry_grove", 0xE8B4CF),
        Map.entry("minecraft:mushroom_fields", 0xA07FA8),
        // Forests
        Map.entry("minecraft:forest", 0x79C05A),
        Map.entry("minecraft:flower_forest", 0x8BC75F),
        Map.entry("minecraft:birch_forest", 0x88BB67),
        Map.entry("minecraft:old_growth_birch_forest", 0x6FA55A),
        Map.entry("minecraft:dark_forest", 0x507A32),
        Map.entry("minecraft:dappled_forest", 0x6A9B48),
        Map.entry("minecraft:pale_garden", 0x7A7D72),
        Map.entry("minecraft:taiga", 0x6E9A5E),
        Map.entry("minecraft:old_growth_pine_taiga", 0x5F7F4E),
        Map.entry("minecraft:old_growth_spruce_taiga", 0x587A4A),
        Map.entry("minecraft:jungle", 0x59C93C),
        Map.entry("minecraft:sparse_jungle", 0x64C73F),
        Map.entry("minecraft:bamboo_jungle", 0x76D33A),
        // Wet
        Map.entry("minecraft:swamp", 0x6A7039),
        Map.entry("minecraft:mangrove_swamp", 0x4C763C),
        // Dry
        Map.entry("minecraft:desert", 0xDBD3A0),
        Map.entry("minecraft:savanna", 0xBFB755),
        Map.entry("minecraft:savanna_plateau", 0xA7A04B),
        Map.entry("minecraft:windswept_savanna", 0xC2B45B),
        Map.entry("minecraft:badlands", 0xD94515),
        Map.entry("minecraft:eroded_badlands", 0xE0662E),
        Map.entry("minecraft:wooded_badlands", 0xB05A2C),
        // Hills and mountains
        Map.entry("minecraft:windswept_hills", 0x8AB689),
        Map.entry("minecraft:windswept_gravelly_hills", 0x8C9088),
        Map.entry("minecraft:windswept_forest", 0x6E9A6A),
        Map.entry("minecraft:grove", 0xC7DCCF),
        Map.entry("minecraft:snowy_slopes", 0xE6EEF0),
        Map.entry("minecraft:frozen_peaks", 0xD8E6F0),
        Map.entry("minecraft:jagged_peaks", 0xF2F4F6),
        Map.entry("minecraft:stony_peaks", 0x9A9A94),
        // Snowy
        Map.entry("minecraft:snowy_plains", 0xF0F6F8),
        Map.entry("minecraft:ice_spikes", 0xB4DCDC),
        Map.entry("minecraft:snowy_taiga", 0xC9DDD5),
        // Water and shores
        Map.entry("minecraft:river", 0x3F76E4),
        Map.entry("minecraft:frozen_river", 0x8FB3E8),
        Map.entry("minecraft:beach", 0xE3D8A6),
        Map.entry("minecraft:snowy_beach", 0xE8E6D6),
        Map.entry("minecraft:stony_shore", 0x8A8A86),
        Map.entry("minecraft:warm_ocean", 0x2FA9C4),
        Map.entry("minecraft:lukewarm_ocean", 0x2C8FC8),
        Map.entry("minecraft:deep_lukewarm_ocean", 0x1F6E9E),
        Map.entry("minecraft:ocean", 0x2C5FC8),
        Map.entry("minecraft:deep_ocean", 0x1D3F8A),
        Map.entry("minecraft:cold_ocean", 0x2B4FB0),
        Map.entry("minecraft:deep_cold_ocean", 0x1C3480),
        Map.entry("minecraft:frozen_ocean", 0x6C88C8),
        Map.entry("minecraft:deep_frozen_ocean", 0x4E66A0),
        // Caves (only visible when sampling underground)
        Map.entry("minecraft:dripstone_caves", 0x8B6A4E),
        Map.entry("minecraft:lush_caves", 0x4F8F3A),
        Map.entry("minecraft:deep_dark", 0x1E2A2E),
        Map.entry("minecraft:sulfur_caves", 0xB8B04A),
        // Nether
        Map.entry("minecraft:nether_wastes", 0x8B2F2A),
        Map.entry("minecraft:crimson_forest", 0xA12B2B),
        Map.entry("minecraft:warped_forest", 0x167E86),
        Map.entry("minecraft:soul_sand_valley", 0x5E4A3A),
        Map.entry("minecraft:basalt_deltas", 0x4A4448),
        // End
        Map.entry("minecraft:the_end", 0xDBDE9E),
        Map.entry("minecraft:end_highlands", 0xC9CC86),
        Map.entry("minecraft:end_midlands", 0xD2D48F),
        Map.entry("minecraft:small_end_islands", 0xB8BA7A),
        Map.entry("minecraft:end_barrens", 0xC0C287)
    );

    private BiomePalette() {
    }

    /** Opaque ARGB colour for a biome id such as {@code minecraft:plains}. */
    public static int argb(String biomeId) {
        Integer rgb = RGB.get(biomeId);
        return 0xFF000000 | (rgb != null ? rgb : fallbackRgb(biomeId));
    }

    /** True if the biome has its own colour rather than one derived from its id. */
    public static boolean isHandPicked(String biomeId) {
        return RGB.containsKey(biomeId);
    }

    private static int fallbackRgb(String biomeId) {
        int h = biomeId.hashCode() * 0x9E3779B9;
        h ^= h >>> 15;
        // Keep each channel in the upper range so unknown biomes stay readable.
        return (h & 0x7F7F7F) | 0x404040;
    }
}
