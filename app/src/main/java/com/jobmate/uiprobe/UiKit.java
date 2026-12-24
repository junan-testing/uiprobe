package com.jobmate.uiprobe;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.accessibility.AccessibilityManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** 由 MainActivity 拆出的UiKit：仅搬移，不改行为与数据格式。 */
final class UiKit {
    final MainActivity a;

    UiKit(MainActivity activity) {
        this.a = activity;
    }

    LinearLayout card() {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(cardBackground());
        return card;
    }
    /** 卡片底：A 版白卡无边框感 / C 版深卡 + 发丝线（效果图）。 */
    GradientDrawable cardBackground() {
        GradientDrawable drawable = round(a.palette.card, a.palette.cardRadius);
        drawable.setStroke(dp(1), a.palette.separator);
        return drawable;
    }


    LinearLayout row() {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }


    Button makeButton() {
        Button button = new Button(a);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(a.MEDIUM_TYPEFACE);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setMinHeight(dp(44));
        button.setMinimumHeight(dp(44));
        button.setMinWidth(dp(56));
        button.setMinimumWidth(dp(56));
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setPadding(dp(14), 0, dp(14), 0);
        button.setStateListAnimator(null);
        return button;
    }
    /**
     * 按钮样式（v2.3.0）：主按钮强调色实底、次按钮 tonal 浅底，
     * 圆角 A 版 14 / C 版 10，非全胶囊；颜色走调色板，主题色真实生效。
     */
    void stylePill(Button button, boolean primary) {
        int background = primary ? a.palette.accent : a.palette.tonal;
        int ink = primary ? 0xFFFFFFFF : a.palette.accent;
        int ripple = primary ? 0x33FFFFFF
                : (a.palette.accent & 0x00FFFFFF) | 0x26000000;
        button.setTextColor(ink);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(ripple), round(background, a.palette.btnRadius), null));
    }
    /** 分段控件选中态：卡片底 + 主文字（效果图 seg），未选中透明次级字。 */
    void styleSegment(Button button, boolean selected) {
        button.setTextColor(selected ? a.palette.text : a.palette.secondary);
        button.setBackground(selected
                ? new RippleDrawable(ColorStateList.valueOf(
                        (a.palette.accent & 0x00FFFFFF) | 0x1A000000),
                        round(a.palette.card, 9), null)
                : null);
    }
    /** 筛选 chip：选中主文字底，未选中 fill 底（效果图日志筛选）。 */
    void styleChip(Button button, boolean selected) {
        button.setTextColor(selected ? a.palette.bg : a.palette.secondary);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf((a.palette.accent & 0x00FFFFFF) | 0x26000000),
                round(selected ? a.palette.text : a.palette.fill, 999), null));
    }
    /** 虚线描边按钮（添加步骤，效果图 add-step）。 */
    void styleDashed(Button button) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(0x00000000);
        drawable.setCornerRadius(dp(a.palette.cardRadius));
        drawable.setStroke(dp(1), a.palette.separator, dp(4), dp(3));
        button.setTextColor(a.palette.accent);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf((a.palette.accent & 0x00FFFFFF) | 0x1A000000),
                drawable, null));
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


    GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }


    GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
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


    void toast(String message) {
        Feedback.toast(a, message);
    }


    void toastLong(String message) {
        Feedback.toastLong(a, message);
    }


}
