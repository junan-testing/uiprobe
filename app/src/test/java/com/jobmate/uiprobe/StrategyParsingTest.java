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

        FlowStep.Candidate byDesc = FlowPage.parseCandidateLine("无障碍ID=搜索");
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
}
