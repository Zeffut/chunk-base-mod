package dev.zeffut.chunkbasemod.map;

/**
 * Where the Seed Map looks: the block at the centre of the map area and the zoom, in blocks per screen (GUI) pixel.
 * Converts between screen and block coordinates for a map area of a given size. Not thread-safe (render thread).
 */
public final class MapCamera {

    /** Most zoomed in: 8 GUI pixels per block. */
    public static final double MIN_BLOCKS_PER_PIXEL = 1.0 / 8;
    /** Most zoomed out. */
    public static final double MAX_BLOCKS_PER_PIXEL = 512;

    private double centreX;
    private double centreZ;
    private double blocksPerPixel;

    public MapCamera(double centreX, double centreZ, double blocksPerPixel) {
        this.centreX = centreX;
        this.centreZ = centreZ;
        this.blocksPerPixel = clampZoom(blocksPerPixel);
    }

    public double centreX() {
        return centreX;
    }

    public double centreZ() {
        return centreZ;
    }

    public double blocksPerPixel() {
        return blocksPerPixel;
    }

    /** Block X under screen x, for a map area {@code width} pixels wide. */
    public double blockX(double screenX, int width) {
        return centreX + (screenX - width / 2.0) * blocksPerPixel;
    }

    /** Block Z under screen y, for a map area {@code height} pixels high. */
    public double blockZ(double screenY, int height) {
        return centreZ + (screenY - height / 2.0) * blocksPerPixel;
    }

    public double screenX(double blockX, int width) {
        return width / 2.0 + (blockX - centreX) / blocksPerPixel;
    }

    public double screenY(double blockZ, int height) {
        return height / 2.0 + (blockZ - centreZ) / blocksPerPixel;
    }

    /** Moves the map with a mouse drag of (dx, dy) screen pixels. */
    public void drag(double dx, double dy) {
        centreX -= dx * blocksPerPixel;
        centreZ -= dy * blocksPerPixel;
    }

    /**
     * Multiplies the blocks per pixel by {@code factor} (below 1 zooms in), keeping the block under the cursor in
     * place. The zoom stays within [MIN_BLOCKS_PER_PIXEL, MAX_BLOCKS_PER_PIXEL].
     */
    public void zoomAt(double factor, double mouseX, double mouseY, int width, int height) {
        double blockX = blockX(mouseX, width);
        double blockZ = blockZ(mouseY, height);
        blocksPerPixel = clampZoom(blocksPerPixel * factor);
        centreX = blockX - (mouseX - width / 2.0) * blocksPerPixel;
        centreZ = blockZ - (mouseY - height / 2.0) * blocksPerPixel;
    }

    private static double clampZoom(double value) {
        return Math.clamp(value, MIN_BLOCKS_PER_PIXEL, MAX_BLOCKS_PER_PIXEL);
    }
}
