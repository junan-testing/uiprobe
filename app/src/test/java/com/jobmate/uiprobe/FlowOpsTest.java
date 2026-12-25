package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;

public class FlowOpsTest {

    @Test
    public void copyKeepsFolderMembership() {
        Flow flow = flowWithSteps("点击");
        flow.folderId = "folder-1";
        assertEquals("folder-1", flow.copy().folderId);
    }

    private Flow flowWithSteps(String... names) {
        Flow flow = new Flow();
        for (String name : names) {
            FlowStep step = new FlowStep();
            step.name = name;
            flow.steps.add(step);
        }
        return flow;
    }

    private String names(Flow flow) {
        StringBuilder out = new StringBuilder();
        for (FlowStep step : flow.steps) {
            out.append(step.name);
        }
        return out.toString();
    }

    @Test
    public void moveStepReorders() {
        Flow flow = flowWithSteps("甲", "乙", "丙", "丁");
        flow.moveStep(0, 2);
        assertEquals("乙丙甲丁", names(flow));
        flow.moveStep(3, 0);
        assertEquals("丁乙丙甲", names(flow));
        flow.moveStep(1, 99);
        assertEquals("丁丙甲乙", names(flow));
    }

    @Test
    public void undoRestoresOrderAndDeletion() {
        Flow flow = flowWithSteps("甲", "乙", "丙");
        Flow.History history = new Flow.History();

        history.push(flow.steps);
        flow.moveStep(0, 2);
        assertEquals("乙丙甲", names(flow));
        assertTrue(history.undoInto(flow));
        assertEquals("甲乙丙", names(flow));

        history.push(flow.steps);
        flow.removeStep(1);
        assertEquals("甲丙", names(flow));
        assertTrue(history.undoInto(flow));
        assertEquals("甲乙丙", names(flow));
        assertFalse(history.canUndo());
        assertFalse(history.undoInto(flow));
    }

    @Test
    public void findByIdReturnsCurrentFlowAfterReload() {
        Flow original = flowWithSteps("甲", "乙");
        original.id = "flow-1";
        Flow reloaded = flowWithSteps("甲", "乙");
        reloaded.id = "flow-1";
        java.util.ArrayList<Flow> flows = new java.util.ArrayList<>();
        flows.add(reloaded);

        Flow found = Flow.findById(flows, original.id);
        assertTrue(found == reloaded);
        assertTrue(Flow.findById(flows, "missing") == null);
        assertTrue(Flow.findById(null, "flow-1") == null);
    }

    @Test
    public void inputStepsMergeByComponent() {
        ArrayList<FlowStep> steps = new ArrayList<>();
        FlowStep first = inputStep("com.demo:id/search", "测");
        FlowStep second = inputStep("com.demo:id/search", "测试工程师");
        assertTrue(RecorderLogic.append(steps, first, 1000));
        assertFalse(RecorderLogic.append(steps, second, 1200));
        assertEquals(1, steps.size());
        assertEquals("测试工程师", steps.get(0).inputText);
    }

    @Test
    public void duplicateClicksDeduped() {
        ArrayList<FlowStep> steps = new ArrayList<>();
        FlowStep first = clickStep();
        FlowStep duplicate = clickStep();
        FlowStep later = clickStep();
        assertTrue(RecorderLogic.append(steps, first, 1000));
        assertFalse(RecorderLogic.append(steps, duplicate, 1100));
        assertTrue(RecorderLogic.append(steps, later, 3000));
        assertEquals(2, steps.size());
    }

    @Test
    public void scrollStepsMergeDistance() {
        ArrayList<FlowStep> steps = new ArrayList<>();
        FlowStep first = new FlowStep();
        first.action = FlowStep.ACTION_SCROLL;
        first.packageName = "com.demo";
        first.inputText = RecorderLogic.scrollNote(0, 400);
        FlowStep second = new FlowStep();
        second.action = FlowStep.ACTION_SCROLL;
        second.packageName = "com.demo";
        second.inputText = RecorderLogic.scrollNote(0, 300);
        assertTrue(RecorderLogic.append(steps, first, 1000));
        assertFalse(RecorderLogic.append(steps, second, 1500));
        assertEquals("向上滑动约 700px", steps.get(0).inputText);
    }

    private FlowStep inputStep(String resourceId, String text) {
        FlowStep step = new FlowStep();
        step.action = FlowStep.ACTION_INPUT;
        step.packageName = "com.demo";
        step.resourceId = resourceId;
        step.inputText = text;
        return step;
    }

    private FlowStep clickStep() {
        FlowStep step = new FlowStep();
        step.action = FlowStep.ACTION_CLICK;
        step.packageName = "com.demo";
        step.resourceId = "com.demo:id/btn";
        step.left = 0;
        step.top = 0;
        step.right = 100;
        step.bottom = 50;
        return step;
    }
}
