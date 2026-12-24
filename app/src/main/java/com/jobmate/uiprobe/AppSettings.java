package com.jobmate.uiprobe;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/**
 * 主题与外观设置（v2.2.0）：浅色 A 版 Apple 克制 / 深色 C 版专业，
 * 五种主题色、悬浮气泡不透明度。全部持久化，纯逻辑可单测。
 */
final class AppSettings {
    static final int MODE_SYSTEM = 0;
    static final int MODE_LIGHT = 1;
    static final int MODE_DARK = 2;

    static final String[] MODE_LABELS = {"跟随系统", "浅色", "深色"};
    static final String[] ACCENT_NAMES = {"系统蓝", "薄荷绿", "葡萄紫", "活力橙", "玫红"};
    static final int[] ACCENTS = {0xFF0071EC, 0xFF1E9E6A, 0xFFAF52DE, 0xFFF07D00, 0xFFFF2D55};
    static final int OPACITY_MIN = 30;
    static final int OPACITY_MAX = 100;

    private static final String PREFS = "uiprobe_settings";
    private static final String KEY = "appearance_v1";

    int mode = MODE_SYSTEM;
    int accentIndex = 0;
    int bubbleOpacity = 90;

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
        return mode + "," + clampAccent(accentIndex) + "," + clampOpacity(bubbleOpacity);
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
        final int accent;
        final int bg;
        final int card;
        final int text;
        final int secondary;
        final int tertiary;
        final int separator;
        final int fill;
        final int green;
        final int red = 0xFFD70015;
        final int amber;

        Palette(boolean dark, int accent) {
            this.dark = dark;
            this.accent = accent;
            if (dark) {
                // C 版深色专业
                bg = 0xFF0B0E14;
                card = 0xFF171B24;
                text = 0xFFF5F7FB;
                secondary = 0xFFA9B2C2;
                tertiary = 0xFF566174;
                separator = 0xFF2A303C;
                fill = 0xFF222936;
                green = 0xFF30D158;
                amber = 0xFFFFB340;
            } else {
                // A 版 Apple 克制浅色
                bg = 0xFFF4F6FB;
                card = 0xFFFFFFFF;
                text = 0xFF111827;
                secondary = 0xFF5F6B7A;
                tertiary = 0xFFA3ADBC;
                separator = 0xFFE6EBF2;
                fill = 0xFFEEF3FA;
                green = 0xFF34C759;
                amber = 0xFFB25E09;
            }
        }

        /** 资源色 id 映射到当前调色板，让既有页面整体跟随主题。 */
        int color(int resId) {
            if (resId == R.color.ui_bg) return bg;
            if (resId == R.color.ui_card) return card;
            if (resId == R.color.ui_text) return text;
            if (resId == R.color.ui_secondary) return secondary;
            if (resId == R.color.ui_tertiary) return tertiary;
            if (resId == R.color.ui_separator) return separator;
            if (resId == R.color.ui_fill) return fill;
            if (resId == R.color.ui_blue || resId == R.color.ui_accent_fill
                    || resId == R.color.ui_accent_text) return accent;
            if (resId == R.color.ui_on_accent) return 0xFFFFFFFF;
            if (resId == R.color.ui_green) return green;
            if (resId == R.color.ui_ripple_primary) return 0x33FFFFFF;
            if (resId == R.color.ui_ripple_secondary) {
                return (accent & 0x00FFFFFF) | 0x26000000;
            }
            if (resId == R.color.ui_image_dim) return dark ? 0x4D000000 : 0x26000000;
            return text;
        }
    }
}
