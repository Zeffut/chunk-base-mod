package dev.zeffut.chunkbasemod.map;

import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeasureToolTest {

    @Test
    void twoClicksMeasureTheStraightDistanceBetweenThem() {
        MeasureTool tool = new MeasureTool();

        tool.click(-10, -10);
        assertFalse(tool.measurement().isPresent(), "one point is not a measurement yet");
        tool.click(20, 30);

        MeasureTool.Measurement measurement = tool.measurement().orElseThrow();
        assertEquals(50, measurement.distance(), 1e-9);
        assertEquals(30, measurement.dx());
        assertEquals(40, measurement.dz());
    }

    @Test
    void aMeasurementCanBeFollowedToTheMouseBeforeTheSecondClick() {
        MeasureTool tool = new MeasureTool();
        tool.click(100, 100);

        assertEquals(Optional.of(new MeasureTool.Measurement(100, 100, 103, 96)), tool.preview(103, 96));
        assertEquals(5, tool.preview(103, 96).orElseThrow().distance(), 1e-9);
    }

    @Test
    void aThirdClickStartsANewMeasurement_andClearForgetsIt() {
        MeasureTool tool = new MeasureTool();
        tool.click(0, 0);
        tool.click(3, 4);

        tool.click(7, 7);
        assertEquals(Optional.of(new MeasureTool.Point(7, 7)), tool.start());
        assertFalse(tool.measurement().isPresent());

        assertTrue(tool.clear(), "something was cleared");
        assertFalse(tool.start().isPresent());
        assertFalse(tool.clear(), "nothing left to clear");
    }
}
