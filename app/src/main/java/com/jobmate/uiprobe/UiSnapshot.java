package com.jobmate.uiprobe;

import android.graphics.Bitmap;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** 服务与界面之间的内存快照；进程退出即清空。 */
final class UiSnapshot {
    private static final Object LOCK = new Object();
    private static String packageName = "";
    private static ArrayList<UiNode> nodes = new ArrayList<>();
    private static int screenWidth;
    private static int screenHeight;
    private static String screenKey = "";
    private static Bitmap screenshot;
    private static final FreezeState freeze = new FreezeState();
    private static WeakReference<MainActivity> activity = new WeakReference<>(null);

    private UiSnapshot() {
    }

    static void attach(MainActivity value) {
        synchronized (LOCK) {
            activity = new WeakReference<>(value);
        }
    }

    static void detach(MainActivity value) {
        synchronized (LOCK) {
            if (activity.get() == value) {
                activity.clear();
            }
        }
    }

    static State state() {
        synchronized (LOCK) {
            return new State(
                    packageName, new ArrayList<>(nodes),
                    screenWidth, screenHeight, screenKey, screenshot
            );
        }
    }

    static boolean publishNodes(
            String newPackage, List<UiNode> newNodes, int width, int height, String key
    ) {
        if (!freeze.allowPublish()) {
            return false;
        }
        MainActivity target;
        synchronized (LOCK) {
            if (key.equals(screenKey)) {
                return false;
            }
            packageName = newPackage;
            nodes = new ArrayList<>(newNodes);
            screenWidth = width;
            screenHeight = height;
            screenKey = key;
            screenshot = null;
            target = activity.get();
        }
        if (target != null) {
            target.onSnapshotChanged();
        }
        return true;
    }

    static boolean isCurrentKey(String key) {
        synchronized (LOCK) {
            return key.equals(screenKey);
        }
    }

    static boolean needsScreenshot(String key) {
        synchronized (LOCK) {
            return key.equals(screenKey) && screenshot == null;
        }
    }

    static void publishScreenshot(Bitmap shot, String key) {
        MainActivity target;
        synchronized (LOCK) {
            if (shot == null || !key.equals(screenKey)) {
                return;
            }
            screenshot = shot;
            target = activity.get();
        }
        if (target != null) {
            target.onSnapshotChanged();
        }
    }


    // ---------- 探查冻结（v2.1.0） ----------

    static FreezeState freezeState() {
        return freeze;
    }

    static void beginFreezeCapture() {
        freeze.beginFreezeCapture();
    }

    /** 把当前快照冻结为探查详情，页面变化不再刷新。 */
    static void freezeNow() {
        MainActivity target;
        synchronized (LOCK) {
            freeze.freeze(packageName, System.currentTimeMillis());
            target = activity.get();
        }
        if (target != null) {
            target.onSnapshotChanged();
        }
    }

    /** 清除冻结快照并清空当前探查，恢复实时探查。 */
    static void clearProbe() {
        MainActivity target;
        synchronized (LOCK) {
            freeze.clear();
            packageName = "";
            nodes = new ArrayList<>();
            screenKey = "";
            screenshot = null;
            target = activity.get();
        }
        if (target != null) {
            target.onSnapshotChanged();
        }
    }

    static final class State {
        final String packageName;
        final ArrayList<UiNode> nodes;
        final int screenWidth;
        final int screenHeight;
        final String screenKey;
        final Bitmap screenshot;

        State(
                String packageName, ArrayList<UiNode> nodes,
                int screenWidth, int screenHeight, String screenKey, Bitmap screenshot
        ) {
            this.packageName = packageName;
            this.nodes = nodes;
            this.screenWidth = screenWidth;
            this.screenHeight = screenHeight;
            this.screenKey = screenKey;
            this.screenshot = screenshot;
        }
    }
}
