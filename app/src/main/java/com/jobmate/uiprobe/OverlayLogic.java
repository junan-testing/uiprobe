package com.jobmate.uiprobe;

/**
 * 悬浮窗纯逻辑（v2.3.0）：5 秒无操作贴边收起的计时与吸附位置，
 * 以及底部导航标签单行保护。抽纯函数便于单测，行为层只调用不重算。
 */
final class OverlayLogic {
    /** 无操作多久后自动贴边吸附并收起面板（Leo 定版 5 秒）。 */
    static final long IDLE_DOCK_MS = 5_000L;

    private OverlayLogic() {
    }

    /**
     * 是否该贴边收起：距上次与悬浮窗交互已满 5 秒。
     * 提示（回放失败/变量输入）显示中不收起，避免冲掉待处理操作；
     * 录制本身不阻止收起（收起不中断任务）；回放期间保持面板完整展开。
     */
    static boolean shouldDock(long nowMs, long lastInteractionMs, boolean promptActive) {
        return shouldDock(nowMs, lastInteractionMs, promptActive, false);
    }

    /**
     * 回放期间面板保持完整展开，避免贴边半隐藏挡住回放操作。
     * promptActive 仍优先于回放状态。
     */
    static boolean shouldDock(long nowMs, long lastInteractionMs,
                              boolean promptActive, boolean replaying) {
        if (promptActive || replaying) {
            return false;
        }
        return nowMs - lastInteractionMs >= IDLE_DOCK_MS;
    }

    /** 距下次贴边检查还需等待的毫秒数（已到期为 0）。 */
    static long dockDelayMs(long nowMs, long lastInteractionMs) {
        return Math.max(0L, IDLE_DOCK_MS - (nowMs - lastInteractionMs));
    }

    /**
     * 贴边吸附后的窗口 x：按窗口中心离哪边近吸附哪边，
     * 半隐藏露出约一半悬浮球（halfHidePx 为藏进屏幕外的像素数）。
     * 返回值可为负（左贴边时窗口左部在屏幕外），窗口需 FLAG_LAYOUT_NO_LIMITS。
     */
    static int dockedX(int screenWidthPx, int viewWidthPx, int currentXPx, int halfHidePx) {
        int center = currentXPx + viewWidthPx / 2;
        if (center < screenWidthPx / 2) {
            return -halfHidePx;
        }
        return screenWidthPx - viewWidthPx + halfHidePx;
    }

    /** 展开/拖动时把 x 夹回屏幕内（完整露出）。 */
    static int clampX(int screenWidthPx, int viewWidthPx, int xPx, int marginPx) {
        int max = Math.max(marginPx, screenWidthPx - viewWidthPx - marginPx);
        return Math.max(marginPx, Math.min(max, xPx));
    }

    /** 底部导航标签单行保护：去掉换行与首尾空白，杜绝竖排换行。 */
    static String tabLabel(String label) {
        if (label == null) {
            return "";
        }
        return label.replace('\n', ' ').replace('\r', ' ').trim();
    }
}
