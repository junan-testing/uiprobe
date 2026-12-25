package com.jobmate.uiprobe;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/**
 * 主题与外观设置（v2.4.0，《海投助手设计规范》v2.17.0）：浅色 / 深色两套语义 token、
 * 六套主题预设（雾蓝/黛青/暮紫/松石/琥珀/石墨）、气泡与面板不透明度。全部持久化，纯逻辑可单测。
 */
final class AppSettings {
    static final int MODE_SYSTEM = 0;
    static final int MODE_LIGHT = 1;
    static final int MODE_DARK = 2;

    static final String[] MODE_LABELS = {"跟随系统", "浅色", "深色"};
    /** 主题预设（《海投助手设计规范》v2.17.0 §2.4）：雾蓝 / 黛青 / 暮紫 / 松石 / 琥珀 / 石墨。 */
    static final String[] ACCENT_NAMES = {"雾蓝", "黛青", "暮紫", "松石", "琥珀", "石墨"};
    static final int[] ACCENTS = {0xFF0071EC, 0xFF246B7A, 0xFF6A5A9E, 0xFF2E8B7A, 0xFFA57428, 0xFF252A32};
    static final int OPACITY_MIN = 30;
    static final int OPACITY_MAX = 100;

    private static final String PREFS = "uiprobe_settings";
    private static final String KEY = "appearance_v1";

    int mode = MODE_SYSTEM;
    int accentIndex = 0;
    int bubbleOpacity = 90;
    int panelOpacity = 90;

    int accent() {
        return ACCENTS[clampAccent(accentIndex)];
    }

    static int clampAccent(int index) {
        return Math.max(0, Math.min(ACCENTS.length - 1, index));
    }

    static int clampOpacity(int value) {
        return Math.max(OPACITY_MIN, Math.min(OPACITY_MAX, value));
    }

    static boolean resolveDark(int mode, boolean systemNight) {
        if (mode == MODE_DARK) {
            return true;
        }
        if (mode == MODE_LIGHT) {
            return false;
        }
        return systemNight;
    }

    /** 横幅显示条件：无障碍未开启才显示（所有页面顶部）。 */
    static boolean bannerVisible(boolean accessibilityEnabled) {
        return !accessibilityEnabled;
    }

    String serialize() {
        return mode + "," + clampAccent(accentIndex) + "," + clampOpacity(bubbleOpacity)
                + "," + clampOpacity(panelOpacity);
    }

    static AppSettings deserialize(String raw) {
        AppSettings settings = new AppSettings();
        if (raw == null || raw.isEmpty()) {
            return settings;
        }
        String[] parts = raw.split(",");
        try {
            if (parts.length > 0) {
                int mode = Integer.parseInt(parts[0].trim());
                settings.mode = (mode < MODE_SYSTEM || mode > MODE_DARK) ? MODE_SYSTEM : mode;
            }
            if (parts.length > 1) {
                settings.accentIndex = clampAccent(Integer.parseInt(parts[1].trim()));
            }
            if (parts.length > 2) {
                settings.bubbleOpacity = clampOpacity(Integer.parseInt(parts[2].trim()));
            }
            if (parts.length > 3) {
                settings.panelOpacity = clampOpacity(Integer.parseInt(parts[3].trim()));
            } else if (parts.length > 2) {
                // v2.6 之前面板与气泡共用 bubbleOpacity；迁移时保留旧外观。
                settings.panelOpacity = settings.bubbleOpacity;
            }
        } catch (NumberFormatException ignored) {
            return new AppSettings();
        }
        return settings;
    }

    static AppSettings load(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return deserialize(prefs.getString(KEY, ""));
    }

    void save(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, serialize()).apply();
    }

    boolean isDark(Context context) {
        boolean night = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return resolveDark(mode, night);
    }

    /** 当前调色板：浅色 A 版 / 深色 C 版，强调色随主题色。 */
    Palette palette(Context context) {
        return new Palette(isDark(context), accent());
    }

    static final class Palette {
        final boolean dark;
        /** 强调填充（主按钮 / 选中态），对应规范 accentFill。 */
        final int accent;
        /** 强调文字（按钮文字 / 链接 / 可点击文字），对应规范 accentText。 */
        final int accentText;
        /** 图标 / 焦点 / 滑块（规范 blue，随主题色）。 */
        final int blue;
        /** 页面基底 bg。 */
        final int bg;
        /** 卡片 / 分组 / 弹窗 card。 */
        final int card;
        final int text;
        final int secondary;
        final int tertiary;
        final int placeholder;
        final int separator;
        final int fill;
        /** 输入框背景 inputBackground。 */
        final int inputBg;
        /** 开关关闭轨道 switchOff。 */
        final int switchOff;
        final int green;
        final int red;
        final int amber;
        final int purple;
        /** 强调色浅底（tonal 按钮 / 图标底），随主题色 13% / 22%。 */
        final int tonal;
        /** 底部悬浮玻璃标签栏底色（card 92%）。 */
        final int navBg;
        /** 悬浮窗面板玻璃底。 */
        final int glass;
        /** 玻璃 / 分组发丝描边。 */
        final int glassBorder;
        /** 浅橙提醒底色（无障碍提示 / 变量提示）。 */
        final int amberSoft;
        /** 分段控件选中项底色。 */
        final int segmentOn;
        /** 卡片圆角 dp（规范 IosCard 14）。 */
        final int cardRadius;
        /** 按钮圆角 dp（规范 IosButton 14）。 */
        final int btnRadius;

        Palette(boolean dark, int accent) {
            this.dark = dark;
            this.accent = accent;
            this.blue = accent;
            if (dark) {
                // 规范 §2.2 深色主题
                bg = 0xFF0B0E14;
                card = 0xFF171B24;
                text = 0xFFF5F7FB;
                secondary = 0xFFA9B2C2;
                tertiary = 0xFF566174;
                placeholder = 0xFF788396;
                separator = 0xFF2A303C;
                fill = 0xFF222936;
                inputBg = 0xFF1C1C1E;
                switchOff = 0xFF333A47;
                green = 0xFF30D158;
                red = 0xFFFF453A;
                amber = 0xFFFF9F0A;
                purple = 0xFF5E5CE6;
                accentText = mix(accent, 0xFFFFFFFF, 0.30f);
                tonal = (accent & 0x00FFFFFF) | 0x38000000;
                navBg = 0xEB171B24;
                glass = 0xEB171B24;
                glassBorder = 0xFF2A303C;
                amberSoft = 0x29FF9F0A;
                segmentOn = 0xFF171B24;
                cardRadius = 14;
                btnRadius = 14;
            } else {
                // 规范 §2.1 浅色主题
                bg = 0xFFF4F6FB;
                card = 0xFFFFFFFF;
                text = 0xFF111827;
                secondary = 0xFF5F6B7A;
                tertiary = 0xFFA3ADBC;
                placeholder = 0xFF8792A2;
                separator = 0xFFE6EBF2;
                fill = 0xFFEEF3FA;
                inputBg = 0xFFFFFFFF;
                switchOff = 0xFFDDE4EE;
                green = 0xFF34C759;
                red = 0xFFD92B21;
                amber = 0xFFE08600;
                purple = 0xFF5856D6;
                accentText = mix(accent, 0xFF000000, 0.16f);
                tonal = (accent & 0x00FFFFFF) | 0x21000000;
                navBg = 0xEBFFFFFF;
                glass = 0xEBFFFFFF;
                glassBorder = 0xFFE6EBF2;
                amberSoft = 0x12E08600;
                segmentOn = 0xFFFFFFFF;
                cardRadius = 14;
                btnRadius = 14;
            }
        }

        /** 线性混色：toward 比例 0-1。 */
        static int mix(int from, int toward, float ratio) {
            float inv = 1f - ratio;
            int r = Math.round(((from >> 16) & 0xFF) * inv + ((toward >> 16) & 0xFF) * ratio);
            int g = Math.round(((from >> 8) & 0xFF) * inv + ((toward >> 8) & 0xFF) * ratio);
            int b = Math.round((from & 0xFF) * inv + (toward & 0xFF) * ratio);
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }

        /** 资源色 id 映射到当前调色板，让既有页面整体跟随主题。 */
        int color(int resId) {
            if (resId == R.color.ui_bg) return bg;
            if (resId == R.color.ui_card) return card;
            if (resId == R.color.ui_text) return text;
            if (resId == R.color.ui_secondary) return secondary;
            if (resId == R.color.ui_tertiary) return tertiary;
            if (resId == R.color.ui_placeholder) return placeholder;
            if (resId == R.color.ui_separator) return separator;
            if (resId == R.color.ui_fill) return fill;
            if (resId == R.color.ui_input_bg) return inputBg;
            if (resId == R.color.ui_switch_off) return switchOff;
            if (resId == R.color.ui_blue || resId == R.color.ui_accent_fill) return accent;
            if (resId == R.color.ui_accent_text) return accentText;
            if (resId == R.color.ui_on_accent) return 0xFFFFFFFF;
            if (resId == R.color.ui_green) return green;
            if (resId == R.color.ui_ripple_primary) return 0x33FFFFFF;
            if (resId == R.color.ui_ripple_secondary) {
                return (accent & 0x00FFFFFF) | 0x26000000;
            }
            if (resId == R.color.ui_image_dim) return dark ? 0x4D000000 : 0x26000000;
            if (resId == R.color.ui_amber) return amber;
            if (resId == R.color.ui_red) return red;
            if (resId == R.color.ui_purple) return purple;
            if (resId == R.color.ui_amber_soft) return amberSoft;
            return text;
        }
    }
}
