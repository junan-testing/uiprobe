package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class NameLogicTest {

    @Test
    public void normalizeTrimsAndCollapsesWhitespace() {
        assertEquals("我的 流程", NameLogic.normalize("  我的\u200B 流程  "));
        assertEquals("", NameLogic.normalize("   "));
        assertTrue(NameLogic.isBlank("\u200B"));
    }

    @Test
    public void containsIgnoresCaseAndSurroundingSpace() {
        assertTrue(NameLogic.contains(Arrays.asList("Flow", "登录"), " flow "));
        assertFalse(NameLogic.contains(Arrays.asList("Flow", "登录"), "register"));
    }

    @Test
    public void uniqueAppendsSuffixUntilFree() {
        assertEquals("流程-A", NameLogic.unique("流程-A",
                Collections.singletonList("其他")));
        assertEquals("流程-A-2", NameLogic.unique("流程-A",
                Collections.singletonList("流程-A")));
        assertEquals("流程-A-3", NameLogic.unique("流程-A",
                Arrays.asList("流程-A", "流程-A-2")));
    }

    @Test
    public void defaultNameIsTypePlusTimestampAndNeverCollides() {
        long now = 1_700_000_000_000L;
        String first = NameLogic.defaultName("流程", Collections.emptyList(), now);
        assertTrue(first.startsWith("流程-"));
        assertEquals(9, first.length());

        String second = NameLogic.defaultName("工作流", Collections.emptyList(), now);
        assertTrue(second.startsWith("工作流-"));

        String collided = NameLogic.defaultName("流程",
                Collections.singletonList(first), now);
        assertEquals(first + "-2", collided);
    }

    @Test
    public void compareNamesPutsEmptyNamesLast() {
        assertEquals(0, NameLogic.compareNames("流程A", "流程A"));
        assertEquals(1, NameLogic.compareNames("", "流程A"));
        assertEquals(-1, NameLogic.compareNames("流程A", ""));
        assertEquals(0, NameLogic.compareNames("", ""));
    }
}
