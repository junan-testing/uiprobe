package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class FlowJsonTest {

    private Flow sampleFlow() {
        Flow flow = new Flow();
        flow.id = "flow-1";
        flow.name = "同步流程 \"测试\"";
        flow.targetPackage = "com.example.app";
        flow.folderId = "folder-1";
        flow.createdAt = 1000L;
        flow.updatedAt = 2000L;

        FlowStep click = new FlowStep();
        click.id = "step-1";
        click.name = "消息标签页";
        click.action = FlowStep.ACTION_CLICK;
        click.locatorMode = FlowStep.LOC_TEXT;
        click.locatorValue = "消息";
        click.defaultLocatorMode = FlowStep.LOC_TEXT;
        click.defaultLocatorValue = "消息";
        click.componentName = "消息";
        click.resourceId = "com.example:id/tab_msg";
        click.className = "android.widget.TextView";
        click.packageName = "com.example.app";
        click.left = 10;
        click.top = 20;
        click.right = 110;
        click.bottom = 70;
        click.note = "第一步\n换行备注";
        click.createdAt = 1500L;
        flow.steps.add(click);

        FlowStep input = new FlowStep();
        input.id = "step-2";
        input.name = "输入密码";
        input.action = FlowStep.ACTION_INPUT;
        input.inputText = FlowStep.PASSWORD_PLACEHOLDER;
        input.enabled = false;
        input.needsLocator = true;
        flow.steps.add(input);
        return flow;
    }

    @Test
    public void flowRoundTrip() {
        Flow original = sampleFlow();
        Flow parsed = FlowJson.flowFromJson(FlowJson.flowToJson(original));
        assertEquals(original.id, parsed.id);
        assertEquals(original.name, parsed.name);
        assertEquals(original.targetPackage, parsed.targetPackage);
        assertEquals(original.folderId, parsed.folderId);
        assertEquals(original.createdAt, parsed.createdAt);
        assertEquals(2, parsed.steps.size());

        FlowStep click = parsed.steps.get(0);
        assertEquals("消息标签页", click.name);
        assertEquals(FlowStep.LOC_RESOURCE_ID, click.locatorMode);
        assertEquals("com.example:id/tab_msg", click.locatorValue);
        assertEquals(10, click.left);
        assertEquals(70, click.bottom);
        assertEquals("第一步\n换行备注", click.note);
        assertTrue(click.enabled);
        assertFalse(click.needsLocator);

        FlowStep input = parsed.steps.get(1);
        assertEquals(FlowStep.PASSWORD_PLACEHOLDER, input.inputText);
        assertFalse(input.enabled);
        assertTrue(input.needsLocator);
    }

    @Test
    public void flowsRoundTrip() {
        ArrayList<Flow> flows = new ArrayList<>();
        flows.add(sampleFlow());
        flows.add(sampleFlow());
        List<Flow> parsed = FlowJson.flowsFromJson(FlowJson.flowsToJson(flows));
        assertEquals(2, parsed.size());
        assertEquals("同步流程 \"测试\"", parsed.get(1).name);
    }

    @Test
    public void foldersRoundTripWithFlowMembership() {
        Flow flow = sampleFlow();
        FlowFolder folder = new FlowFolder();
        folder.id = "folder-1";
        folder.name = "登录模块";
        folder.createdAt = 1000L;
        folder.updatedAt = 2000L;

        ArrayList<FlowFolder> folders = new ArrayList<>();
        folders.add(folder);
        List<FlowFolder> parsed = FlowJson.foldersFromJson(FlowJson.foldersToJson(folders));

        assertEquals(1, parsed.size());
        assertEquals("folder-1", parsed.get(0).id);
        assertEquals("登录模块", parsed.get(0).name);
        assertEquals("folder-1", flow.folderId);
    }

    @Test
    public void emptyAndBrokenJson() {
        assertTrue(FlowJson.flowsFromJson("").isEmpty());
        assertTrue(FlowJson.flowsFromJson("{\"version\":1,\"flows\":[]}").isEmpty());
    }

    @Test
    public void multiCandidateAndFallbackStrategyRoundTrip() {
        Flow flow = new Flow();
        flow.id = "flow-strategy";
        flow.name = "搜索";
        flow.targetPackage = "com.hpbr.bosszhipin";
        FlowStep click = new FlowStep();
        click.action = FlowStep.ACTION_CLICK;
        click.name = "点击搜索";
        click.addCandidate(FlowStep.LOC_DESCRIPTION, "搜索");
        click.addCandidate(FlowStep.LOC_RESOURCE_ID, "com.hpbr.bosszhipin:id/iv_search");
        click.anchorMode = FlowStep.LOC_RESOURCE_ID;
        click.anchorValue = "com.hpbr.bosszhipin:id/toolbar";
        click.anchorXRatio = 0.9f;
        click.anchorYRatio = 0.5f;
        click.coordinateXRatio = 0.915f;
        click.coordinateYRatio = 0.08f;
        click.referenceOrientation = "portrait";
        click.validateMode = FlowStep.LOC_RESOURCE_ID;
        click.validateValue = "com.hpbr.bosszhipin:id/et_search";
        click.validateTimeoutMs = 1800;
        flow.steps.add(click);

        String json = FlowJson.flowToJson(flow);
        assertTrue(json.startsWith("{\"version\":2,"));
        Flow parsed = FlowJson.flowFromJson(json);
        FlowStep restored = parsed.steps.get(0);
        assertEquals(2, restored.candidates.size());
        assertEquals(FlowStep.LOC_RESOURCE_ID, restored.candidates.get(0).mode);
        assertEquals(FlowStep.LOC_DESCRIPTION, restored.candidates.get(1).mode);
        assertTrue(restored.hasAnchor());
        assertTrue(restored.hasCoordinateFallback());
        assertEquals(1800, restored.validateTimeoutMs);
    }

    @Test
    public void legacyStepStillGetsCandidateFallbacks() {
        FlowStep legacy = new FlowStep();
        legacy.locatorMode = FlowStep.LOC_TEXT;
        legacy.locatorValue = "Go";
        legacy.resourceId = "com.example:id/go";
        legacy.description = "前往";

        List<FlowStep.Candidate> candidates = legacy.effectiveCandidates();

        assertEquals(3, candidates.size());
        assertEquals(FlowStep.LOC_RESOURCE_ID, candidates.get(0).mode);
        assertEquals(FlowStep.LOC_DESCRIPTION, candidates.get(1).mode);
        assertEquals(FlowStep.LOC_TEXT, candidates.get(2).mode);
    }
}
