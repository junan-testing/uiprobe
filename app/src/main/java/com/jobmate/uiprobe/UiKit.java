package com.jobmate.uiprobe;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 通用组件工厂（v2.4.0，《海投助手设计规范》v2.17.0）：卡片圆角 14、
 * 按钮圆角 14（主强调填充白字 / 次强调 13% 浅底强调文字 / 危险红 13% 浅底红字）、
 * 分组内嵌列表、分段控件 12/10、发丝线。颜色全部走 Palette，跟随浅色 / 深色与主题色。
 */
final class UiKit {
    final MainActivity a;

    UiKit(MainActivity activity) {
        this.a = activity;
    }

    /** IosCard：14 圆角、卡片底、内边距 16/14，无描边。 */
    LinearLayout card() {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(cardBackground());
        return card;
    }

    /** 分组内嵌列表容器：14 圆角、卡片底，子项自带左右内边距，分隔线由调用方插入。 */
    LinearLayout group() {
        LinearLayout group = new LinearLayout(a);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(cardBackground());
        group.setClipToOutline(true);
        return group;
    }

    /** IosCard 背景：14 圆角纯色底。 */
    GradientDrawable cardBackground() {
        return round(a.palette.card, a.palette.cardRadius);
    }

    /** SectionHeader：15sp SemiBold，secondary（上方 22 / 下方 8 由调用方布局）。 */
    TextView sectionLabel(String label) {
        TextView view = text(label, 15, R.color.ui_secondary, a.WEIGHT_BOLD);
        view.setLetterSpacing(0.01f);
        return view;
    }

    LinearLayout row() {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    /** 标准按钮：16sp SemiBold，最小 44 高，圆角 14（由 stylePill / styleGray 上色）。 */
    Button makeButton() {
        Button button = new Button(a);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setTypeface(a.MEDIUM_TYPEFACE);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setMinHeight(dp(44));
        button.setMinimumHeight(dp(44));
        button.setMinWidth(dp(64));
        button.setMinimumWidth(dp(64));
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setStateListAnimator(null);
        return button;
    }

    /** IosButton Primary（强调填充 + 白字）/ Secondary（强调 13% 浅底 + 强调文字）。 */
    void stylePill(Button button, boolean primary) {
        int background = primary ? a.palette.accent : a.palette.tonal;
        int ink = primary ? 0xFFFFFFFF : a.palette.accentText;
        button.setTextColor(ink);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setBackground(pressable(background, a.palette.btnRadius, 0xB3));
    }

    /** 中性灰底按钮：fill 底 + 指定墨色（主文字 / 强调文字 / 红），用于悬浮窗与次操作。 */
    void styleGray(Button button, int inkColor) {
        button.setTextColor(inkColor);
        button.setTypeface(a.MEDIUM_TYPEFACE);
        button.setBackground(pressable(a.palette.fill, a.palette.btnRadius, 0xA6));
    }

    /** IosButton Danger：red 13% 浅底 + red 文字。 */
    void styleDanger(Button button) {
        button.setTextColor(a.palette.red);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setBackground(pressable(withAlpha(a.palette.red, 0x21),
                a.palette.btnRadius, 0xA6));
    }

    /** 纯文字第三级按钮：透明底 + 强调文字。 */
    void stylePlain(Button button) {
        button.setTextColor(a.palette.accentText);
        button.setBackground(pressable(0x00000000, a.palette.btnRadius, 0x00));
    }

    /** IosSegmented 选中态：选中项卡片底 10 圆角 + 主文字 SemiBold，未选中透明 + secondary。 */
    void styleSegment(Button button, boolean selected) {
        button.setTextSize(13);
        button.setTextColor(selected ? a.palette.text : a.palette.secondary);
        button.setTypeface(selected ? Typeface.DEFAULT_BOLD : a.MEDIUM_TYPEFACE);
        button.setBackground(selected
                ? pressable(a.palette.segmentOn, 10, 0xCC)
                : pressable(0x00000000, 10, 0x00));
    }

    /** 筛选 chip：选中 segmentOn 底主文字，未选中透明次级字（外容器统一填底色）。 */
    void styleChip(Button button, boolean selected) {
        button.setTextSize(13);
        button.setTextColor(selected ? a.palette.text : a.palette.secondary);
        button.setTypeface(selected ? Typeface.DEFAULT_BOLD : a.MEDIUM_TYPEFACE);
        button.setBackground(selected
                ? pressable(a.palette.segmentOn, 10, 0xCC)
                : pressable(0x00000000, 10, 0x00));
    }

    /** 虚线描边按钮（添加步骤 / 添加引用）：50 高、14 圆角、强调文字。 */
    void styleDashed(Button button) {
        button.setTextColor(a.palette.accentText);
        GradientDrawable normal = dashed(a.palette.separator);
        GradientDrawable pressed = dashed(a.palette.accent);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{}, normal);
        button.setBackground(states);
    }

    private GradientDrawable dashed(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(0x00000000);
        drawable.setCornerRadius(dp(14));
        drawable.setStroke(dp(1), color, dp(5), dp(4));
        return drawable;
    }

    /** 给文字按钮加左侧图标并跟随文字着色。坏图标只降级为无图标，不拖垮主线程与无障碍服务。 */
    void setPillIcon(Button button, int iconRes) {
        Drawable icon;
        try {
            icon = a.getResources().getDrawable(iconRes, a.getTheme()).mutate();
        } catch (RuntimeException e) {
            Log.w("UiProbe", "图标资源加载失败，已降级为纯文字按钮：" + iconRes, e);
            return;
        }
        int size = dp(18);
        icon.setBounds(0, 0, size, size);
        button.setCompoundDrawables(icon, null, null, null);
        button.setCompoundDrawablePadding(dp(6));
        button.setCompoundDrawableTintList(ColorStateList.valueOf(button.getCurrentTextColor()));
    }

    TextView text(CharSequence value, float size, int color, int weight) {
        TextView text = new TextView(a);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(a.probePage.c(color));
        Typeface typeface = weight == a.WEIGHT_BOLD ? Typeface.DEFAULT_BOLD
                : weight == a.WEIGHT_MEDIUM ? a.MEDIUM_TYPEFACE : Typeface.DEFAULT;
        text.setTypeface(typeface);
        return text;
    }

    ImageView icon(int iconRes, int sizeDp, int tint) {
        ImageView view = new ImageView(a);
        view.setImageResource(iconRes);
        view.setColorFilter(tint);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return view;
    }

    /** 填充底圆角块（无按压态，用于小标签 / 图标底）。 */
    GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    /** 带描边的圆角块（玻璃面板 / 输入框）。 */
    GradientDrawable outlined(int color, int radius, int strokeColor) {
        GradientDrawable drawable = round(color, radius);
        drawable.setStroke(Math.max(1, dp(0.5f)), strokeColor);
        return drawable;
    }

    GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    /** 按压变淡（无涟漪）：不透明底按 alpha 变淡，浅色半透明底按比例再变淡。 */
    StateListDrawable pressable(int color, int radius, int pressedAlpha) {
        GradientDrawable normal = round(color, radius);
        GradientDrawable pressed = round(fade(color, pressedAlpha), radius);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed, android.R.attr.state_enabled}, pressed);
        states.addState(new int[]{android.R.attr.state_enabled}, normal);
        states.addState(new int[]{}, round(fade(color, 0x66), radius));
        return states;
    }

    /** 派生按压/禁用色：不透明色用目标 alpha，半透明色按基础 alpha 比例变淡。 */
    int fade(int color, int opaqueAlpha) {
        int baseAlpha = (color >>> 24) & 0xFF;
        if (baseAlpha == 0) {
            return color;
        }
        if (baseAlpha == 0xFF) {
            return withAlpha(color, opaqueAlpha);
        }
        return withAlpha(color, Math.max(1, Math.round(baseAlpha * 0.65f)));
    }

    /** 将颜色按给定 alpha(0-255) 重设不透明度。 */
    int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    /** 发丝分隔线（默认左缩进 16）。 */
    View divider(int leftInset) {
        View view = new View(a);
        view.setBackgroundColor(a.palette.separator);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f)));
        params.setMarginStart(dp(leftInset));
        view.setLayoutParams(params);
        return view;
    }

    <T extends View> T withTop(T view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(top);
        view.setLayoutParams(params);
        return view;
    }

    <T extends View> T withStart(T view, int start) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(dp(start));
        view.setLayoutParams(params);
        return view;
    }

    int dp(int value) {
        return Math.round(value * a.getResources().getDisplayMetrics().density);
    }

    int dp(float value) {
        return Math.round(value * a.getResources().getDisplayMetrics().density);
    }

    /**
     * 全站统一搜索框：inputBg 底 + 发丝边 + 搜索图标 + 清空按钮，
     * 与设置页操作日志搜索保持一致；holder[0] 返回内部 EditText。
     */
    LinearLayout searchBox(String hint, String initial, final EditText[] holder,
                           java.util.function.Consumer<String> onChange) {
        LinearLayout box = row();
        box.setMinimumHeight(dp(44));
        box.setBackground(outlined(a.palette.inputBg, 12, a.palette.separator));
        box.setPadding(dp(12), 0, dp(8), 0);
        ImageView icon = new ImageView(a);
        icon.setImageResource(R.drawable.ic_search_line);
        icon.setColorFilter(a.palette.secondary);
        box.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));
        final EditText search = new EditText(a);
        search.setSingleLine(true);
        search.setHint(hint);
        search.setTextSize(15);
        search.setHintTextColor(a.palette.placeholder);
        search.setTextColor(a.palette.text);
        search.setBackgroundColor(0x00000000);
        search.setPadding(dp(8), dp(10), dp(8), dp(10));
        search.setContentDescription(hint);
        search.setText(initial == null ? "" : initial);
        final ImageView clear = new ImageView(a);
        clear.setImageResource(R.drawable.ic_close);
        clear.setColorFilter(a.palette.secondary);
        clear.setPadding(dp(8), dp(8), dp(8), dp(8));
        clear.setContentDescription("清空搜索");
        clear.setBackground(pressable(0x00000000, 999, 0x1A));
        clear.setVisibility(initial != null && !initial.isEmpty() ? View.VISIBLE : View.GONE);
        clear.setOnClickListener(v -> search.setText(""));
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                if (onChange != null) {
                    onChange.accept(s.toString());
                }
            }
        });
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        box.addView(search, searchParams);
        box.addView(clear, new LinearLayout.LayoutParams(dp(36), dp(36)));
        if (holder != null && holder.length > 0) {
            holder[0] = search;
        }
        return box;
    }

    void toast(String message) {
        Feedback.toast(a, message);
    }

    void toastLong(String message) {
        Feedback.toastLong(a, message);
    }
}
