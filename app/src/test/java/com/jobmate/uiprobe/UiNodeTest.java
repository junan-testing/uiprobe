package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UiNodeTest {
    @Test
    public void searchMatchesTextIdDescriptionClassAndPrefixes() {
        UiNode node = UiNode.from(
                "登录", "登录按钮", null,
                "com.demo:id/btn_login", "android.widget.Button",
                false, true, 10, 20, 110, 70
        );
        assertNotNull(node);
        assertTrue(node.matchesSearch("登录"));
        assertTrue(node.matchesSearch("LOGIN"));
        assertTrue(node.matchesSearch("id:btn_login"));
        assertTrue(node.matchesSearch("text:登录 id:btn_login"));
        assertTrue(node.matchesSearch("desc:登录按钮"));
        assertTrue(node.matchesSearch("class:Button"));
        assertTrue(node.matchesSearch("clickable:true"));
        assertFalse(node.matchesSearch("clickable:false"));
        assertFalse(node.matchesSearch("id:not_here"));
    }

    @Test
    public void emptySearchMatchesEverything() {
        UiNode node = UiNode.from(
                "分享", null, null,
                "com.demo:id/share", "android.widget.Button",
                false, true, 0, 0, 100, 100
        );
        assertNotNull(node);
        assertTrue(node.matchesSearch(""));
        assertTrue(node.matchesSearch("   "));
    }

    @Test
    public void buttonUsesDescriptionAsNameAndTextAsValue() {
        UiNode node = UiNode.from(
                "登录", "登录按钮", null,
                "com.demo:id/btn_login", "android.widget.Button",
                false, true, 10, 20, 110, 70
        );

        assertNotNull(node);
        assertEquals("登录按钮", node.name);
        assertEquals("登录", node.value);
        assertEquals("登录", node.label);
        assertTrue(node.format().contains("id=com.demo:id/btn_login"));
        assertTrue(node.format().contains("bounds=[10,20][110,70]"));
    }

    @Test
    public void inputUsesHintAsNameAndTextAsValue() {
        UiNode node = UiNode.from(
                "前端开发", null, "搜索职位",
                "com.demo:id/et_keyword", "android.widget.EditText",
                true, true, 0, 100, 300, 150
        );

        assertNotNull(node);
        assertEquals("搜索职位", node.name);
        assertEquals("前端开发", node.value);
        assertEquals("前端开发", node.label);
    }

    @Test
    public void emptyInputStillShowsHint() {
        UiNode node = UiNode.from(
                "", null, "搜索职位",
                "", "android.widget.EditText",
                true, true, 0, 100, 300, 150
        );

        assertNotNull(node);
        assertEquals("搜索职位", node.name);
        assertEquals("", node.value);
        assertEquals("搜索职位", node.label);
    }

    @Test
    public void clickableIconWithoutTextFallsBackToId() {
        UiNode node = UiNode.from(
                null, null, null,
                "com.demo:id/more", "android.widget.ImageButton",
                false, true, 0, 0, 100, 100
        );

        assertNotNull(node);
        assertEquals("more", node.name);
        assertEquals("more", node.label);
    }

    @Test
    public void plainContainerIsIgnored() {
        assertNull(UiNode.from(
                null, null, null,
                "com.demo:id/layout", "android.widget.FrameLayout",
                false, false, 0, 0, 500, 1000
        ));
    }

    @Test
    public void longLabelIsTruncatedWithoutBreakingCodePoints() {
        UiNode node = UiNode.from(
                "012345678901234567890123456789👨\u200D👩", null, null,
                "com.demo:id/text", "android.widget.TextView",
                false, false, 0, 0, 500, 100
        );

        assertNotNull(node);
        assertTrue(node.label.endsWith("…"));
        assertEquals(24, node.label.codePointCount(0, node.label.length()));
    }

    @Test
    public void locatorDoesNotChangeExistingFormatOrSnapshotKey() {
        UiNode node = UiNode.from(
                "登录", "登录按钮", null,
                "com.demo:id/btn_login", "android.widget.Button",
                false, true, 10, 20, 110, 70
        );
        String format = node.format();
        String key = node.key();

        node.attachLocator(new UiLocator(
                "//*[@resource-id='com.demo:id/btn_login']",
                "new UiSelector().resourceId(\"com.demo:id/btn_login\")",
                "FrameLayout > LinearLayout", true, true
        ));

        assertNotNull(node.locator());
        assertEquals(format, node.format());
        assertEquals(key, node.key());
    }
}
