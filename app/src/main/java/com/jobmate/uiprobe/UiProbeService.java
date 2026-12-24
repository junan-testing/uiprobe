package com.jobmate.uiprobe;

import android.accessibilityservice.AccessibilityService;
import android.annotation.TargetApi;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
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
    private String lastForegroundPackage = "";

    static boolean isRunning() {
        return instance != null;
    }

    /** 从界面开始录制：需要无障碍服务在运行，悬浮窗权限另行校验。 */
    static boolean startRecording(android.content.Context context, Flow resumeDraft) {
        if (instance == null) {
            return false;
        }
        RecordingSession.start(context, resumeDraft);
        instance.overlay = new OverlayController(instance, instance::finishRecording);
        instance.overlay.show();
        return true;
    }

    private void finishRecording() {
        Flow flow = RecordingSession.stop();
        if (overlay != null) {
            overlay.hide();
            overlay = null;
        }
        if (flow != null && !flow.steps.isEmpty()) {
            java.util.List<Flow> flows = FlowStore.loadFlows(this);
            flows.add(0, flow);
            FlowStore.saveFlows(this, flows);
        }
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra(MainActivity.EXTRA_OPEN_FLOWS, true);
        startActivity(intent);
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
        if (RecordingSession.isActive()
                && event.getKeyCode() == KeyEvent.KEYCODE_BACK
                && event.getAction() == KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0) {
            FlowStep step = new FlowStep();
            step.action = FlowStep.ACTION_BACK;
            step.name = "返回";
            step.packageName = lastForegroundPackage;
            step.createdAt = System.currentTimeMillis();
            RecordingSession.recordStep(step);
        }
        return super.onKeyEvent(event);
    }

    private void handleRecordingEvent(AccessibilityEvent event, int type) {
        CharSequence pkg = event.getPackageName();
        String packageName = pkg == null ? "" : pkg.toString();
        if (isIgnored(packageName)) {
            return;
        }
        switch (type) {
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                if (!packageName.isEmpty() && !packageName.equals(lastForegroundPackage)) {
                    lastForegroundPackage = packageName;
                    FlowStep launch = new FlowStep();
                    launch.action = FlowStep.ACTION_LAUNCH;
                    launch.name = "启动 " + packageName;
                    launch.packageName = packageName;
                    launch.inputText = packageName;
                    launch.createdAt = System.currentTimeMillis();
                    RecordingSession.recordStep(launch);
                }
                break;
            case AccessibilityEvent.TYPE_VIEW_CLICKED:
                RecordingSession.recordStep(stepFromEvent(event, FlowStep.ACTION_CLICK));
                break;
            case AccessibilityEvent.TYPE_VIEW_LONG_CLICKED:
                RecordingSession.recordStep(stepFromEvent(event, FlowStep.ACTION_LONG_CLICK));
                break;
            case AccessibilityEvent.TYPE_VIEW_SCROLLED: {
                FlowStep step = stepFromEvent(event, FlowStep.ACTION_SCROLL);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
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
            String hint = NameSet.clean(source.getHintText());
            step.componentName = !step.description.isEmpty() ? step.description
                    : !text.isEmpty() ? text
                    : !hint.isEmpty() ? hint
                    : shortId(step.resourceId);
        }
        if (text.isEmpty() && !event.getText().isEmpty()
                && !FlowStep.ACTION_INPUT.equals(action)) {
            text = NameSet.clean(event.getText().get(0));
            if (step.componentName.isEmpty()) {
                step.componentName = text;
            }
        }
        String[] locator = FlowStep.defaultLocator(text, step.description, step.resourceId);
        step.locatorMode = locator[0];
        step.locatorValue = locator[1];
        step.defaultLocatorMode = locator[0];
        step.defaultLocatorValue = locator[1];
        step.needsLocator = FlowStep.LOC_NONE.equals(locator[0])
                && (FlowStep.ACTION_CLICK.equals(action)
                || FlowStep.ACTION_LONG_CLICK.equals(action));
        step.name = step.componentName.isEmpty()
                ? FlowStep.actionLabel(action) + (step.needsLocator ? "（需补定位）" : "")
                : step.componentName;
        return step;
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
        String key = makeKey(target, width, height, nodes);
        if (UiSnapshot.publishNodes(target, nodes, width, height, key)) {
            failedShotKey = null;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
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
                || ignoredPackages.contains(packageName));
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
