package dev.zeffut.chunkbasemod.map;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Colours of the biome Layer, chosen in the settings. Both palettes are hand-picked for Chunk Base Mod:
 * <ul>
 *   <li>{@link #IN_GAME}: close to what the player sees in game (grass and foliage tints, water colours, sand, snow,
 *   terracotta);</li>
 *   <li>{@link #CLASSIC}: a flat, high-contrast map style where neighbouring biomes stand clearly apart.</li>
 * </ul>
 * Biomes not listed (modded or new) get a stable colour from their id, the same in every palette.
 */
public enum BiomePalette {

    IN_GAME("in_game"),
    CLASSIC("classic");

    private final String id;

    BiomePalette(String id) {
        this.id = id;
    }

    /** The value written in the settings file, e.g. {@code classic}. */
    public String id() {
        return id;
    }

    /** The palette written as {@code id} (case ignored), if there is one. */
    public static Optional<BiomePalette> byId(String id) {
        String wanted = id.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(palette -> palette.id.equals(wanted)).findFirst();
    }

    /** Opaque ARGB colour for a biome id such as {@code minecraft:plains}. */
    public int argb(String biomeId) {
        Integer rgb = rgb().get(biomeId);
        return 0xFF000000 | (rgb != null ? rgb : fallbackRgb(biomeId));
    }

    /**
     * A biome colour pushed to the background, for the biomes that are not highlighted: a third of the colour on a
     * dark grey, so the map stays readable while the highlighted biome stands out. Keeps the alpha.
     */
    public static int dim(int argb) {
        int r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
        return argb & 0xFF000000 | dimChannel(r) << 16 | dimChannel(g) << 8 | dimChannel(b);
    }

    private static int dimChannel(int value) {
        return value * 3 / 10 + 18;
    }

    /** True if the biome has its own colour in this palette rather than one derived from its id. */
    public boolean isHandPicked(String biomeId) {
        return rgb().containsKey(biomeId);
    }

    private Map<String, Integer> rgb() {
        return switch (this) {
            case IN_GAME -> Colours.IN_GAME;
            case CLASSIC -> Colours.CLASSIC;
        };
    }

    private static int fallbackRgb(String biomeId) {
        int h = biomeId.hashCode() * 0x9E3779B9;
        h ^= h >>> 15;
        // Keep each channel in the upper range so unknown biomes stay readable.
        return (h & 0x7F7F7F) | 0x404040;
    }

    /** The colour tables, apart so the enum constants can be built first. */
    private static final class Colours {

        static final Map<String, Integer> IN_GAME = Map.ofEntries(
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

        /**
         * Chunk Base Mod's own high-contrast map style: flat, saturated colours, each biome family in its own hue and
         * neighbours (forest and plains, ocean and deep ocean) clearly apart; every vanilla biome a distinct colour.
         */
        static final Map<String, Integer> CLASSIC = Map.ofEntries(
            Map.entry("minecraft:the_void", 0x000000),
            Map.entry("minecraft:plains", 0xA8D848),
            Map.entry("minecraft:sunflower_plains", 0xD8E030),
            Map.entry("minecraft:meadow", 0x60D890),
            Map.entry("minecraft:cherry_grove", 0xFF9CD0),
            Map.entry("minecraft:mushroom_fields", 0xC050E0),
            Map.entry("minecraft:forest", 0x2E9A2E),
            Map.entry("minecraft:flower_forest", 0x40B848),
            Map.entry("minecraft:birch_forest", 0x5CC070),
            Map.entry("minecraft:old_growth_birch_forest", 0x3EA058),
            Map.entry("minecraft:dark_forest", 0x1E5A1E),
            Map.entry("minecraft:dappled_forest", 0x3C7A28),
            Map.entry("minecraft:pale_garden", 0xB0B4A8),
            Map.entry("minecraft:taiga", 0x2E7A64),
            Map.entry("minecraft:old_growth_pine_taiga", 0x3C6450),
            Map.entry("minecraft:old_growth_spruce_taiga", 0x2A5444),
            Map.entry("minecraft:jungle", 0x18C818),
            Map.entry("minecraft:sparse_jungle", 0x50D030),
            Map.entry("minecraft:bamboo_jungle", 0x8CE000),
            Map.entry("minecraft:swamp", 0x4A6A30),
            Map.entry("minecraft:mangrove_swamp", 0x2C8A50),
            Map.entry("minecraft:desert", 0xF0C850),
            Map.entry("minecraft:savanna", 0xC8B030),
            Map.entry("minecraft:savanna_plateau", 0xA89428),
            Map.entry("minecraft:windswept_savanna", 0xE0B840),
            Map.entry("minecraft:badlands", 0xE05A10),
            Map.entry("minecraft:eroded_badlands", 0xFF7830),
            Map.entry("minecraft:wooded_badlands", 0xA04818),
            Map.entry("minecraft:windswept_hills", 0x7A9A80),
            Map.entry("minecraft:windswept_gravelly_hills", 0x9A9A9A),
            Map.entry("minecraft:windswept_forest", 0x4E7A5A),
            Map.entry("minecraft:grove", 0xA8E0C8),
            Map.entry("minecraft:snowy_slopes", 0xE0F0FF),
            Map.entry("minecraft:frozen_peaks", 0xC0D8FF),
            Map.entry("minecraft:jagged_peaks", 0xFFFFFF),
            Map.entry("minecraft:stony_peaks", 0x888078),
            Map.entry("minecraft:snowy_plains", 0xECF4F4),
            Map.entry("minecraft:ice_spikes", 0x90E8F0),
            Map.entry("minecraft:snowy_taiga", 0x8CB8A8),
            Map.entry("minecraft:river", 0x3C8CF0),
            Map.entry("minecraft:frozen_river", 0xB0C8F8),
            Map.entry("minecraft:beach", 0xF5E08C),
            Map.entry("minecraft:snowy_beach", 0xF0ECD8),
            Map.entry("minecraft:stony_shore", 0x707070),
            Map.entry("minecraft:warm_ocean", 0x14B4C8),
            Map.entry("minecraft:lukewarm_ocean", 0x1C86C0),
            Map.entry("minecraft:deep_lukewarm_ocean", 0x105E8E),
            Map.entry("minecraft:ocean", 0x1A4FA0),
            Map.entry("minecraft:deep_ocean", 0x0E2C6E),
            Map.entry("minecraft:cold_ocean", 0x2A3FA8),
            Map.entry("minecraft:deep_cold_ocean", 0x182878),
            Map.entry("minecraft:frozen_ocean", 0x8090D8),
            Map.entry("minecraft:deep_frozen_ocean", 0x5A64B0),
            Map.entry("minecraft:dripstone_caves", 0xA07040),
            Map.entry("minecraft:lush_caves", 0x48B030),
            Map.entry("minecraft:deep_dark", 0x0A1820),
            Map.entry("minecraft:sulfur_caves", 0xE0D020),
            Map.entry("minecraft:nether_wastes", 0xA01810),
            Map.entry("minecraft:crimson_forest", 0xD02040),
            Map.entry("minecraft:warped_forest", 0x10A098),
            Map.entry("minecraft:soul_sand_valley", 0x6A5038),
            Map.entry("minecraft:basalt_deltas", 0x404048),
            Map.entry("minecraft:the_end", 0xE8E0A0),
            Map.entry("minecraft:end_highlands", 0xD0C870),
            Map.entry("minecraft:end_midlands", 0xDCD488),
            Map.entry("minecraft:small_end_islands", 0xC0B868),
            Map.entry("minecraft:end_barrens", 0xB8B080)
        );

        private Colours() {
        }
    }
}
