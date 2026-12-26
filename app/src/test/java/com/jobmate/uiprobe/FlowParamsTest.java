package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FlowParamsTest {

    @Test
    public void extendedParamsRoundTripThroughJson() {
        Flow flow = new Flow();
        flow.id = "flow-params";
        flow.name = "扩展参数";
        FlowStep swipe = new FlowStep();
        swipe.id = "step-swipe";
        swipe.action = FlowStep.ACTION_SWIPE;
        swipe.name = "滑动";
        swipe.setParam("startX", "50");
        swipe.setParam("startY", "80");
        swipe.setParam("endX", "50");
        swipe.setParam("endY", "20");
        swipe.setParam("duration", "300");
        flow.steps.add(swipe);

        Flow parsed = FlowJson.flowFromJson(FlowJson.flowToJson(flow));
        assertEquals(1, parsed.steps.size());
        FlowStep restored = parsed.steps.get(0);
        assertEquals(FlowStep.ACTION_SWIPE, restored.action);
        assertEquals("50", restored.param("startX"));
        assertEquals("80", restored.param("startY"));
        assertEquals("50", restored.param("endX"));
        assertEquals("20", restored.param("endY"));
        assertEquals("300", restored.param("duration"));
    }

    @Test
    public void paramsAreIndependentAfterCopy() {
        FlowStep source = new FlowStep();
        source.setParam("x", "10");
        FlowStep copy = source.copy();
        copy.setParam("x", "20");
        assertEquals("10", source.param("x"));
        assertEquals("20", copy.param("x"));
    }

    @Test
    public void locatorFromTextRecognisesIdsAndText() {
        FlowStep.Candidate id = FlowStep.locatorFromText("com.demo:id/search");
        assertEquals(FlowStep.LOC_RESOURCE_ID, id.mode);
        assertEquals("com.demo:id/search", id.value);

        FlowStep.Candidate id2 = FlowStep.locatorFromText("id=com.demo:id/save");
        assertEquals(FlowStep.LOC_RESOURCE_ID, id2.mode);

        FlowStep.Candidate text = FlowStep.locatorFromText("搜索");
        assertEquals(FlowStep.LOC_TEXT, text.mode);
        assertEquals("搜索", text.value);
        assertTrue(FlowStep.isLocatorUsable(text.mode, text.value));
    }
}
