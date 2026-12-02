package dev.zeffut.chunkbasemod.pin;

import java.util.List;

/**
 * How a Pin looks in a Map Mod whose Waypoints are less free than Pins: a colour from a fixed palette, a symbol of a
 * few characters. Pure helpers for the adapters (ADR-0004), whatever their Map Mod.
 */
public final class WaypointStyle {

    private WaypointStyle() {
    }

    /**
     * The index in {@code palette} (RGB, any alpha ignored) of the colour closest to {@code rgb}, by the plain distance
     * in RGB space; the first one on a tie.
     */
    public static int closestColour(int rgb, List<Integer> palette) {
        int best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < palette.size(); i++) {
            double distance = distance(rgb, palette.get(i));
            if (distance < bestDistance) {
                best = i;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static double distance(int a, int b) {
        int dr = (a >> 16 & 0xFF) - (b >> 16 & 0xFF), dg = (a >> 8 & 0xFF) - (b >> 8 & 0xFF), db = (a & 0xFF) - (b & 0xFF);
        return dr * dr + dg * dg + db * db;
    }

    /** The symbol of a Waypoint: the first letter or digit of {@code name}, in upper case; "P" (Pin) if it has none. */
    public static String initials(String name) {
        return name.codePoints()
            .filter(Character::isLetterOrDigit)
            .boxed()
            .findFirst()
            .map(Character::toUpperCase)
            .map(Character::toString)
            .orElse("P");
    }
}
