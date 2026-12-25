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
