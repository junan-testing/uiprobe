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
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

public final class UiProbeService extends AccessibilityService {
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

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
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

    @Override
    public void onInterrupt() {
        stopPendingWork();
    }

    @Override
    public void onDestroy() {
        stopPendingWork();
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
