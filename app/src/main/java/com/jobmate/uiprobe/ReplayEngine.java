package com.jobmate.uiprobe;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 回放引擎（v2.1.0）：按定位方式找节点，优先节点动作，
 * 不可用时坐标手势兜底；找不到暂停并提示重试/跳过/停止，
 * 不静默乱点。每步结果记录，结束回调汇总。
 */
final class ReplayEngine {
    interface Host {
        /** 当前所有可查窗口根节点。 */
        List<AccessibilityNodeInfo> roots();

        boolean dispatchGesture(GestureDescription gesture,
                                AccessibilityService.GestureResultCallback callback);

        boolean globalBack();

        boolean launchPackage(String packageName);

        default boolean launchActivity(String packageName, String activity) {
            return launchPackage(packageName);
        }

        default boolean performGlobal(int action) {
            return false;
        }

        default void hideKeyboard() {
        }

        default boolean volumeKey(boolean up) {
            return false;
        }

        default boolean uninstallPackage(String packageName) {
            return false;
        }

        default String currentWindowClass() {
            return "";
        }

        /** 子流程引用：返回被引用流程的启用步骤快照；找不到时返回 null。 */
        default List<FlowStep> resolveSubflow(String flowId) {
            return null;
        }

        /** 当前活动应用窗口的屏幕坐标；坐标兜底以它为基准。 */
        Rect appWindowBounds();

        void onProgress(int index, int total, FlowStep step, String status);

        /** 找不到元素/执行失败：暂停等待用户决定。 */
        void onFailurePrompt(FlowStep step, String reason, Decision decision);

        /** 变量缺失（含密码）：弹输入，值不落盘。 */
        void onVariablePrompt(String name, boolean password, ValueCallback callback);

        void onFinished(String title, List<String> lines, boolean allOk);
    }

    interface Decision {
        void retry();

        void skip();

        void stop();
    }

    interface ValueCallback {
        void onValue(String value);

        void onCancel();
    }

    private final Host host;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<FlowStep> steps = new ArrayList<>();
    private final ArrayList<String> lines = new ArrayList<>();
    private final Map<String, String> variables = new HashMap<>();
    private String title = "";
    private int index;
    private boolean running;
    private boolean paused;
    private boolean waitingDecision;
    private long stepDeadline;
    private long conditionDeadline;
    private int conditionIndex = -1;
    private int subflowExpansions;
    private int failures;

    ReplayEngine(Host host) {
        this.host = host;
    }

    boolean isRunning() {
        return running;
    }

    boolean isPaused() {
        return running && paused;
    }

    int currentIndex() {
        return index;
    }

    int total() {
        return steps.size();
    }

    void start(String title, List<FlowStep> enabledSteps, Map<String, String> vars) {
        this.title = title;
        steps.clear();
        steps.addAll(ReplayLogic.withLaunchWaits(enabledSteps));
        lines.clear();
        variables.clear();
        if (vars != null) {
            variables.putAll(vars);
        }
        index = 0;
        failures = 0;
        running = true;
        paused = false;
        waitingDecision = false;
        subflowExpansions = 0;
        handler.post(this::runCurrent);
    }

    void pause() {
        if (running) {
            paused = true;
            report("已暂停");
        }
    }

    void resume() {
        if (running && paused && !waitingDecision) {
            paused = false;
            stepDeadline = System.currentTimeMillis() + ReplayLogic.STEP_TIMEOUT_MS;
            report("继续回放");
            handler.post(this::runCurrent);
        }
    }

    void stopByUser() {
        if (!running) {
            return;
        }
        lines.add("✗ 回放被手动停止（第 " + (index + 1) + "/" + steps.size() + " 步）");
        finish(false);
    }

    private void report(String status) {
        if (index < steps.size()) {
            host.onProgress(index, steps.size(), steps.get(index), status);
        }
    }

    private void runCurrent() {
        if (!running || paused || waitingDecision) {
            return;
        }
        if (index >= steps.size()) {
            finish(failures == 0);
            return;
        }
        FlowStep step = steps.get(index);
        if (stepDeadline == 0) {
            stepDeadline = System.currentTimeMillis() + ReplayLogic.STEP_TIMEOUT_MS;
        }
        report("执行中");
        execute(step);
    }

    private void execute(FlowStep step) {
        switch (step.action) {
            case FlowStep.ACTION_WAIT:
                handler.postDelayed(() -> succeed(step, "等待完成"),
                        ReplayLogic.waitMs(step));
                break;
            case FlowStep.ACTION_BACK:
                if (host.globalBack()) {
                    succeedDelayed(step, "已返回");
                } else {
                    fail(step, "返回动作被系统拒绝");
                }
                break;
            case FlowStep.ACTION_LAUNCH: {
                String pkg = !step.inputText.isEmpty() ? step.inputText
                        : (step.param("package").isEmpty()
                        ? step.packageName : step.param("package"));
                if (!pkg.isEmpty()
                        && host.launchActivity(pkg, step.param("activity"))) {
                    succeedDelayed(step, "已启动 " + pkg);
                } else {
                    fail(step, "无法启动应用 " + pkg);
                }
                break;
            }
            case FlowStep.ACTION_SCREENSHOT:
                succeed(step, "已记录截图点");
                break;
            case FlowStep.ACTION_IME_ENTER:
                imeEnter(step);
                break;
            case FlowStep.ACTION_SCROLL:
            case FlowStep.ACTION_SWIPE:
                swipe(step);
                break;
            case FlowStep.ACTION_ASSERT:
                if (findNode(step) != null) {
                    succeed(step, "元素存在");
                } else {
                    retryOrFail(step, "断言元素未找到");
                }
                break;
            case FlowStep.ACTION_INPUT:
                input(step);
                break;
            case FlowStep.ACTION_LONG_CLICK:
                click(step, true);
                break;
            case FlowStep.ACTION_CLICK_COORD:
                clickCoord(step);
                break;
            case FlowStep.ACTION_DOUBLE_CLICK:
                doubleClick(step);
                break;
            case FlowStep.ACTION_CLEAR_INPUT:
                clearInput(step);
                break;
            case FlowStep.ACTION_HIDE_KEYBOARD:
                host.hideKeyboard();
                succeedDelayed(step, "已收起键盘");
                break;
            case FlowStep.ACTION_SWIPE_FIND:
                swipeFind(step, 0);
                break;
            case FlowStep.ACTION_SCROLL_TO:
                scrollToElement(step, 0);
                break;
            case FlowStep.ACTION_DRAG:
                drag(step);
                break;
            case FlowStep.ACTION_PINCH:
                pinch(step);
                break;
            case FlowStep.ACTION_KEY:
                pressKey(step);
                break;
            case FlowStep.ACTION_CLOSE_APP:
                fail(step, "关闭应用需要系统级权限，可用「返回」或「重启应用（软复位）」");
                break;
            case FlowStep.ACTION_RESTART_APP:
                restartApp(step);
                break;
            case FlowStep.ACTION_CLEAR_APP_DATA:
                fail(step, "清除应用数据需要系统级权限");
                break;
            case FlowStep.ACTION_INSTALL_APP:
                fail(step, "静默安装需要系统级权限，请用文件管理器手动安装");
                break;
            case FlowStep.ACTION_UNINSTALL_APP:
                uninstall(step);
                break;
            case FlowStep.ACTION_WAIT_APPEAR:
                waitElement(step, 0);
                break;
            case FlowStep.ACTION_WAIT_DISAPPEAR:
                waitElement(step, 1);
                break;
            case FlowStep.ACTION_WAIT_CLICKABLE:
                waitElement(step, 2);
                break;
            case FlowStep.ACTION_ASSERT_TEXT_CONTAINS:
                assertText(step, false);
                break;
            case FlowStep.ACTION_ASSERT_TEXT_EQUALS:
                assertText(step, true);
                break;
            case FlowStep.ACTION_ASSERT_EXISTS:
                assertElement(step, false);
                break;
            case FlowStep.ACTION_ASSERT_VISIBLE:
                assertElement(step, true);
                break;
            case FlowStep.ACTION_ASSERT_ATTRIBUTE:
                assertAttribute(step);
                break;
            case FlowStep.ACTION_ASSERT_TOAST:
                fail(step, "当前版本不采集 Toast 内容，无法自动断言");
                break;
            case FlowStep.ACTION_ASSERT_ACTIVITY:
                assertActivity(step);
                break;
            case FlowStep.ACTION_ASSERT_SCREENSHOT:
                fail(step, "截图对比需要基准图与图像比对能力，当前版本未启用");
                break;
            case FlowStep.ACTION_GET_TEXT:
                getValue(step, false);
                break;
            case FlowStep.ACTION_GET_ATTRIBUTE:
                getValue(step, true);
                break;
            case FlowStep.ACTION_GET_COORD:
                getCoord(step);
                break;
            case FlowStep.ACTION_SET_VAR:
                setVariable(step);
                break;
            case FlowStep.ACTION_CLOSE_DIALOG:
                closeDialog(step);
                break;
            case FlowStep.ACTION_PERMISSION:
                handlePermission(step);
                break;
            case FlowStep.ACTION_NOTIFICATION:
                notification(step);
                break;
            case FlowStep.ACTION_COMMENT:
                succeed(step, "说明");
                break;
            case FlowStep.ACTION_SUBFLOW:
                expandSubflow(step);
                break;
            case FlowStep.ACTION_AUTO_SCREENSHOT:
            case FlowStep.ACTION_SAVE_PAGE_SOURCE:
            case FlowStep.ACTION_FAILURE_POLICY:
                succeed(step, "已记录策略");
                break;
            case FlowStep.ACTION_SWITCH_CONTEXT:
            case FlowStep.ACTION_SWITCH_WINDOW:
            case FlowStep.ACTION_ROTATE:
            case FlowStep.ACTION_NETWORK:
            case FlowStep.ACTION_MOCK_LOCATION:
            case FlowStep.ACTION_PICK_IMAGE:
            case FlowStep.ACTION_UPLOAD_FILE:
            case FlowStep.ACTION_TAKE_PHOTO:
            case FlowStep.ACTION_SAVE_SCREENSHOT:
            case FlowStep.ACTION_RECORD_SCREEN:
            case FlowStep.ACTION_SCRIPT:
            case FlowStep.ACTION_IF:
            case FlowStep.ACTION_LOOP:
            case FlowStep.ACTION_FOREACH:
                fail(step, "当前版本不支持自动执行「" + FlowStep.actionLabel(step.action)
                        + "」，该步骤已保留为可编辑组件");
                break;
            default:
                click(step, false);
                break;
        }
    }

    private void click(FlowStep step, boolean longClick) {
        AccessibilityNodeInfo node = findClickNode(step);
        if (node != null) {
            AccessibilityNodeInfo target = clickableAncestor(node, longClick);
            if (longClick && !step.param("duration").isEmpty()) {
                Rect custom = nodeBounds(target != null ? target : node);
                if (custom != null) {
                    gestureTap(step, custom.centerX(), custom.centerY(),
                            true, "长按完成");
                    return;
                }
            }
            int action = longClick
                    ? AccessibilityNodeInfo.ACTION_LONG_CLICK
                    : AccessibilityNodeInfo.ACTION_CLICK;
            if (target != null && target.performAction(action)) {
                completeAction(step, longClick ? "长按成功" : "点击成功");
                return;
            }
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            gestureTap(step, bounds.centerX(), bounds.centerY(), longClick, "坐标兜底");
            return;
        }
        if (System.currentTimeMillis() > stepDeadline - 4000) {
            int[] fallback = fallbackPoint(step);
            if (fallback != null) {
                // 先候选、再锚点、再应用窗口比例、最后兼容旧流程像素 bounds。
                gestureTap(step, fallback[0], fallback[1], longClick,
                        fallbackDetail(step));
                return;
            }
        }
        if (System.currentTimeMillis() > stepDeadline - 4000
                && coordinateOrientationMismatch(step)) {
            fail(step, "屏幕方向与坐标参考不一致，请重新校准坐标");
            return;
        }
        retryOrFail(step, "未找到元素「" + step.locatorValue + "」");
    }

    private void input(FlowStep step) {
        String value = ReplayLogic.resolveInput(step.inputText, variables);
        if (value == null) {
            String name = ReplayLogic.variableName(step.inputText);
            waitingDecision = true;
            report("等待输入变量 ${" + name + "}");
            host.onVariablePrompt(name, ReplayLogic.isPasswordVariable(step.inputText),
                    new ValueCallback() {
                        @Override
                        public void onValue(String entered) {
                            variables.put(name, entered);
                            waitingDecision = false;
                            stepDeadline = System.currentTimeMillis()
                                    + ReplayLogic.STEP_TIMEOUT_MS;
                            handler.post(() -> runCurrent());
                        }

                        @Override
                        public void onCancel() {
                            waitingDecision = false;
                            fail(step, "未输入变量 ${" + name + "}");
                        }
                    });
            return;
        }
        AccessibilityNodeInfo node = findInputNode(step);
        if (node == null) {
            retryOrFail(step, "未找到输入框「" + step.locatorValue + "」");
            return;
        }
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            succeedDelayed(step, ReplayLogic.isPasswordVariable(step.inputText)
                    ? "密码已输入（不落盘）" : "已输入");
        } else {
            fail(step, "输入框拒绝设置文本");
        }
    }

    private void imeEnter(FlowStep step) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            fail(step, "回车回放需要 Android 11 及以上");
            return;
        }
        AccessibilityNodeInfo focused = null;
        for (AccessibilityNodeInfo root : host.roots()) {
            if (root == null) {
                continue;
            }
            AccessibilityNodeInfo candidate = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (candidate == null) {
                continue;
            }
            CharSequence cls = candidate.getClassName();
            if (candidate.isEditable()
                    || (cls != null && (cls.toString().contains("EditText")
                    || cls.toString().contains("AutoCompleteTextView")))) {
                focused = candidate;
                break;
            }
        }
        if (focused == null) {
            retryOrFail(step, "没有聚焦的输入框，无法回车");
            return;
        }
        boolean performed = focused.performAction(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
        if (performed) {
            succeedDelayed(step, "已回车");
        } else {
            fail(step, "当前输入框没有响应回车");
        }
    }

    private void swipe(FlowStep step) {
        if (!step.param("startX").isEmpty() && !step.param("endX").isEmpty()) {
            int[] start = pointFromPercent(floatParam(step, "startX", 50f),
                    floatParam(step, "startY", 50f));
            int[] end = pointFromPercent(floatParam(step, "endX", 50f),
                    floatParam(step, "endY", 50f));
            if (start == null || end == null) {
                fail(step, "当前窗口尺寸不可用，无法按百分比滑动");
                return;
            }
            Path path = new Path();
            path.moveTo(start[0], start[1]);
            path.lineTo(end[0], end[1]);
            long duration = Math.max(100, Math.min(5000,
                    longParam(step, "duration", 300)));
            GestureDescription gesture = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(
                            path, 0, duration))
                    .build();
            sendGesture(step, gesture, "滑动完成", "滑动手势被取消");
            return;
        }
        int[] vector = ReplayLogic.swipeVector(step.inputText);
        int cx = step.hasBounds() ? (step.left + step.right) / 2 : 540;
        int cy = step.hasBounds() ? (step.top + step.bottom) / 2 : 1000;
        Path path = new Path();
        path.moveTo(cx, cy);
        path.lineTo(cx + vector[0], cy + vector[1]);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 350))
                .build();
        boolean sent = host.dispatchGesture(gesture,
                new AccessibilityService.GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription g) {
                        succeedDelayed(step, "滑动完成");
                    }

                    @Override
                    public void onCancelled(GestureDescription g) {
                        fail(step, "滑动手势被取消");
                    }
                });
        if (!sent) {
            fail(step, "滑动手势发送失败");
        }
    }

    private void gestureTap(FlowStep step, int x, int y, boolean longClick, String detail) {
        Path path = new Path();
        path.moveTo(x, y);
        long press = longClick
                ? Math.max(100, Math.min(10000, longParam(step, "duration", 600)))
                : 80;
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(
                        path, 0, press))
                .build();
        boolean sent = host.dispatchGesture(gesture,
                new AccessibilityService.GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription g) {
                        completeAction(step, detail);
                    }

                    @Override
                    public void onCancelled(GestureDescription g) {
                        fail(step, "点击手势被取消");
                    }
                });
        if (!sent) {
            fail(step, "点击手势发送失败");
        }
    }

    // ---------- 扩展动作 ----------

    private static long longParam(FlowStep step, String key, long fallback) {
        try {
            return Long.parseLong(step.param(key).trim());
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static int intParam(FlowStep step, String key, int fallback) {
        return (int) longParam(step, key, fallback);
    }

    private static float floatParam(FlowStep step, String key, float fallback) {
        try {
            return Float.parseFloat(step.param(key).trim());
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private int[] pointFromPercent(float xPercent, float yPercent) {
        Rect window = host.appWindowBounds();
        if (window == null || window.width() <= 0 || window.height() <= 0) {
            return null;
        }
        return new int[]{
                Math.round(window.left + window.width() * xPercent / 100f),
                Math.round(window.top + window.height() * yPercent / 100f)
        };
    }

    private boolean sendGesture(FlowStep step, GestureDescription gesture,
                                String success, String failure) {
        boolean sent = host.dispatchGesture(gesture,
                new AccessibilityService.GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription g) {
                        succeedDelayed(step, success);
                    }

                    @Override
                    public void onCancelled(GestureDescription g) {
                        fail(step, failure);
                    }
                });
        if (!sent) {
            fail(step, failure + "（发送失败）");
        }
        return sent;
    }

    private Rect nodeBounds(AccessibilityNodeInfo node) {
        if (node == null) {
            return null;
        }
        Rect rect = new Rect();
        node.getBoundsInScreen(rect);
        return rect.width() > 0 && rect.height() > 0 ? rect : null;
    }

    private void clickCoord(FlowStep step) {
        float x = floatParam(step, "x", -1f);
        float y = floatParam(step, "y", -1f);
        if (x < 0f || y < 0f) {
            if (step.hasCoordinateFallback()) {
                x = step.coordinateXRatio * 100f;
                y = step.coordinateYRatio * 100f;
            } else if (step.hasBounds()) {
                int[] fallback = fallbackPoint(step);
                if (fallback != null) {
                    gestureTap(step, fallback[0], fallback[1], false, "坐标点击");
                    return;
                }
            }
        }
        if (x < 0f || x > 100f || y < 0f || y > 100f) {
            fail(step, "坐标不在 0–100 范围内");
            return;
        }
        int[] point = pointFromPercent(x, y);
        if (point == null) {
            fail(step, "当前窗口尺寸不可用，无法按百分比点击");
            return;
        }
        gestureTap(step, point[0], point[1], false, "坐标点击");
    }

    private void doubleClick(FlowStep step) {
        AccessibilityNodeInfo node = findClickNode(step);
        Rect rect = nodeBounds(node);
        if (rect == null) {
            retryOrFail(step, "未找到双击目标「" + step.locatorValue + "」");
            return;
        }
        Path first = new Path();
        first.moveTo(rect.centerX(), rect.centerY());
        Path second = new Path();
        second.moveTo(rect.centerX(), rect.centerY());
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(first, 0, 70))
                .addStroke(new GestureDescription.StrokeDescription(second, 160, 70))
                .build();
        sendGesture(step, gesture, "双击完成", "双击手势被取消");
    }

    private void clearInput(FlowStep step) {
        AccessibilityNodeInfo node = findInputNode(step);
        if (node == null) {
            retryOrFail(step, "未找到输入框「" + step.locatorValue + "」");
            return;
        }
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "");
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            succeedDelayed(step, "已清除输入框");
        } else {
            fail(step, "输入框拒绝清除文本");
        }
    }

    private void swipeFind(FlowStep step, int attempt) {
        if (!running || paused || waitingDecision) {
            return;
        }
        if (findNode(step) != null) {
            succeed(step, "找到目标元素");
            return;
        }
        int max = Math.max(1, Math.min(50, intParam(step, "maxCount", 5)));
        if (attempt >= max) {
            fail(step, "滑动 " + max + " 次后仍未找到元素「" + step.locatorValue + "」");
            return;
        }
        swipeSearch(step, attempt, max, step.param("direction"), () -> swipeFind(step, attempt + 1));
    }

    private void scrollToElement(FlowStep step, int attempt) {
        if (!running || paused || waitingDecision) {
            return;
        }
        if (findNode(step) != null) {
            succeed(step, "已滚动到目标元素");
            return;
        }
        if (attempt >= 10) {
            fail(step, "滚动 10 次后仍未找到元素「" + step.locatorValue + "」");
            return;
        }
        swipeSearch(step, attempt, 10, step.param("direction"),
                () -> scrollToElement(step, attempt + 1));
    }

    private void swipeSearch(FlowStep step, int attempt, int max, String direction,
                             Runnable next) {
        String dir = direction == null ? "" : direction;
        int[] start;
        int[] end;
        if (dir.contains("下")) {
            start = pointFromPercent(50f, 20f);
            end = pointFromPercent(50f, 80f);
        } else if (dir.contains("左")) {
            start = pointFromPercent(80f, 50f);
            end = pointFromPercent(20f, 50f);
        } else if (dir.contains("右")) {
            start = pointFromPercent(20f, 50f);
            end = pointFromPercent(80f, 50f);
        } else {
            start = pointFromPercent(50f, 80f);
            end = pointFromPercent(50f, 20f);
        }
        if (start == null || end == null) {
            fail(step, "当前窗口尺寸不可用，无法滑动查找");
            return;
        }
        Path path = new Path();
        path.moveTo(start[0], start[1]);
        path.lineTo(end[0], end[1]);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 350))
                .build();
        boolean sent = host.dispatchGesture(gesture,
                new AccessibilityService.GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription g) {
                        handler.postDelayed(next, 500);
                    }

                    @Override
                    public void onCancelled(GestureDescription g) {
                        fail(step, "滑动查找手势被取消");
                    }
                });
        if (!sent) {
            fail(step, "滑动查找手势发送失败");
        }
    }

    private FlowStep.Candidate secondaryLocator(FlowStep step) {
        String mode = step.param("locator2Mode");
        String value = step.param("locator2Value");
        if (!FlowStep.isLocatorUsable(mode, value)) {
            FlowStep.Candidate candidate = FlowStep.locatorFromText(step.param("locator2"));
            mode = candidate.mode;
            value = candidate.value;
        }
        return new FlowStep.Candidate(mode, value);
    }

    private void drag(FlowStep step) {
        AccessibilityNodeInfo startNode = findNode(step);
        FlowStep.Candidate second = secondaryLocator(step);
        FlowStep endStep = new FlowStep();
        endStep.addCandidate(second.mode, second.value);
        AccessibilityNodeInfo endNode = findNode(endStep);
        Rect start = nodeBounds(startNode);
        Rect end = nodeBounds(endNode);
        if (start == null || end == null) {
            retryOrFail(step, start == null ? "未找到拖拽起点" : "未找到拖拽终点");
            return;
        }
        Path path = new Path();
        path.moveTo(start.centerX(), start.centerY());
        path.lineTo(end.centerX(), end.centerY());
        long duration = Math.max(200, Math.min(5000,
                longParam(step, "duration", 600)));
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, duration))
                .build();
        sendGesture(step, gesture, "拖拽完成", "拖拽手势被取消");
    }

    private void pinch(FlowStep step) {
        int[] center = pointFromPercent(floatParam(step, "centerX", 50f),
                floatParam(step, "centerY", 50f));
        if (center == null) {
            fail(step, "当前窗口尺寸不可用，无法双指缩放");
            return;
        }
        float scale = Math.max(0.2f, Math.min(5f, floatParam(step, "scale", 2f)));
        float near = 80f;
        float far = near * scale;
        Path first = new Path();
        first.moveTo(center[0] - near, center[1]);
        first.lineTo(center[0] - far, center[1]);
        Path second = new Path();
        second.moveTo(center[0] + near, center[1]);
        second.lineTo(center[0] + far, center[1]);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(first, 0, 400))
                .addStroke(new GestureDescription.StrokeDescription(second, 0, 400))
                .build();
        sendGesture(step, gesture, "缩放完成", "缩放手势被取消");
    }

    private void pressKey(FlowStep step) {
        String key = step.param("key");
        if ("Home".equalsIgnoreCase(key)) {
            if (host.performGlobal(AccessibilityService.GLOBAL_ACTION_HOME)) {
                succeedDelayed(step, "已回到桌面");
            } else {
                fail(step, "Home 键被系统拒绝");
            }
        } else if ("最近任务".equals(key)) {
            if (host.performGlobal(AccessibilityService.GLOBAL_ACTION_RECENTS)) {
                succeedDelayed(step, "已打开最近任务");
            } else {
                fail(step, "最近任务键被系统拒绝");
            }
        } else if ("音量+".equals(key) || "音量-".equals(key)) {
            if (host.volumeKey("音量+".equals(key))) {
                succeedDelayed(step, "已调整音量");
            } else {
                fail(step, "音量键调整失败");
            }
        } else if ("电源".equals(key)) {
            fail(step, "电源键需要系统级权限，无障碍服务无法直接注入");
        } else {
            fail(step, "未知物理按键：" + key);
        }
    }

    private String stepPackage(FlowStep step) {
        String pkg = step.param("package");
        if (pkg.isEmpty() && !step.inputText.isEmpty()) {
            pkg = step.inputText;
        }
        if (pkg.isEmpty()) {
            pkg = step.packageName == null ? "" : step.packageName;
        }
        return pkg.trim();
    }

    private void restartApp(FlowStep step) {
        String pkg = stepPackage(step);
        if (pkg.isEmpty()) {
            fail(step, "缺少应用包名");
            return;
        }
        if ("杀进程".equals(step.param("mode"))) {
            fail(step, "杀进程需要系统级权限，当前只能使用软复位");
            return;
        }
        if (host.launchPackage(pkg)) {
            succeedDelayed(step, "已软复位启动 " + pkg);
        } else {
            fail(step, "无法启动应用 " + pkg);
        }
    }

    private void uninstall(FlowStep step) {
        String pkg = stepPackage(step);
        if (pkg.isEmpty()) {
            fail(step, "缺少应用包名");
            return;
        }
        if (host.uninstallPackage(pkg)) {
            succeedDelayed(step, "已打开卸载确认：" + pkg);
        } else {
            fail(step, "无法打开卸载确认：" + pkg);
        }
    }

    private void waitElement(FlowStep step, int mode) {
        if (!running || paused || waitingDecision) {
            return;
        }
        if (conditionIndex != index) {
            conditionIndex = index;
            conditionDeadline = System.currentTimeMillis()
                    + Math.max(200, longParam(step, "timeout", 5000));
        }
        AccessibilityNodeInfo node = findNode(step);
        boolean matched;
        String what;
        if (mode == 0) {
            matched = node != null;
            what = "元素出现";
        } else if (mode == 1) {
            matched = node == null;
            what = "元素消失";
        } else {
            matched = node != null && node.isClickable();
            what = "元素可点击";
        }
        if (matched) {
            conditionIndex = -1;
            succeed(step, what);
            return;
        }
        if (System.currentTimeMillis() >= conditionDeadline) {
            conditionIndex = -1;
            fail(step, "等待" + what + "超时");
            return;
        }
        report("等待" + what + "…");
        handler.postDelayed(() -> waitElement(step, mode), 250);
    }

    private String nodeText(AccessibilityNodeInfo node) {
        if (node == null) {
            return "";
        }
        CharSequence text = node.getText();
        if (text == null || text.length() == 0) {
            text = node.getContentDescription();
        }
        return text == null ? "" : text.toString();
    }

    private void assertText(FlowStep step, boolean equals) {
        AccessibilityNodeInfo node = findNode(step);
        if (node == null) {
            retryOrFail(step, "未找到断言元素「" + step.locatorValue + "」");
            return;
        }
        String actual = nodeText(node);
        String expected = step.param("expected");
        boolean ok = equals ? actual.equals(expected) : actual.contains(expected);
        if (ok) {
            succeed(step, "文本断言通过");
        } else {
            retryOrFail(step, "文本不匹配：期望「" + expected + "」，实际「" + actual + "」");
        }
    }

    private void assertElement(FlowStep step, boolean visible) {
        AccessibilityNodeInfo node = findNode(step);
        boolean exists = node != null && (!visible || node.isVisibleToUser());
        if (step.flag("negate")) {
            exists = !exists;
        }
        if (exists) {
            succeed(step, "元素断言通过");
        } else {
            retryOrFail(step, "元素断言未通过");
        }
    }

    private String attributeValue(AccessibilityNodeInfo node, String attr) {
        if (node == null || attr == null) {
            return "";
        }
        switch (attr.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "text":
                return node.getText() == null ? "" : node.getText().toString();
            case "content-desc":
            case "content-descripiton":
            case "contentdescription":
            case "description":
                return node.getContentDescription() == null ? ""
                        : node.getContentDescription().toString();
            case "resource-id":
            case "id":
                return node.getViewIdResourceName() == null ? ""
                        : node.getViewIdResourceName();
            case "class":
            case "classname":
                return node.getClassName() == null ? "" : node.getClassName().toString();
            case "clickable":
                return String.valueOf(node.isClickable());
            case "enabled":
                return String.valueOf(node.isEnabled());
            case "checked":
                return String.valueOf(node.isChecked());
            case "selected":
                return String.valueOf(node.isSelected());
            case "password":
                return String.valueOf(node.isPassword());
            case "visible-to-user":
            case "visible":
                return String.valueOf(node.isVisibleToUser());
            case "scrollable":
                return String.valueOf(node.isScrollable());
            case "bounds": {
                Rect rect = nodeBounds(node);
                return rect == null ? "" : rect.toShortString();
            }
            default:
                return "";
        }
    }

    private void assertAttribute(FlowStep step) {
        AccessibilityNodeInfo node = findNode(step);
        if (node == null) {
            retryOrFail(step, "未找到断言元素");
            return;
        }
        String attr = step.param("attrName");
        String actual = attributeValue(node, attr);
        String expected = step.param("expected");
        if (actual.equalsIgnoreCase(expected)) {
            succeed(step, "属性断言通过：" + attr + "=" + actual);
        } else {
            retryOrFail(step, "属性不匹配：" + attr + " 期望「" + expected
                    + "」，实际「" + actual + "」");
        }
    }

    private void assertActivity(FlowStep step) {
        String current = host.currentWindowClass();
        String expected = step.param("expected");
        if (!current.isEmpty() && !expected.isEmpty()
                && current.toLowerCase(java.util.Locale.ROOT)
                .contains(expected.toLowerCase(java.util.Locale.ROOT))) {
            succeed(step, "页面断言通过");
        } else {
            retryOrFail(step, "页面不匹配：期望「" + expected + "」，当前「" + current + "」");
        }
    }

    private void getValue(FlowStep step, boolean attribute) {
        AccessibilityNodeInfo node = findNode(step);
        if (node == null) {
            retryOrFail(step, "未找到取值元素");
            return;
        }
        String varName = step.param("varName").trim();
        if (varName.isEmpty()) {
            fail(step, "缺少变量名");
            return;
        }
        String value = attribute
                ? attributeValue(node, step.param("attrName")) : nodeText(node);
        variables.put(varName, value);
        succeed(step, "已存变量 ${" + varName + "}");
    }

    private void getCoord(FlowStep step) {
        AccessibilityNodeInfo node = findNode(step);
        Rect rect = nodeBounds(node);
        if (rect == null) {
            retryOrFail(step, "未找到取坐标元素");
            return;
        }
        String varName = step.param("varName").trim();
        if (varName.isEmpty()) {
            fail(step, "缺少变量名");
            return;
        }
        variables.put(varName, rect.centerX() + "," + rect.centerY());
        succeed(step, "已存坐标到 ${" + varName + "}");
    }

    private void setVariable(FlowStep step) {
        String varName = step.param("varName").trim();
        if (varName.isEmpty()) {
            fail(step, "缺少变量名");
            return;
        }
        String raw = step.param("value");
        String value = ReplayLogic.resolveInput(raw, variables);
        if (value == null) {
            fail(step, "变量值引用了未定义的变量：" + raw);
            return;
        }
        variables.put(varName, value);
        succeed(step, "已设置变量 ${" + varName + "}");
    }

    private boolean clickText(String... texts) {
        for (String text : texts) {
            if (text == null || text.isEmpty()) {
                continue;
            }
            AccessibilityNodeInfo node = findNodeBy(FlowStep.LOC_TEXT, text, false);
            if (node == null) {
                node = findNodeBy(FlowStep.LOC_TEXT_CONTAINS, text, false);
            }
            if (node != null) {
                AccessibilityNodeInfo target = clickableAncestor(node, false);
                if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true;
                }
                Rect rect = nodeBounds(node);
                if (rect != null) {
                    Path path = new Path();
                    path.moveTo(rect.centerX(), rect.centerY());
                    GestureDescription gesture = new GestureDescription.Builder()
                            .addStroke(new GestureDescription.StrokeDescription(path, 0, 80))
                            .build();
                    if (host.dispatchGesture(gesture,
                            new AccessibilityService.GestureResultCallback() {
                            })) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void closeDialog(FlowStep step) {
        String raw = step.param("keywords");
        String[] parts = raw.split("[,，、\\s]+");
        if (clickText(parts)) {
            succeedDelayed(step, "已点击弹窗按钮");
            return;
        }
        if (host.globalBack()) {
            succeedDelayed(step, "已按返回关闭弹窗");
        } else {
            fail(step, "未找到弹窗按钮，返回也被系统拒绝");
        }
    }

    private void handlePermission(FlowStep step) {
        boolean allow = !"拒绝".equals(step.param("decision"));
        boolean clicked = allow
                ? clickText("允许", "始终允许", "仅在使用中允许", "仅限这一次",
                "While using the app", "Allow")
                : clickText("拒绝", "不允许", "Don't allow", "Deny");
        if (clicked) {
            succeedDelayed(step, allow ? "已授权" : "已拒绝");
        } else {
            retryOrFail(step, "未找到权限弹窗按钮");
        }
    }

    private void notification(FlowStep step) {
        String op = step.param("operation");
        if ("下拉".equals(op)) {
            if (host.performGlobal(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)) {
                succeedDelayed(step, "已展开通知栏");
            } else {
                fail(step, "无法展开通知栏");
            }
        } else if ("点击通知".equals(op)) {
            String text = step.param("text");
            if (text.isEmpty()) {
                fail(step, "缺少通知文字");
            } else if (clickText(text)) {
                succeedDelayed(step, "已点击通知");
            } else {
                retryOrFail(step, "未找到通知「" + text + "」");
            }
        } else if ("清除".equals(op)) {
            if (!host.performGlobal(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)) {
                fail(step, "无法展开通知栏");
            } else if (clickText("清除", "全部清除", "Clear all")) {
                succeedDelayed(step, "已清除通知");
            } else {
                retryOrFail(step, "未找到清除通知按钮");
            }
        } else {
            fail(step, "未知通知栏操作：" + op);
        }
    }

    /**
     * 子流程引用：把被引用流程的启用步骤展开到当前步骤位置继续执行。
     * 限制总展开次数，防止循环引用导致无限展开。
     */
    private void expandSubflow(FlowStep step) {
        if (!running) {
            return;
        }
        String flowId = step.param("flowId");
        if (flowId.isEmpty()) {
            fail(step, "子流程引用未选择流程");
            return;
        }
        if (subflowExpansions >= 50) {
            fail(step, "子流程引用展开过多，可能存在循环引用");
            return;
        }
        List<FlowStep> nested = host.resolveSubflow(flowId);
        if (nested == null) {
            fail(step, "引用的子流程不存在或已被删除");
            return;
        }
        if (nested.isEmpty()) {
            succeedDelayed(step, "子流程没有可执行步骤");
            return;
        }
        subflowExpansions++;
        steps.remove(index);
        steps.addAll(index, nested);
        stepDeadline = 0;
        report("展开子流程 " + step.param("flowName"));
        handler.post(this::runCurrent);
    }

    /**
     * 点击成功后若配置了校验节点，先在超时内轮询该节点；
     * 校验通过才进入下一步，避免把错误坐标点击当成成功。
     */
    private void completeAction(FlowStep step, String detail) {
        if (!step.hasValidation()) {
            succeedDelayed(step, detail);
            return;
        }
        long deadline = System.currentTimeMillis()
                + Math.max(300, step.validateTimeoutMs);
        validateOrSucceed(step, detail, deadline);
    }

    private void validateOrSucceed(FlowStep step, String detail, long deadline) {
        if (!running || paused || waitingDecision) {
            return;
        }
        if (findNodeBy(step.validateMode, step.validateValue, false) != null) {
            succeed(step, detail + " · 页面校验通过");
            return;
        }
        if (System.currentTimeMillis() < deadline) {
            report("等待校验元素…");
            handler.postDelayed(() -> validateOrSucceed(step, detail, deadline), 200);
            return;
        }
        fail(step, "操作后未出现校验元素「" + step.validateValue + "」");
    }

    /** 语义候选全部未命中时的兜底点：锚点 > 应用窗口比例 > 旧流程像素 bounds。 */
    private int[] fallbackPoint(FlowStep step) {
        if (step.hasAnchor()) {
            AccessibilityNodeInfo anchor =
                    findNodeBy(step.anchorMode, step.anchorValue, false);
            if (anchor != null) {
                Rect box = new Rect();
                anchor.getBoundsInScreen(box);
                if (box.width() > 0 && box.height() > 0) {
                    return new int[]{
                            Math.round(box.left + box.width() * step.anchorXRatio),
                            Math.round(box.top + box.height() * step.anchorYRatio)
                    };
                }
            }
        }
        if (step.hasCoordinateFallback()) {
            if (coordinateOrientationMismatch(step)) {
                return null;
            }
            Rect window = host.appWindowBounds();
            if (window != null && window.width() > 0 && window.height() > 0) {
                return new int[]{
                        Math.round(window.left + window.width() * step.coordinateXRatio),
                        Math.round(window.top + window.height() * step.coordinateYRatio)
                };
            }
        }
        if (step.hasBounds()) {
            return new int[]{(step.left + step.right) / 2,
                    (step.top + step.bottom) / 2};
        }
        return null;
    }

    private boolean coordinateOrientationMismatch(FlowStep step) {
        if (!step.hasCoordinateFallback()
                || step.referenceOrientation == null
                || step.referenceOrientation.isEmpty()) {
            return false;
        }
        Rect window = host.appWindowBounds();
        if (window == null || window.width() <= 0 || window.height() <= 0) {
            return false;
        }
        String current = window.width() <= window.height() ? "portrait" : "landscape";
        return !current.equals(step.referenceOrientation);
    }

    private static String fallbackDetail(FlowStep step) {
        if (step.hasAnchor()) {
            return "语义未命中，锚点兜底";
        }
        if (step.hasCoordinateFallback()) {
            return "语义未命中，应用窗口比例兜底";
        }
        return "未找到定位，坐标兜底";
    }

    /** 找节点：逐个尝试候选定位（旧流程会自动补 resource-id/描述候选）。 */
    private AccessibilityNodeInfo findNode(FlowStep step) {
        return findNode(step, false);
    }

    private AccessibilityNodeInfo findNode(FlowStep step, boolean editableOnly) {
        for (FlowStep.Candidate candidate : step.effectiveCandidates()) {
            AccessibilityNodeInfo found = findNodeBy(
                    candidate.mode, candidate.value, editableOnly);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private AccessibilityNodeInfo findNodeBy(String mode, String value,
                                             boolean editableOnly) {
        if (!FlowStep.isLocatorUsable(mode, value)) {
            return null;
        }
        for (AccessibilityNodeInfo root : host.roots()) {
            AccessibilityNodeInfo found = search(root, mode, value, 0, editableOnly);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /**
     * 旧流程的输入步可能把刚输入的内容当成了定位值，回放时输入框为空而找不到。
     * 用录制时保存的 resource-id / content-desc 兜底，避免要求用户重录。
     */
    private AccessibilityNodeInfo findInputNode(FlowStep step) {
        AccessibilityNodeInfo node = findNode(step, true);
        if (node != null) {
            return node;
        }
        if (step.resourceId != null && !step.resourceId.isEmpty()) {
            FlowStep fallback = new FlowStep();
            fallback.locatorMode = FlowStep.LOC_RESOURCE_ID;
            fallback.locatorValue = step.resourceId;
            node = findNode(fallback, true);
            if (node != null) {
                return node;
            }
        }
        if (step.description != null && !step.description.isEmpty()) {
            FlowStep fallback = new FlowStep();
            fallback.locatorMode = FlowStep.LOC_DESCRIPTION;
            fallback.locatorValue = step.description;
            node = findNode(fallback, true);
        }
        return node;
    }

    /** 输入框上的点击也用可编辑节点兜底；普通点击沿用原有全量查找。 */
    private AccessibilityNodeInfo findClickNode(FlowStep step) {
        String cls = step.className == null ? "" : step.className;
        if (cls.contains("EditText") || cls.contains("AutoCompleteTextView")) {
            return findInputNode(step);
        }
        return findNode(step);
    }

    private AccessibilityNodeInfo search(AccessibilityNodeInfo node, String mode, String value,
                                         int depth, boolean editableOnly) {
        if (node == null || depth > 40) {
            return null;
        }
        String text = node.isPassword() || node.getText() == null
                ? "" : node.getText().toString();
        String desc = node.getContentDescription() == null
                ? "" : node.getContentDescription().toString();
        String id = node.getViewIdResourceName() == null ? "" : node.getViewIdResourceName();
        if ((!editableOnly || node.isEditable())
                && ReplayLogic.matches(mode, value, text, desc, id)) {
            return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = search(node.getChild(i), mode, value, depth + 1,
                    editableOnly);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private AccessibilityNodeInfo clickableAncestor(AccessibilityNodeInfo node, boolean longClick) {
        AccessibilityNodeInfo current = node;
        for (int i = 0; i < 6 && current != null; i++) {
            if (longClick ? current.isLongClickable() : current.isClickable()) {
                return current;
            }
            current = current.getParent();
        }
        return null;
    }

    private void retryOrFail(FlowStep step, String reason) {
        if (!running || paused) {
            return;
        }
        if (System.currentTimeMillis() < stepDeadline) {
            report("等待元素出现…");
            handler.postDelayed(this::runCurrent, 600);
        } else {
            fail(step, reason + "（等待超时）");
        }
    }

    private void succeed(FlowStep step, String detail) {
        if (!running) {
            return;
        }
        lines.add(ReplayLogic.resultLine(index, step, true, detail));
        index++;
        stepDeadline = 0;
        handler.postDelayed(this::runCurrent, 350);
    }

    private void succeedDelayed(FlowStep step, String detail) {
        handler.postDelayed(() -> succeed(step, detail), 500);
    }

    private void fail(FlowStep step, String reason) {
        if (!running || waitingDecision) {
            return;
        }
        waitingDecision = true;
        report("失败：" + reason);
        host.onFailurePrompt(step, reason, new Decision() {
            @Override
            public void retry() {
                waitingDecision = false;
                conditionIndex = -1;
                stepDeadline = System.currentTimeMillis() + ReplayLogic.STEP_TIMEOUT_MS;
                handler.post(() -> runCurrent());
            }

            @Override
            public void skip() {
                waitingDecision = false;
                failures++;
                lines.add(ReplayLogic.resultLine(index, step, false, reason + "，已跳过"));
                index++;
                stepDeadline = 0;
                handler.post(() -> runCurrent());
            }

            @Override
            public void stop() {
                waitingDecision = false;
                failures++;
                lines.add(ReplayLogic.resultLine(index, step, false, reason));
                finish(false);
            }
        });
    }

    private void finish(boolean allOk) {
        if (!running) {
            return;
        }
        running = false;
        paused = false;
        waitingDecision = false;
        stepDeadline = 0;
        host.onFinished(title, new ArrayList<>(lines), allOk && failures == 0);
    }
}
