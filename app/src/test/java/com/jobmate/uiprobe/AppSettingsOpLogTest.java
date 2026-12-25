package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** v2.2.0：主题/不透明度序列化、横幅条件、日志过滤查找与上限裁剪。 */
public class AppSettingsOpLogTest {

    @Test
    public void settingsRoundTrip() {
        AppSettings settings = new AppSettings();
        settings.mode = AppSettings.MODE_DARK;
        settings.accentIndex = 3;
        settings.bubbleOpacity = 55;
        settings.panelOpacity = 70;
        AppSettings restored = AppSettings.deserialize(settings.serialize());
        assertEquals(AppSettings.MODE_DARK, restored.mode);
        assertEquals(3, restored.accentIndex);
        assertEquals(55, restored.bubbleOpacity);
        assertEquals(70, restored.panelOpacity);
        assertEquals(AppSettings.ACCENTS[3], restored.accent());
    }

    @Test
    public void settingsClampsAndDefaults() {
        AppSettings restored = AppSettings.deserialize("9,99,5");
        assertEquals(AppSettings.MODE_SYSTEM, restored.mode);
        assertEquals(AppSettings.ACCENTS.length - 1, restored.accentIndex);
        assertEquals(AppSettings.OPACITY_MIN, restored.bubbleOpacity);
        assertEquals(AppSettings.OPACITY_MIN, restored.panelOpacity);
        AppSettings broken = AppSettings.deserialize("not-a-number");
        assertEquals(AppSettings.MODE_SYSTEM, broken.mode);
        assertEquals(90, broken.bubbleOpacity);
        assertEquals(90, broken.panelOpacity);
        assertEquals(90, AppSettings.deserialize("").bubbleOpacity);
        assertEquals(90, AppSettings.deserialize("").panelOpacity);
        assertEquals(85, AppSettings.deserialize("1,2,55,85").panelOpacity);
        assertEquals(AppSettings.OPACITY_MIN,
                AppSettings.deserialize("1,2,55,1").panelOpacity);
        assertEquals(55, AppSettings.deserialize("1,2,55").panelOpacity);
        assertEquals(AppSettings.OPACITY_MAX, AppSettings.clampOpacity(500));
    }

    @Test
    public void resolveDarkByMode() {
        assertTrue(AppSettings.resolveDark(AppSettings.MODE_DARK, false));
        assertFalse(AppSettings.resolveDark(AppSettings.MODE_LIGHT, true));
        assertTrue(AppSettings.resolveDark(AppSettings.MODE_SYSTEM, true));
        assertFalse(AppSettings.resolveDark(AppSettings.MODE_SYSTEM, false));
    }

    @Test
    public void bannerOnlyWhenAccessibilityOff() {
        assertTrue(AppSettings.bannerVisible(false));
        assertFalse(AppSettings.bannerVisible(true));
    }

    @Test
    public void paletteAccentAndDark() {
        AppSettings.Palette light = new AppSettings.Palette(false, 0xFF0071EC);
        AppSettings.Palette dark = new AppSettings.Palette(true, 0xFFFF2D55);
        assertEquals(0xFF0071EC, light.color(R.color.ui_accent_fill));
        assertEquals(0xFFFF2D55, dark.color(R.color.ui_blue));
        assertTrue(light.bg != dark.bg);
        assertTrue(light.card != dark.card);
    }

    private List<OpLog.Entry> sampleLogs() {
        List<OpLog.Entry> entries = new ArrayList<>();
        entries.add(new OpLog.Entry(OpLog.INFO, 1000, "开始录制"));
        entries.add(new OpLog.Entry(OpLog.ERROR, 2000, "回放失败：第 4 步未找到"));
        entries.add(new OpLog.Entry(OpLog.WARN, 3000, "无障碍权限被关闭"));
        entries.add(new OpLog.Entry(OpLog.INFO, 4000, "定时任务到时执行：海投"));
        entries.add(new OpLog.Entry(OpLog.DEBUG, 5000, "气泡不透明度设为 70%"));
        return entries;
    }

    @Test
    public void logFilterByLevelAndKeyword() {
        List<OpLog.Entry> entries = sampleLogs();
        assertEquals(5, OpLog.filter(entries, -1, "").size());
        assertEquals(1, OpLog.filter(entries, OpLog.ERROR, "").size());
        assertEquals(2, OpLog.filter(entries, OpLog.INFO, "").size());
        assertEquals(1, OpLog.filter(entries, -1, "定时").size());
        assertEquals(1, OpLog.filter(entries, OpLog.ERROR, "回放").size());
        assertEquals(0, OpLog.filter(entries, OpLog.ERROR, "定时").size());
        // 最新在前
        assertEquals(5000, OpLog.filter(entries, -1, "").get(0).time);
        assertEquals(1, OpLog.countLevel(entries, OpLog.WARN));
    }

    @Test
    public void logLevelLabelsAreEnglish() {
        assertEquals("ERROR", OpLog.levelLabel(OpLog.ERROR));
        assertEquals("WARN", OpLog.levelLabel(OpLog.WARN));
        assertEquals("INFO", OpLog.levelLabel(OpLog.INFO));
        assertEquals("DEBUG", OpLog.levelLabel(OpLog.DEBUG));
    }

    @Test
    public void logTrimKeepsNewest() {
        List<OpLog.Entry> entries = new ArrayList<>();
        for (int i = 0; i < OpLog.MAX_ENTRIES + 50; i++) {
            entries.add(new OpLog.Entry(OpLog.INFO, i, "日志" + i));
        }
        List<OpLog.Entry> trimmed = OpLog.trim(entries, OpLog.MAX_ENTRIES);
        assertEquals(OpLog.MAX_ENTRIES, trimmed.size());
        assertEquals(50, trimmed.get(0).time);
        assertEquals(OpLog.MAX_ENTRIES + 49, trimmed.get(trimmed.size() - 1).time);
    }

    @Test
    public void logSerializeRoundTripWithEscapes() {
        List<OpLog.Entry> entries = new ArrayList<>();
        entries.add(new OpLog.Entry(OpLog.WARN, 123, "含\t制表\n换行\\反斜杠"));
        List<OpLog.Entry> restored = OpLog.deserialize(OpLog.serialize(entries));
        assertEquals(1, restored.size());
        assertEquals(OpLog.WARN, restored.get(0).level);
        assertEquals(123, restored.get(0).time);
        assertEquals("含\t制表\n换行\\反斜杠", restored.get(0).message);
        assertTrue(OpLog.deserialize("损坏行\n").isEmpty());
    }
}
