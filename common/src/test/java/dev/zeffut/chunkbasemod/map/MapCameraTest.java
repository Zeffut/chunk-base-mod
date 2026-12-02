package dev.zeffut.chunkbasemod.map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MapCameraTest {

    private static final double EPS = 1e-9;

    @Test
    void theScreenCentreShowsTheCameraCentre_andPixelsMapToBlocksAtTheZoom() {
        MapCamera camera = new MapCamera(100, -50, 4);

        assertEquals(100, camera.blockX(200, 400), EPS);
        assertEquals(-50, camera.blockZ(150, 300), EPS);
        assertEquals(100 + 10 * 4, camera.blockX(210, 400), EPS);
        assertEquals(200, camera.screenX(100 + 0, 400), EPS);
        assertEquals(150 - 5, camera.screenY(-50 - 20, 300), EPS);
    }

    @Test
    void draggingMovesTheMapWithTheMouse() {
        MapCamera camera = new MapCamera(0, 0, 2);

        camera.drag(10, -5);

        // The block that was under the mouse follows it: the centre moves the other way.
        assertEquals(-20, camera.centreX(), EPS);
        assertEquals(10, camera.centreZ(), EPS);
    }

    @Test
    void zoomingKeepsTheBlockUnderTheCursorInPlace() {
        MapCamera camera = new MapCamera(37, -12, 4);
        double mouseX = 321, mouseY = 45;
        int width = 800, height = 500;
        double blockX = camera.blockX(mouseX, width), blockZ = camera.blockZ(mouseY, height);

        camera.zoomAt(0.5, mouseX, mouseY, width, height);

        assertEquals(2, camera.blocksPerPixel(), EPS);
        assertEquals(blockX, camera.blockX(mouseX, width), EPS);
        assertEquals(blockZ, camera.blockZ(mouseY, height), EPS);
    }

    @Test
    void zoomIsClampedToTheSupportedRange() {
        MapCamera camera = new MapCamera(0, 0, 1);

        camera.zoomAt(1e-6, 0, 0, 100, 100);
        assertEquals(MapCamera.MIN_BLOCKS_PER_PIXEL, camera.blocksPerPixel(), EPS);

        camera.zoomAt(1e9, 0, 0, 100, 100);
        assertEquals(MapCamera.MAX_BLOCKS_PER_PIXEL, camera.blocksPerPixel(), EPS);
    }
}
