package dev.zeffut.chunkbasemod.map;

import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The Seed Map's distance measuring tool: the first click sets the start block, the second the end block, a third
 * starts a new measurement. Distances are horizontal (X and Z), in blocks of the dimension shown. Render thread only.
 */
public final class MeasureTool {

    /** A clicked block. */
    public record Point(int x, int z) {
    }

    /** A measured segment from block ({@code x1}, {@code z1}) to block ({@code x2}, {@code z2}). */
    public record Measurement(int x1, int z1, int x2, int z2) {
        /** Straight horizontal distance in blocks. */
        public double distance() {
            return Math.hypot(dx(), dz());
        }

        /** Distance along X, in blocks (positive). */
        public int dx() {
            return Math.abs(x2 - x1);
        }

        /** Distance along Z, in blocks (positive). */
        public int dz() {
            return Math.abs(z2 - z1);
        }
    }

    private @Nullable Point start;
    private @Nullable Point end;

    /** Sets the start, then the end; once both are set, starts over from this block. */
    public void click(int x, int z) {
        if (start == null || end != null) {
            start = new Point(x, z);
            end = null;
        } else {
            end = new Point(x, z);
        }
    }

    /** Forgets the measurement; true if there was anything to forget. */
    public boolean clear() {
        boolean had = start != null;
        start = null;
        end = null;
        return had;
    }

    public Optional<Point> start() {
        return Optional.ofNullable(start);
    }

    /** The finished measurement, once both blocks are clicked. */
    public Optional<Measurement> measurement() {
        return start != null && end != null ? Optional.of(new Measurement(start.x(), start.z(), end.x(), end.z())) : Optional.empty();
    }

    /** The finished measurement, or, after the first click only, the one that ends at the block under the mouse. */
    public Optional<Measurement> preview(int mouseX, int mouseZ) {
        if (start == null) {
            return Optional.empty();
        }
        return end != null ? measurement() : Optional.of(new Measurement(start.x(), start.z(), mouseX, mouseZ));
    }
}
