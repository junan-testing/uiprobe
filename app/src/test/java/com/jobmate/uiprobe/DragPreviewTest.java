package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DragPreviewTest {

    @Test
    public void nearestIndexPicksClosestSlotCenter() {
        int[] centers = {50, 150, 250, 350};
        assertEquals(0, DragPreview.nearestIndex(centers, 40, 2));
        assertEquals(1, DragPreview.nearestIndex(centers, 160, 0));
        assertEquals(2, DragPreview.nearestIndex(centers, 240, 0));
        assertEquals(3, DragPreview.nearestIndex(centers, 500, 0));
        assertEquals(1, DragPreview.nearestIndex(new int[0], 500, 1));
    }

    @Test
    public void shiftOnlyMovesCardsBetweenSourceAndTarget() {
        assertEquals(-300f, DragPreview.shiftFor(2, 1, 3, 300), 0.001f);
        assertEquals(-300f, DragPreview.shiftFor(3, 1, 3, 300), 0.001f);
        assertEquals(0f, DragPreview.shiftFor(4, 1, 3, 300), 0.001f);
        assertEquals(0f, DragPreview.shiftFor(1, 1, 3, 300), 0.001f);

        assertEquals(300f, DragPreview.shiftFor(1, 3, 1, 300), 0.001f);
        assertEquals(300f, DragPreview.shiftFor(2, 3, 1, 300), 0.001f);
        assertEquals(0f, DragPreview.shiftFor(0, 3, 1, 300), 0.001f);
        assertEquals(0f, DragPreview.shiftFor(0, 1, 1, 300), 0.001f);
    }
}
