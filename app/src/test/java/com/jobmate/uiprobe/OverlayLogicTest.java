package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** v2.3.0 悬浮窗贴边/计时与导航标签单行纯逻辑测试。 */
public class OverlayLogicTest {

    @Test
    public void dockAfterFiveSecondsIdle() {
        long last = 10_000L;
        assertFalse(OverlayLogic.shouldDock(last + 4_999L, last, false));
        assertTrue(OverlayLogic.shouldDock(last + 5_000L, last, false));
        assertTrue(OverlayLogic.shouldDock(last + 60_000L, last, false));
    }

    @Test
    public void promptActiveNeverDocks() {
        assertFalse(OverlayLogic.shouldDock(1_000_000L, 0L, true));
        assertFalse(OverlayLogic.shouldDock(1_000_000L, 0L, false, true));
    }

    @Test
    public void interactionResetsIdleTimer() {
        long last = 10_000L;
        assertEquals(5_000L, OverlayLogic.dockDelayMs(last, last));
        assertEquals(1L, OverlayLogic.dockDelayMs(last + 4_999L, last));
        assertEquals(0L, OverlayLogic.dockDelayMs(last + 9_000L, last));
        // 交互后以新时刻重新计时，5 秒内不贴边
        long touched = last + 4_000L;
        assertFalse(OverlayLogic.shouldDock(touched + 4_999L, touched, false));
    }

    @Test
    public void dockedXSnapsToNearestEdgeHalfHidden() {
        int screen = 1080;
        int view = 140;
        int half = 60;
        // 靠左：左贴边，窗口左部藏进屏幕外
        assertEquals(-half, OverlayLogic.dockedX(screen, view, 100, half));
        // 靠右：右贴边，右部藏进屏幕外
        assertEquals(screen - view + half,
                OverlayLogic.dockedX(screen, view, 900, half));
        // 正中偏左/偏右以中心判定
        assertEquals(-half, OverlayLogic.dockedX(screen, view, 400, half));
        assertEquals(screen - view + half,
                OverlayLogic.dockedX(screen, view, 500, half));
    }

    @Test
    public void clampXKeepsWindowOnScreen() {
        assertEquals(24, OverlayLogic.clampX(1080, 140, -60, 24));
        assertEquals(1080 - 140 - 24, OverlayLogic.clampX(1080, 140, 2000, 24));
        assertEquals(300, OverlayLogic.clampX(1080, 140, 300, 24));
    }

    @Test
    public void tabLabelIsSingleLine() {
        assertEquals("工作流", OverlayLogic.tabLabel("工作流"));
        assertEquals("工 作 流", OverlayLogic.tabLabel("工\n作\r流"));
        assertEquals("探查", OverlayLogic.tabLabel(" 探查 "));
        assertEquals("", OverlayLogic.tabLabel(null));
    }
}
