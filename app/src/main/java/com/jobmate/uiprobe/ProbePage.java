package com.jobmate.uiprobe;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 探查页（v2.5）：22 页面标题 + 全局无障碍提示 + 状态条 +
 * 全宽胶囊主按钮 + 当前应用卡片 + 控件高卡片列表；标题与控件同处一条滚动，
 * 直接下滑即可连续查看全部控件与属性（名称 / 值 / 资源 ID / 类名 / 位置 / 可点击 / 可输入）。
 */
final class ProbePage {
    final MainActivity a;
    LinearLayout header;
    ListView listView;
    Button overlayButton;
    EditText searchInput;

    ProbePage(MainActivity activity) {
        this.a = activity;
    }

    View buildProbeContent() {
        header = new LinearLayout(a);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(c(R.color.ui_bg));
        header.setPadding(a.ui.dp(16), a.ui.dp(12), a.ui.dp(16), a.ui.dp(4));

        TextView title = a.ui.text(a.getString(R.string.screen_title), 22,
                R.color.ui_text, a.WEIGHT_MEDIUM);
        title.setLetterSpacing(-0.01f);
        header.addView(title);

        TextView subtitle = a.ui.text(a.getString(R.string.screen_subtitle), 14,
                R.color.ui_secondary, a.WEIGHT_REGULAR);
        subtitle.setLineSpacing(0, 1.15f);
        header.addView(a.ui.withTop(subtitle, 6));

        // 紧凑三列状态条（无障碍 / 悬浮窗 / 后台运行），点未就绪直接开通
        a.statusCards = new LinearLayout(a);
        a.statusCards.setOrientation(LinearLayout.HORIZONTAL);
        a.statusCards.setBackground(a.ui.cardBackground());
        a.statusCards.setPadding(0, a.ui.dp(3), 0, a.ui.dp(3));
        header.addView(a.ui.withTop(a.statusCards, 14));

        overlayButton = a.ui.makeButton();
        overlayButton.setText("显示悬浮窗，开始探查");
        a.ui.stylePill(overlayButton, true);
        a.ui.setPillIcon(overlayButton, R.drawable.ic_probe);
        overlayButton.setOnClickListener(v -> showOverlayBall());
        LinearLayout.LayoutParams ctaParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(50));
        ctaParams.topMargin = a.ui.dp(12);
        header.addView(overlayButton, ctaParams);

        a.frozenBanner = a.ui.card();
        a.frozenText = a.ui.text("", 13, R.color.ui_text, a.WEIGHT_MEDIUM);
        a.frozenBanner.addView(a.frozenText);
        Button clearFrozen = a.ui.makeButton();
        clearFrozen.setText("清除冻结");
        a.ui.stylePill(clearFrozen, false);
        clearFrozen.setMinimumHeight(a.ui.dp(44));
        clearFrozen.setOnClickListener(v -> {
            UiSnapshot.clearProbe();
            OpLog.info(a, "清除冻结探查，恢复实时探查");
            a.ui.toast("已清除冻结探查，恢复实时探查");
            render(UiSnapshot.state());
        });
        a.frozenBanner.addView(a.ui.withTop(clearFrozen, 10));
        a.frozenBanner.setVisibility(View.GONE);
        header.addView(a.ui.withTop(a.frozenBanner, 12));

        // 当前应用卡片
        LinearLayout appCard = new LinearLayout(a);
        appCard.setOrientation(LinearLayout.HORIZONTAL);
        appCard.setGravity(Gravity.CENTER_VERTICAL);
        appCard.setBackground(a.ui.cardBackground());
        appCard.setPadding(a.ui.dp(14), a.ui.dp(11), a.ui.dp(14), a.ui.dp(11));
        LinearLayout appCol = new LinearLayout(a);
        appCol.setOrientation(LinearLayout.VERTICAL);
        appCol.addView(a.ui.text(a.getString(R.string.package_label), 12,
                R.color.ui_secondary, a.WEIGHT_REGULAR));
        a.packageView = a.ui.text("", 15, R.color.ui_text, a.WEIGHT_REGULAR);
        a.packageView.setTypeface(Typeface.MONOSPACE);
        a.packageView.setTextIsSelectable(true);
        a.packageView.setMaxLines(2);
        a.packageView.setEllipsize(TextUtils.TruncateAt.END);
        appCol.addView(a.ui.withTop(a.packageView, 2));
        appCard.addView(appCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        a.packageCopyButton = a.ui.makeButton();
        a.packageCopyButton.setText(R.string.copy);
        a.packageCopyButton.setTextSize(14);
        a.ui.stylePill(a.packageCopyButton, false);
        a.ui.setPillIcon(a.packageCopyButton, R.drawable.ic_copy);
        a.packageCopyButton.setMinimumHeight(a.ui.dp(44));
        a.packageCopyButton.setMinimumWidth(a.ui.dp(74));
        a.packageCopyButton.setPadding(a.ui.dp(12), 0, a.ui.dp(12), 0);
        a.packageCopyButton.setOnClickListener(v -> copy(
                a.getString(R.string.clipboard_package), UiSnapshot.state().packageName));
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(44));
        copyParams.setMarginStart(a.ui.dp(12));
        appCard.addView(a.packageCopyButton, copyParams);
        header.addView(a.ui.withTop(appCard, 14));

        // 控件小节标题
        LinearLayout namesHeader = a.ui.row();
        namesHeader.setPadding(0, 0, 0, a.ui.dp(2));
        namesHeader.addView(a.ui.text(a.getString(R.string.names_title), 18,
                R.color.ui_text, a.WEIGHT_BOLD));
        a.countView = a.ui.text("", 15, R.color.ui_secondary, a.WEIGHT_REGULAR);
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        countParams.setMarginStart(a.ui.dp(6));
        namesHeader.addView(a.countView, countParams);
        namesHeader.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        a.copyAllButton = a.ui.makeButton();
        a.copyAllButton.setText(R.string.copy_all);
        a.copyAllButton.setTextSize(14);
        a.ui.stylePill(a.copyAllButton, false);
        a.copyAllButton.setMinimumHeight(a.ui.dp(44));
        a.copyAllButton.setMinimumWidth(a.ui.dp(80));
        a.copyAllButton.setPadding(a.ui.dp(12), 0, a.ui.dp(12), 0);
        a.copyAllButton.setOnClickListener(v -> copyAll());
        namesHeader.addView(a.copyAllButton);
        LinearLayout.LayoutParams namesParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        namesParams.topMargin = a.ui.dp(20);
        namesParams.bottomMargin = a.ui.dp(10);
        header.addView(namesHeader, namesParams);

        // 控件列表搜索：文本、资源 ID、描述、类名、值等属性；多个关键词用空格 AND 查询。
        searchInput = a.editText("");
        searchInput.setHint("搜索控件：文本 / 资源 ID / 描述 / 类名 / 值");
        searchInput.setContentDescription("按属性搜索控件");
        searchInput.setSingleLine(true);
        searchInput.setTextSize(14);
        searchInput.setBackground(a.ui.round(a.palette.fill, 12));
        searchInput.setPadding(a.ui.dp(14), 0, a.ui.dp(14), 0);
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                applyFilter();
            }
        });
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(46));
        searchParams.topMargin = a.ui.dp(10);
        searchParams.bottomMargin = a.ui.dp(4);
        header.addView(searchInput, searchParams);

        listView = new ListView(a);
        listView.setBackgroundColor(c(R.color.ui_bg));
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setSelector(android.R.color.transparent);
        listView.setCacheColorHint(0);
        listView.setClipToPadding(false);
        listView.setPadding(0, 0, 0, a.ui.dp(120));
        listView.setVerticalScrollBarEnabled(false);
        listView.addHeaderView(header, null, false);
        a.adapter = a.new NodeAdapter();
        listView.setAdapter(a.adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            int index = position - listView.getHeaderViewsCount();
            if (index >= 0 && index < a.rows.size()) {
                copy(a.getString(R.string.clipboard_name), a.rows.get(index).format());
            }
        });

        LinearLayout footer = new LinearLayout(a);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(a.ui.dp(16), a.ui.dp(0), a.ui.dp(16), 0);

        a.emptyView = a.ui.text(a.getString(R.string.empty_names), 14,
                R.color.ui_secondary, a.WEIGHT_REGULAR);
        a.emptyView.setGravity(Gravity.CENTER);
        a.emptyView.setLineSpacing(0, 1.25f);
        a.emptyView.setPadding(a.ui.dp(24), a.ui.dp(28), a.ui.dp(24), a.ui.dp(28));
        GradientDrawable emptyBg = a.ui.round(c(R.color.ui_card), 16);
        a.emptyView.setBackground(emptyBg);
        a.emptyView.setVisibility(View.GONE);
        footer.addView(a.emptyView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView footerText = a.ui.text(a.getString(R.string.footer), 12,
                R.color.ui_tertiary, a.WEIGHT_REGULAR);
        footerText.setGravity(Gravity.CENTER);
        footerText.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = a.ui.dp(14);
        footer.addView(footerText, footerParams);
        listView.addFooterView(footer, null, false);
        return listView;
    }

    /** 资源色映射到当前主题调色板。 */
    int c(int colorRes) {
        return a.palette == null ? a.getColor(colorRes) : a.palette.color(colorRes);
    }

    void updateServiceStatus() {
        rebuildStatusCards();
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
        if (state == null || a.adapter == null || a.packageView == null) {
            return;
        }
        a.currentState = state;
        boolean hasPackage = !state.packageName.isEmpty();
        a.packageView.setText(hasPackage ? state.packageName : a.getString(R.string.package_empty));
        a.packageView.setTextColor(hasPackage ? a.palette.text : a.palette.secondary);
        a.packageCopyButton.setEnabled(hasPackage);
        a.packageCopyButton.setAlpha(hasPackage ? 1f : 0.35f);

        applyFilter();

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

    /** 按搜索框过滤当前控件列表；空查询展示全部。 */
    void applyFilter() {
        if (a.currentState == null || a.adapter == null) {
            return;
        }
        String query = searchInput == null ? "" : searchInput.getText().toString().trim();
        a.rows.clear();
        for (UiNode node : a.currentState.nodes) {
            if (node.matchesSearch(query)) {
                a.rows.add(node);
            }
        }
        a.adapter.notifyDataSetChanged();
        int total = a.currentState.nodes.size();
        int shown = a.rows.size();
        a.countView.setText(query.isEmpty() ? a.getString(R.string.names_count, total)
                : shown + " / " + total);
        a.copyAllButton.setEnabled(!a.rows.isEmpty());
        a.copyAllButton.setAlpha(a.rows.isEmpty() ? 0.35f : 1f);
        if (a.emptyView != null) {
            if (total == 0) {
                a.emptyView.setText(!a.currentState.packageName.isEmpty()
                        ? a.getString(R.string.empty_page)
                        : "还没有探查数据\n点上方「显示悬浮窗」，进目标应用页面后"
                        + "点悬浮球展开，选「冻结探查」锁定这一页");
            } else {
                a.emptyView.setText("没有匹配的控件\n试试文本、资源 ID、描述或类名");
            }
            a.emptyView.setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
        }
    }

    /** 状态条：无障碍未开启时由全局横幅提示，这里不再重复；其他权限仍可点。 */
    void rebuildStatusCards() {
        if (a.statusCards == null) {
            return;
        }
        a.statusCards.removeAllViews();
        a.statusCards.setBackground(a.ui.cardBackground());
        boolean accessibility = isServiceEnabled();
        boolean overlay = OverlayController.canDrawOverlays(a);
        boolean battery = isIgnoringBatteryOptimizations();
        if (!AppSettings.bannerVisible(accessibility)) {
            a.statusCards.addView(statusCard("无障碍", accessibility,
                    () -> a.ensureAccessibility(() -> a.ui.toast("无障碍已开启"))),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            a.statusCards.addView(statusDivider());
        }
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
        updateOverlayButtonState();
    }

    /** 悬浮窗已经出现后，主按钮置灰禁用，避免重复点击。 */
    void updateOverlayButtonState() {
        if (overlayButton == null) {
            return;
        }
        boolean shown = UiProbeService.isOverlayShown();
        overlayButton.setEnabled(!shown);
        overlayButton.setAlpha(shown ? 0.45f : 1f);
        overlayButton.setText(shown ? "悬浮窗已显示" : "显示悬浮窗，开始探查");
        overlayButton.setContentDescription(shown ? "悬浮窗已显示" : "显示悬浮窗，开始探查");
    }

    View statusDivider() {
        View divider = new View(a);
        divider.setBackgroundColor(a.palette.separator);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                Math.max(1, a.ui.dp(0.5f)), a.ui.dp(30));
        params.gravity = Gravity.CENTER_VERTICAL;
        divider.setLayoutParams(params);
        return divider;
    }

    View statusCard(String label, boolean ready, Runnable onClick) {
        LinearLayout segment = new LinearLayout(a);
        segment.setOrientation(LinearLayout.VERTICAL);
        segment.setGravity(Gravity.CENTER);
        segment.setPadding(a.ui.dp(2), a.ui.dp(9), a.ui.dp(2), a.ui.dp(9));
        LinearLayout titleRow = new LinearLayout(a);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(a);
        dot.setBackground(a.ui.circle(ready ? a.palette.green : a.palette.amber));
        titleRow.addView(dot, new LinearLayout.LayoutParams(a.ui.dp(6), a.ui.dp(6)));
        TextView name = a.ui.text(label, 13, R.color.ui_text, a.WEIGHT_MEDIUM);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.setMarginStart(a.ui.dp(5));
        titleRow.addView(name, nameParams);
        segment.addView(titleRow);
        TextView state = a.ui.text(ready ? "已就绪" : "点此开通", 11,
                R.color.ui_text, a.WEIGHT_MEDIUM);
        state.setTextColor(ready ? a.palette.green : a.palette.amber);
        state.setSingleLine(true);
        state.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stateParams.topMargin = a.ui.dp(3);
        segment.addView(state, stateParams);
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
                updateOverlayButtonState();
                a.ui.toast("悬浮窗已显示，切到目标应用点悬浮球冻结探查");
                a.moveTaskToBack(true);
            } else {
                a.ui.toastLong("悬浮窗显示失败，请确认无障碍与悬浮窗都已开启");
            }
        }));
    }

    void copyAll() {
        if (a.currentState == null || a.rows.isEmpty()) {
            return;
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < a.rows.size(); i++) {
            if (i > 0) {
                builder.append("\n\n");
            }
            builder.append(a.rows.get(i).format());
        }
        copy(a.getString(R.string.clipboard_name), builder.toString());
    }

    void copy(String label, String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
        Feedback.toast(a, a.getString(R.string.copied));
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
