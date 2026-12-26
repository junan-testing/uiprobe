package com.jobmate.uiprobe;

import android.accessibilityservice.AccessibilityService;
import android.annotation.TargetApi;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class UiProbeService extends AccessibilityService {
    private static UiProbeService instance;

    private static final int MAX_NODES = 600;
    private static final int MAX_DEPTH = 40;
    private static final long SCREENSHOT_INTERVAL_MS = 1100;
    private static final int MAX_SHOT_WIDTH = 1080;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> ignoredPackages = new HashSet<>();
    private boolean captureScheduled;
    private boolean shotInFlight;
    private String shotKeyInFlight;
    private String failedShotKey;
    private String queuedShotKey;
    private String queuedShotPackage;
    private long lastShotAt;

    private final Runnable captureTask = () -> {
        captureScheduled = false;
        capture();
    };

    private final Runnable shotTask = this::requestScreenshot;

    private OverlayController overlay;
    private final RecordingForeground recordingForeground = new RecordingForeground();
    private Set<String> inputMethodPackages = new HashSet<>();

    static boolean isRunning() {
        return instance != null;
    }

    /** 显示悬浮球（探查/录制双模块）。服务连接或界面点「显示悬浮窗」时调用。 */
    /** 设置页改主题/不透明度后，悬浮窗实时生效。 */
    static void applyAppearance() {
        if (instance != null && instance.overlay != null) {
            instance.overlay.refreshAppearance();
        }
    }

    static boolean showOverlay() {
        if (instance == null) {
            return false;
        }
        instance.ensureOverlay();
        return instance.overlay != null && instance.overlay.isAttached();
    }

    static boolean isOverlayShown() {
        return instance != null && instance.overlay != null
                && instance.overlay.isAttached();
    }

    private void ensureOverlay() {
        if (overlay == null) {
            overlay = new OverlayController(this, new OverlayController.Callback() {
                @Override
                public void onStartRecording() {
                    startRecordingInternal(null);
                }

                @Override
                public void onStopRecording() {
                    finishRecording();
                }

                @Override
                public void onFreezeProbe() {
                    freezeProbe();
                }

                @Override
                public void onClearProbe() {
                    UiSnapshot.clearProbe();
                    Feedback.toast(UiProbeService.this, "已清除探查，恢复实时探查");
                    capture();
                }

                @Override
                public void onOpenProbePage() {
                    openMain(MainActivity.EXTRA_OPEN_PROBE);
                    Feedback.toast(UiProbeService.this,
                            UiSnapshot.freezeState().isFrozen()
                                    ? "已打开冻结探查详情" : "已打开探查页");
                }

                @Override
                public void onReplayPauseToggle() {
                    if (replayEngine == null) {
                        return;
                    }
                    if (replayEngine.isPaused()) {
                        replayEngine.resume();
                        Feedback.toast(UiProbeService.this, "继续回放");
                    } else {
                        replayEngine.pause();
                        Feedback.toast(UiProbeService.this, "已暂停回放");
                    }
                }

                @Override
                public void onReplayStop() {
                    if (replayEngine != null) {
                        replayEngine.stopByUser();
                    }
                }

                @Override
                public void onStartReplay(String flowId) {
                    startReplayFromOverlay(flowId);
                }
            });
        }
        overlay.show();
    }

    private void openMain(String extra) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (extra != null) {
            intent.putExtra(extra, true);
        }
        try {
            startActivity(intent);
        } catch (RuntimeException e) {
            Feedback.toastLong(this, "打开界面失败，请手动打开 UI探针");
        }
    }

    /** 从界面开始录制：需要无障碍服务在运行，悬浮窗权限另行校验。 */
    static boolean startRecording(android.content.Context context, Flow resumeDraft) {
        if (instance == null) {
            return false;
        }
        instance.startRecordingInternal(resumeDraft);
        return true;
    }

    private void startRecordingInternal(Flow resumeDraft) {
        if (replayEngine != null && replayEngine.isRunning()) {
            Feedback.toast(this, "回放进行中，先停止回放再录制");
            return;
        }
        refreshInputMethodPackages();
        boolean freshRecording = resumeDraft == null;
        RecordingSession.start(this, resumeDraft);
        if (freshRecording) {
            // 从主界面开始录制时当前前台是本应用；清掉上次录制残留的目标包，
            // 这样用户进入目标应用时才会记录“启动应用”步骤。
            recordingForeground.reset(packageOf(getRootInActiveWindow()));
        }
        ensureOverlay();
        if (overlay != null) {
            overlay.clearNotice();
        }
        OpLog.info(this, resumeDraft != null ? "继续录制" : "开始录制");
        Feedback.toast(this, resumeDraft != null
                ? "继续录制，切到目标应用操作" : "开始录制，切到目标应用操作");
    }

    /** 录制结束：转待保存并打开命名对话框，不直接入库。 */
    private void finishRecording() {
        Flow flow = RecordingSession.stopForSave();
        if (flow == null || flow.steps.isEmpty()) {
            RecordingSession.clearPending(this);
            OpLog.warn(this, "录制结束但没有步骤，未保存");
            Feedback.toastLong(this, "没有录到步骤，未保存");
            return;
        }
        if (overlay != null) {
            overlay.showNotice("录制结束，共 " + flow.steps.size() + " 步，请命名保存");
        }
        OpLog.info(this, "录制结束，共 " + flow.steps.size() + " 步，等待命名保存");
        Feedback.toast(this, "录制结束，共 " + flow.steps.size() + " 步，请命名保存");
        openMain(MainActivity.EXTRA_SAVE_RECORDING);
    }

    /** 冻结当前页探查：捕获一次后锁定，页面变化不再刷新。 */
    private void freezeProbe() {
        UiSnapshot.beginFreezeCapture();
        capture();
        UiSnapshot.freezeNow();
        UiSnapshot.State state = UiSnapshot.state();
        OpLog.info(this, "冻结探查：" + state.packageName + " · " + state.nodes.size() + " 个控件");
        Feedback.toast(this, state.packageName.isEmpty()
                ? "已冻结，但当前页没有可读控件"
                : "已冻结探查：" + state.packageName + " · " + state.nodes.size() + " 个控件");
        if (overlay != null) {
            overlay.show();
        }
    }

    // ---------- 回放 ----------

    private ReplayEngine replayEngine;
    private String replayScheduleTaskId;

    static boolean isReplaying() {
        return instance != null && instance.replayEngine != null
                && instance.replayEngine.isRunning();
    }

    private void startReplayFromOverlay(String flowId) {
        if (replayEngine != null && replayEngine.isRunning()) {
            Feedback.toast(this, "已有回放进行中");
            return;
        }
        if (RecordingSession.isRecording()) {
            Feedback.toast(this, "录制进行中，先停止录制再回放");
            return;
        }
        Flow target = null;
        for (Flow flow : FlowStore.loadFlows(this)) {
            if (flow.id.equals(flowId)) {
                target = flow;
                break;
            }
        }
        if (target == null) {
            Feedback.toastLong(this, "没有找到这条流程");
            return;
        }
        List<FlowStep> steps = new ArrayList<>();
        for (FlowStep step : target.steps) {
            if (step.enabled) {
                steps.add(step);
            }
        }
        if (steps.isEmpty()) {
            Feedback.toastLong(this, "这条流程没有启用的步骤");
            return;
        }
        startReplayInternal(target.name, steps, new HashMap<>(), null);
    }

    /** 界面发起回放：steps 为已展开的启用步骤。 */
    static boolean startReplay(String title, List<FlowStep> steps, Map<String, String> vars) {
        if (instance == null) {
            return false;
        }
        return instance.startReplayInternal(title, steps, vars, null);
    }

    /** 定时任务发起回放：展开流程/工作流，密码变量会在回放中弹输入。 */
    static boolean startScheduledReplay(android.content.Context context, ScheduleTask task) {
        if (instance == null || isReplaying()) {
            return false;
        }
        List<Flow> flows = FlowStore.loadFlows(context);
        List<FlowStep> steps;
        String title;
        if (ScheduleTask.TARGET_WORKFLOW.equals(task.targetType)) {
            Workflow target = null;
            for (Workflow workflow : FlowStore.loadWorkflows(context)) {
                if (workflow.id.equals(task.targetId)) {
                    target = workflow;
                    break;
                }
            }
            if (target == null) {
                return false;
            }
            steps = Workflow.expand(target, flows).steps;
            title = target.name;
        } else {
            Flow target = null;
            for (Flow flow : flows) {
                if (flow.id.equals(task.targetId)) {
                    target = flow;
                    break;
                }
            }
            if (target == null) {
                return false;
            }
            steps = new ArrayList<>();
            for (FlowStep step : target.steps) {
                if (step.enabled) {
                    steps.add(step);
                }
            }
            title = target.name;
        }
        if (steps.isEmpty()) {
            return false;
        }
        ScheduleManager.notify(context, "定时任务开始执行", "正在回放「" + title + "」");
        return instance.startReplayInternal(title, steps, new HashMap<>(), task.id);
    }

    private boolean startReplayInternal(String title, List<FlowStep> steps,
                                        Map<String, String> vars, String scheduleTaskId) {
        if (replayEngine != null && replayEngine.isRunning()) {
            Feedback.toast(this, "已有回放进行中");
            return false;
        }
        if (RecordingSession.isRecording()) {
            Feedback.toast(this, "录制进行中，先停止录制再回放");
            return false;
        }
        refreshInputMethodPackages();
        int beforeCleanup = steps.size();
        steps = ReplayLogic.prepareForReplay(steps, inputMethodPackages);
        if (steps.isEmpty()) {
            Feedback.toastLong(this, "清理无效步骤后没有可回放内容");
            return false;
        }
        int cleaned = beforeCleanup - steps.size();
        if (cleaned > 0) {
            OpLog.info(this, "回放前跳过 " + cleaned + " 个无效或输入法步骤");
            Feedback.toast(this, "已跳过 " + cleaned + " 个无效或输入法步骤");
        }
        ensureOverlay();
        if (overlay != null) {
            overlay.clearNotice();
        }
        replayScheduleTaskId = scheduleTaskId;
        replayEngine = new ReplayEngine(new ReplayEngine.Host() {
            @Override
            public List<AccessibilityNodeInfo> roots() {
                ArrayList<AccessibilityNodeInfo> roots = new ArrayList<>();
                AccessibilityNodeInfo active = getRootInActiveWindow();
                if (active != null) {
                    roots.add(active);
                }
                List<AccessibilityWindowInfo> windows = getWindows();
                if (windows != null) {
                    for (AccessibilityWindowInfo window : windows) {
                        int type = window.getType();
                        if (type == AccessibilityWindowInfo.TYPE_APPLICATION
                                || type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                            AccessibilityNodeInfo root = window.getRoot();
                            if (root != null && root != active) {
                                roots.add(root);
                            }
                        }
                    }
                }
                return roots;
            }

            @Override
            public Rect appWindowBounds() {
                return currentAppWindowBounds();
            }

            @Override
            public boolean dispatchGesture(android.accessibilityservice.GestureDescription gesture,
                                           GestureResultCallback callback) {
                return UiProbeService.this.dispatchGesture(gesture, callback, handler);
            }

            @Override
            public boolean globalBack() {
                return performGlobalAction(GLOBAL_ACTION_BACK);
            }

            @Override
            public boolean launchPackage(String packageName) {
                Intent intent = getPackageManager().getLaunchIntentForPackage(packageName);
                if (intent == null) {
                    return false;
                }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(intent);
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            }

            @Override
            public boolean launchActivity(String packageName, String activity) {
                if (activity == null || activity.trim().isEmpty()) {
                    return launchPackage(packageName);
                }
                String cls = activity.trim();
                if (cls.startsWith(".")) {
                    cls = packageName + cls;
                }
                Intent intent = new Intent();
                intent.setClassName(packageName, cls);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(intent);
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            }

            @Override
            public boolean performGlobal(int action) {
                return UiProbeService.this.performGlobalAction(action);
            }

            @Override
            public void hideKeyboard() {
                List<AccessibilityWindowInfo> windows = getWindows();
                if (windows == null) {
                    return;
                }
                for (AccessibilityWindowInfo window : windows) {
                    if (window != null
                            && window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                        performGlobalAction(GLOBAL_ACTION_BACK);
                        return;
                    }
                }
            }

            @Override
            public boolean volumeKey(boolean up) {
                AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (audio == null) {
                    return false;
                }
                try {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            up ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                            AudioManager.FLAG_SHOW_UI);
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            }

            @Override
            public boolean uninstallPackage(String packageName) {
                try {
                    Intent intent = new Intent(Intent.ACTION_DELETE,
                            Uri.parse("package:" + packageName));
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            }

            @Override
            public String currentWindowClass() {
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root == null) {
                    return "";
                }
                CharSequence pkg = root.getPackageName();
                CharSequence cls = root.getClassName();
                return (pkg == null ? "" : pkg.toString()) + "/"
                        + (cls == null ? "" : cls.toString());
            }

            @Override
            public List<FlowStep> resolveSubflow(String flowId) {
                for (Flow flow : FlowStore.loadFlows(UiProbeService.this)) {
                    if (!flow.id.equals(flowId)) {
                        continue;
                    }
                    List<FlowStep> steps = new ArrayList<>();
                    for (FlowStep step : flow.steps) {
                        if (step.enabled) {
                            steps.add(step.copy());
                        }
                    }
                    return steps;
                }
                return null;
            }

            @Override
            public void onProgress(int index, int total, FlowStep step, String status) {
                if (overlay != null) {
                    overlay.setReplayState(index, total,
                            FlowStep.actionLabel(step.action) + " · " + step.name,
                            status, replayEngine != null && replayEngine.isPaused());
                }
            }

            @Override
            public void onFailurePrompt(FlowStep step, String reason,
                                        ReplayEngine.Decision decision) {
                OpLog.error(UiProbeService.this, "回放暂停：" + reason);
                Feedback.toastLong(UiProbeService.this, "回放暂停：" + reason);
                if (overlay != null) {
                    overlay.showFailurePrompt(step.name, reason, decision);
                }
            }

            @Override
            public void onVariablePrompt(String name, boolean password,
                                         ReplayEngine.ValueCallback callback) {
                if (overlay != null) {
                    overlay.showVariablePrompt(name, password, callback);
                } else {
                    callback.onCancel();
                }
            }

            @Override
            public void onFinished(String replayTitle, List<String> lines, boolean allOk) {
                FlowStore.saveReplayRecord(UiProbeService.this, replayTitle, lines);
                String summary = allOk
                        ? "回放完成，全部 " + lines.size() + " 步成功"
                        : "回放结束，有步骤未成功，详情见流程页";
                OpLog.append(UiProbeService.this, allOk ? OpLog.INFO : OpLog.ERROR,
                        "回放「" + replayTitle + "」" + summary);
                Feedback.toastLong(UiProbeService.this, summary);
                if (overlay != null) {
                    overlay.finishReplay();
                }
                if (replayScheduleTaskId != null) {
                    ScheduleTask marker = new ScheduleTask();
                    marker.id = replayScheduleTaskId;
                    ScheduleReceiver.recordResult(UiProbeService.this, marker,
                            allOk ? "执行成功 · " + lines.size() + " 步" : "执行结束，有失败步");
                    ScheduleManager.notify(UiProbeService.this,
                            allOk ? "定时任务执行成功" : "定时任务执行结束",
                            "「" + replayTitle + "」" + summary);
                    replayScheduleTaskId = null;
                }
            }
        });
        OpLog.info(this, "开始回放「" + title + "」，共 " + steps.size() + " 步");
        Feedback.toast(this, "开始回放「" + title + "」，共 " + steps.size() + " 步");
        replayEngine.start(title, steps, vars);
        return true;
    }

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        ResolveInfo resolver = getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        if (resolver != null && resolver.activityInfo != null) {
            ignoredPackages.add(resolver.activityInfo.packageName);
        }
        ensureOverlay();
        ScheduleManager.rescheduleAll(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) {
            return;
        }
        int type = event.getEventType();
        if (RecordingSession.isActive()) {
            handleRecordingEvent(event, type);
        }
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
                && type != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            return;
        }
        if (captureScheduled) {
            return;
        }
        captureScheduled = true;
        handler.postDelayed(captureTask, 150);
    }

    /** 返回键录制：只记录不消费，按键照常传给目标应用。 */
    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (RecordingSession.isActive() && event.getAction() == KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0) {
            int keyCode = event.getKeyCode();
            if (keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || keyCode == KeyEvent.KEYCODE_SEARCH) {
                if (hasFocusedEditable()) {
                    recordImeEnter();
                }
                return super.onKeyEvent(event);
            }
            if (keyCode == KeyEvent.KEYCODE_BACK) {
            FlowStep step = new FlowStep();
            step.action = FlowStep.ACTION_BACK;
            step.name = "返回";
            step.packageName = recordingForeground.current();
            step.createdAt = System.currentTimeMillis();
            RecordingSession.recordStep(step);
            }
        }
        return super.onKeyEvent(event);
    }

    private boolean hasFocusedEditable() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return false;
        }
        AccessibilityNodeInfo focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focus == null) {
            return false;
        }
        CharSequence cls = focus.getClassName();
        return focus.isEditable()
                || (cls != null && (cls.toString().contains("EditText")
                || cls.toString().contains("AutoCompleteTextView")));
    }

    /**
     * Android 输入法回车多数走 InputConnection.performEditorAction，不会产生普通按键事件。
     * 尽力捕获键盘无障碍点击和部分硬件/IME 按键；流程里也提供手动「回车」步骤可补。
     */
    private void recordImeEnter() {
        FlowStep step = new FlowStep();
        step.action = FlowStep.ACTION_IME_ENTER;
        step.name = "回车";
        step.packageName = recordingForeground.current();
        step.createdAt = System.currentTimeMillis();
        RecordingSession.recordStep(step);
    }

    private boolean isImeEnterClick(AccessibilityEvent event) {
        StringBuilder label = new StringBuilder();
        AccessibilityNodeInfo source = event.getSource();
        if (source != null) {
            if (source.getText() != null) {
                label.append(NameSet.clean(source.getText())).append(' ');
            }
            if (source.getContentDescription() != null) {
                label.append(NameSet.clean(source.getContentDescription())).append(' ');
            }
            if (source.getViewIdResourceName() != null) {
                label.append(source.getViewIdResourceName()).append(' ');
            }
        }
        if (!event.getText().isEmpty() && event.getText().get(0) != null) {
            label.append(NameSet.clean(event.getText().get(0))).append(' ');
        }
        String probe = label.toString().toLowerCase(Locale.ROOT);
        return probe.contains("回车") || probe.contains("搜索") || probe.contains("完成")
                || probe.contains("前往") || probe.contains("发送")
                || probe.contains("下一项") || probe.contains("enter")
                || probe.contains("search") || probe.contains("done")
                || probe.contains("send") || probe.contains("next")
                || probe.contains("return") || probe.trim().equals("go");
    }

    private void handleRecordingEvent(AccessibilityEvent event, int type) {
        CharSequence pkg = event.getPackageName();
        String packageName = pkg == null ? "" : pkg.toString();
        if (isIgnored(packageName)) {
            return;
        }
        if (inputMethodPackages.contains(packageName)) {
            if (type == AccessibilityEvent.TYPE_VIEW_CLICKED && isImeEnterClick(event)) {
                recordImeEnter();
            }
            return;
        }
        switch (type) {
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                // MIUI 等系统的插件/弹层不是用户可启动的应用；若不跳过，会误生成
                // 「启动 miui.systemui.plugin」，返回目标应用时还会重复生成启动步骤。
                if (!isLaunchableApp(packageName)) {
                    break;
                }
                if (recordingForeground.onForeground(packageName)) {
                    FlowStep launch = new FlowStep();
                    launch.action = FlowStep.ACTION_LAUNCH;
                    launch.name = "启动 " + packageName;
                    launch.packageName = packageName;
                    launch.inputText = packageName;
                    launch.createdAt = System.currentTimeMillis();
                    RecordingSession.recordStep(launch);
                    // 系统可能弹出“允许打开其他应用”确认；自动留出几秒人工同意。
                    RecordingSession.recordStep(FlowStep.launchApprovalWait(packageName));
                }
                break;
            case AccessibilityEvent.TYPE_VIEW_CLICKED:
                RecordingSession.recordStep(stepFromEvent(event, FlowStep.ACTION_CLICK));
                break;
            case AccessibilityEvent.TYPE_VIEW_LONG_CLICKED:
                RecordingSession.recordStep(stepFromEvent(event, FlowStep.ACTION_LONG_CLICK));
                break;
            case AccessibilityEvent.TYPE_VIEW_SCROLLED: {
                RecordingSession.noteScrollEvent();
                FlowStep step = stepFromEvent(event, FlowStep.ACTION_SCROLL);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    if (event.getScrollDeltaX() == 0 && event.getScrollDeltaY() == 0) {
                        return;
                    }
                    step.inputText = RecorderLogic.scrollNote(
                            event.getScrollDeltaX(), event.getScrollDeltaY());
                } else {
                    step.inputText = "滑动";
                }
                RecordingSession.recordStep(step);
                break;
            }
            case AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED: {
                AccessibilityNodeInfo source = event.getSource();
                boolean password = source != null && source.isPassword();
                FlowStep step = stepFromEvent(event, FlowStep.ACTION_INPUT);
                CharSequence text = event.getText().isEmpty() ? null : event.getText().get(0);
                step.inputText = FlowStep.recordedInput(
                        password, text == null ? "" : text.toString());
                step.name = "输入" + (step.componentName.isEmpty()
                        ? "" : " " + step.componentName);
                RecordingSession.recordStep(step);
                break;
            }
            default:
                break;
        }
    }

    /**
     * 点击瞬间从事件 source 捕获节点信息；source 为空或无可用定位时
     * 记为坐标步并标「需补定位」，不丢弃。
     */
    private FlowStep stepFromEvent(AccessibilityEvent event, String action) {
        FlowStep step = new FlowStep();
        step.action = action;
        step.createdAt = System.currentTimeMillis();
        CharSequence pkg = event.getPackageName();
        step.packageName = pkg == null ? "" : pkg.toString();

        AccessibilityNodeInfo source = event.getSource();
        String text = "";
        String hint = "";
        boolean editableSource = false;
        if (source != null) {
            Rect bounds = new Rect();
            source.getBoundsInScreen(bounds);
            step.left = bounds.left;
            step.top = bounds.top;
            step.right = bounds.right;
            step.bottom = bounds.bottom;
            if (!source.isPassword() && source.getText() != null) {
                text = NameSet.clean(source.getText());
            }
            step.description = NameSet.clean(source.getContentDescription());
            String id = source.getViewIdResourceName();
            step.resourceId = id == null ? "" : id.trim();
            CharSequence cls = source.getClassName();
            step.className = cls == null ? "" : cls.toString();
            editableSource = source.isEditable();
            hint = NameSet.clean(source.getHintText());
            if (FlowStep.ACTION_INPUT.equals(action)) {
                step.componentName = !step.description.isEmpty() ? step.description
                        : !hint.isEmpty() ? hint
                        : !step.resourceId.isEmpty() ? shortId(step.resourceId)
                        : text;
            } else {
                step.componentName = !step.description.isEmpty() ? step.description
                        : !text.isEmpty() ? text
                        : !hint.isEmpty() ? hint
                        : shortId(step.resourceId);
            }
        }
        if (text.isEmpty() && !event.getText().isEmpty()
                && !FlowStep.ACTION_INPUT.equals(action)) {
            text = NameSet.clean(event.getText().get(0));
            if (step.componentName.isEmpty()) {
                step.componentName = text;
            }
        }
        // 输入框/可编辑控件不能拿“刚输入的当前值”做定位：回放时内容通常已经变化。
        boolean stableEditableTarget = FlowStep.ACTION_INPUT.equals(action)
                || (editableSource && (FlowStep.ACTION_CLICK.equals(action)
                || FlowStep.ACTION_LONG_CLICK.equals(action)));
        String[] locator = stableEditableTarget
                ? FlowStep.defaultInputLocator(step.description, step.resourceId)
                : FlowStep.defaultLocator(text, step.description, step.resourceId);
        step.locatorMode = locator[0];
        step.locatorValue = locator[1];
        step.defaultLocatorMode = locator[0];
        step.defaultLocatorValue = locator[1];
        step.needsLocator = FlowStep.LOC_NONE.equals(locator[0])
                && (FlowStep.ACTION_CLICK.equals(action)
                || FlowStep.ACTION_LONG_CLICK.equals(action)
                || FlowStep.ACTION_INPUT.equals(action));
        step.name = step.componentName.isEmpty()
                ? FlowStep.actionLabel(action) + (step.needsLocator ? "（需补定位）" : "")
                : step.componentName;
        if (FlowStep.ACTION_CLICK.equals(action)
                || FlowStep.ACTION_LONG_CLICK.equals(action)
                || FlowStep.ACTION_INPUT.equals(action)) {
            populateCandidates(step, text, FlowStep.ACTION_INPUT.equals(action));
        }
        if ((FlowStep.ACTION_CLICK.equals(action)
                || FlowStep.ACTION_LONG_CLICK.equals(action)) && step.hasBounds()) {
            captureCoordinateRatio(step);
            if (step.effectiveCandidates().isEmpty() && source != null) {
                captureAnchor(step, source);
            }
        }
        return step;
    }

    /** 录制时即生成多条候选，换机型后优先按候选顺序找，而不是只尝试录制时的第一项。 */
    private static void populateCandidates(FlowStep step, String text, boolean input) {
        RecorderLogic.addRecordedCandidates(step, text, input);
    }

    /** 用 A11y 节点的屏幕 bounds 相对当前应用窗口计算比例兜底。 */
    private void captureCoordinateRatio(FlowStep step) {
        Rect window = currentAppWindowBounds();
        if (window == null || window.width() <= 0 || window.height() <= 0
                || !step.hasBounds()) {
            return;
        }
        float x = ((step.left + step.right) / 2f - window.left) / window.width();
        float y = ((step.top + step.bottom) / 2f - window.top) / window.height();
        if (x < 0f || x > 1f || y < 0f || y > 1f) {
            return;
        }
        step.coordinateSpace = FlowStep.SPACE_APP_WINDOW;
        step.coordinateXRatio = x;
        step.coordinateYRatio = y;
        step.referenceOrientation = window.width() <= window.height()
                ? "portrait" : "landscape";
    }

    /**
     * 纯图标控件没有可用 locator 时，向上找带稳定 resource-id/描述/文本的父容器，
     * 记录“在父容器内的比例位置”，作为语义定位失败后的锚点兜底。
     */
    private void captureAnchor(FlowStep step, AccessibilityNodeInfo source) {
        Rect click = new Rect();
        source.getBoundsInScreen(click);
        if (click.width() <= 0 || click.height() <= 0) {
            return;
        }
        AccessibilityNodeInfo parent = source.getParent();
        for (int depth = 0; parent != null && depth < 4; depth++) {
            Rect bounds = new Rect();
            parent.getBoundsInScreen(bounds);
            if (bounds.width() > 0 && bounds.height() > 0
                    && bounds.contains(click.centerX(), click.centerY())) {
                String id = parent.getViewIdResourceName();
                id = id == null ? "" : id.trim();
                String desc = NameSet.clean(parent.getContentDescription());
                String text = parent.getText() == null
                        ? "" : NameSet.clean(parent.getText());
                String mode = "";
                String value = "";
                if (!id.isEmpty()) {
                    mode = FlowStep.LOC_RESOURCE_ID;
                    value = id;
                } else if (!desc.isEmpty()) {
                    mode = FlowStep.LOC_DESCRIPTION;
                    value = desc;
                } else if (!text.isEmpty()) {
                    mode = FlowStep.LOC_TEXT;
                    value = text;
                }
                if (FlowStep.isLocatorUsable(mode, value)) {
                    step.anchorMode = mode;
                    step.anchorValue = value;
                    step.anchorXRatio = (click.centerX() - bounds.left)
                            / (float) bounds.width();
                    step.anchorYRatio = (click.centerY() - bounds.top)
                            / (float) bounds.height();
                    return;
                }
            }
            parent = parent.getParent();
        }
    }

    /** 当前活动应用窗口（不是整块屏幕），用于录音比例与回放兜底。 */
    Rect currentAppWindowBounds() {
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (active != null) {
            Rect bounds = new Rect();
            active.getBoundsInScreen(bounds);
            if (bounds.width() > 0 && bounds.height() > 0) {
                return bounds;
            }
        }
        List<AccessibilityWindowInfo> windows = getWindows();
        if (windows != null) {
            for (AccessibilityWindowInfo window : windows) {
                if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION
                        && window.isActive()) {
                    Rect bounds = new Rect();
                    window.getBoundsInScreen(bounds);
                    if (bounds.width() > 0 && bounds.height() > 0) {
                        return bounds;
                    }
                }
            }
        }
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        return new Rect(0, 0, metrics.widthPixels, metrics.heightPixels);
    }

    private static String shortId(String resourceId) {
        if (resourceId == null || resourceId.isEmpty()) {
            return "";
        }
        int slash = resourceId.lastIndexOf('/');
        return slash >= 0 ? resourceId.substring(slash + 1) : resourceId;
    }

    @Override
    public void onInterrupt() {
        stopPendingWork();
    }

    @Override
    public void onDestroy() {
        stopPendingWork();
        if (overlay != null) {
            overlay.hide();
            overlay = null;
        }
        if (instance == this) {
            instance = null;
        }
        super.onDestroy();
    }

    private void stopPendingWork() {
        handler.removeCallbacks(captureTask);
        handler.removeCallbacks(shotTask);
        captureScheduled = false;
        queuedShotKey = null;
        queuedShotPackage = null;
    }

    private void capture() {
        AccessibilityNodeInfo active = getRootInActiveWindow();
        String activePackage = packageOf(active);
        if (isIgnored(activePackage)) {
            cancelQueuedShot();
            return;
        }

        List<AccessibilityWindowInfo> windows = getWindows();
        String target = activePackage;
        if (target == null && windows != null) {
            for (AccessibilityWindowInfo window : windows) {
                if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) {
                    continue;
                }
                target = packageOf(window.getRoot());
                if (target != null) {
                    break;
                }
            }
        }
        if (target == null) {
            return;
        }
        if (isIgnored(target)) {
            cancelQueuedShot();
            return;
        }

        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        Rect screen = new Rect(0, 0, width, height);
        LinkedHashMap<String, UiNode> unique = new LinkedHashMap<>();
        int[] count = {0};

        walk(active, unique, 0, count, screen);
        if (windows != null) {
            for (AccessibilityWindowInfo window : windows) {
                if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) {
                    continue;
                }
                AccessibilityNodeInfo root = window.getRoot();
                if (root != null && target.equals(packageOf(root))) {
                    walk(root, unique, 0, count, screen);
                }
            }
        }

        ArrayList<UiNode> nodes = new ArrayList<>(unique.values());
        if (!UiSnapshot.freezeState().isFrozen()) {
            try {
                attachLocators(nodes, active, windows, target, width, height);
            } catch (RuntimeException error) {
                // 定位候选是探查增强项，失败时保留原有控件列表。
                Log.w("UiProbe", "locator generation failed", error);
            }
        }
        String key = makeKey(target, width, height, nodes);
        if (UiSnapshot.publishNodes(target, nodes, width, height, key)) {
            failedShotKey = null;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                && !UiSnapshot.freezeState().isFrozen()
                && UiSnapshot.needsScreenshot(key)
                && !key.equals(shotKeyInFlight)
                && !key.equals(failedShotKey)) {
            queueShot(key, target);
        }
    }

    private boolean isIgnored(String packageName) {
        return packageName != null
                && (getPackageName().equals(packageName)
                || "com.android.systemui".equals(packageName)
                || ReplayLogic.isSystemOverlayPackage(packageName)
                || ignoredPackages.contains(packageName));
    }

    /** 只有带 Launcher 入口的包才记为“启动应用”，系统插件/弹层不记。 */
    private boolean isLaunchableApp(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return false;
        }
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(packageName);
            return launch != null && launch.getComponent() != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void refreshInputMethodPackages() {
        HashSet<String> packages = new HashSet<>();
        InputMethodManager manager =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (manager != null) {
            List<InputMethodInfo> methods = manager.getEnabledInputMethodList();
            if (methods != null) {
                for (InputMethodInfo method : methods) {
                    if (method != null && method.getPackageName() != null) {
                        packages.add(method.getPackageName());
                    }
                }
            }
        }
        inputMethodPackages = packages;
    }

    private void walk(
            AccessibilityNodeInfo node, LinkedHashMap<String, UiNode> unique,
            int depth, int[] count, Rect screen
    ) {
        if (node == null || depth > MAX_DEPTH || count[0] >= MAX_NODES) {
            return;
        }
        count[0]++;

        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (Rect.intersects(bounds, screen)) {
            CharSequence text = node.isPassword() ? null : node.getText();
            CharSequence className = node.getClassName();
            UiNode item = UiNode.from(
                    text,
                    node.getContentDescription(),
                    node.getHintText(),
                    node.getViewIdResourceName(),
                    className == null ? null : className.toString(),
                    node.isEditable(),
                    node.isClickable(),
                    bounds.left,
                    bounds.top,
                    bounds.right,
                    bounds.bottom
            );
            if (item != null) {
                unique.putIfAbsent(item.key(), item);
            }
        }

        int children = node.getChildCount();
        for (int i = 0; i < children && count[0] < MAX_NODES; i++) {
            walk(node.getChild(i), unique, depth + 1, count, screen);
        }
    }

    private static String packageOf(AccessibilityNodeInfo node) {
        if (node == null) {
            return null;
        }
        CharSequence value = node.getPackageName();
        return value == null ? null : value.toString();
    }

    /**
     * 额外遍历一次当前包名的应用窗口来建立完整树，用于祖先上下文和唯一性判断。
     * 显示用控件列表仍走原来的 walk，避免这层增强改变既有筛选与排序。
     */
    private void attachLocators(
            List<UiNode> nodes, AccessibilityNodeInfo active,
            List<AccessibilityWindowInfo> windows, String target, int width, int height
    ) {
        if (nodes.isEmpty()) {
            return;
        }
        ProbeTree tree = new ProbeTree();
        Map<String, ProbeTree.Node> byKey = new HashMap<>();
        int[] treeCount = {0};
        Rect screen = new Rect(0, 0, width, height);
        int activeWindowId = active == null ? -1 : active.getWindowId();

        if (active != null) {
            addTreeNode(active, tree, null, 0, treeCount, byKey, screen);
        }
        if (windows != null) {
            for (AccessibilityWindowInfo window : windows) {
                if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) {
                    continue;
                }
                if (active != null && window.getId() == activeWindowId) {
                    continue;
                }
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null || !target.equals(packageOf(root))) {
                    continue;
                }
                addTreeNode(root, tree, null, 0, treeCount, byKey, screen);
            }
        }

        LocatorBuilder builder = new LocatorBuilder(tree);
        for (UiNode node : nodes) {
            ProbeTree.Node treeNode = byKey.get(node.key());
            if (treeNode == null) {
                continue;
            }
            UiLocator locator = builder.build(treeNode);
            if (locator != null) {
                node.attachLocator(locator);
            }
        }
    }

    private void addTreeNode(
            AccessibilityNodeInfo node, ProbeTree tree, ProbeTree.Node parent, int childIndex,
            int[] count, Map<String, ProbeTree.Node> byKey, Rect screen
    ) {
        if (node == null || count[0] >= MAX_NODES) {
            return;
        }
        int depth = parent == null ? 0 : parent.depth + 1;
        if (depth > MAX_DEPTH) {
            return;
        }
        count[0]++;

        boolean editable = node.isEditable();
        CharSequence rawText = node.isPassword() ? null : node.getText();
        CharSequence rawDescription = node.getContentDescription();
        CharSequence rawHint = node.getHintText();
        CharSequence rawClassName = node.getClassName();
        String className = rawClassName == null ? "" : rawClassName.toString().trim();
        String idRaw = node.getViewIdResourceName();
        String resourceId = idRaw == null ? "" : idRaw.trim();

        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        String matchKey = null;
        if (Rect.intersects(bounds, screen)) {
            UiNode item = UiNode.from(
                    rawText,
                    rawDescription,
                    rawHint,
                    idRaw,
                    rawClassName == null ? null : rawClassName.toString(),
                    editable,
                    node.isClickable(),
                    bounds.left,
                    bounds.top,
                    bounds.right,
                    bounds.bottom
            );
            if (item != null) {
                matchKey = item.key();
            }
        }

        ProbeTree.Node current = tree.add(
                parent, childIndex,
                className, resourceId,
                NameSet.clean(rawText), NameSet.clean(rawDescription), editable
        );
        if (matchKey != null) {
            byKey.putIfAbsent(matchKey, current);
        }

        int children = node.getChildCount();
        for (int i = 0; i < children && count[0] < MAX_NODES; i++) {
            addTreeNode(node.getChild(i), tree, current, i, count, byKey, screen);
        }
    }

    private static String makeKey(String target, int width, int height, List<UiNode> nodes) {
        StringBuilder key = new StringBuilder(target)
                .append('|').append(width).append('x').append(height);
        for (UiNode node : nodes) {
            key.append('\n').append(node.key());
        }
        return key.toString();
    }

    private void queueShot(String key, String packageName) {
        if (key.equals(queuedShotKey)) {
            return;
        }
        queuedShotKey = key;
        queuedShotPackage = packageName;
        if (!shotInFlight) {
            handler.removeCallbacks(shotTask);
            long delay = Math.max(0L, SCREENSHOT_INTERVAL_MS
                    - (SystemClock.uptimeMillis() - lastShotAt));
            handler.postDelayed(shotTask, delay);
        }
    }

    private void cancelQueuedShot() {
        handler.removeCallbacks(shotTask);
        queuedShotKey = null;
        queuedShotPackage = null;
    }

    @TargetApi(Build.VERSION_CODES.R)
    private void requestScreenshot() {
        if (shotInFlight || queuedShotKey == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        final String key = queuedShotKey;
        final String target = queuedShotPackage;
        queuedShotKey = null;
        queuedShotPackage = null;
        if (target == null || !target.equals(packageOf(getRootInActiveWindow()))
                || !UiSnapshot.isCurrentKey(key)) {
            return;
        }

        shotInFlight = true;
        shotKeyInFlight = key;
        lastShotAt = SystemClock.uptimeMillis();
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, command -> handler.post(command),
                    new TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(ScreenshotResult screenshot) {
                            shotInFlight = false;
                            shotKeyInFlight = null;
                            Bitmap shot = null;
                            try {
                                shot = toBitmap(screenshot);
                            } catch (RuntimeException ignored) {
                                // 截图失败时保留节点列表，界面显示无截图占位。
                            }
                            boolean activeTarget = target.equals(packageOf(getRootInActiveWindow()));
                            if (shot != null && activeTarget) {
                                UiSnapshot.publishScreenshot(shot, key);
                            } else if (shot == null && activeTarget) {
                                failedShotKey = key;
                            }
                            afterShot();
                        }

                        @Override
                        public void onFailure(int errorCode) {
                            shotInFlight = false;
                            shotKeyInFlight = null;
                            boolean activeTarget = target.equals(packageOf(getRootInActiveWindow()));
                            if (activeTarget
                                    && errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                                if (UiSnapshot.isCurrentKey(key)) {
                                    queuedShotKey = key;
                                    queuedShotPackage = target;
                                }
                            } else if (activeTarget) {
                                failedShotKey = key;
                            }
                            afterShot();
                        }
                    });
        } catch (RuntimeException error) {
            shotInFlight = false;
            shotKeyInFlight = null;
            if (target.equals(packageOf(getRootInActiveWindow()))) {
                failedShotKey = key;
            }
            afterShot();
        }
    }

    private void afterShot() {
        if (queuedShotKey != null && !shotInFlight) {
            handler.removeCallbacks(shotTask);
            long delay = Math.max(0L, SCREENSHOT_INTERVAL_MS
                    - (SystemClock.uptimeMillis() - lastShotAt));
            handler.postDelayed(shotTask, delay);
        }
    }

    @TargetApi(Build.VERSION_CODES.R)
    private static Bitmap toBitmap(ScreenshotResult screenshot) {
        HardwareBuffer buffer = screenshot.getHardwareBuffer();
        try {
            Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, screenshot.getColorSpace());
            if (hardware == null) {
                return null;
            }
            Bitmap copy = hardware.copy(Bitmap.Config.ARGB_8888, false);
            if (copy == null || copy.getWidth() <= MAX_SHOT_WIDTH) {
                return copy;
            }
            int height = Math.max(1, Math.round(copy.getHeight()
                    * (MAX_SHOT_WIDTH / (float) copy.getWidth())));
            Bitmap scaled = Bitmap.createScaledBitmap(copy, MAX_SHOT_WIDTH, height, true);
            if (scaled != copy) {
                copy.recycle();
            }
            return scaled;
        } finally {
            buffer.close();
        }
    }
}
