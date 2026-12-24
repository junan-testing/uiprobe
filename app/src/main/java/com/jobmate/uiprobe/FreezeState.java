package com.jobmate.uiprobe;

/**
 * 探查冻结状态（纯逻辑，可单测）：冻结后探查页只显示冻结那一页的
 * 快照，不随目标 App 页面变化刷新；清除后恢复实时探查。
 */
final class FreezeState {
    private boolean frozen;
    private long frozenAt;
    private String frozenPackage = "";
    /** 冻结捕获进行中：允许下一次快照发布穿透冻结拦截。 */
    private boolean capturePending;

    synchronized void beginFreezeCapture() {
        capturePending = true;
    }

    /** 是否允许发布新快照：未冻结，或正在为冻结捕获。 */
    synchronized boolean allowPublish() {
        return !frozen || capturePending;
    }

    synchronized void freeze(String packageName, long at) {
        frozen = true;
        capturePending = false;
        frozenPackage = packageName == null ? "" : packageName;
        frozenAt = at;
    }

    synchronized void clear() {
        frozen = false;
        capturePending = false;
        frozenPackage = "";
        frozenAt = 0;
    }

    synchronized boolean isFrozen() {
        return frozen;
    }

    synchronized long frozenAt() {
        return frozenAt;
    }

    synchronized String frozenPackage() {
        return frozenPackage;
    }
}
