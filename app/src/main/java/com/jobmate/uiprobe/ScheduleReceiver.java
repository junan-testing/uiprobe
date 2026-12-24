package com.jobmate.uiprobe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.List;

/**
 * 定时触发与开机恢复。触发时：推进下一次调度 → 校验无障碍服务 →
 * 自动回放。服务未开时发通知说明原因并记录，绝不静默失败。
 */
public final class ScheduleReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            ScheduleManager.rescheduleAll(context);
            return;
        }
        String taskId = intent.getStringExtra(ScheduleManager.EXTRA_TASK_ID);
        if (taskId == null) {
            return;
        }
        List<ScheduleTask> tasks = FlowStore.loadSchedules(context);
        ScheduleTask task = null;
        for (ScheduleTask item : tasks) {
            if (item.id.equals(taskId)) {
                task = item;
                break;
            }
        }
        if (task == null || !task.enabled) {
            return;
        }
        long now = System.currentTimeMillis();
        task.advanceAfterRun(now);
        FlowStore.saveSchedules(context, tasks);
        ScheduleManager.schedule(context, task);

        if (!UiProbeService.isRunning()) {
            OpLog.error(context, "定时任务「" + task.targetName + "」未执行：无障碍服务未开启");
            recordResult(context, task, "未执行：无障碍服务未开启");
            ScheduleManager.notify(context, "定时任务未执行",
                    "「" + task.targetName + "」到时未执行：无障碍服务未开启。"
                            + "请在 UI辅助测试中开启后重试。");
            return;
        }
        OpLog.info(context, "定时任务到时执行：「" + task.targetName + "」");
        boolean started = UiProbeService.startScheduledReplay(context, task);
        if (!started) {
            OpLog.error(context, "定时任务「" + task.targetName + "」未执行：目标不存在或正在回放");
            recordResult(context, task, "未执行：目标不存在或正在回放");
            ScheduleManager.notify(context, "定时任务未执行",
                    "「" + task.targetName + "」未执行：目标流程不存在或已有回放进行中。");
        }
    }

    static void recordResult(Context context, ScheduleTask task, String result) {
        List<ScheduleTask> tasks = FlowStore.loadSchedules(context);
        for (ScheduleTask item : tasks) {
            if (item.id.equals(task.id)) {
                item.lastResult = result;
                item.lastRunAt = System.currentTimeMillis();
            }
        }
        FlowStore.saveSchedules(context, tasks);
    }
}
