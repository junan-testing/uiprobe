package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ReplayLogicTest {

    @Test
    public void locatorModesMatch() {
        assertTrue(ReplayLogic.matches(FlowStep.LOC_TEXT, "全部", "全部", "", ""));
        assertFalse(ReplayLogic.matches(FlowStep.LOC_TEXT, "全部", "全部 128", "", ""));
        assertTrue(ReplayLogic.matches(
                FlowStep.LOC_TEXT_STARTS, "全部", "全部 128", "", ""));
        assertTrue(ReplayLogic.matches(
                FlowStep.LOC_TEXT_CONTAINS, "消息", "新消息通知", "", ""));
        assertTrue(ReplayLogic.matches(
                FlowStep.LOC_DESCRIPTION, "搜索入口", "", "搜索入口", ""));
        assertTrue(ReplayLogic.matches(FlowStep.LOC_RESOURCE_ID,
                "com.demo:id/btn_login", "", "", "com.demo:id/btn_login"));
        assertTrue(ReplayLogic.matches(FlowStep.LOC_RESOURCE_ID,
                "btn_login", "", "", "com.demo:id/btn_login"));
        assertFalse(ReplayLogic.matches(FlowStep.LOC_TEXT, "", "全部", "", ""));
        assertFalse(ReplayLogic.matches(FlowStep.LOC_NONE, "全部", "全部", "", ""));
    }

    @Test
    public void variablesCollectedAndResolved() {
        List<FlowStep> steps = new ArrayList<>();
        FlowStep password = new FlowStep();
        password.action = FlowStep.ACTION_INPUT;
        password.inputText = "${password}";
        FlowStep keyword = new FlowStep();
        keyword.action = FlowStep.ACTION_INPUT;
        keyword.inputText = "${keyword}";
        FlowStep disabled = new FlowStep();
        disabled.action = FlowStep.ACTION_INPUT;
        disabled.inputText = "${ignored}";
        disabled.enabled = false;
        steps.add(password);
        steps.add(keyword);
        steps.add(disabled);
        List<String> vars = ReplayLogic.neededVariables(steps);
        assertEquals(2, vars.size());
        assertEquals("password", vars.get(0));
        Map<String, String> values = new HashMap<>();
        values.put("keyword", "测试开发");
        assertEquals("测试开发", ReplayLogic.resolveInput("${keyword}", values));
        assertNull(ReplayLogic.resolveInput("${password}", values));
        assertEquals("原文", ReplayLogic.resolveInput("原文", values));
        assertTrue(ReplayLogic.isPasswordVariable("${password}"));
    }

    @Test
    public void launchStepGetsWaitOnlyWhenOneIsMissing() {
        FlowStep launch = new FlowStep();
        launch.action = FlowStep.ACTION_LAUNCH;
        launch.inputText = "com.demo.app";
        FlowStep click = new FlowStep();
        click.action = FlowStep.ACTION_CLICK;

        List<FlowStep> inserted = ReplayLogic.withLaunchWaits(List.of(launch, click));
        assertEquals(3, inserted.size());
        assertEquals(FlowStep.ACTION_WAIT, inserted.get(1).action);
        assertEquals(FlowStep.LAUNCH_APPROVAL_WAIT_MS, inserted.get(1).inputText);

        FlowStep existingWait = FlowStep.launchApprovalWait("com.demo.app");
        List<FlowStep> unchanged = ReplayLogic.withLaunchWaits(
                List.of(launch, existingWait, click));
        assertEquals(3, unchanged.size());
        assertEquals(FlowStep.ACTION_WAIT, unchanged.get(1).action);
    }

    @Test
    public void replayCleanupDropsInputMethodAndRecordingArtifacts() {
        FlowStep launch = flowStep(FlowStep.ACTION_LAUNCH, "com.demo.app");
        ArrayList<FlowStep> steps = new ArrayList<>();
        steps.add(launch);
        steps.add(FlowStep.launchApprovalWait("com.demo.app"));
        FlowStep zeroScroll = flowStep(FlowStep.ACTION_SCROLL, "com.demo.app");
        zeroScroll.inputText = "向上滑动约 0px";
        steps.add(zeroScroll);
        FlowStep emptyClick = flowStep(FlowStep.ACTION_CLICK, "com.demo.app");
        emptyClick.needsLocator = true;
        steps.add(emptyClick);
        FlowStep fieldClick = flowStep(FlowStep.ACTION_CLICK, "com.demo.app");
        fieldClick.locatorMode = FlowStep.LOC_TEXT;
        fieldClick.locatorValue = "医学软件";
        fieldClick.resourceId = "com.demo:id/et_search";
        steps.add(fieldClick);
        steps.add(flowStep(FlowStep.ACTION_LAUNCH,
                "com.sohu.inputmethod.sogou.xiaomi"));
        steps.add(FlowStep.launchApprovalWait("com.sohu.inputmethod.sogou.xiaomi"));
        FlowStep input = flowStep(FlowStep.ACTION_INPUT, "com.demo.app");
        input.locatorMode = FlowStep.LOC_RESOURCE_ID;
        input.locatorValue = "com.demo:id/et_search";
        steps.add(input);
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "com.demo.app"));
        steps.add(FlowStep.launchApprovalWait("com.demo.app"));
        FlowStep mine = flowStep(FlowStep.ACTION_CLICK, "com.demo.app");
        mine.locatorMode = FlowStep.LOC_TEXT;
        mine.locatorValue = "我的";
        steps.add(mine);

        List<FlowStep> prepared = ReplayLogic.prepareForReplay(
                steps, Set.of("com.sohu.inputmethod.sogou.xiaomi"));

        assertEquals(5, prepared.size());
        assertEquals(FlowStep.ACTION_LAUNCH, prepared.get(0).action);
        assertEquals(FlowStep.ACTION_WAIT, prepared.get(1).action);
        assertEquals("医学软件", prepared.get(2).locatorValue);
        assertEquals(FlowStep.ACTION_INPUT, prepared.get(3).action);
        assertEquals("我的", prepared.get(4).locatorValue);
    }

    @Test
    public void replayCleanupKeepsRealAppSwitches() {
        ArrayList<FlowStep> steps = new ArrayList<>();
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "com.demo.a"));
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "com.demo.b"));
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "com.demo.a"));

        List<FlowStep> prepared = ReplayLogic.prepareForReplay(steps, Set.of());

        assertEquals(3, prepared.size());
        assertEquals("com.demo.a", prepared.get(0).inputText);
        assertEquals("com.demo.b", prepared.get(1).inputText);
        assertEquals("com.demo.a", prepared.get(2).inputText);
    }

    @Test
    public void replayCleanupKeepsExplicitSameAppRelaunchWithoutIme() {
        ArrayList<FlowStep> steps = new ArrayList<>();
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "com.demo.a"));
        FlowStep click = flowStep(FlowStep.ACTION_CLICK, "com.demo.a");
        click.locatorMode = FlowStep.LOC_TEXT;
        click.locatorValue = "开始";
        steps.add(click);
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "com.demo.a"));

        List<FlowStep> prepared = ReplayLogic.prepareForReplay(steps, Set.of());

        assertEquals(3, prepared.size());
        assertEquals("com.demo.a", prepared.get(0).inputText);
        assertEquals(FlowStep.ACTION_CLICK, prepared.get(1).action);
        assertEquals("com.demo.a", prepared.get(2).inputText);
    }

    @Test
    public void replayCleanupDropsSystemUiPluginLaunchAndDuplicateReturnLaunch() {
        ArrayList<FlowStep> steps = new ArrayList<>();
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "tv.danmaku.bili"));
        steps.add(FlowStep.launchApprovalWait("tv.danmaku.bili"));
        FlowStep skip = flowStep(FlowStep.ACTION_CLICK, "tv.danmaku.bili");
        skip.locatorMode = FlowStep.LOC_TEXT_STARTS;
        skip.locatorValue = "跳过";
        steps.add(skip);
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "miui.systemui.plugin"));
        steps.add(FlowStep.launchApprovalWait("miui.systemui.plugin"));
        FlowStep tab = flowStep(FlowStep.ACTION_CLICK, "tv.danmaku.bili");
        tab.locatorMode = FlowStep.LOC_TEXT;
        tab.locatorValue = "小北眼中的软件测试";
        steps.add(tab);
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "tv.danmaku.bili"));
        steps.add(FlowStep.launchApprovalWait("tv.danmaku.bili"));
        steps.add(flowStep(FlowStep.ACTION_INPUT, "tv.danmaku.bili"));

        List<FlowStep> prepared = ReplayLogic.prepareForReplay(steps, Set.of());

        assertEquals(5, prepared.size());
        assertEquals(FlowStep.ACTION_LAUNCH, prepared.get(0).action);
        assertEquals("tv.danmaku.bili", prepared.get(0).inputText);
        assertEquals(FlowStep.ACTION_CLICK, prepared.get(2).action);
        assertEquals(FlowStep.ACTION_CLICK, prepared.get(3).action);
        assertEquals("小北眼中的软件测试", prepared.get(3).locatorValue);
        assertEquals(FlowStep.ACTION_INPUT, prepared.get(4).action);
    }

    @Test
    public void systemUiOverlayPackagesAreRecognized() {
        assertTrue(ReplayLogic.isSystemOverlayPackage("miui.systemui.plugin"));
        assertTrue(ReplayLogic.isSystemOverlayPackage("com.android.systemui"));
        assertTrue(ReplayLogic.isSystemOverlayPackage("com.miui.systemui"));
        assertFalse(ReplayLogic.isSystemOverlayPackage("tv.danmaku.bili"));
        assertFalse(ReplayLogic.isSystemOverlayPackage("com.demo.app"));
    }

    @Test
    public void loadTimeCleanupRemovesOnlySystemOverlayArtifacts() {
        ArrayList<FlowStep> steps = new ArrayList<>();
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "tv.danmaku.bili"));
        steps.add(FlowStep.launchApprovalWait("tv.danmaku.bili"));
        steps.add(flowStep(FlowStep.ACTION_CLICK, "tv.danmaku.bili"));
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "miui.systemui.plugin"));
        steps.add(FlowStep.launchApprovalWait("miui.systemui.plugin"));
        steps.add(flowStep(FlowStep.ACTION_CLICK, "tv.danmaku.bili"));
        steps.add(flowStep(FlowStep.ACTION_LAUNCH, "tv.danmaku.bili"));
        steps.add(FlowStep.launchApprovalWait("tv.danmaku.bili"));
        steps.add(flowStep(FlowStep.ACTION_INPUT, "tv.danmaku.bili"));

        List<FlowStep> cleaned = ReplayLogic.cleanSystemOverlayArtifacts(steps);

        assertEquals(5, cleaned.size());
        assertEquals(FlowStep.ACTION_LAUNCH, cleaned.get(0).action);
        assertEquals(FlowStep.ACTION_CLICK, cleaned.get(2).action);
        assertEquals(FlowStep.ACTION_CLICK, cleaned.get(3).action);
        assertEquals(FlowStep.ACTION_INPUT, cleaned.get(4).action);
    }

    @Test
    public void zeroDistanceAndUnusableClickAreRecognized() {
        assertTrue(ReplayLogic.isZeroDistanceNote("向上滑动约 0px"));
        assertFalse(ReplayLogic.isZeroDistanceNote("向上滑动约 600px"));
        assertFalse(ReplayLogic.isZeroDistanceNote("滑动"));

        FlowStep click = flowStep(FlowStep.ACTION_CLICK, "com.demo.app");
        assertTrue(RecorderLogic.isUnusableClick(click));
        click.left = 10;
        click.top = 10;
        click.right = 40;
        click.bottom = 40;
        assertFalse(RecorderLogic.isUnusableClick(click));
    }

    @Test
    public void iconClickWithoutAccessibilityNodeSurvivesUnlessItIsScrollNoise() {
        FlowStep search = flowStep(FlowStep.ACTION_CLICK, "com.hpbr.bosszhipin");
        assertTrue(RecorderLogic.isUnusableClick(search));
        assertFalse(RecorderLogic.shouldDropClick(search, 1800, 0));
        assertTrue(RecorderLogic.shouldDropClick(search, 2008, 2000));
        assertFalse(RecorderLogic.shouldDropClick(search, 3001, 2000));
    }

    @Test
    public void percentFallbackTurnsAnUnlabeledClickIntoCoordinateStep() {
        FlowStep click = flowStep(FlowStep.ACTION_CLICK, "com.hpbr.bosszhipin");
        assertTrue(RecorderLogic.applyPercentBounds(click, 92f, 8.9f, 1080, 2400, 30));
        assertTrue(click.hasBounds());
        assertEquals(994, (click.left + click.right) / 2);
        assertEquals(214, (click.top + click.bottom) / 2);
        assertFalse(RecorderLogic.isUnusableClick(click));
        assertFalse(RecorderLogic.applyPercentBounds(click, 101f, 8.9f, 1080, 2400, 30));
    }

    private static FlowStep flowStep(String action, String packageName) {
        FlowStep step = new FlowStep();
        step.action = action;
        step.packageName = packageName;
        if (FlowStep.ACTION_LAUNCH.equals(action)) {
            step.inputText = packageName;
        }
        return step;
    }

    @Test
    public void swipeAndWaitParsing() {
        int[] up = ReplayLogic.swipeVector("向上滑动约 600px");
        assertEquals(0, up[0]);
        assertEquals(-600, up[1]);
        int[] down = ReplayLogic.swipeVector("向下滑动约 300px");
        assertEquals(300, down[1]);
        FlowStep wait = new FlowStep();
        wait.inputText = "2500";
        assertEquals(2500, ReplayLogic.waitMs(wait));
        wait.inputText = "abc";
        assertEquals(1000, ReplayLogic.waitMs(wait));
    }

    @Test
    public void freezeStateBlocksPublishUntilClear() {
        FreezeState freeze = new FreezeState();
        assertTrue(freeze.allowPublish());
        freeze.beginFreezeCapture();
        assertTrue(freeze.allowPublish());
        freeze.freeze("com.demo", 123L);
        assertTrue(freeze.isFrozen());
        assertFalse(freeze.allowPublish());
        assertEquals("com.demo", freeze.frozenPackage());
        freeze.clear();
        assertFalse(freeze.isFrozen());
        assertTrue(freeze.allowPublish());
    }
}
