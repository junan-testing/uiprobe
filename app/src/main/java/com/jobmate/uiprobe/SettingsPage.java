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

/** 由 MainActivity 拆出的SettingsPage：仅搬移，不改行为与数据格式。 */
final class SettingsPage {
    final MainActivity a;

    SettingsPage(MainActivity activity) {
        this.a = activity;
    }

    void rebuildSettingsView() {
        View view;
        switch (a.settingsSubpage) {
            case 1:
                view = buildLogPage();
                break;
            case 2:
                view = buildThemePage();
                break;
            case 3:
                view = buildTextPage("更新日志", a.CHANGELOG_TEXT);
                break;
            case 4:
                view = buildTextPage("开源许可", a.LICENSE_TEXT);
                break;
            default:
                view = buildSettingsHome();
                break;
        }
        a.contentFrame.removeAllViews();
        a.contentFrame.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }


    ScrollView settingsScroll(LinearLayout content) {
        ScrollView scroll = new ScrollView(a);
        scroll.setBackgroundColor(a.palette.bg);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(a.ui.dp(16), a.ui.dp(12), a.ui.dp(16), a.ui.dp(24));
        scroll.addView(content);
        return scroll;
    }


    TextView sectionLabel(String label) {
        return a.ui.text(label, 13, R.color.ui_secondary, a.WEIGHT_MEDIUM);
    }


    View settingsRow(int iconRes, String title, String subtitle, String value,
                             boolean danger, Runnable onClick) {
        LinearLayout item = a.ui.row();
        item.setPadding(0, a.ui.dp(12), 0, a.ui.dp(12));
        FrameLayout iconBox = new FrameLayout(a);
        iconBox.setBackground(a.ui.round(a.palette.tonal, 9));
        ImageView icon = new ImageView(a);
        icon.setImageResource(iconRes);
        icon.setColorFilter(danger ? a.palette.red : a.palette.accent);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(a.ui.dp(19), a.ui.dp(19));
        iconParams.gravity = Gravity.CENTER;
        iconBox.addView(icon, iconParams);
        item.addView(iconBox, new LinearLayout.LayoutParams(a.ui.dp(34), a.ui.dp(34)));
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(a.ui.text(title, 15, R.color.ui_text, a.WEIGHT_REGULAR));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = a.ui.text(subtitle, 12, R.color.ui_secondary, a.WEIGHT_REGULAR);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(sub);
        }
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(a.ui.dp(12));
        item.addView(texts, textParams);
        if (value != null && !value.isEmpty()) {
            item.addView(a.ui.text(value, 13, R.color.ui_secondary, a.WEIGHT_REGULAR));
        }
        if (onClick != null) {
            ImageView chevron = new ImageView(a);
            chevron.setImageResource(R.drawable.ic_chevron);
            chevron.setColorFilter(a.palette.tertiary);
            LinearLayout.LayoutParams chevronParams =
                    new LinearLayout.LayoutParams(a.ui.dp(18), a.ui.dp(18));
            chevronParams.setMarginStart(a.ui.dp(6));
            item.addView(chevron, chevronParams);
            item.setOnClickListener(v -> onClick.run());
        }
        item.setContentDescription(title);
        return item;
    }


    View divider() {
        View view = new View(a);
        view.setBackgroundColor(a.palette.separator);
        view.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(1)));
        return view;
    }


    String appVersion() {
        try {
            return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "2.3.0";
        }
    }


    View buildSettingsHome() {
        LinearLayout content = new LinearLayout(a);
        content.addView(a.ui.text("设置", 28, R.color.ui_text, a.WEIGHT_BOLD));

        LinearLayout main = a.ui.card();
        main.setPadding(a.ui.dp(16), a.ui.dp(2), a.ui.dp(16), a.ui.dp(2));
        main.addView(settingsRow(R.drawable.ic_info, "版本信息", "UI 辅助测试",
                "v" + appVersion(), false,
                () -> a.ui.toast("当前版本 v" + appVersion() + "，已是最新")));
        main.addView(divider());
        List<OpLog.Entry> logs = OpLog.readAll(a);
        int errors = OpLog.countLevel(logs, OpLog.ERROR);
        main.addView(settingsRow(R.drawable.ic_log, "操作日志", "分优先级记录，可查找",
                errors > 0 ? errors + " 条错误" : logs.size() + " 条", false,
                () -> {
                    a.settingsSubpage = 1;
                    rebuildSettingsView();
                }));
        main.addView(divider());
        main.addView(settingsRow(R.drawable.ic_palette, "主题与颜色",
                AppSettings.MODE_LABELS[a.settings.mode] + " · "
                        + AppSettings.ACCENT_NAMES[a.settings.accentIndex]
                        + " · 气泡不透明度 " + a.settings.bubbleOpacity + "%",
                "", false,
                () -> {
                    a.settingsSubpage = 2;
                    rebuildSettingsView();
                }));
        content.addView(a.ui.withTop(main, 14));

        content.addView(a.ui.withTop(sectionLabel("关于 UI 辅助测试"), 18));
        LinearLayout about = a.ui.card();
        about.setPadding(a.ui.dp(16), a.ui.dp(2), a.ui.dp(16), a.ui.dp(2));
        about.addView(settingsRow(R.drawable.ic_clock, "更新日志", null,
                "v" + appVersion(), false,
                () -> {
                    a.settingsSubpage = 3;
                    rebuildSettingsView();
                }));
        about.addView(divider());
        about.addView(settingsRow(R.drawable.ic_star, "给 UI 辅助测试点个 Star", null, "",
                false, () -> openUrl("https://gitee.com/lyh53/appium-ui-probe",
                        "正在打开 Gitee，感谢 Star")));
        about.addView(divider());
        about.addView(settingsRow(R.drawable.ic_license, "开源许可",
                "含 Iconsax Free 图标许可", "", false,
                () -> {
                    a.settingsSubpage = 4;
                    rebuildSettingsView();
                }));
        about.addView(divider());
        about.addView(settingsRow(R.drawable.ic_user, "开发者", null, "JunAn", false, null));
        about.addView(divider());
        about.addView(settingsRow(R.drawable.ic_git, "Gitee 主页", "gitee.com/lyh53", "",
                false, () -> openUrl("https://gitee.com/lyh53", "正在打开 Gitee 主页")));
        content.addView(a.ui.withTop(about, 8));
        return settingsScroll(content);
    }


    void openUrl(String url, String toastMessage) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            a.ui.toast(toastMessage);
            OpLog.debug(a, "打开外部链接：" + url);
        } catch (RuntimeException e) {
            a.ui.toastLong("没有可打开链接的应用：" + url);
        }
    }


    LinearLayout subpageHeader(String title) {
        LinearLayout header = a.ui.row();
        ImageView back = new ImageView(a);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(a.palette.accent);
        back.setPadding(a.ui.dp(4), a.ui.dp(4), a.ui.dp(4), a.ui.dp(4));
        back.setContentDescription("返回设置");
        back.setOnClickListener(v -> {
            a.settingsSubpage = 0;
            rebuildSettingsView();
        });
        header.addView(back, new LinearLayout.LayoutParams(a.ui.dp(32), a.ui.dp(32)));
        TextView titleView = a.ui.text(title, 23, R.color.ui_text, a.WEIGHT_BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(a.ui.dp(6));
        header.addView(titleView, titleParams);
        return header;
    }


    View buildLogPage() {
        LinearLayout content = new LinearLayout(a);
        content.addView(subpageHeader("操作日志"));

        EditText search = new EditText(a);
        search.setHint("查找日志…");
        search.setSingleLine(true);
        search.setText(a.logKeyword);
        search.setTextColor(a.palette.text);
        search.setHintTextColor(a.palette.tertiary);
        search.setBackground(a.ui.round(a.palette.fill, 12));
        search.setPadding(a.ui.dp(14), a.ui.dp(10), a.ui.dp(14), a.ui.dp(10));
        content.addView(a.ui.withTop(search, 12));

        LinearLayout chips = a.ui.row();
        String[] labels = {"全部", "错误", "警告", "信息", "调试"};
        for (int i = 0; i < labels.length; i++) {
            final int level = i - 1;
            Button chip = a.ui.makeButton();
            chip.setText(labels[i]);
            chip.setTextSize(13);
            a.ui.styleChip(chip, a.logLevelFilter == level);
            chip.setOnClickListener(v -> {
                a.logLevelFilter = level;
                a.logKeyword = search.getText().toString();
                rebuildSettingsView();
            });
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    0, a.ui.dp(36), 1f);
            if (i > 0) {
                chipParams.setMarginStart(a.ui.dp(6));
            }
            chips.addView(chip, chipParams);
        }
        content.addView(a.ui.withTop(chips, 10));

        LinearLayout listCard = a.ui.card();
        listCard.setPadding(a.ui.dp(16), a.ui.dp(6), a.ui.dp(16), a.ui.dp(6));
        LinearLayout logList = new LinearLayout(a);
        logList.setOrientation(LinearLayout.VERTICAL);
        listCard.addView(logList);
        content.addView(a.ui.withTop(listCard, 12));

        Runnable renderLogs = () -> {
            logList.removeAllViews();
            List<OpLog.Entry> result = OpLog.filter(
                    OpLog.readAll(a), a.logLevelFilter, search.getText().toString());
            if (result.isEmpty()) {
                logList.addView(a.ui.text("没有符合条件的日志", 14,
                        R.color.ui_secondary, a.WEIGHT_REGULAR));
                return;
            }
            SimpleDateFormat format = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA);
            for (int i = 0; i < result.size(); i++) {
                OpLog.Entry entry = result.get(i);
                LinearLayout item = new LinearLayout(a);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setPadding(0, a.ui.dp(8), 0, a.ui.dp(8));
                LinearLayout head = a.ui.row();
                TextView tag = a.ui.text(OpLog.levelLabel(entry.level), 11,
                        R.color.ui_on_accent, a.WEIGHT_MEDIUM);
                tag.setPadding(a.ui.dp(8), a.ui.dp(2), a.ui.dp(8), a.ui.dp(2));
                tag.setBackground(a.ui.round(levelColor(entry.level), 8));
                head.addView(tag);
                TextView time = a.ui.text(format.format(new Date(entry.time)), 12,
                        R.color.ui_secondary, a.WEIGHT_REGULAR);
                LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                timeParams.setMarginStart(a.ui.dp(8));
                head.addView(time, timeParams);
                item.addView(head);
                item.addView(a.ui.withTop(a.ui.text(entry.message, 14,
                        R.color.ui_text, a.WEIGHT_REGULAR), 4));
                logList.addView(item);
                if (i < result.size() - 1) {
                    logList.addView(divider());
                }
            }
        };
        renderLogs.run();
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                a.logKeyword = s.toString();
                renderLogs.run();
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });

        Button clear = a.ui.makeButton();
        clear.setText("清空日志");
        a.ui.stylePill(clear, false);
        clear.setTextColor(a.palette.red);
        clear.setOnClickListener(v -> new AlertDialog.Builder(a)
                .setTitle("清空操作日志？")
                .setMessage("清空后无法恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清空", (d, w) -> {
                    OpLog.clear(a);
                    OpLog.info(a, "操作日志已清空");
                    a.ui.toast("日志已清空");
                    rebuildSettingsView();
                })
                .show());
        content.addView(a.ui.withTop(clear, 14));
        return settingsScroll(content);
    }


    int levelColor(int level) {
        switch (level) {
            case OpLog.ERROR:
                return a.palette.red;
            case OpLog.WARN:
                return a.palette.dark ? 0xFFB25E09 : 0xFFF07D00;
            case OpLog.INFO:
                return a.palette.accent;
            default:
                return a.palette.tertiary;
        }
    }


    View buildThemePage() {
        LinearLayout content = new LinearLayout(a);
        content.addView(subpageHeader("主题与颜色"));

        content.addView(a.ui.withTop(sectionLabel("外观模式"), 16));
        LinearLayout modeCard = a.ui.card();
        modeCard.setPadding(a.ui.dp(8), a.ui.dp(8), a.ui.dp(8), a.ui.dp(8));
        LinearLayout modes = a.ui.row();
        modes.setBackground(a.ui.round(a.palette.fill, 12));
        modes.setPadding(a.ui.dp(3), a.ui.dp(3), a.ui.dp(3), a.ui.dp(3));
        for (int i = 0; i < AppSettings.MODE_LABELS.length; i++) {
            final int mode = i;
            Button button = a.ui.makeButton();
            button.setText(AppSettings.MODE_LABELS[i]);
            a.ui.styleSegment(button, a.settings.mode == mode);
            button.setOnClickListener(v -> {
                if (a.settings.mode != mode) {
                    a.settings.mode = mode;
                    applyAppearance("外观已切换为" + AppSettings.MODE_LABELS[mode]);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, a.ui.dp(36), 1f);
            if (i > 0) {
                params.setMarginStart(a.ui.dp(8));
            }
            modes.addView(button, params);
        }
        modeCard.addView(modes);
        content.addView(a.ui.withTop(modeCard, 8));

        content.addView(a.ui.withTop(sectionLabel("主题色"), 18));
        LinearLayout accentCard = a.ui.card();
        LinearLayout swatches = a.ui.row();
        swatches.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < AppSettings.ACCENTS.length; i++) {
            final int index = i;
            FrameLayout swatch = new FrameLayout(a);
            View dot = new View(a);
            dot.setBackground(a.ui.circle(AppSettings.ACCENTS[i]));
            FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(a.ui.dp(36), a.ui.dp(36),
                    Gravity.CENTER);
            swatch.addView(dot, dotParams);
            if (a.settings.accentIndex == i) {
                ImageView check = new ImageView(a);
                check.setImageResource(R.drawable.ic_check);
                check.setColorFilter(0xFFFFFFFF);
                swatch.addView(check, new FrameLayout.LayoutParams(a.ui.dp(20), a.ui.dp(20),
                        Gravity.CENTER));
            }
            swatch.setContentDescription("主题色" + AppSettings.ACCENT_NAMES[i]);
            swatch.setOnClickListener(v -> {
                if (a.settings.accentIndex != index) {
                    a.settings.accentIndex = index;
                    applyAppearance("主题色已切换为" + AppSettings.ACCENT_NAMES[index]);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, a.ui.dp(48), 1f);
            swatches.addView(swatch, params);
        }
        accentCard.addView(swatches);
        content.addView(a.ui.withTop(accentCard, 8));

        content.addView(a.ui.withTop(sectionLabel("悬浮气泡不透明度"), 18));
        LinearLayout opacityCard = a.ui.card();
        LinearLayout head = a.ui.row();
        head.addView(a.ui.text("不透明度", 15, R.color.ui_text, a.WEIGHT_REGULAR),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView percent = a.ui.text(a.settings.bubbleOpacity + "%", 14,
                R.color.ui_secondary, a.WEIGHT_MEDIUM);
        head.addView(percent);
        opacityCard.addView(head);
        FrameLayout preview = new FrameLayout(a);
        preview.setBackground(a.ui.round(a.palette.fill, 14));
        TextView bubble = a.ui.text("探查", 13, R.color.ui_on_accent, a.WEIGHT_BOLD);
        bubble.setGravity(Gravity.CENTER);
        bubble.setBackground(a.ui.circle(a.palette.accent));
        bubble.setAlpha(a.settings.bubbleOpacity / 100f);
        FrameLayout.LayoutParams bubbleParams = new FrameLayout.LayoutParams(a.ui.dp(46), a.ui.dp(46),
                Gravity.END | Gravity.BOTTOM);
        bubbleParams.setMargins(0, a.ui.dp(18), a.ui.dp(16), a.ui.dp(14));
        preview.addView(bubble, bubbleParams);
        opacityCard.addView(a.ui.withTop(preview, 10));
        SeekBar seek = new SeekBar(a);
        seek.setMax(AppSettings.OPACITY_MAX - AppSettings.OPACITY_MIN);
        seek.setProgress(a.settings.bubbleOpacity - AppSettings.OPACITY_MIN);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                a.settings.bubbleOpacity = AppSettings.clampOpacity(
                        progress + AppSettings.OPACITY_MIN);
                percent.setText(a.settings.bubbleOpacity + "%");
                bubble.setAlpha(a.settings.bubbleOpacity / 100f);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                a.settings.save(a);
                UiProbeService.applyAppearance();
                OpLog.debug(a,
                        "气泡不透明度设为 " + a.settings.bubbleOpacity + "%");
                a.ui.toast("气泡不透明度已设为 " + a.settings.bubbleOpacity + "%");
            }
        });
        opacityCard.addView(a.ui.withTop(seek, 10));
        content.addView(a.ui.withTop(opacityCard, 8));
        return settingsScroll(content);
    }
    /** 保存外观并整体重建界面，悬浮窗同步生效。 */
    void applyAppearance(String message) {
        a.settings.save(a);
        a.palette = a.settings.palette(a);
        OpLog.info(a, message);
        UiProbeService.applyAppearance();
        a.setContentView(a.buildContent());
        a.currentTab = a.TAB_SETTINGS;
        a.settingsSubpage = 2;
        rebuildSettingsView();
        a.styleTabs();
        a.updateA11yBanner(false);
        a.ui.toast(message);
    }


    View buildTextPage(String title, String body) {
        LinearLayout content = new LinearLayout(a);
        content.addView(subpageHeader(title));
        LinearLayout card = a.ui.card();
        TextView text = a.ui.text(body, 14, R.color.ui_text, a.WEIGHT_REGULAR);
        text.setLineSpacing(0, 1.35f);
        card.addView(text);
        content.addView(a.ui.withTop(card, 14));
        return settingsScroll(content);
    }


}
