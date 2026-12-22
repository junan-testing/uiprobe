package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CropMathTest {
    @Test
    public void smallControlGetsContextAndSceneAspect() {
        float[] out = new float[4];
        CropMath.crop(out, 1080, 1920, 500, 800, 530, 830, 60, 4f);

        assertTrue(out[0] >= 0 && out[1] >= 0 && out[2] <= 1080 && out[3] <= 1920);
        assertTrue(out[0] <= 500 && out[1] <= 800 && out[2] >= 530 && out[3] >= 830);
        assertEquals(4f, (out[2] - out[0]) / (out[3] - out[1]), 0.001f);
    }

    @Test
    public void wideControlClampsToScreenAndStillContainsTarget() {
        float[] out = new float[4];
        CropMath.crop(out, 1080, 1920, 40, 900, 1040, 1020, 72, 4f);

        assertEquals(0f, out[0], 0.001f);
        assertEquals(1080f, out[2], 0.001f);
        assertTrue(out[1] <= 900 && out[3] >= 1020);
    }

    @Test
    public void tallControlRemainsFullyInsideCrop() {
        float[] out = new float[4];
        CropMath.crop(out, 1080, 2400, 300, 200, 700, 2000, 72, 3f);

        assertTrue(out[0] <= 300 && out[1] <= 200 && out[2] >= 700 && out[3] >= 2000);
        assertTrue(out[0] >= 0 && out[1] >= 0 && out[2] <= 1080 && out[3] <= 2400);
    }

    @Test
    public void invalidBoundsProduceEmptyCrop() {
        float[] out = new float[4];
        CropMath.crop(out, 1080, 1920, 100, 100, 100, 200, 20, 4f);

        assertEquals(0f, out[0], 0f);
        assertEquals(0f, out[1], 0f);
        assertEquals(0f, out[2], 0f);
        assertEquals(0f, out[3], 0f);
    }
}
