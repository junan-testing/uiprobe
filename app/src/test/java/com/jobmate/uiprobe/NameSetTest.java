package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class NameSetTest {
    @Test
    public void trimsWhitespaceAndDeduplicates() {
        NameSet set = new NameSet();
        set.add("  登录 ");
        set.add("登录");
        set.add("登\n录");
        set.add(" ");

        assertEquals(Arrays.asList("登录", "登 录"), set.list());
    }

    @Test
    public void dropsReplacementAndZeroWidthCharacters() {
        assertEquals("发现更多", NameSet.clean("\uFFFC发\u200B现\uFEFF更多"));
    }

    @Test
    public void keepsEmojiJoinerAndPunctuation() {
        assertEquals("我的 👨\u200D👩 · 设置", NameSet.clean("我的  👨\u200D👩 \n ·  设置 "));
    }

    @Test
    public void cleansNullToEmpty() {
        assertEquals("", NameSet.clean(null));
    }

    @Test
    public void returnedListDoesNotChangeSource() {
        NameSet set = new NameSet();
        set.add("列表");
        List<String> snapshot = set.list();
        snapshot.add("外部修改");

        assertEquals(1, set.size());
        assertEquals(Arrays.asList("列表"), set.list());
    }
}
