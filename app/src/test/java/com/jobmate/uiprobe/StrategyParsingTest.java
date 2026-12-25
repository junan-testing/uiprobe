package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.ArrayList;

public class StrategyParsingTest {

    @Test
    public void parsesCandidateLinesWithUserFacingTypeLabels() {
        FlowStep.Candidate byId = FlowPage.parseCandidateLine("资源ID=com.demo:id/go");
        assertNotNull(byId);
        assertEquals(FlowStep.LOC_RESOURCE_ID, byId.mode);
        assertEquals("com.demo:id/go", byId.value);

        FlowStep.Candidate byDesc = FlowPage.parseCandidateLine("描述=搜索");
        assertNotNull(byDesc);
        assertEquals(FlowStep.LOC_DESCRIPTION, byDesc.mode);
        assertEquals("搜索", byDesc.value);

        assertNull(FlowPage.parseCandidateLine("搜索"));
        assertNull(FlowPage.parseCandidateLine("资源ID="));
    }

    @Test
    public void parsesMultipleCandidatesInEnteredOrder() {
        ArrayList<FlowStep.Candidate> candidates =
                FlowPage.parseCandidateLines("描述=搜索\n文本开头=搜索");
        assertNotNull(candidates);
        assertEquals(2, candidates.size());
        assertEquals(FlowStep.LOC_DESCRIPTION, candidates.get(0).mode);
        assertEquals("搜索", candidates.get(0).value);
        assertEquals(FlowStep.LOC_TEXT_STARTS, candidates.get(1).mode);
        assertEquals("搜索", candidates.get(1).value);
    }

    @Test
    public void waitSecondsEditorRoundTripAndLimits() {
        assertEquals("3", FlowPage.waitSecondsText("3000"));
        assertEquals("1.5", FlowPage.waitSecondsText("1500"));
        assertEquals(Long.valueOf(3000), FlowPage.parseWaitSeconds("3"));
        assertEquals(Long.valueOf(500), FlowPage.parseWaitSeconds("0.5"));
        assertNull(FlowPage.parseWaitSeconds("0"));
        assertNull(FlowPage.parseWaitSeconds("61"));
        assertNull(FlowPage.parseWaitSeconds("abc"));
    }
}
