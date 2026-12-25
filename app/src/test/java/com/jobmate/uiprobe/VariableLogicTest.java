package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class VariableLogicTest {
    @Test
    public void namesUseAsciiPythonFriendlyIdentifiers() {
        assertTrue(VariableLogic.isValidName("keyword"));
        assertTrue(VariableLogic.isValidName("_search_2"));
        assertFalse(VariableLogic.isValidName(""));
        assertFalse(VariableLogic.isValidName("2keyword"));
        assertFalse(VariableLogic.isValidName("key word"));
        assertFalse(VariableLogic.isValidName("关键词"));
        assertTrue(VariableLogic.isValidName("password"));
        assertTrue(VariableLogic.isStorableName("keyword"));
        assertFalse(VariableLogic.isStorableName("password"));
    }

    @Test
    public void checkPreviewsDefinedValueAndFlagsMissingOrMalformedReferences() {
        FlowVariable keyword = variable("keyword", "搜索词");
        List<FlowVariable> variables = Arrays.asList(keyword);

        VariableLogic.Check defined = VariableLogic.check("${keyword}", variables);
        assertTrue(defined.valid);
        assertFalse(defined.error);
        assertTrue(defined.message.contains("搜索词"));

        VariableLogic.Check missing = VariableLogic.check("${missing}", variables);
        assertTrue(missing.error);
        assertTrue(missing.message.contains("变量不存在"));

        VariableLogic.Check malformed = VariableLogic.check("搜索 ${keyword}", variables);
        assertTrue(malformed.error);
        assertTrue(malformed.message.contains("整段"));

        VariableLogic.Check invalid = VariableLogic.check("${2keyword}", variables);
        assertTrue(invalid.error);
        assertTrue(invalid.message.contains("英文字母"));

        VariableLogic.Check password = VariableLogic.check("${password}", variables);
        assertTrue(password.valid);
        assertTrue(password.message.contains("回放"));

        VariableLogic.Check literal = VariableLogic.check("直接输入", variables);
        assertFalse(literal.hasReference);
        assertFalse(literal.error);
    }

    @Test
    public void renameAndReferenceCountWalkAllFlows() {
        Flow first = flowWithInput("${keyword}", "${keyword}", "literal");
        Flow second = flowWithInput("${keyword}");
        List<Flow> flows = Arrays.asList(first, second);

        assertEquals(3, VariableLogic.referenceCount(flows, "keyword"));
        assertEquals(3, VariableLogic.renameReferences(flows, "keyword", "query"));
        assertEquals("${query}", first.steps.get(0).inputText);
        assertEquals("${query}", first.steps.get(1).inputText);
        assertEquals("${query}", second.steps.get(0).inputText);
        assertEquals("literal", first.steps.get(2).inputText);
    }

    @Test
    public void variablesRoundTripThroughJson() {
        FlowVariable variable = variable("keyword", "搜索词");
        String json = FlowJson.variablesToJson(Arrays.asList(variable));
        List<FlowVariable> restored = FlowJson.variablesFromJson(json);

        assertEquals(1, restored.size());
        assertEquals("keyword", restored.get(0).name);
        assertEquals("搜索词", restored.get(0).value);
        assertNotNull(restored.get(0).id);
    }

    private static FlowVariable variable(String name, String value) {
        FlowVariable variable = new FlowVariable();
        variable.id = "id-" + name;
        variable.name = name;
        variable.value = value;
        return variable;
    }

    private static Flow flowWithInput(String... inputs) {
        Flow flow = new Flow();
        flow.id = "flow-" + System.nanoTime();
        for (String input : inputs) {
            FlowStep step = new FlowStep();
            step.action = FlowStep.ACTION_INPUT;
            step.inputText = input;
            flow.steps.add(step);
        }
        return flow;
    }
}
