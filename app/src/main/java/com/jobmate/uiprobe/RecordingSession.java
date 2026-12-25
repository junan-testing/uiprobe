package com.jobmate.uiprobe;

import android.content.Context;
import android.os.SystemClock;

import java.util.UUID;

/**
 * 录制会话状态：无障碍服务写入步骤，悬浮窗与界面读取状态。
 * 每步自动存草稿，中断（被系统杀掉/锁屏）后可恢复。
 */
final class RecordingSession {
    interface Listener {
        void onRecordingChanged();
    }

    private static final Object LOCK = new Object();
    private static boolean recording;
    private static boolean paused;
    private static Flow draft;
    private static long startedAtElapsed;
    private static long pausedAccumMs;
    private static long pauseStartedElapsed;
    /** 最近一次滚动无障碍事件的时间（含 0px 伪滚动），用于过滤紧随其后的空点击。 */
    private static long lastScrollEventAt;
    private static Listener listener;
    /** 录制结束待命名保存的流程（v2.1.0 反馈 6）。 */
    private static Flow pendingFlow;
    private static Context appContext;

    private RecordingSession() {
    }

    static void setListener(Listener value) {
        synchronized (LOCK) {
            listener = value;
        }
    }

    static boolean isRecording() {
        synchronized (LOCK) {
            return recording;
        }
    }

    static boolean isPaused() {
        synchronized (LOCK) {
            return recording && paused;
        }
    }

    static boolean isActive() {
        synchronized (LOCK) {
            return recording && !paused;
        }
    }

    static int stepCount() {
        synchronized (LOCK) {
            return draft == null ? 0 : draft.steps.size();
        }
    }

    static long elapsedMs() {
        synchronized (LOCK) {
            if (!recording) {
                return 0;
            }
            long now = SystemClock.elapsedRealtime();
            long pausedMs = pausedAccumMs + (paused ? now - pauseStartedElapsed : 0);
            return Math.max(0, now - startedAtElapsed - pausedMs);
        }
    }

    static String lastStepSummary() {
        synchronized (LOCK) {
            if (draft == null || draft.steps.isEmpty()) {
                return "等待操作…";
            }
            FlowStep last = draft.steps.get(draft.steps.size() - 1);
            return FlowStep.actionLabel(last.action) + " · " + last.name;
        }
    }

    static void start(Context context, Flow resumeDraft) {
        synchronized (LOCK) {
            appContext = context.getApplicationContext();
            recording = true;
            paused = false;
            pausedAccumMs = 0;
            lastScrollEventAt = 0L;
            startedAtElapsed = SystemClock.elapsedRealtime();
            if (resumeDraft != null) {
                draft = resumeDraft;
            } else {
                draft = new Flow();
                draft.id = UUID.randomUUID().toString();
                draft.name = "未命名流程";
                draft.createdAt = System.currentTimeMillis();
                draft.updatedAt = draft.createdAt;
            }
        }
        notifyChanged();
    }

    static void pause() {
        synchronized (LOCK) {
            if (!recording || paused) {
                return;
            }
            paused = true;
            pauseStartedElapsed = SystemClock.elapsedRealtime();
        }
        notifyChanged();
    }

    static void resume() {
        synchronized (LOCK) {
            if (!recording || !paused) {
                return;
            }
            paused = false;
            pausedAccumMs += SystemClock.elapsedRealtime() - pauseStartedElapsed;
        }
        notifyChanged();
    }

    /** 结束录制，返回录好的流程（可能为空步骤），并清除草稿。 */
    static Flow stop() {
        Flow result;
        Context context;
        synchronized (LOCK) {
            result = draft;
            context = appContext;
            recording = false;
            paused = false;
            lastScrollEventAt = 0L;
            draft = null;
        }
        if (context != null) {
            FlowStore.clearDraft(context);
        }
        notifyChanged();
        return result;
    }


    /**
     * 结束录制但不入库：流程转入待保存，草稿保留，
     * 界面弹命名对话框（保存/放弃/继续录制）。
     */
    static Flow stopForSave() {
        Flow result;
        Context context;
        synchronized (LOCK) {
            result = draft;
            context = appContext;
            recording = false;
            paused = false;
            lastScrollEventAt = 0L;
            draft = null;
            pendingFlow = result;
        }
        if (context != null && result != null) {
            FlowStore.saveDraft(context, result);
        }
        notifyChanged();
        return result;
    }

    static Flow pendingFlow() {
        synchronized (LOCK) {
            return pendingFlow;
        }
    }

    /** 保存或放弃后清除待保存与草稿。 */
    static void clearPending(Context context) {
        synchronized (LOCK) {
            pendingFlow = null;
        }
        if (context != null) {
            FlowStore.clearDraft(context);
        }
    }

    /** 继续录制：把待保存流程作为草稿恢复。 */
    static Flow takePendingForResume() {
        synchronized (LOCK) {
            Flow flow = pendingFlow;
            pendingFlow = null;
            return flow;
        }
    }

    static void undoLastStep() {
        Context context;
        synchronized (LOCK) {
            if (!recording || draft == null || draft.steps.isEmpty()) {
                return;
            }
            draft.steps.remove(draft.steps.size() - 1);
            context = appContext;
            if (context != null) {
                FlowStore.saveDraft(context, draft);
            }
        }
        notifyChanged();
    }

    /** 无障碍服务喂入一步；合并规则在 RecorderLogic。 */
    static void noteScrollEvent() {
        synchronized (LOCK) {
            lastScrollEventAt = System.currentTimeMillis();
        }
    }

    static void recordStep(FlowStep step) {
        Context context;
        synchronized (LOCK) {
            if (!recording || paused || draft == null) {
                return;
            }
            if (RecorderLogic.shouldDropClick(
                    step, System.currentTimeMillis(), lastScrollEventAt)) {
                return;
            }
            if (step.id.isEmpty()) {
                step.id = UUID.randomUUID().toString();
            }
            RecorderLogic.append(draft.steps, step, System.currentTimeMillis());
            if (draft.targetPackage.isEmpty() && !step.packageName.isEmpty()) {
                draft.targetPackage = step.packageName;
            }
            draft.touch();
            context = appContext;
            if (context != null) {
                FlowStore.saveDraft(context, draft);
            }
        }
        notifyChanged();
    }

    private static void notifyChanged() {
        Listener target;
        synchronized (LOCK) {
            target = listener;
        }
        if (target != null) {
            target.onRecordingChanged();
        }
    }
}
