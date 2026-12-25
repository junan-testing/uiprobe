package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class FlowStepTest {

    @Test
    public void defaultLocatorPrefersResourceId() {
        String[] locator = FlowStep.defaultLocator("消息", "消息标签", "com.demo:id/tab");
        assertEquals(FlowStep.LOC_RESOURCE_ID, locator[0]);
        assertEquals("com.demo:id/tab", locator[1]);

        String[] byDescription = FlowStep.defaultLocator("消息", "消息标签", "");
        assertEquals(FlowStep.LOC_DESCRIPTION, byDescription[0]);
        assertEquals("消息标签", byDescription[1]);
    }

    @Test
    public void defaultLocatorDynamicTailUsesStartsWith() {
        String[] locator = FlowStep.defaultLocator("全部 128", "", "");
        assertEquals(FlowStep.LOC_TEXT_STARTS, locator[0]);
        assertEquals("全部", locator[1]);

        String[] bracket = FlowStep.defaultLocator("消息(3)", "", "");
        assertEquals(FlowStep.LOC_TEXT_STARTS, bracket[0]);
        assertEquals("消息", bracket[1]);
    }

    @Test
    public void defaultLocatorFallsBackToIdThenText() {
        String[] byId = FlowStep.defaultLocator("搜索", "", "com.demo:id/search");
        assertEquals(FlowStep.LOC_RESOURCE_ID, byId[0]);

        String[] byText = FlowStep.defaultLocator("搜索", "", "");
        assertEquals(FlowStep.LOC_TEXT, byText[0]);

        String[] none = FlowStep.defaultLocator("", "", "");
        assertEquals(FlowStep.LOC_NONE, none[0]);
    }

    @Test
    public void inputLocatorDoesNotUseTheTypedValue() {
        String[] byDescAndId = FlowStep.defaultInputLocator("搜索框", "com.demo:id/et_search");
        assertEquals(FlowStep.LOC_RESOURCE_ID, byDescAndId[0]);
        assertEquals("com.demo:id/et_search", byDescAndId[1]);

        String[] byDesc = FlowStep.defaultInputLocator("搜索框", "");
        assertEquals(FlowStep.LOC_DESCRIPTION, byDesc[0]);
        assertEquals("搜索框", byDesc[1]);

        assertArrayEquals(new String[]{FlowStep.LOC_NONE, ""},
                FlowStep.defaultInputLocator("", ""));
    }

    @Test
    public void recordedCandidatesFollowResourceIdPriority() {
        FlowStep click = new FlowStep();
        click.description = "搜索入口";
        click.resourceId = "com.demo:id/search";

        RecorderLogic.addRecordedCandidates(click, "搜索", false);

        assertEquals(3, click.candidates.size());
        assertEquals(FlowStep.LOC_RESOURCE_ID, click.candidates.get(0).mode);
        assertEquals(FlowStep.LOC_DESCRIPTION, click.candidates.get(1).mode);
        assertEquals(FlowStep.LOC_TEXT, click.candidates.get(2).mode);

        FlowStep input = new FlowStep();
        input.description = "搜索框";
        input.resourceId = "com.demo:id/et_search";
        RecorderLogic.addRecordedCandidates(input, "正在输入的值", true);
        assertEquals(2, input.candidates.size());
        assertEquals(FlowStep.LOC_RESOURCE_ID, input.candidates.get(0).mode);
        assertEquals(FlowStep.LOC_DESCRIPTION, input.candidates.get(1).mode);
    }

    @Test
    public void legacyTextPrimaryIsPromotedToResourceId() {
        FlowStep step = new FlowStep();
        step.locatorMode = FlowStep.LOC_TEXT;
        step.locatorValue = "Go";
        step.description = "前往";
        step.resourceId = "com.demo:id/go";
        step.addCandidate(FlowStep.LOC_TEXT, "Go");
        step.addCandidate(FlowStep.LOC_DESCRIPTION, "前往");
        step.addCandidate(FlowStep.LOC_RESOURCE_ID, "com.demo:id/go");

        step.normalizeStableLocator();

        assertEquals(FlowStep.LOC_RESOURCE_ID, step.locatorMode);
        assertEquals("com.demo:id/go", step.locatorValue);
        assertEquals(FlowStep.LOC_RESOURCE_ID, step.candidates.get(0).mode);
        assertEquals(FlowStep.LOC_DESCRIPTION, step.candidates.get(1).mode);
        assertEquals(FlowStep.LOC_TEXT, step.candidates.get(2).mode);
    }

    @Test
    public void imeEnterActionHasLabel() {
        assertEquals("回车", FlowStep.actionLabel(FlowStep.ACTION_IME_ENTER));
        assertEquals("描述", FlowStep.locatorModeLabel(FlowStep.LOC_DESCRIPTION));
    }

    @Test
    public void repeatedImeEnterWithinDedupeWindowIsMerged() {
        List<FlowStep> steps = new ArrayList<>();
        FlowStep first = new FlowStep();
        first.action = FlowStep.ACTION_IME_ENTER;
        first.name = "回车";
        first.createdAt = 1000;
        RecorderLogic.append(steps, first, 1000);

        FlowStep second = new FlowStep();
        second.action = FlowStep.ACTION_IME_ENTER;
        second.name = "回车";
        second.createdAt = 1200;
        assertFalse(RecorderLogic.append(steps, second, 1200));
        assertEquals(1, steps.size());
    }

    @Test
    public void launchApprovalWaitCarriesDurationAndTarget() {
        FlowStep wait = FlowStep.launchApprovalWait("com.demo.app");
        assertEquals(FlowStep.ACTION_WAIT, wait.action);
        assertEquals("等待同意打开 APP", wait.name);
        assertEquals("com.demo.app", wait.packageName);
        assertEquals(FlowStep.LAUNCH_APPROVAL_WAIT_MS, wait.inputText);
    }

    @Test
    public void passwordInputNeverRecordsPlaintext() {
        assertEquals(FlowStep.PASSWORD_PLACEHOLDER,
                FlowStep.recordedInput(true, "secret123"));
        assertEquals("测试工程师", FlowStep.recordedInput(false, "测试工程师"));
    }

    @Test
    public void inputToVariable() {
        assertEquals("${keyword}", FlowStep.toVariable("keyword"));
        assertEquals("${input}", FlowStep.toVariable(""));
        assertTrue(FlowStep.isVariable("${password}"));
        assertFalse(FlowStep.isVariable("普通文本"));
    }
}
