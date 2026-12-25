package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LocatorBuilderTest {
    @Test
    public void uniqueResourceIdBuildsStableXPathAndUiSelector() {
        ProbeTree tree = new ProbeTree();
        ProbeTree.Node root = add(tree, null, 0,
                "android.widget.FrameLayout", "", "", "", false);
        ProbeTree.Node button = add(tree, root, 0,
                "android.widget.Button", "com.demo:id/btn_login", "登录", "登录按钮", false);

        UiLocator locator = build(tree, button);

        assertNotNull(locator);
        assertEquals("//*[@resource-id='com.demo:id/btn_login']", locator.xpath);
        assertEquals("new UiSelector().resourceId(\"com.demo:id/btn_login\")",
                locator.uiSelector);
        assertTrue(locator.xpathStable);
        assertTrue(locator.selectorStable);
        assertEquals("FrameLayout", locator.ancestorPath);
    }

    @Test
    public void uniqueTextIsPreferredOverRepeatedIdCombination() {
        ProbeTree tree = new ProbeTree();
        ProbeTree.Node root = add(tree, null, 0,
                "android.widget.FrameLayout", "", "", "", false);
        ProbeTree.Node save = add(tree, root, 0,
                "android.widget.Button", "com.demo:id/action", "保存", "", false);
        add(tree, root, 1,
                "android.widget.Button", "com.demo:id/action", "取消", "", false);

        UiLocator locator = build(tree, save);

        assertNotNull(locator);
        assertEquals("//*[@text='保存']", locator.xpath);
        assertEquals("new UiSelector().text(\"保存\")", locator.uiSelector);
        assertTrue(locator.xpathStable);
    }

    @Test
    public void combinationIsUsedOnlyWhenNoSingleAttributeIsUnique() {
        ProbeTree tree = new ProbeTree();
        ProbeTree.Node root = add(tree, null, 0,
                "android.widget.FrameLayout", "", "", "", false);
        ProbeTree.Node save = add(tree, root, 0,
                "android.widget.Button", "com.demo:id/btn", "保存", "", false);
        add(tree, root, 1,
                "android.widget.Button", "com.demo:id/btn", "取消", "", false);
        add(tree, root, 2,
                "android.widget.Button", "com.demo:id/other", "保存", "", false);

        UiLocator locator = build(tree, save);

        assertNotNull(locator);
        assertEquals("//*[@resource-id='com.demo:id/btn' and @text='保存']",
                locator.xpath);
        assertEquals("new UiSelector().resourceId(\"com.demo:id/btn\").text(\"保存\")",
                locator.uiSelector);
        assertTrue(locator.xpathStable);
    }

    @Test
    public void repeatedTextUsesUniqueAncestorContext() {
        ProbeTree tree = new ProbeTree();
        ProbeTree.Node root = add(tree, null, 0,
                "android.widget.FrameLayout", "", "", "", false);
        ProbeTree.Node rowA = add(tree, root, 0,
                "android.widget.LinearLayout", "com.demo:id/row", "", "订单 A", false);
        ProbeTree.Node rowB = add(tree, root, 1,
                "android.widget.LinearLayout", "com.demo:id/row", "", "订单 B", false);
        ProbeTree.Node editA = add(tree, rowA, 0,
                "android.widget.Button", "", "编辑", "", false);
        add(tree, rowB, 0,
                "android.widget.Button", "", "编辑", "", false);

        UiLocator locator = build(tree, editA);

        assertNotNull(locator);
        assertEquals(
                "//*[@content-desc='订单 A']//*[@text='编辑']",
                locator.xpath
        );
        assertTrue(locator.xpathStable);
        assertFalse(locator.selectorStable);
        assertEquals("new UiSelector().text(\"编辑\").instance(0)", locator.uiSelector);
        assertEquals("FrameLayout > LinearLayout", locator.ancestorPath);
    }

    @Test
    public void identicalNodesFallBackToPosition() {
        ProbeTree tree = new ProbeTree();
        ProbeTree.Node rootA = add(tree, null, 0,
                "android.widget.FrameLayout", "", "", "", false);
        add(tree, rootA, 0,
                "android.widget.TextView", "", "编辑", "", false);
        ProbeTree.Node rootB = add(tree, null, 0,
                "android.widget.FrameLayout", "", "", "", false);
        ProbeTree.Node second = add(tree, rootB, 0,
                "android.widget.TextView", "", "编辑", "", false);

        UiLocator locator = build(tree, second);

        assertNotNull(locator);
        assertEquals("(//*[@text='编辑'])[2]", locator.xpath);
        assertEquals("new UiSelector().text(\"编辑\").instance(1)", locator.uiSelector);
        assertFalse(locator.xpathStable);
        assertFalse(locator.selectorStable);
        assertEquals("FrameLayout", locator.ancestorPath);
    }

    @Test
    public void editableValueIsNotUsedAsSelector() {
        ProbeTree tree = new ProbeTree();
        ProbeTree.Node root = add(tree, null, 0,
                "android.widget.FrameLayout", "", "", "", false);
        ProbeTree.Node edit = add(tree, root, 0,
                "android.widget.EditText", "", "草稿内容", "", true);
        add(tree, root, 1,
                "android.widget.EditText", "", "另一条草稿", "", true);

        UiLocator locator = build(tree, edit);

        assertNotNull(locator);
        assertFalse(locator.xpath.contains("草稿内容"));
        assertFalse(locator.uiSelector.contains("草稿内容"));
        assertTrue(locator.xpath.contains("@class='android.widget.EditText'"));
    }

    @Test
    public void xpathEscapesBothQuoteTypes() {
        ProbeTree tree = new ProbeTree();
        ProbeTree.Node root = add(tree, null, 0,
                "android.widget.FrameLayout", "", "", "", false);
        ProbeTree.Node button = add(tree, root, 0,
                "android.widget.Button", "", "", "it's \"ok\"", false);

        UiLocator locator = build(tree, button);

        assertNotNull(locator);
        assertEquals("//*[@content-desc=concat('it', \"'\", 's \"ok\"')]",
                locator.xpath);
        assertTrue(locator.uiSelector.contains("it's"));
    }

    @Test
    public void ancestorPathKeepsTheWholeChain() {
        ProbeTree tree = new ProbeTree();
        ProbeTree.Node current = add(tree, null, 0,
                "android.widget.FrameLayout", "", "", "", false);
        for (int i = 0; i < 8; i++) {
            current = add(tree, current, i,
                    "android.view.View", "", "", "", false);
        }
        ProbeTree.Node target = add(tree, current, 0,
                "android.widget.Button", "", "登录", "", false);

        UiLocator locator = build(tree, target);

        assertNotNull(locator);
        assertEquals(9, locator.ancestorPath.split(" > ", -1).length);
        assertTrue(locator.ancestorPath.startsWith("FrameLayout > View"));
        assertTrue(locator.ancestorPath.endsWith("View"));
    }

    private static ProbeTree.Node add(
            ProbeTree tree, ProbeTree.Node parent, int index,
            String className, String resourceId, String text, String description,
            boolean editable
    ) {
        return tree.add(parent, index, className, resourceId, text, description, editable);
    }

    private static UiLocator build(ProbeTree tree, ProbeTree.Node target) {
        return new LocatorBuilder(tree).build(target);
    }
}
