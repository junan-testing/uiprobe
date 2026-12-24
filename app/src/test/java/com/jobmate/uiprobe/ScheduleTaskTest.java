package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public class ScheduleTaskTest {

    private long at(int dayOffset, int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, dayOffset);
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, minute);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    @Test
    public void onceInFutureAndPast() {
        ScheduleTask task = new ScheduleTask();
        task.mode = ScheduleTask.MODE_ONCE;
        long now = at(0, 12, 0);
        task.triggerAt = at(0, 13, 0);
        assertEquals(at(0, 13, 0), task.nextTriggerAt(now));
        task.triggerAt = at(0, 11, 0);
        assertEquals(-1, task.nextTriggerAt(now));
    }

    @Test
    public void dailyRollsToTomorrowWhenPassed() {
        ScheduleTask task = new ScheduleTask();
        task.mode = ScheduleTask.MODE_DAILY;
        task.hour = 9;
        task.minute = 30;
        assertEquals(at(0, 9, 30), task.nextTriggerAt(at(0, 8, 0)));
        assertEquals(at(1, 9, 30), task.nextTriggerAt(at(0, 10, 0)));
    }

    @Test
    public void intervalAdvancesPastMissedRuns() {
        ScheduleTask task = new ScheduleTask();
        task.mode = ScheduleTask.MODE_INTERVAL;
        task.intervalMinutes = 60;
        long base = at(0, 9, 0);
        task.triggerAt = base;
        long now = base + 150 * 60_000L;
        assertEquals(base + 180 * 60_000L, task.nextTriggerAt(now));
    }

    @Test
    public void disabledNeverTriggersAndOnceAutoDisables() {
        ScheduleTask task = new ScheduleTask();
        task.mode = ScheduleTask.MODE_ONCE;
        task.triggerAt = at(1, 9, 0);
        task.enabled = false;
        assertEquals(-1, task.nextTriggerAt(at(0, 9, 0)));
        task.enabled = true;
        task.advanceAfterRun(at(1, 9, 0));
        assertFalse(task.enabled);
        assertTrue(task.lastRunAt > 0);
    }

    @Test
    public void jsonRoundTrip() {
        ScheduleTask task = new ScheduleTask();
        task.id = "t1";
        task.targetType = ScheduleTask.TARGET_WORKFLOW;
        task.targetId = "w1";
        task.targetName = "求职工作流";
        task.mode = ScheduleTask.MODE_DAILY;
        task.hour = 9;
        task.minute = 30;
        List<ScheduleTask> list = new ArrayList<>();
        list.add(task);
        List<ScheduleTask> parsed =
                FlowJson.schedulesFromJson(FlowJson.schedulesToJson(list));
        assertEquals(1, parsed.size());
        assertEquals("求职工作流", parsed.get(0).targetName);
        assertEquals(9, parsed.get(0).hour);
        assertTrue(parsed.get(0).enabled);
    }
}
