package com.jobmate.uiprobe;

import java.util.Calendar;

/**
 * 定时任务：到时自动回放一个流程或工作流。纯逻辑（下次触发计算可单测），
 * 调度本身在 ScheduleManager（AlarmManager）。
 */
final class ScheduleTask {
    static final String TARGET_FLOW = "flow";
    static final String TARGET_WORKFLOW = "workflow";

    static final String MODE_ONCE = "once";
    static final String MODE_DAILY = "daily";
    static final String MODE_INTERVAL = "interval";

    String id = "";
    String targetType = TARGET_FLOW;
    String targetId = "";
    /** 目标名称快照，列表展示用；目标改名后创建/编辑时刷新。 */
    String targetName = "";
    String mode = MODE_ONCE;
    /** 一次性：触发时刻；间隔：下一次触发时刻。 */
    long triggerAt;
    /** 每天：时/分。 */
    int hour;
    int minute;
    /** 间隔重复：分钟数（>=1）。 */
    int intervalMinutes = 60;
    boolean enabled = true;
    long createdAt;
    long lastRunAt;
    String lastResult = "";

    ScheduleTask copy() {
        ScheduleTask t = new ScheduleTask();
        t.id = id;
        t.targetType = targetType;
        t.targetId = targetId;
        t.targetName = targetName;
        t.mode = mode;
        t.triggerAt = triggerAt;
        t.hour = hour;
        t.minute = minute;
        t.intervalMinutes = intervalMinutes;
        t.enabled = enabled;
        t.createdAt = createdAt;
        t.lastRunAt = lastRunAt;
        t.lastResult = lastResult;
        return t;
    }

    static String modeLabel(String mode) {
        switch (mode == null ? "" : mode) {
            case MODE_DAILY:
                return "每天";
            case MODE_INTERVAL:
                return "间隔重复";
            default:
                return "一次性";
        }
    }

    /**
     * 下一次触发时刻（毫秒）；已停用或一次性已过期返回 -1。
     * 每天模式：今天的 hour:minute 已过则顺延明天。
     * 间隔模式：triggerAt 已过则按间隔推进到未来最近一次（不补跑错过的）。
     */
    long nextTriggerAt(long now) {
        if (!enabled) {
            return -1;
        }
        switch (mode) {
            case MODE_DAILY: {
                Calendar cal = Calendar.getInstance();
                cal.setTimeInMillis(now);
                cal.set(Calendar.HOUR_OF_DAY, clamp(hour, 0, 23));
                cal.set(Calendar.MINUTE, clamp(minute, 0, 59));
                cal.set(Calendar.SECOND, 0);
                cal.set(Calendar.MILLISECOND, 0);
                if (cal.getTimeInMillis() <= now) {
                    cal.add(Calendar.DAY_OF_YEAR, 1);
                }
                return cal.getTimeInMillis();
            }
            case MODE_INTERVAL: {
                long intervalMs = Math.max(1, intervalMinutes) * 60_000L;
                long next = triggerAt;
                if (next <= 0) {
                    return now + intervalMs;
                }
                while (next <= now) {
                    next += intervalMs;
                }
                return next;
            }
            default:
                return triggerAt > now ? triggerAt : -1;
        }
    }

    /** 触发后推进状态：一次性自动停用；间隔推进到下一次；每天由 nextTriggerAt 计算。 */
    void advanceAfterRun(long now) {
        lastRunAt = now;
        if (MODE_ONCE.equals(mode)) {
            enabled = false;
        } else if (MODE_INTERVAL.equals(mode)) {
            triggerAt = nextTriggerAt(now);
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
