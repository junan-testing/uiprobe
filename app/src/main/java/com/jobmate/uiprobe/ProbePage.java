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

/** 由 MainActivity 拆出的ProbePage：仅搬移，不改行为与数据格式。 */
final class ProbePage {
    final MainActivity a;

    ProbePage(MainActivity activity) {
        this.a = activity;
    }

    View buildProbeContent() {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(c(R.color.ui_bg));
        root.setPadding(a.ui.dp(16), a.ui.dp(12), a.ui.dp(16), a.ui.dp(10));

        TextView title = a.ui.text(a.getString(R.string.screen_title), 28, R.color.ui_text, a.WEIGHT_BOLD);
        title.setLetterSpacing(-0.02f);
        root.addView(title);

        TextView subtitle = a.ui.text(
                a.getString(R.string.screen_subtitle), 13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        subtitle.setLineSpacing(0, 1.15f);
        root.addView(a.ui.withTop(subtitle, 4));

        // 紧凑一行状态条（v2.3.0 替代三张大卡）：绿勾=就绪，点未就绪直接开通
        a.statusCards = new LinearLayout(a);
        a.statusCards.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(a.ui.withTop(a.statusCards, 14));

        Button showOverlay = a.ui.makeButton();
        showOverlay.setText("显示悬浮窗，开始探查");
        a.ui.stylePill(showOverlay, true);
        showOverlay.setOnClickListener(v -> showOverlayBall());
        LinearLayout.LayoutParams ctaParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(50));
        ctaParams.topMargin = a.ui.dp(12);
        root.addView(showOverlay, ctaParams);

        a.frozenBanner = a.ui.card();
        a.frozenText = a.ui.text("", 13, R.color.ui_text, a.WEIGHT_MEDIUM);
        a.frozenBanner.addView(a.frozenText);
        LinearLayout frozenActions = a.ui.row();
        Button clearFrozen = a.ui.makeButton();
        clearFrozen.setText("清除冻结");
        a.ui.stylePill(clearFrozen, false);
        clearFrozen.setOnClickListener(v -> {
            UiSnapshot.clearProbe();
            OpLog.info(a, "清除冻结探查，恢复实时探查");
            a.ui.toast("已清除冻结探查，恢复实时探查");
            render(UiSnapshot.state());
        });
        frozenActions.addView(clearFrozen);
        a.frozenBanner.addView(a.ui.withTop(frozenActions, 8));
        a.frozenBanner.setVisibility(View.GONE);
        root.addView(a.ui.withTop(a.frozenBanner, 12));

        LinearLayout infoCard = a.ui.card();
        LinearLayout statusRow = a.ui.row();
        a.statusDot = new View(a);
        a.statusDot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        a.statusDot.setBackground(a.ui.circle(c(R.color.ui_tertiary)));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(a.ui.dp(8), a.ui.dp(8));
        dotParams.setMarginEnd(a.ui.dp(9));
        statusRow.addView(a.statusDot, dotParams);

        a.statusView = a.ui.text("", 15, R.color.ui_text, a.WEIGHT_MEDIUM);
        statusRow.addView(a.statusView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        a.settingsButton = a.ui.makeButton();
        a.settingsButton.setText(R.string.open_accessibility);
        a.settingsButton.setOnClickListener(v -> a.ensureAccessibility(() ->
                a.ui.toast("无障碍已开启")));
        a.ui.stylePill(a.settingsButton, true);
        statusRow.addView(a.settingsButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(36)));
        infoCard.addView(statusRow);

        View divider = new View(a);
        divider.setBackgroundColor(c(R.color.ui_separator));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(1));
        dividerParams.topMargin = a.ui.dp(12);
        dividerParams.bottomMargin = a.ui.dp(12);
        infoCard.addView(divider, dividerParams);

        LinearLayout packageRow = a.ui.row();
        LinearLayout packageColumn = new LinearLayout(a);
        packageColumn.setOrientation(LinearLayout.VERTICAL);
        packageColumn.addView(a.ui.text(
                a.getString(R.string.package_label), 13, R.color.ui_secondary, a.WEIGHT_REGULAR));

        a.packageView = a.ui.text("", 14, R.color.ui_text, a.WEIGHT_REGULAR);
        a.packageView.setTypeface(Typeface.MONOSPACE);
        a.packageView.setTextIsSelectable(true);
        a.packageView.setMaxLines(2);
        a.packageView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams packageParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        packageParams.topMargin = a.ui.dp(3);
        packageColumn.addView(a.packageView, packageParams);
        packageRow.addView(packageColumn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        a.packageCopyButton = a.ui.makeButton();
        a.packageCopyButton.setText(R.string.copy);
        a.packageCopyButton.setOnClickListener(v -> copy(
                a.getString(R.string.clipboard_package),
                UiSnapshot.state().packageName
        ));
        a.ui.stylePill(a.packageCopyButton, false);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(36));
        copyParams.setMarginStart(a.ui.dp(12));
        packageRow.addView(a.packageCopyButton, copyParams);
        infoCard.addView(packageRow);
        root.addView(a.ui.withTop(infoCard, 14));

        LinearLayout namesHeader = a.ui.row();
        namesHeader.addView(a.ui.text(
                a.getString(R.string.names_title), 15, R.color.ui_text, a.WEIGHT_BOLD));
        a.countView = a.ui.text("", 13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        namesHeader.addView(a.ui.withStart(a.countView, 8));
        namesHeader.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        a.copyAllButton = a.ui.makeButton();
        a.copyAllButton.setText(R.string.copy_all);
        a.copyAllButton.setOnClickListener(v -> copyAll());
        a.ui.stylePill(a.copyAllButton, true);
        namesHeader.addView(a.copyAllButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(36)));
        root.addView(a.ui.withTop(namesHeader, 14));

        FrameLayout listFrame = new FrameLayout(a);
        ListView listView = new ListView(a);
        listView.setBackground(a.ui.cardBackground());
        listView.setClipToOutline(true);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setPadding(0, a.ui.dp(2), 0, a.ui.dp(2));
        listView.setClipToPadding(false);
        listView.setSelector(R.drawable.row_selector);
        listView.setCacheColorHint(Color.TRANSPARENT);
        listView.setVerticalScrollBarEnabled(false);
        a.adapter = a.new NodeAdapter();
        listView.setAdapter(a.adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < a.rows.size()) {
                copy(a.getString(R.string.clipboard_name), a.rows.get(position).format());
            }
        });

        a.emptyView = a.ui.text(
                a.getString(R.string.empty_names), 14, R.color.ui_secondary, a.WEIGHT_REGULAR);
        a.emptyView.setGravity(Gravity.CENTER);
        a.emptyView.setLineSpacing(0, 1.15f);
        a.emptyView.setPadding(a.ui.dp(24), a.ui.dp(24), a.ui.dp(24), a.ui.dp(24));
        a.emptyView.setBackground(a.ui.cardBackground());
        listView.setEmptyView(a.emptyView);
        listFrame.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        listFrame.addView(a.emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        listParams.topMargin = a.ui.dp(8);
        root.addView(listFrame, listParams);

        TextView footer = a.ui.text(
                a.getString(R.string.footer), 12, R.color.ui_tertiary, a.WEIGHT_REGULAR);
        footer.setGravity(Gravity.CENTER);
        footer.setLineSpacing(0, 1.1f);
        root.addView(a.ui.withTop(footer, 8));
        return root;
    }
    /** 资源色映射到当前主题调色板（浅色 A 版 / 深色 C 版 + 主题色）。 */
    int c(int colorRes) {
        return a.palette == null ? a.getColor(colorRes) : a.palette.color(colorRes);
    }


    void updateServiceStatus() {
        boolean enabled = isServiceEnabled();
        a.statusView.setText(enabled ? R.string.service_on : R.string.service_off);
        a.statusDot.setBackground(a.ui.circle(enabled ? a.palette.green : a.palette.tertiary));
        a.settingsButton.setText(enabled ? R.string.manage_accessibility : R.string.open_accessibility);
        a.ui.stylePill(a.settingsButton, !enabled);
    }


    boolean isServiceEnabled() {
        AccessibilityManager manager =
                (AccessibilityManager) a.getSystemService(Context.ACCESSIBILITY_SERVICE);
        List<AccessibilityServiceInfo> services =
                manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        for (AccessibilityServiceInfo service : services) {
            ResolveInfo info = service.getResolveInfo();
            if (info != null && info.serviceInfo != null
                    && a.getPackageName().equals(info.serviceInfo.packageName)
                    && UiProbeService.class.getName().equals(info.serviceInfo.name)) {
                return true;
            }
        }
        return false;
    }


    void render(UiSnapshot.State state) {
        a.currentState = state;
        boolean hasPackage = !state.packageName.isEmpty();
        a.packageView.setText(hasPackage ? state.packageName : a.getString(R.string.package_empty));
        a.packageView.setTextColor(hasPackage ? a.palette.text : a.palette.secondary);
        a.packageCopyButton.setEnabled(hasPackage);
        a.packageCopyButton.setAlpha(hasPackage ? 1f : 0.35f);

        a.rows.clear();
        a.rows.addAll(state.nodes);
        a.adapter.notifyDataSetChanged();
        a.countView.setText(a.getString(R.string.names_count, state.nodes.size()));
        a.copyAllButton.setEnabled(!state.nodes.isEmpty());
        a.copyAllButton.setAlpha(state.nodes.isEmpty() ? 0.35f : 1f);
        a.emptyView.setText(hasPackage ? a.getString(R.string.empty_page)
                : "还没有探查数据\n点上方「显示悬浮窗」，进目标应用页面后"
                + "点悬浮球展开，选「冻结探查」锁定这一页");
        FreezeState freeze = UiSnapshot.freezeState();
        if (a.frozenBanner != null) {
            a.frozenBanner.setVisibility(freeze.isFrozen() ? View.VISIBLE : View.GONE);
            if (freeze.isFrozen()) {
                a.frozenText.setText("已冻结探查 · " + freeze.frozenPackage() + " · "
                        + new SimpleDateFormat("HH:mm:ss", Locale.CHINA)
                        .format(new Date(freeze.frozenAt()))
                        + "\n只显示这一页详情，页面变化不会刷新");
            }
        }
        rebuildStatusCards();
    }
    /** 紧凑一行状态条（v2.3.0）：无障碍 / 悬浮窗 / 后台运行，点未就绪直接开通。 */
    void rebuildStatusCards() {
        if (a.statusCards == null) {
            return;
        }
        a.statusCards.removeAllViews();
        a.statusCards.setBackground(a.ui.cardBackground());
        a.statusCards.setPadding(a.ui.dp(6), a.ui.dp(4), a.ui.dp(6), a.ui.dp(4));
        boolean accessibility = isServiceEnabled();
        boolean overlay = OverlayController.canDrawOverlays(a);
        boolean battery = isIgnoringBatteryOptimizations();
        a.statusCards.addView(statusCard("无障碍", accessibility,
                () -> a.ensureAccessibility(() -> a.ui.toast("无障碍已开启"))),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        a.statusCards.addView(statusDivider());
        a.statusCards.addView(statusCard("悬浮窗", overlay,
                () -> a.ensureOverlay(() -> a.ui.toast("悬浮窗已允许"))),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        a.statusCards.addView(statusDivider());
        a.statusCards.addView(statusCard("后台运行", battery, () -> {
            if (battery) {
                a.ui.toast("已允许后台运行，定时与录制更可靠");
            } else {
                a.pendingPermission = "battery";
                a.ui.toastLong("请允许忽略电池优化，小米还需在应用设置里开自启动");
                openBatterySettings();
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }


    View statusDivider() {
        View divider = new View(a);
        divider.setBackgroundColor(a.palette.separator);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(a.ui.dp(1), a.ui.dp(40));
        params.gravity = Gravity.CENTER_VERTICAL;
        divider.setLayoutParams(params);
        return divider;
    }


    View statusCard(String label, boolean ready, Runnable onClick) {
        LinearLayout segment = new LinearLayout(a);
        segment.setOrientation(LinearLayout.VERTICAL);
        segment.setGravity(Gravity.CENTER);
        segment.setPadding(a.ui.dp(2), a.ui.dp(8), a.ui.dp(2), a.ui.dp(8));
        ImageView icon = new ImageView(a);
        icon.setImageResource(ready ? R.drawable.ic_check : R.drawable.ic_clock);
        icon.setColorFilter(ready ? a.palette.green : a.palette.tertiary);
        segment.addView(icon, new LinearLayout.LayoutParams(a.ui.dp(19), a.ui.dp(19)));
        TextView name = a.ui.text(label, 13, R.color.ui_text, a.WEIGHT_MEDIUM);
        name.setSingleLine(true);
        name.setGravity(Gravity.CENTER);
        segment.addView(a.ui.withTop(name, 3));
        TextView state = a.ui.text(ready ? "已就绪" : "点此开通", 11,
                ready ? R.color.ui_green : R.color.ui_accent_text, a.WEIGHT_REGULAR);
        state.setSingleLine(true);
        state.setGravity(Gravity.CENTER);
        segment.addView(a.ui.withTop(state, 1));
        segment.setContentDescription(label + (ready ? "已就绪" : "未开通，点此开通"));
        segment.setOnClickListener(v -> onClick.run());
        return segment;
    }


    boolean isIgnoringBatteryOptimizations() {
        android.os.PowerManager manager =
                (android.os.PowerManager) a.getSystemService(Context.POWER_SERVICE);
        return manager != null && manager.isIgnoringBatteryOptimizations(a.getPackageName());
    }


    void openBatterySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + a.getPackageName()));
            a.startActivity(intent);
        } catch (RuntimeException e) {
            try {
                a.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (RuntimeException ignored) {
                a.ui.toastLong("请到系统设置里允许本应用后台运行");
            }
        }
    }


    void showOverlayBall() {
        a.ensureAccessibility(() -> a.ensureOverlay(() -> {
            if (UiProbeService.showOverlay()) {
                a.ui.toast("悬浮窗已显示，切到目标应用点悬浮球冻结探查");
                a.moveTaskToBack(true);
            } else {
                a.ui.toastLong("悬浮窗显示失败，请确认无障碍与悬浮窗都已开启");
            }
        }));
    }


    void copyAll() {
        if (a.currentState == null || a.currentState.nodes.isEmpty()) {
            return;
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < a.currentState.nodes.size(); i++) {
            if (i > 0) {
                builder.append("\n\n");
            }
            builder.append(a.currentState.nodes.get(i).format());
        }
        copy(a.getString(R.string.clipboard_name), builder.toString());
    }


    void copy(String label, String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
        Toast.makeText(a, R.string.copied, Toast.LENGTH_SHORT).show();
    }


    boolean showCrop(UiSnapshot.State state, UiNode node) {
        if (state == null || state.screenshot == null
                || state.screenWidth <= 0 || state.screenHeight <= 0) {
            return false;
        }
        long width = node.right - node.left;
        long height = node.bottom - node.top;
        if (width <= 0 || height <= 0) {
            return false;
        }
        long area = width * height;
        long screenArea = (long) state.screenWidth * state.screenHeight;
        return area * 100L < screenArea * 55L;
    }


}
