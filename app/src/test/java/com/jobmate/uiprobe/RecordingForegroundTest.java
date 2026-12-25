package com.jobmate.uiprobe;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RecordingForegroundTest {
    @Test
    public void freshRecordingRecordsLaunchWhenEnteringPreviouslyUsedTarget() {
        RecordingForeground gate = new RecordingForeground();
        gate.onForeground("com.demo.target");

        gate.reset("com.jobmate.uiprobe");

        assertTrue(gate.onForeground("com.demo.target"));
    }

    @Test
    public void repeatedWindowEventsForSamePackageDoNotAddLaunchSteps() {
        RecordingForeground gate = new RecordingForeground();
        gate.reset("com.jobmate.uiprobe");

        assertTrue(gate.onForeground("com.demo.target"));
        assertFalse(gate.onForeground("com.demo.target"));
        assertFalse(gate.onForeground("com.demo.target"));
    }

    @Test
    public void switchingToAnotherForegroundPackageRecordsLaunch() {
        RecordingForeground gate = new RecordingForeground();
        gate.reset("com.demo.target");

        assertTrue(gate.onForeground("com.android.settings"));
        assertTrue(gate.onForeground("com.demo.target"));
    }

    @Test
    public void startingInsideTargetDoesNotRecordAnImmediateLaunch() {
        RecordingForeground gate = new RecordingForeground();
        gate.reset("com.demo.target");

        assertFalse(gate.onForeground("com.demo.target"));
        assertTrue(gate.onForeground("com.demo.other"));
    }
}
