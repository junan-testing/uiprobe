package com.jobmate.uiprobe;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * 定时任务调度：AlarmManager。Android 12+ 精确闹钟需用户授权，
 * 无权限时降级非精确并由界面明示可能延迟；小米后台限制下
 * 仍可能被延迟/拦截，创建与列表页均有提示。
 */
final class ScheduleManager {
    static final String EXTRA_TASK_ID = "task_id";
    private static final String CHANNEL_ID = "uiprobe_schedule";

    private ScheduleManager() {
    }

    static boolean canExact(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true;
        }
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return manager != null && manager.canScheduleExactAlarms();
    }

    /** 为单个任务排闹钟；返回下次触发时刻，-1 表示未排（停用/过期）。 */
    static long schedule(Context context, ScheduleTask task) {
        long next = task.nextTriggerAt(System.currentTimeMillis());
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) {
            return -1;
        }
        PendingIntent pending = pendingIntent(context, task.id);
        manager.cancel(pending);
        if (next < 0) {
            return -1;
        }
        try {
            if (canExact(context)) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending);
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending);
            }
        } catch (RuntimeException e) {
            return -1;
        }
        return next;
    }

    static void cancel(Context context, String taskId) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(pendingIntent(context, taskId));
        }
    }

    static void rescheduleAll(Context context) {
        for (ScheduleTask task : FlowStore.loadSchedules(context)) {
            schedule(context, task);
        }
    }

    private static PendingIntent pendingIntent(Context context, String taskId) {
        Intent intent = new Intent(context, ScheduleReceiver.class);
        intent.putExtra(EXTRA_TASK_ID, taskId);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(context, taskId.hashCode(), intent, flags);
    }

    /** 定时执行结果/未执行原因通知，绝不静默失败。 */
    static void notify(Context context, String title, String text) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "定时任务", NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("定时回放的执行结果与未执行原因");
            manager.createNotificationChannel(channel);
        }
        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent content = PendingIntent.getActivity(context, 7, open, flags);
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, CHANNEL_ID)
                : new Notification.Builder(context);
        Notification notification = builder
                .setSmallIcon(R.drawable.ic_clock)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(content)
                .setAutoCancel(true)
                .build();
        try {
            manager.notify((int) (System.currentTimeMillis() % 100000), notification);
        } catch (RuntimeException ignored) {
            // 通知权限未授予时界面列表仍能看到最近结果。
        }
    }
}
