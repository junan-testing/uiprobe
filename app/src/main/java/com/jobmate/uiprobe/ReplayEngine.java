package com.jobmate.uiprobe;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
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
                String pkg = !step.inputText.isEmpty() ? step.inputText : step.packageName;
                if (!pkg.isEmpty() && host.launchPackage(pkg)) {
                    succeedDelayed(step, "已启动 " + pkg);
                } else {
                    fail(step, "无法启动应用 " + pkg);
                }
                break;
            }
            case FlowStep.ACTION_SCREENSHOT:
                succeed(step, "已记录截图点");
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
            default:
                click(step, false);
                break;
        }
    }

    private void click(FlowStep step, boolean longClick) {
        AccessibilityNodeInfo node = findClickNode(step);
        if (node != null) {
            AccessibilityNodeInfo target = clickableAncestor(node, longClick);
            int action = longClick
                    ? AccessibilityNodeInfo.ACTION_LONG_CLICK
                    : AccessibilityNodeInfo.ACTION_CLICK;
            if (target != null && target.performAction(action)) {
                succeedDelayed(step, longClick ? "长按成功" : "点击成功");
                return;
            }
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            gestureTap(step, bounds.centerX(), bounds.centerY(), longClick, "坐标兜底");
            return;
        }
        if (step.hasBounds() && System.currentTimeMillis() > stepDeadline - 4000) {
            // 定位找不到但录制时有坐标：超时过半后坐标兜底并在结果里标明。
            gestureTap(step, (step.left + step.right) / 2, (step.top + step.bottom) / 2,
                    longClick, "未找到定位，坐标兜底");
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

    private void swipe(FlowStep step) {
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
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(
                        path, 0, longClick ? 600 : 80))
                .build();
        boolean sent = host.dispatchGesture(gesture,
                new AccessibilityService.GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription g) {
                        succeedDelayed(step, detail);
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

    /** 找节点：遍历窗口树按定位匹配；无定位时返回 null（走坐标兜底）。 */
    private AccessibilityNodeInfo findNode(FlowStep step) {
        return findNode(step, false);
    }

    private AccessibilityNodeInfo findNode(FlowStep step, boolean editableOnly) {
        if (FlowStep.LOC_NONE.equals(step.locatorMode) || step.locatorValue.isEmpty()) {
            return null;
        }
        for (AccessibilityNodeInfo root : host.roots()) {
            AccessibilityNodeInfo found = search(root, step, 0, editableOnly);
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

    private AccessibilityNodeInfo search(AccessibilityNodeInfo node, FlowStep step, int depth,
                                         boolean editableOnly) {
        if (node == null || depth > 40) {
            return null;
        }
        String text = node.isPassword() || node.getText() == null
                ? "" : node.getText().toString();
        String desc = node.getContentDescription() == null
                ? "" : node.getContentDescription().toString();
        String id = node.getViewIdResourceName() == null ? "" : node.getViewIdResourceName();
        if ((!editableOnly || node.isEditable())
                && ReplayLogic.matches(step.locatorMode, step.locatorValue, text, desc, id)) {
            return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = search(node.getChild(i), step, depth + 1,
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
