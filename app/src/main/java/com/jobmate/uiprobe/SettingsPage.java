package com.jobmate.uiprobe;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 设置页（v2.6）：22 页面标题 + 分组内嵌列表（14 卡片、
 * 52+ 行高、17/13 排版、19dp 图标）、日志页（搜索 + 分段 + 计数 + 危险清空确认）、
 * 主题页（明暗分段、6 套预设、气泡/面板不透明度）、关于页、开源许可页与离线协议全文页。
 */
final class SettingsPage {
    final MainActivity a;

    SettingsPage(MainActivity activity) {
        this.a = activity;
    }

    boolean isSubpage() {
        return a.settingsSubpage != 0;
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
                view = buildTextPage("更新日志", a.CHANGELOG_TEXT, 6);
                break;
            case 4:
                view = buildLicensePage();
                break;
            case 5:
                view = buildTextPage("Apache License 2.0", apacheText(), 4);
                break;
            case 6:
                view = buildAboutPage();
                break;
            case 7:
                view = buildGuidePage();
                break;
            case 8:
                view = buildDataPrivacyPage();
                break;
            case 9:
                view = buildVariablesPage();
                break;
            default:
                view = buildSettingsHome();
                break;
        }
        a.contentFrame.removeAllViews();
        a.contentFrame.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        a.updateBottomBar();
    }

    /** 系统返回键：设置各级子页按左上角返回的同一层级后退。 */
    boolean handleBack() {
        if (a.settingsSubpage == 0) {
            return false;
        }
        a.settingsSubpage = backTarget(a.settingsSubpage);
        rebuildSettingsView();
        return true;
    }

    static int backTarget(int subpage) {
        switch (subpage) {
            case 3:
            case 4:
                return 6;
            case 5:
                return 4;
            case 6:
                return 0;
            case 1:
            case 2:
            default:
                return 0;
        }
    }

    ScrollView settingsScroll(LinearLayout content) {
        ScrollView scroll = new ScrollView(a);
        scroll.setBackgroundColor(a.palette.bg);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(a.ui.dp(16), a.ui.dp(12), a.ui.dp(16), a.ui.dp(104));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    void fadePress(View view) {
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.setAlpha(0.62f);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.setAlpha(1f);
            }
            return false;
        });
    }

    /** IosRow：图标 34 方块 + 17 标题 + 13 副标题 + 尾部值 + chevron，最小行高 56。 */
    View settingsRow(int iconRes, String title, String subtitle, String value,
                     boolean danger, Runnable onClick) {
        LinearLayout item = a.ui.row();
        item.setMinimumHeight(a.ui.dp(56));
        item.setPadding(a.ui.dp(16), a.ui.dp(10), a.ui.dp(16), a.ui.dp(10));
        FrameLayout iconBox = new FrameLayout(a);
        int tint = danger ? a.palette.red : a.palette.accent;
        int box = danger ? a.ui.withAlpha(a.palette.red, 0x21) : a.palette.tonal;
        iconBox.setBackground(a.ui.round(box, 10));
        ImageView icon = new ImageView(a);
        icon.setImageResource(iconRes);
        icon.setColorFilter(tint);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(a.ui.dp(20), a.ui.dp(20));
        iconParams.gravity = Gravity.CENTER;
        iconBox.addView(icon, iconParams);
        item.addView(iconBox, new LinearLayout.LayoutParams(a.ui.dp(34), a.ui.dp(34)));
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = a.ui.text(title, 17, R.color.ui_text, a.WEIGHT_MEDIUM);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(titleView);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = a.ui.text(subtitle, 13, R.color.ui_secondary, a.WEIGHT_REGULAR);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(a.ui.withTop(sub, 1));
        }
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(a.ui.dp(12));
        item.addView(texts, textParams);
        if (value != null && !value.isEmpty()) {
            TextView valueView = a.ui.text(value, 13, R.color.ui_secondary, a.WEIGHT_REGULAR);
            valueView.setSingleLine(true);
            valueView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            valueParams.setMarginStart(a.ui.dp(8));
            item.addView(valueView, valueParams);
        }
        if (onClick != null) {
            ImageView chevron = new ImageView(a);
            chevron.setImageResource(R.drawable.ic_chevron);
            chevron.setColorFilter(a.palette.tertiary);
            LinearLayout.LayoutParams chevronParams =
                    new LinearLayout.LayoutParams(a.ui.dp(18), a.ui.dp(18));
            chevronParams.setMarginStart(a.ui.dp(4));
            item.addView(chevron, chevronParams);
            item.setOnClickListener(v -> onClick.run());
            fadePress(item);
        }
        item.setContentDescription(title);
        return item;
    }

    String appVersion() {
        try {
            return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "2.13.0";
        }
    }

    View buildSettingsHome() {
        LinearLayout content = new LinearLayout(a);
        TextView title = a.ui.text("设置", 22, R.color.ui_text, a.WEIGHT_MEDIUM);
        title.setLetterSpacing(-0.01f);
        content.addView(title);

        List<FlowVariable> variables = FlowStore.loadVariables(a);
        content.addView(a.ui.withTop(a.ui.sectionLabel("应用"), 18));
        LinearLayout group = a.ui.group();
        List<OpLog.Entry> logs = OpLog.readAll(a);
        int errors = OpLog.countLevel(logs, OpLog.ERROR);
        group.addView(settingsRow(R.drawable.ic_info, "版本信息", "UI探针",
                "v" + appVersion(), false,
                () -> a.ui.toast("当前版本 v" + appVersion() + "，已是最新")));
        group.addView(a.ui.divider(56));
        group.addView(settingsRow(R.drawable.ic_log, "操作日志", "分优先级记录，可查找",
                errors > 0 ? errors + " 条错误" : logs.size() + " 条", false,
                () -> {
                    a.settingsSubpage = 1;
                    rebuildSettingsView();
                }));
        group.addView(a.ui.divider(56));
        group.addView(settingsRow(R.drawable.ic_palette, "主题与颜色",
                AppSettings.MODE_LABELS[a.settings.mode] + " · "
                        + AppSettings.ACCENT_NAMES[a.settings.accentIndex]
                        + " · 气泡 " + a.settings.bubbleOpacity + "%",
                "", false,
                () -> {
                    a.settingsSubpage = 2;
                    rebuildSettingsView();
                }));
        content.addView(a.ui.withTop(group, 8));

        content.addView(a.ui.withTop(a.ui.sectionLabel("流程与变量"), 22));
        LinearLayout variableEntry = a.ui.group();
        variableEntry.addView(settingsRow(R.drawable.ic_copy, "变量管理",
                "维护 ${变量名} 的值，供流程输入引用", variables.size() + " 个",
                false, () -> {
                    a.settingsSubpage = 9;
                    rebuildSettingsView();
                }));
        content.addView(a.ui.withTop(variableEntry, 8));

        content.addView(a.ui.withTop(a.ui.sectionLabel("帮助与隐私"), 22));
        LinearLayout helpEntry = a.ui.group();
        helpEntry.addView(settingsRow(R.drawable.ic_probe, "使用说明",
                "动画演示权限、探查、录制、编辑、回放和导出", "", false, () -> {
                    a.settingsSubpage = 7;
                    rebuildSettingsView();
                }));
        helpEntry.addView(a.ui.divider(56));
        helpEntry.addView(settingsRow(R.drawable.ic_license, "数据与隐私",
                "本机数据、权限用途与删除方式说明", "", false, () -> {
                    a.settingsSubpage = 8;
                    rebuildSettingsView();
                }));
        content.addView(a.ui.withTop(helpEntry, 8));

        content.addView(a.ui.withTop(a.ui.sectionLabel("其他"), 22));
        LinearLayout aboutEntry = a.ui.group();
        aboutEntry.addView(settingsRow(R.drawable.ic_info, "关于",
                "更新日志、开源许可与开发者信息", "", false, () -> {
                    a.settingsSubpage = 6;
                    rebuildSettingsView();
                }));
        content.addView(a.ui.withTop(aboutEntry, 8));
        return settingsScroll(content);
    }

    View buildAboutPage() {
        LinearLayout content = new LinearLayout(a);
        content.addView(subpageHeader("关于", 0));

        LinearLayout about = a.ui.group();
        about.addView(settingsRow(R.drawable.ic_clock, "更新日志", null,
                "v" + appVersion(), false,
                () -> {
                    a.settingsSubpage = 3;
                    rebuildSettingsView();
                }));
        about.addView(a.ui.divider(56));
        about.addView(settingsRow(R.drawable.ic_star, "给 UI探针点个 Star", null, "",
                false, () -> openUrl("https://gitee.com/lyh53/uiprobe",
                        "正在打开 Gitee，感谢 Star")));
        about.addView(a.ui.divider(56));
        about.addView(settingsRow(R.drawable.ic_license, "开源协议", "本应用以 Apache-2.0 开源",
                "Apache-2.0", false, () -> {
                    a.settingsSubpage = 4;
                    rebuildSettingsView();
                }));
        about.addView(a.ui.divider(56));
        about.addView(settingsRow(R.drawable.ic_license, "开源许可",
                "本应用协议与 Iconsax 图标许可", "", false, () -> {
                    a.settingsSubpage = 4;
                    rebuildSettingsView();
                }));
        about.addView(a.ui.divider(56));
        about.addView(settingsRow(R.drawable.ic_user, "开发者", null, "JunAn", false, null));
        about.addView(a.ui.divider(56));
        about.addView(settingsRow(R.drawable.ic_git, "Gitee 主页", "gitee.com/lyh53", "",
                false, () -> openUrl("https://gitee.com/lyh53", "正在打开 Gitee 主页")));
        content.addView(a.ui.withTop(about, 14));

        TextView foot = a.ui.text("版本 v" + appVersion() + " · 数据仅保存在本机",
                12, R.color.ui_tertiary, a.WEIGHT_REGULAR);
        foot.setGravity(Gravity.CENTER);
        content.addView(a.ui.withTop(foot, 18));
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

    /** 子页面 SubNav：44 高，左侧 44dp 返回触控区，17sp SemiBold 标题居中。 */
    View subpageHeader(String title, int backTo) {
        return subpageHeader(title, backTo, null);
    }

    View subpageHeader(String title, int backTo, View action) {
        FrameLayout header = new FrameLayout(a);
        header.setMinimumHeight(a.ui.dp(44));
        header.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(44)));
        ImageView back = new ImageView(a);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(a.palette.accent);
        back.setPadding(a.ui.dp(12), a.ui.dp(12), a.ui.dp(12), a.ui.dp(12));
        back.setContentDescription("返回设置");
        back.setBackground(a.ui.pressable(0x00000000, 999, 0x1A));
        back.setOnClickListener(v -> {
            a.settingsSubpage = backTo;
            rebuildSettingsView();
        });
        FrameLayout.LayoutParams backParams = new FrameLayout.LayoutParams(
                a.ui.dp(44), a.ui.dp(44), Gravity.START | Gravity.CENTER_VERTICAL);
        header.addView(back, backParams);
        TextView titleView = a.ui.text(title, 17, R.color.ui_text, a.WEIGHT_BOLD);
        titleView.setGravity(Gravity.CENTER);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(44), Gravity.CENTER);
        titleParams.setMargins(a.ui.dp(48), 0, a.ui.dp(48), 0);
        header.addView(titleView, titleParams);
        if (action != null) {
            FrameLayout.LayoutParams actionParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(44),
                    Gravity.END | Gravity.CENTER_VERTICAL);
            header.addView(action, actionParams);
        }
        return header;
    }

    // ---------- 操作日志 ----------

    View buildLogPage() {
        LinearLayout content = new LinearLayout(a);
        Button clear = a.ui.makeButton();
        clear.setText("清空");
        clear.setTextSize(13);
        clear.setMinHeight(a.ui.dp(36));
        clear.setMinimumHeight(a.ui.dp(36));
        clear.setMinWidth(a.ui.dp(56));
        clear.setMinimumWidth(a.ui.dp(56));
        clear.setPadding(a.ui.dp(10), 0, a.ui.dp(10), 0);
        a.ui.styleDanger(clear);
        clear.setContentDescription("清空日志");
        clear.setOnClickListener(v -> AppleDialog.confirm(a, "清空操作日志？",
                "清空后无法恢复，流程与设置不受影响。", "取消", "清空", true, () -> {
                    OpLog.clear(a);
                    OpLog.info(a, "操作日志已清空");
                    a.ui.toast("日志已清空");
                    rebuildSettingsView();
                }));
        content.addView(subpageHeader("操作日志", 0, clear));

        LinearLayout searchBox = a.ui.row();
        searchBox.setMinimumHeight(a.ui.dp(44));
        searchBox.setBackground(a.ui.outlined(a.palette.inputBg, 12, a.palette.separator));
        searchBox.setPadding(a.ui.dp(12), 0, a.ui.dp(8), 0);
        ImageView searchIcon = new ImageView(a);
        searchIcon.setImageResource(R.drawable.ic_search_line);
        searchIcon.setColorFilter(a.palette.secondary);
        searchBox.addView(searchIcon, new LinearLayout.LayoutParams(a.ui.dp(18), a.ui.dp(18)));
        EditText search = new EditText(a);
        search.setSingleLine(true);
        search.setHint("搜索日志");
        search.setTextSize(15);
        search.setText(a.logKeyword == null ? "" : a.logKeyword);
        search.setHintTextColor(a.palette.placeholder);
        search.setTextColor(a.palette.text);
        search.setBackgroundColor(0x00000000);
        search.setPadding(a.ui.dp(8), a.ui.dp(10), a.ui.dp(8), a.ui.dp(10));
        search.setContentDescription("搜索日志");
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        searchBox.addView(search, searchParams);
        ImageView clearSearch = new ImageView(a);
        clearSearch.setImageResource(R.drawable.ic_close);
        clearSearch.setColorFilter(a.palette.secondary);
        clearSearch.setPadding(a.ui.dp(8), a.ui.dp(8), a.ui.dp(8), a.ui.dp(8));
        clearSearch.setContentDescription("清空搜索");
        clearSearch.setBackground(a.ui.pressable(0x00000000, 999, 0x1A));
        clearSearch.setVisibility(a.logKeyword != null && !a.logKeyword.isEmpty()
                ? View.VISIBLE : View.GONE);
        clearSearch.setOnClickListener(v -> {
            search.setText("");
            a.logKeyword = "";
            rebuildSettingsView();
        });
        searchBox.addView(clearSearch, new LinearLayout.LayoutParams(a.ui.dp(36), a.ui.dp(36)));
        content.addView(a.ui.withTop(searchBox, 12));

        String[] labels = {"ALL", "ERROR", "WARN", "INFO", "DEBUG"};
        int[] levels = {-1, OpLog.ERROR, OpLog.WARN, OpLog.INFO, OpLog.DEBUG};
        LinearLayout segment = new LinearLayout(a);
        segment.setOrientation(LinearLayout.HORIZONTAL);
        segment.setBackground(a.ui.round(a.palette.fill, 12));
        segment.setPadding(a.ui.dp(3), a.ui.dp(3), a.ui.dp(3), a.ui.dp(3));
        for (int i = 0; i < labels.length; i++) {
            final int level = levels[i];
            Button button = a.ui.makeButton();
            button.setText(labels[i]);
            button.setTextSize(12);
            button.setPadding(a.ui.dp(4), 0, a.ui.dp(4), 0);
            button.setMinWidth(0);
            button.setMinimumWidth(0);
            a.ui.styleSegment(button, a.logLevelFilter == level);
            button.setOnClickListener(v -> {
                if (a.logLevelFilter != level) {
                    a.logLevelFilter = level;
                    a.logKeyword = search.getText().toString();
                    rebuildSettingsView();
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, a.ui.dp(38), 1f);
            if (i > 0) {
                params.setMarginStart(a.ui.dp(2));
            }
            segment.addView(button, params);
        }
        content.addView(a.ui.withTop(segment, 10));

        TextView countView = a.ui.text("", 12, R.color.ui_secondary, a.WEIGHT_REGULAR);
        countView.setGravity(Gravity.END);
        content.addView(a.ui.withTop(countView, 8));

        LinearLayout listCard = a.ui.card();
        listCard.setPadding(a.ui.dp(16), a.ui.dp(4), a.ui.dp(16), a.ui.dp(4));
        content.addView(a.ui.withTop(listCard, 6));

        Runnable renderLogs = () -> {
            listCard.removeAllViews();
            String keyword = search.getText().toString().trim();
            List<OpLog.Entry> result = OpLog.filter(
                    OpLog.readAll(a), a.logLevelFilter, keyword);
            if (a.logLevelFilter != -1 || !keyword.isEmpty()) {
                countView.setText("共 " + result.size() + " 条");
            } else {
                countView.setText("最近 " + result.size() + " 条");
            }
            if (result.isEmpty()) {
                LinearLayout empty = new LinearLayout(a);
                empty.setOrientation(LinearLayout.VERTICAL);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(0, a.ui.dp(22), 0, a.ui.dp(22));
                ImageView icon = new ImageView(a);
                icon.setImageResource(R.drawable.ic_log);
                icon.setColorFilter(a.palette.tertiary);
                LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                        a.ui.dp(40), a.ui.dp(40));
                iconParams.gravity = Gravity.CENTER;
                empty.addView(icon, iconParams);
                TextView emptyTitle = a.ui.text("没有符合条件的日志", 15,
                        R.color.ui_text, a.WEIGHT_BOLD);
                emptyTitle.setGravity(Gravity.CENTER);
                empty.addView(a.ui.withTop(emptyTitle, 10));
                TextView emptyDesc = a.ui.text("调整搜索词或级别后再试", 13,
                        R.color.ui_secondary, a.WEIGHT_REGULAR);
                emptyDesc.setGravity(Gravity.CENTER);
                empty.addView(a.ui.withTop(emptyDesc, 4));
                listCard.addView(empty);
                return;
            }
            SimpleDateFormat format = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA);
            for (int i = 0; i < result.size(); i++) {
                OpLog.Entry entry = result.get(i);
                LinearLayout item = new LinearLayout(a);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setPadding(0, a.ui.dp(10), 0, a.ui.dp(10));
                LinearLayout head = a.ui.row();
                TextView tag = a.ui.text(OpLog.levelLabel(entry.level), 11,
                        R.color.ui_text, a.WEIGHT_BOLD);
                int tint = levelColor(entry.level);
                tag.setTextColor(tint);
                tag.setPadding(a.ui.dp(8), a.ui.dp(2), a.ui.dp(8), a.ui.dp(2));
                tag.setBackground(a.ui.round(a.ui.withAlpha(tint, 0x21), 999));
                head.addView(tag, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView time = a.ui.text(format.format(new Date(entry.time)), 12,
                        R.color.ui_secondary, a.WEIGHT_REGULAR);
                LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                timeParams.setMarginStart(a.ui.dp(8));
                head.addView(time, timeParams);
                item.addView(head);
                TextView message = a.ui.text(entry.message, 14,
                        R.color.ui_text, a.WEIGHT_REGULAR);
                message.setLineSpacing(0, 1.25f);
                item.addView(a.ui.withTop(message, 5));
                listCard.addView(item);
                if (i < result.size() - 1) {
                    listCard.addView(a.ui.divider(0));
                }
            }
        };
        renderLogs.run();
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                a.logKeyword = s.toString();
                clearSearch.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                renderLogs.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        return settingsScroll(content);
    }

    int levelColor(int level) {
        switch (level) {
            case OpLog.ERROR:
                return a.palette.red;
            case OpLog.WARN:
                return a.palette.amber;
            case OpLog.INFO:
                return a.palette.accentText;
            default:
                return a.palette.secondary;
        }
    }

    // ---------- 主题与颜色 ----------

    View buildThemePage() {
        LinearLayout content = new LinearLayout(a);
        content.addView(subpageHeader("主题与颜色", 0));

        content.addView(a.ui.withTop(a.ui.sectionLabel("外观模式"), 16));
        LinearLayout modeSegment = new LinearLayout(a);
        modeSegment.setOrientation(LinearLayout.HORIZONTAL);
        modeSegment.setBackground(a.ui.round(a.palette.fill, 12));
        modeSegment.setPadding(a.ui.dp(3), a.ui.dp(3), a.ui.dp(3), a.ui.dp(3));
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
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, a.ui.dp(38), 1f);
            if (i > 0) {
                params.setMarginStart(a.ui.dp(2));
            }
            modeSegment.addView(button, params);
        }
        content.addView(a.ui.withTop(modeSegment, 8));

        content.addView(a.ui.withTop(a.ui.sectionLabel("主题色"), 22));
        LinearLayout accentCard = a.ui.card();
        accentCard.setPadding(a.ui.dp(10), a.ui.dp(14), a.ui.dp(10), a.ui.dp(12));
        LinearLayout swatches = new LinearLayout(a);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < AppSettings.ACCENTS.length; i++) {
            final int index = i;
            boolean selected = a.settings.accentIndex == i;
            LinearLayout swatch = new LinearLayout(a);
            swatch.setOrientation(LinearLayout.VERTICAL);
            swatch.setGravity(Gravity.CENTER);
            swatch.setContentDescription("主题色" + AppSettings.ACCENT_NAMES[i]
                    + (selected ? "，已选中" : ""));
            FrameLayout ring = new FrameLayout(a);
            GradientDrawable ringBg = a.ui.round(0x00000000, 999);
            if (selected) {
                ringBg.setStroke(a.ui.dp(2), a.palette.accent);
            }
            ring.setBackground(ringBg);
            View dot = new View(a);
            dot.setBackground(a.ui.circle(AppSettings.ACCENTS[i]));
            FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(
                    a.ui.dp(40), a.ui.dp(40), Gravity.CENTER);
            ring.addView(dot, dotParams);
            if (selected) {
                ImageView check = new ImageView(a);
                check.setImageResource(R.drawable.ic_check);
                check.setColorFilter(0xFFFFFFFF);
                ring.addView(check, new FrameLayout.LayoutParams(
                        a.ui.dp(20), a.ui.dp(20), Gravity.CENTER));
            }
            swatch.addView(ring, new LinearLayout.LayoutParams(a.ui.dp(48), a.ui.dp(48)));
            TextView name = a.ui.text(AppSettings.ACCENT_NAMES[i], 11,
                    selected ? R.color.ui_accent_text : R.color.ui_secondary,
                    selected ? a.WEIGHT_BOLD : a.WEIGHT_REGULAR);
            name.setGravity(Gravity.CENTER);
            name.setSingleLine(true);
            swatch.addView(a.ui.withTop(name, 5));
            swatch.setOnClickListener(v -> {
                if (a.settings.accentIndex != index) {
                    a.settings.accentIndex = index;
                    applyAppearance("主题色已切换为" + AppSettings.ACCENT_NAMES[index]);
                }
            });
            fadePress(swatch);
            swatches.addView(swatch, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        accentCard.addView(swatches);
        content.addView(a.ui.withTop(accentCard, 8));

        content.addView(a.ui.withTop(a.ui.sectionLabel("气泡不透明度"), 22));
        LinearLayout opacityCard = a.ui.card();
        TextView percent = a.ui.text(a.settings.bubbleOpacity + "%", 15,
                R.color.ui_secondary, a.WEIGHT_BOLD);
        percent.setGravity(Gravity.END);
        opacityCard.addView(percent);
        FrameLayout preview = new FrameLayout(a);
        preview.setBackground(a.ui.round(a.palette.fill, 14));
        preview.setMinimumHeight(a.ui.dp(86));
        FrameLayout bubble = bubblePreview();
        bubble.setAlpha(a.settings.bubbleOpacity / 100f);
        FrameLayout.LayoutParams bubbleParams = new FrameLayout.LayoutParams(
                a.ui.dp(58), a.ui.dp(58), Gravity.END | Gravity.BOTTOM);
        bubbleParams.setMargins(0, a.ui.dp(12), a.ui.dp(16), a.ui.dp(14));
        preview.addView(bubble, bubbleParams);
        opacityCard.addView(a.ui.withTop(preview, 8));
        SeekBar seek = new SeekBar(a);
        seek.setMax(AppSettings.OPACITY_MAX - AppSettings.OPACITY_MIN);
        seek.setProgress(a.settings.bubbleOpacity - AppSettings.OPACITY_MIN);
        seek.setContentDescription("气泡不透明度");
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
                OpLog.debug(a, "气泡不透明度设为 " + a.settings.bubbleOpacity + "%");
                a.ui.toast("气泡不透明度已设为 " + a.settings.bubbleOpacity + "%");
            }
        });
        opacityCard.addView(a.ui.withTop(seek, 10));
        content.addView(a.ui.withTop(opacityCard, 8));

        content.addView(a.ui.withTop(a.ui.sectionLabel("面板不透明度"), 22));
        LinearLayout panelOpacityCard = a.ui.card();
        TextView panelPercent = a.ui.text(a.settings.panelOpacity + "%", 15,
                R.color.ui_secondary, a.WEIGHT_BOLD);
        panelPercent.setGravity(Gravity.END);
        panelOpacityCard.addView(panelPercent);
        FrameLayout panelPreviewFrame = new FrameLayout(a);
        panelPreviewFrame.setBackground(a.ui.round(a.palette.fill, 14));
        panelPreviewFrame.setMinimumHeight(a.ui.dp(168));
        LinearLayout panelPreview = panelPreviewView();
        panelPreview.setAlpha(a.settings.panelOpacity / 100f);
        FrameLayout.LayoutParams panelPreviewParams = new FrameLayout.LayoutParams(
                a.ui.dp(300), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        panelPreviewParams.setMargins(0, a.ui.dp(12), 0, a.ui.dp(12));
        panelPreviewFrame.addView(panelPreview, panelPreviewParams);
        panelOpacityCard.addView(a.ui.withTop(panelPreviewFrame, 8));
        SeekBar panelSeek = new SeekBar(a);
        panelSeek.setMax(AppSettings.OPACITY_MAX - AppSettings.OPACITY_MIN);
        panelSeek.setProgress(a.settings.panelOpacity - AppSettings.OPACITY_MIN);
        panelSeek.setContentDescription("面板不透明度");
        panelSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                a.settings.panelOpacity = AppSettings.clampOpacity(
                        progress + AppSettings.OPACITY_MIN);
                panelPercent.setText(a.settings.panelOpacity + "%");
                panelPreview.setAlpha(a.settings.panelOpacity / 100f);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                a.settings.save(a);
                UiProbeService.applyAppearance();
                OpLog.debug(a, "面板不透明度设为 " + a.settings.panelOpacity + "%");
                a.ui.toast("面板不透明度已设为 " + a.settings.panelOpacity + "%");
            }
        });
        panelOpacityCard.addView(a.ui.withTop(panelSeek, 10));
        content.addView(a.ui.withTop(panelOpacityCard, 8));

        Button reset = a.ui.makeButton();
        reset.setText("恢复默认");
        reset.setTextSize(16);
        a.ui.styleGray(reset, a.palette.secondary);
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(50));
        resetParams.topMargin = a.ui.dp(18);
        reset.setOnClickListener(v -> AppleDialog.confirm(a, "恢复默认外观？",
                "明暗模式、主题色、气泡与面板不透明度将恢复为默认值。", "取消", "恢复默认", false,
                () -> {
                    a.settings.mode = AppSettings.MODE_SYSTEM;
                    a.settings.accentIndex = 0;
                    a.settings.bubbleOpacity = 90;
                    a.settings.panelOpacity = 90;
                    applyAppearance("已恢复默认外观");
                }));
        content.addView(reset, resetParams);
        return settingsScroll(content);
    }

    /** 与悬浮窗悬浮球保持同一尺寸、图标、描边与光晕。 */
    private FrameLayout bubblePreview() {
        FrameLayout ball = new FrameLayout(a);
        View ring = new View(a);
        ring.setBackground(a.ui.circle(
                (a.palette.accent & 0x00FFFFFF) | 0x40000000));
        ring.setAlpha(0.42f);
        ball.addView(ring, new FrameLayout.LayoutParams(a.ui.dp(58), a.ui.dp(58)));
        View core = new View(a);
        GradientDrawable coreBg = a.ui.circle(0xFF000000);
        coreBg.setStroke(a.ui.dp(2), 0xE6FFFFFF);
        core.setBackground(coreBg);
        ball.addView(core, new FrameLayout.LayoutParams(
                a.ui.dp(46), a.ui.dp(46), Gravity.CENTER));
        ImageView icon = new ImageView(a);
        icon.setImageResource(R.drawable.ic_brand_ball);
        ball.addView(icon, new FrameLayout.LayoutParams(
                a.ui.dp(40), a.ui.dp(40), Gravity.CENTER));
        return ball;
    }

    /** 面板不透明度的静态预览，使用与悬浮窗一致的玻璃底、圆角与按钮结构。 */
    private LinearLayout panelPreviewView() {
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(a.ui.dp(14), a.ui.dp(8), a.ui.dp(14), a.ui.dp(14));
        panel.setBackground(a.ui.outlined(a.palette.glass, 24, a.palette.glassBorder));

        View grabber = new View(a);
        grabber.setBackground(a.ui.round(a.palette.tertiary, 999));
        LinearLayout.LayoutParams grabberParams = new LinearLayout.LayoutParams(
                a.ui.dp(36), a.ui.dp(4));
        grabberParams.gravity = Gravity.CENTER_HORIZONTAL;
        grabberParams.setMargins(0, a.ui.dp(2), 0, a.ui.dp(9));
        panel.addView(grabber, grabberParams);

        LinearLayout tabs = new LinearLayout(a);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(a.ui.round(a.palette.fill, 12));
        tabs.setPadding(a.ui.dp(3), a.ui.dp(3), a.ui.dp(3), a.ui.dp(3));
        TextView probeTab = a.ui.text("探查", 13, R.color.ui_accent_text,
                a.WEIGHT_BOLD);
        probeTab.setGravity(Gravity.CENTER);
        probeTab.setBackground(a.ui.round(a.palette.segmentOn, 9));
        tabs.addView(probeTab, new LinearLayout.LayoutParams(0, a.ui.dp(38), 1f));
        TextView recordTab = a.ui.text("录制", 13, R.color.ui_secondary,
                a.WEIGHT_REGULAR);
        recordTab.setGravity(Gravity.CENTER);
        tabs.addView(recordTab, new LinearLayout.LayoutParams(0, a.ui.dp(38), 1f));
        panel.addView(a.ui.withTop(tabs, 3));

        TextView status = a.ui.text("● 已就绪    36 个控件", 13,
                R.color.ui_secondary, a.WEIGHT_REGULAR);
        panel.addView(a.ui.withTop(status, 12));
        Button freeze = a.ui.makeButton();
        freeze.setText("冻结探查");
        freeze.setTextSize(14);
        a.ui.stylePill(freeze, true);
        LinearLayout.LayoutParams freezeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(42));
        freezeParams.topMargin = a.ui.dp(10);
        panel.addView(freeze, freezeParams);
        return panel;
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

    // ---------- 开源许可与协议全文 ----------

    View buildLicensePage() {
        LinearLayout content = new LinearLayout(a);
        content.addView(subpageHeader("开源许可", 6));

        content.addView(a.ui.withTop(a.ui.sectionLabel("本应用开源协议"), 16));
        LinearLayout licenseCard = a.ui.card();
        LinearLayout head = a.ui.row();
        TextView badge = a.ui.text("Apache 2.0", 12, R.color.ui_accent_text, a.WEIGHT_BOLD);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(a.ui.dp(10), a.ui.dp(6), a.ui.dp(10), a.ui.dp(6));
        badge.setBackground(a.ui.round(a.palette.tonal, 10));
        head.addView(badge);
        LinearLayout headTexts = new LinearLayout(a);
        headTexts.setOrientation(LinearLayout.VERTICAL);
        headTexts.addView(a.ui.text("Apache License 2.0", 17, R.color.ui_text,
                a.WEIGHT_BOLD));
        headTexts.addView(a.ui.withTop(a.ui.text("允许商用、修改与再分发", 13,
                R.color.ui_secondary, a.WEIGHT_REGULAR), 2));
        LinearLayout.LayoutParams headTextParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        headTextParams.setMarginStart(a.ui.dp(12));
        head.addView(headTexts, headTextParams);
        licenseCard.addView(head);
        TextView body = a.ui.text("需保留版权与许可声明，修改过的文件注明改动，"
                + "并附带 NOTICE 文件；协议提供明确的专利授权，适合工具类应用。",
                14, R.color.ui_text, a.WEIGHT_REGULAR);
        body.setLineSpacing(0, 1.35f);
        licenseCard.addView(a.ui.withTop(body, 12));
        Button full = a.ui.makeButton();
        full.setText("查看完整协议");
        full.setTextSize(16);
        a.ui.styleGray(full, a.palette.accentText);
        a.ui.setPillIcon(full, R.drawable.ic_open);
        full.setOnClickListener(v -> {
            a.settingsSubpage = 5;
            rebuildSettingsView();
        });
        LinearLayout.LayoutParams fullParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48));
        fullParams.topMargin = a.ui.dp(12);
        licenseCard.addView(full, fullParams);
        TextView link = a.ui.text("LICENSE · gitee.com/lyh53/uiprobe", 12,
                R.color.ui_secondary, a.WEIGHT_REGULAR);
        link.setTypeface(Typeface.MONOSPACE);
        licenseCard.addView(a.ui.withTop(link, 10));
        content.addView(a.ui.withTop(licenseCard, 8));

        content.addView(a.ui.withTop(a.ui.sectionLabel("图标许可"), 22));
        LinearLayout iconCard = a.ui.card();
        iconCard.addView(a.ui.text("Iconsax Free · Bulk", 17, R.color.ui_text,
                a.WEIGHT_BOLD));
        TextView iconBody = a.ui.text("图标采用 Iconsax Free 的 Bulk 双色填充风格"
                + "（24px 网格、实色主体 + 40% 底色层次），依据 Iconsax Free License 使用，"
                + "特此保留许可说明与致谢。", 14, R.color.ui_text, a.WEIGHT_REGULAR);
        iconBody.setLineSpacing(0, 1.35f);
        iconCard.addView(a.ui.withTop(iconBody, 8));
        TextView iconLink = a.ui.text("iconsax.io", 12, R.color.ui_secondary,
                a.WEIGHT_REGULAR);
        iconLink.setTypeface(Typeface.MONOSPACE);
        iconCard.addView(a.ui.withTop(iconLink, 10));
        content.addView(a.ui.withTop(iconCard, 8));

        content.addView(a.ui.withTop(a.ui.sectionLabel("隐私说明"), 22));
        LinearLayout privacyCard = a.ui.card();
        TextView privacy = a.ui.text("本应用为本地工具：流程、日志与设置仅保存在本机，"
                + "不上传任何数据；密码输入只记录变量占位，不保存明文。",
                14, R.color.ui_text, a.WEIGHT_REGULAR);
        privacy.setLineSpacing(0, 1.35f);
        privacyCard.addView(privacy);
        content.addView(a.ui.withTop(privacyCard, 8));
        return settingsScroll(content);
    }

    String apacheText() {
        try (InputStream in = a.getResources().openRawResource(R.raw.apache_license)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toString("UTF-8");
        } catch (Exception e) {
            return "Apache License 2.0\n\n完整协议文本见仓库根目录 LICENSE 文件：\n"
                    + "https://gitee.com/lyh53/uiprobe";
        }
    }

    // ---------- 使用说明 / 数据与隐私 ----------

    View buildGuidePage() {
        LinearLayout content = new LinearLayout(a);
        content.addView(subpageHeader("使用说明", 0));

        LinearLayout intro = a.ui.card();
        intro.addView(a.ui.text("按顺序看一遍，就能开始用", 17, R.color.ui_text,
                a.WEIGHT_BOLD));
        TextView introBody = a.ui.text(
                "下面的动画会循环播放，演示关键操作。第一次使用时，建议按 01 → 07 的顺序完成准备；"
                        + "实际页面上的按钮文案以当前版本为准。",
                13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        introBody.setLineSpacing(0, 1.25f);
        intro.addView(a.ui.withTop(introBody, 6));
        content.addView(a.ui.withTop(intro, 14));

        addGuideCard(content, "01", "先开启两个权限", GuideAnimationView.MODE_PERMISSION,
                "开启「无障碍服务」和「悬浮窗」。顶部的无障碍横幅、探查页状态条和「显示悬浮窗，开始探查」按钮都可以直接进入对应设置。",
                "操作路径：顶部横幅 / 探查页状态条");
        addGuideCard(content, "02", "探查并冻结页面", GuideAnimationView.MODE_PROBE,
                "切到目标 App，后点悬浮球展开面板，再点「冻结探查」，当前页面会锁定，回到 UI探针可以慢慢看控件。",
                "操作路径：悬浮球 → 冻结探查");
        addGuideCard(content, "03", "录制一条流程", GuideAnimationView.MODE_RECORD,
                "悬浮球展开 → 录制 → 在目标 App 正常点击、输入、滑动 → 点停止 → 回主应用命名并选择保存文件夹。",
                "操作路径：悬浮球 → 录制 → 停止 → 保存");
        addGuideCard(content, "04", "像填空一样编辑步骤", GuideAnimationView.MODE_EDIT,
                "点步骤卡片或更多操作里的「编辑」。点击/输入只填控件文字、控件 ID 和输入内容；输入内容可写 ${变量名}，变量值在 设置 → 变量管理 维护，不存在或格式错误会标红；等待只填秒数，启动填包名，滑动选方向和距离。",
                "操作路径：步骤卡片 → 编辑 → 保存");
        addGuideCard(content, "05", "用文件夹整理流程", GuideAnimationView.MODE_FOLDER,
                "在流程页新建文件夹，长按流程卡右侧的拖拽手柄拖到文件夹，或在流程更多操作里选「移动到」。文件夹始终显示在流程列表上方。",
                "操作路径：流程页 → 新建文件夹 / 拖拽 / 移动到");
        addGuideCard(content, "06", "在悬浮窗里回放", GuideAnimationView.MODE_REPLAY,
                "悬浮球展开 → 回放 → 点击选择一条流程 → 点「开始回放」。也可以在流程卡片上直接点回放。回放结束会在面板顶部显示结果；需要中途停止时用面板上的停止按钮。",
                "操作路径：悬浮球 → 回放 → 选流程 → 开始回放");
        addGuideCard(content, "07", "导出自动化代码", GuideAnimationView.MODE_EXPORT,
                "流程详情里点「导出自动化代码」，再点「下载全部」下载页面对象和 pytest 两个 .py 文件；文件夹里点「导出」，生成包含多个流程代码和 README 说明的 zip 压缩包，再用「查看导出文件」打开目录。",
                "操作路径：流程详情 / 文件夹 → 导出");

        LinearLayout tail = a.ui.card();
        TextView tailText = a.ui.text(
                "进阶：在流程页把多个流程引用成「编排」，就得到业务模块；在流程或编排详情点「定时」，"
                        + "可以按一次性、每天或间隔重复执行。",
                13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        tailText.setLineSpacing(0, 1.25f);
        tail.addView(tailText);
        content.addView(a.ui.withTop(tail, 14));
        return settingsScroll(content);
    }

    void addGuideCard(LinearLayout content, String number, String title, int mode,
                      String body, String path) {
        LinearLayout card = a.ui.card();
        LinearLayout head = a.ui.row();
        TextView numberView = a.ui.text(number, 12, R.color.ui_accent_text, a.WEIGHT_BOLD);
        numberView.setGravity(Gravity.CENTER);
        numberView.setBackground(a.ui.circle(a.palette.tonal));
        head.addView(numberView, new LinearLayout.LayoutParams(a.ui.dp(27), a.ui.dp(27)));
        TextView titleView = a.ui.text(title, 17, R.color.ui_text, a.WEIGHT_BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(a.ui.dp(10));
        head.addView(titleView, titleParams);
        TextView badge = a.ui.text("动态演示", 11, R.color.ui_accent_text, a.WEIGHT_BOLD);
        badge.setPadding(a.ui.dp(8), a.ui.dp(4), a.ui.dp(8), a.ui.dp(4));
        badge.setBackground(a.ui.round(a.palette.tonal, 999));
        head.addView(badge);
        card.addView(head);

        GuideAnimationView demo = new GuideAnimationView(a, mode, a.palette);
        LinearLayout.LayoutParams demoParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(158));
        demoParams.topMargin = a.ui.dp(10);
        card.addView(demo, demoParams);

        TextView bodyView = a.ui.text(body, 13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        bodyView.setLineSpacing(0, 1.25f);
        card.addView(a.ui.withTop(bodyView, 8));
        TextView pathView = a.ui.text(path, 12, R.color.ui_accent_text, a.WEIGHT_MEDIUM);
        pathView.setLineSpacing(0, 1.15f);
        pathView.setBackground(a.ui.round(a.palette.tonal, 10));
        pathView.setPadding(a.ui.dp(10), a.ui.dp(7), a.ui.dp(10), a.ui.dp(7));
        card.addView(a.ui.withTop(pathView, 8));
        content.addView(a.ui.withTop(card, 12));
    }

    View buildDataPrivacyPage() {
        LinearLayout content = new LinearLayout(a);
        content.addView(subpageHeader("数据与隐私", 0));

        LinearLayout cover = a.ui.card();
        cover.addView(a.ui.text("本机处理，主动导出", 17, R.color.ui_text,
                a.WEIGHT_BOLD));
        TextView coverBody = a.ui.text(
                "UI探针没有账号系统、广告和统计 SDK，也不申请网络权限。"
                        + "流程、设置和日志保存在应用私有目录；只有你主动导出或分享时，数据才会写入下载目录或交给其他应用。",
                13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        coverBody.setLineSpacing(0, 1.25f);
        cover.addView(a.ui.withTop(coverBody, 6));
        content.addView(a.ui.withTop(cover, 14));

        addPrivacyCard(content, "本机处理的数据",
                "• 流程、文件夹、编排、变量管理的变量名与值、录制草稿、定时任务、回放记录和操作日志\n"
                        + "• 主题、气泡/面板不透明度、提示条等设置\n"
                        + "• 探查时当前页面可见控件的文字、描述、资源 ID、类型、位置和截图\n\n"
                        + "截图只用于本机界面显示和控件预览，不写入磁盘；这些内容不会上传到服务器。");
        addPrivacyCard(content, "权限用途",
                "• 无障碍服务：读取当前页面控件、生成局部截图，执行录制与回放的点击、输入和手势\n"
                        + "• 悬浮窗：显示悬浮球、录制/回放面板和全局提示条\n"
                        + "• 通知：显示定时任务的执行结果和未执行原因\n"
                        + "• 精确闹钟：让定时任务按设定时刻触发\n"
                        + "• 开机恢复：设备重启后恢复已保存的定时任务\n\n"
                        + "应用未申请网络、位置、通讯录、相机、麦克风或外部存储权限。");
        addPrivacyCard(content, "密码与输入内容",
                "• 密码框不会记录明文，流程里只保存 ${password} 形式的变量占位\n"
                        + "• 密码变量只在回放过程中短暂保存在内存，操作日志不记录密码值\n"
                        + "• 普通输入框中的文字会作为流程步骤内容以明文保存在本机；请避免在普通输入框中填写你不希望落盘的敏感信息\n"
                        + "• 变量管理中的值同样是本机明文数据，只用于输入预览和回放预填；请避免保存你不希望落盘的敏感值");
        addPrivacyCard(content, "导出、分享与删除",
                "• 导出的代码写入 Download/UiProbe，Android 9 及以下写入应用专属下载目录；只有你点击导出才会发生\n"
                        + "• 导出 JSON 或分享文本时，由你选择接收应用；接收方如何使用数据由其隐私政策决定\n"
                        + "• 可在操作日志右上角清空日志，在流程/编排页删除流程、文件夹或编排，在变量管理页删除变量；变量删除后，引用它的输入步骤会标红\n"
                        + "• 在系统设置里清除应用数据或卸载 UI探针，会清空应用私有数据\n"
                        + "• Download/UiProbe 中已经导出的文件、已经发送给其他应用的文件不会随卸载自动删除");
        addPrivacyCard(content, "第三方与网络",
                "UI探针不包含广告、统计或追踪 SDK。设置页的 Gitee 链接只会在你点击时交给系统浏览器打开；"
                        + "应用本身不向任何服务器发送数据。图标采用 Iconsax Free，许可说明可在设置-关于-开源许可中查看。");

        TextView foot = a.ui.text(
                "以上说明对应 UI探针 v" + appVersion() + " 的当前实现。\n"
                        + "如后续功能改变数据处理方式，会同步更新本页与版本说明。",
                12, R.color.ui_tertiary, a.WEIGHT_REGULAR);
        foot.setLineSpacing(0, 1.25f);
        content.addView(a.ui.withTop(foot, 18));
        return settingsScroll(content);
    }

    void addPrivacyCard(LinearLayout content, String title, String body) {
        LinearLayout card = a.ui.card();
        card.addView(a.ui.text(title, 17, R.color.ui_text, a.WEIGHT_BOLD));
        TextView bodyView = a.ui.text(body, 13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        bodyView.setLineSpacing(0, 1.3f);
        card.addView(a.ui.withTop(bodyView, 6));
        content.addView(a.ui.withTop(card, 12));
    }

    // ---------- 变量管理 ----------

    View buildVariablesPage() {
        LinearLayout content = new LinearLayout(a);
        content.addView(subpageHeader("变量管理", 0));

        LinearLayout intro = a.ui.card();
        intro.addView(a.ui.text("一份变量，多处引用", 17, R.color.ui_text,
                a.WEIGHT_BOLD));
        TextView introBody = a.ui.text(
                "流程的输入内容写 ${keyword} 时，会引用这里的变量值。"
                        + "在步骤编辑页可以直接预览变量值；变量不存在或变量名格式错误时会标红提示。",
                13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        introBody.setLineSpacing(0, 1.25f);
        intro.addView(a.ui.withTop(introBody, 6));
        content.addView(a.ui.withTop(intro, 14));

        Button add = a.ui.makeButton();
        add.setText("新建变量");
        add.setTextSize(16);
        a.ui.stylePill(add, true);
        a.ui.setPillIcon(add, R.drawable.ic_plus);
        add.setOnClickListener(v -> promptCreateVariable());
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48));
        addParams.topMargin = a.ui.dp(12);
        content.addView(add, addParams);

        List<FlowVariable> variables = FlowStore.loadVariables(a);
        if (variables.isEmpty()) {
            LinearLayout empty = a.ui.card();
            empty.addView(a.ui.text("还没有变量", 17, R.color.ui_text, a.WEIGHT_BOLD));
            empty.addView(a.ui.withTop(a.ui.text(
                    "点上方「新建变量」，例如变量名 keyword、值 搜索词。",
                    13, R.color.ui_secondary, a.WEIGHT_REGULAR), 6));
            content.addView(a.ui.withTop(empty, 12));
        } else {
            LinearLayout group = a.ui.group();
            for (int i = 0; i < variables.size(); i++) {
                FlowVariable variable = variables.get(i);
                if (i > 0) {
                    group.addView(a.ui.divider(56));
                }
                int refs = VariableLogic.referenceCount(a.flows, variable.name);
                String value = variable.value == null || variable.value.isEmpty()
                        ? "（空）" : variable.value;
                group.addView(settingsRow(R.drawable.ic_copy, "${" + variable.name + "}",
                        "值：" + value, refs > 0 ? refs + " 处引用" : "", false,
                        () -> showVariableMenu(variable)));
            }
            content.addView(a.ui.withTop(group, 12));
        }

        LinearLayout builtin = a.ui.card();
        builtin.addView(a.ui.text("内置变量", 17, R.color.ui_text, a.WEIGHT_BOLD));
        TextView builtinBody = a.ui.text(
                "${password} 不需要创建，回放时会要求输入密码，只用于本次回放且不保存。",
                13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        builtinBody.setLineSpacing(0, 1.25f);
        builtin.addView(a.ui.withTop(builtinBody, 6));
        content.addView(a.ui.withTop(builtin, 12));

        TextView foot = a.ui.text(
                "变量值保存在应用私有目录；导出代码时，变量会变成运行环境变量，密码不导出明文。",
                12, R.color.ui_tertiary, a.WEIGHT_REGULAR);
        foot.setLineSpacing(0, 1.25f);
        content.addView(a.ui.withTop(foot, 14));
        return settingsScroll(content);
    }

    void promptCreateVariable() {
        a.promptText("新建变量", "${keyword}", value -> {
            String name = stripVariableBraces(value);
            if (!VariableLogic.isStorableName(name)) {
                a.ui.toastLong(VariableLogic.isBuiltIn(name)
                        ? "password 是内置密码变量，不需要创建"
                        : "变量名使用英文字母、数字、下划线，且不能以数字开头");
                promptCreateVariable();
                return;
            }
            List<FlowVariable> variables = FlowStore.loadVariables(a);
            if (VariableLogic.findIgnoreCase(variables, name) != null) {
                a.ui.toastLong("变量 ${" + name + "} 已存在");
                promptCreateVariable();
                return;
            }
            a.promptText("变量值", "", content -> {
                List<FlowVariable> latest = FlowStore.loadVariables(a);
                if (VariableLogic.findIgnoreCase(latest, name) != null) {
                    a.ui.toastLong("变量已存在");
                    return;
                }
                FlowVariable variable = new FlowVariable();
                variable.id = UUID.randomUUID().toString();
                variable.name = name;
                variable.value = content == null ? "" : content;
                variable.createdAt = System.currentTimeMillis();
                variable.touch();
                latest.add(variable);
                if (FlowStore.saveVariables(a, latest)) {
                    a.ui.toast("已创建变量 ${" + name + "}");
                    rebuildSettingsView();
                } else {
                    a.ui.toastLong("保存变量失败");
                }
            });
        });
    }

    void showVariableMenu(FlowVariable variable) {
        String[] labels = {"编辑值", "重命名", "删除"};
        int[] icons = {R.drawable.ic_edit, R.drawable.ic_edit, R.drawable.ic_clear};
        a.showMoreMenu("${" + variable.name + "}", labels, icons, 2, which -> {
            if (which == 0) {
                editVariableValue(variable);
            } else if (which == 1) {
                renameVariable(variable);
            } else {
                deleteVariable(variable);
            }
        });
    }

    void editVariableValue(FlowVariable variable) {
        a.promptText("编辑值", variable.value, value -> {
            List<FlowVariable> variables = FlowStore.loadVariables(a);
            FlowVariable target = VariableLogic.find(variables, variable.name);
            if (target == null) {
                a.ui.toast("变量已不存在");
                rebuildSettingsView();
                return;
            }
            target.value = value == null ? "" : value;
            target.touch();
            if (FlowStore.saveVariables(a, variables)) {
                a.ui.toast("已更新 ${" + variable.name + "}");
                rebuildSettingsView();
            } else {
                a.ui.toastLong("保存变量失败");
            }
        });
    }

    void renameVariable(FlowVariable variable) {
        a.promptText("重命名变量", variable.name, value -> {
            String name = stripVariableBraces(value);
            if (!VariableLogic.isStorableName(name)) {
                a.ui.toastLong(VariableLogic.isBuiltIn(name)
                        ? "password 是内置密码变量"
                        : "变量名使用英文字母、数字、下划线，且不能以数字开头");
                return;
            }
            List<FlowVariable> variables = FlowStore.loadVariables(a);
            FlowVariable target = VariableLogic.find(variables, variable.name);
            if (target == null) {
                a.ui.toast("变量已不存在");
                rebuildSettingsView();
                return;
            }
            FlowVariable duplicate = VariableLogic.findIgnoreCase(variables, name);
            if (duplicate != null && !duplicate.name.equals(variable.name)) {
                a.ui.toastLong("变量 ${" + name + "} 已存在");
                return;
            }
            int updated = VariableLogic.renameReferences(a.flows, variable.name, name);
            target.name = name;
            target.touch();
            if (!FlowStore.saveVariables(a, variables)) {
                a.ui.toastLong("保存变量失败");
                return;
            }
            if (updated > 0) {
                a.flowPage.saveFlows();
            }
            a.ui.toast(updated > 0
                    ? "已重命名，并同步 " + updated + " 处流程引用"
                    : "已重命名为 ${" + name + "}");
            rebuildSettingsView();
        });
    }

    void deleteVariable(FlowVariable variable) {
        int refs = VariableLogic.referenceCount(a.flows, variable.name);
        String message = refs > 0
                ? "有 " + refs + " 个流程步骤引用 ${" + variable.name
                + "}。删除后这些引用会在编辑页标红，直到重新创建或改为其他变量。"
                : "删除后，流程中尚未存在的 ${" + variable.name + "} 引用会显示错误。";
        AppleDialog.confirm(a, "删除变量 ${" + variable.name + "}", message,
                "取消", "删除", true, () -> {
                    List<FlowVariable> variables = FlowStore.loadVariables(a);
                    for (int i = variables.size() - 1; i >= 0; i--) {
                        if (variables.get(i).name.equals(variable.name)) {
                            variables.remove(i);
                        }
                    }
                    if (FlowStore.saveVariables(a, variables)) {
                        a.ui.toast("已删除变量 ${" + variable.name + "}");
                        rebuildSettingsView();
                    } else {
                        a.ui.toastLong("保存变量失败");
                    }
                });
    }

    private static String stripVariableBraces(String value) {
        String name = value == null ? "" : value.trim();
        if (name.startsWith("${") && name.endsWith("}") && name.length() > 3) {
            name = name.substring(2, name.length() - 1).trim();
        }
        return name;
    }

    View buildTextPage(String title, String body, int backTo) {
        LinearLayout content = new LinearLayout(a);
        content.addView(subpageHeader(title, backTo));
        LinearLayout card = a.ui.card();
        TextView text = a.ui.text(body, 14, R.color.ui_text, a.WEIGHT_REGULAR);
        text.setLineSpacing(0, 1.35f);
        text.setTextIsSelectable(true);
        card.addView(text);
        content.addView(a.ui.withTop(card, 14));
        return settingsScroll(content);
    }
}
