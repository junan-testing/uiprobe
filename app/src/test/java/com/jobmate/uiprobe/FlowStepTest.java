package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FlowStepTest {

    @Test
    public void defaultLocatorPrefersText() {
        String[] locator = FlowStep.defaultLocator("消息", "消息标签", "com.demo:id/tab");
        assertEquals(FlowStep.LOC_TEXT, locator[0]);
        assertEquals("消息", locator[1]);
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
    public void defaultLocatorFallsBackToDescriptionThenId() {
        String[] byDesc = FlowStep.defaultLocator("", "搜索入口", "com.demo:id/search");
        assertEquals(FlowStep.LOC_DESCRIPTION, byDesc[0]);
        assertEquals("搜索入口", byDesc[1]);

        String[] byId = FlowStep.defaultLocator("", "", "com.demo:id/search");
        assertEquals(FlowStep.LOC_RESOURCE_ID, byId[0]);

        String[] none = FlowStep.defaultLocator("", "", "");
        assertEquals(FlowStep.LOC_NONE, none[0]);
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
