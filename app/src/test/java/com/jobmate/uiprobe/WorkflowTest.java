package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class WorkflowTest {

    private Flow flow(String id, String name, int steps, int disabled) {
        Flow flow = new Flow();
        flow.id = id;
        flow.name = name;
        for (int i = 0; i < steps; i++) {
            FlowStep step = new FlowStep();
            step.name = name + "-" + i;
            step.enabled = i >= disabled;
            flow.steps.add(step);
        }
        return flow;
    }

    @Test
    public void expandFollowsReferenceOrderAndSkipsDisabled() {
        List<Flow> flows = new ArrayList<>();
        flows.add(flow("a", "同步", 3, 1));
        flows.add(flow("b", "海投", 2, 0));
        Workflow workflow = new Workflow();
        workflow.id = "w";
        workflow.flowIds.add("b");
        workflow.flowIds.add("a");
        Workflow.Expanded expanded = Workflow.expand(workflow, flows);
        assertEquals(4, expanded.steps.size());
        assertEquals("海投", expanded.sources.get(0));
        assertEquals("同步", expanded.sources.get(3));
        assertEquals(0, expanded.missingRefs);
    }

    @Test
    public void expandCountsMissingRefsAndAllowsRepeat() {
        List<Flow> flows = new ArrayList<>();
        flows.add(flow("a", "同步", 2, 0));
        Workflow workflow = new Workflow();
        workflow.id = "w";
        workflow.flowIds.add("a");
        workflow.flowIds.add("gone");
        workflow.flowIds.add("a");
        Workflow.Expanded expanded = Workflow.expand(workflow, flows);
        assertEquals(4, expanded.steps.size());
        assertEquals(1, expanded.missingRefs);
    }

    @Test
    public void wouldCycleOnlyForSelfReference() {
        Workflow workflow = new Workflow();
        workflow.id = "w";
        assertTrue(Workflow.wouldCycle(workflow, "w"));
        assertFalse(Workflow.wouldCycle(workflow, "a"));
        assertFalse(Workflow.wouldCycle(workflow, null));
    }

    @Test
    public void referencingFindsWorkflowsForDeleteBlock() {
        Workflow one = new Workflow();
        one.flowIds.add("a");
        Workflow two = new Workflow();
        two.flowIds.add("b");
        List<Workflow> all = new ArrayList<>();
        all.add(one);
        all.add(two);
        assertEquals(1, Workflow.referencing("a", all).size());
        assertEquals(0, Workflow.referencing("c", all).size());
    }

    @Test
    public void moveRefReorders() {
        Workflow workflow = new Workflow();
        workflow.flowIds.add("a");
        workflow.flowIds.add("b");
        workflow.flowIds.add("c");
        workflow.moveRef(0, 2);
        assertEquals("b", workflow.flowIds.get(0));
        assertEquals("a", workflow.flowIds.get(2));
    }

    @Test
    public void jsonRoundTrip() {
        Workflow workflow = new Workflow();
        workflow.id = "w1";
        workflow.name = "求职工作流";
        workflow.flowIds.add("a");
        workflow.flowIds.add("b");
        List<Workflow> list = new ArrayList<>();
        list.add(workflow);
        List<Workflow> parsed = FlowJson.workflowsFromJson(FlowJson.workflowsToJson(list));
        assertEquals(1, parsed.size());
        assertEquals("求职工作流", parsed.get(0).name);
        assertEquals(2, parsed.get(0).flowIds.size());
    }
}
