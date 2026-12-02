package dev.zeffut.chunkbasemod.pin;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WaypointStyleTest {

    /** The sixteen chat colours, in their usual order: the palette of Map Mods with fixed waypoint colours. */
    private static final List<Integer> CHAT_COLOURS = List.of(
        0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
        0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF);

    @Test
    void eachPinColourGoesToTheChatColourAPlayerWouldName() {
        assertEquals(12, WaypointStyle.closestColour(0xE04040, CHAT_COLOURS), "red");
        assertEquals(9, WaypointStyle.closestColour(0x40A0F0, CHAT_COLOURS), "blue");
        assertEquals(6, WaypointStyle.closestColour(0xF0C020, CHAT_COLOURS), "gold");
        assertEquals(10, WaypointStyle.closestColour(0x50D060, CHAT_COLOURS), "green");
        assertEquals(13, WaypointStyle.closestColour(0xC060E0, CHAT_COLOURS), "light purple");
        assertEquals(15, WaypointStyle.closestColour(0xFFFFFF, CHAT_COLOURS), "an exact match");
    }

    @Test
    void theAlphaOfAPaletteEntryIsIgnored() {
        assertEquals(1, WaypointStyle.closestColour(0xFF0000, List.of(0xFF00FF00, 0xFFFF0000)));
    }

    @Test
    void initialsAreTheFirstLetterOrDigitOfTheNameInUpperCase() {
        assertEquals("V", WaypointStyle.initials("Village"));
        assertEquals("H", WaypointStyle.initials("  home base"));
        assertEquals("É", WaypointStyle.initials("« église »"));
        assertEquals("1", WaypointStyle.initials("-104, 160"));
        assertEquals("P", WaypointStyle.initials("« »"), "a name without letters or digits");
    }
}
