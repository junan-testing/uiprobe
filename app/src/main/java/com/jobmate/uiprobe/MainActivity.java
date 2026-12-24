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

public final class MainActivity extends Activity {
    static final String EXTRA_OPEN_FLOWS = "open_flows";
    static final String EXTRA_OPEN_PROBE = "open_probe";
    static final String EXTRA_SAVE_RECORDING = "save_recording";
    static final String EXTRA_OPEN_WORKFLOWS = "open_workflows";

    private static final int TAB_PROBE = 0;
    private static final int TAB_FLOW = 1;
    private static final int TAB_WORKFLOW = 2;
    private static final int TAB_SETTINGS = 3;

    private static final int WEIGHT_REGULAR = 0;
    private static final int WEIGHT_MEDIUM = 1;
    private static final int WEIGHT_BOLD = 2;
    private static final Typeface MEDIUM_TYPEFACE =
            Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private final ArrayList<UiNode> rows = new ArrayList<>();
    private ArrayAdapter<UiNode> adapter;
    private UiSnapshot.State currentState;
    private TextView statusView;
    private TextView packageView;
    private TextView countView;
    private TextView emptyView;
    private View statusDot;
    private Button settingsButton;
    private Button packageCopyButton;
    private Button copyAllButton;

    // 流程页签状态
    private FrameLayout contentFrame;
    private View probeView;
    private View flowView;
    private LinearLayout probeTabButton;
    private LinearLayout flowTabButton;
    private LinearLayout workflowTabButton;
    private LinearLayout settingsTabButton;
    private LinearLayout a11yBanner;
    private ImageView a11yBannerIcon;
    private ObjectAnimator bannerBreathing;
    private AppSettings settings;
    private AppSettings.Palette palette;
    private Boolean lastA11yEnabled;
    private int settingsSubpage; // 0 设置首页 1 日志 2 主题 3 更新日志 4 开源许可
    private int logLevelFilter = -1;
    private String logKeyword = "";
    private int currentTab = TAB_PROBE;
    private boolean showingFlows;
    private LinearLayout frozenBanner;
    private TextView frozenText;
    private LinearLayout statusCards;
    private final ArrayList<Workflow> workflows = new ArrayList<>();
    private Workflow openWorkflow;
    private int workflowSegment;
    private String pendingPermission;
    private Runnable undoAction;
    private boolean saveDialogShowing;
    private final ArrayList<Flow> flows = new ArrayList<>();
    private Flow openFlow;
    private final Flow.History history = new Flow.History();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private LinearLayout undoBar;
    private Runnable undoTimeout;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = AppSettings.load(this);
        palette = settings.palette(this);
        configureWindow();
        setContentView(buildContent());
        handleIntent(getIntent());
    }

    private void handleIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_FLOWS, false)) {
            showTab(TAB_FLOW);
        } else if (intent.getBooleanExtra(EXTRA_OPEN_WORKFLOWS, false)) {
            showTab(TAB_WORKFLOW);
        } else if (intent.getBooleanExtra(EXTRA_OPEN_PROBE, false)) {
            showTab(TAB_PROBE);
        }
        if (intent.getBooleanExtra(EXTRA_SAVE_RECORDING, false)) {
            uiHandler.post(this::maybeShowSaveRecordingDialog);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiSnapshot.attach(this);
        updateServiceStatus();
        render(UiSnapshot.state());
        boolean pendingA11y = "accessibility".equals(pendingPermission);
        checkPendingPermission();
        maybeShowSaveRecordingDialog();
        updateA11yBanner(pendingA11y);
        if (currentTab == TAB_FLOW) {
            rebuildFlowView();
        } else if (currentTab == TAB_WORKFLOW) {
            rebuildWorkflowView();
        } else if (currentTab == TAB_SETTINGS) {
            rebuildSettingsView();
        }
    }

    @Override
    protected void onPause() {
        UiSnapshot.detach(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        UiSnapshot.detach(this);
        super.onDestroy();
    }

    void onSnapshotChanged() {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) {
                render(UiSnapshot.state());
            }
        });
    }

    private void configureWindow() {
        Window window = getWindow();
        window.setStatusBarColor(palette.bg);
        window.setNavigationBarColor(palette.bg);
        int flags = palette.dark ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        window.getDecorView().setSystemUiVisibility(flags);
    }

    private View buildContent() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(c(R.color.ui_bg));
        a11yBanner = buildA11yBanner();
        LinearLayout.LayoutParams bannerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bannerParams.setMargins(dp(16), dp(8), dp(16), dp(2));
        root.addView(a11yBanner, bannerParams);

        FrameLayout frame = new FrameLayout(this);
        contentFrame = new FrameLayout(this);
        probeView = buildProbeContent();
        contentFrame.addView(probeView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(contentFrame, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        undoBar = buildUndoBar();
        FrameLayout.LayoutParams undoParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        undoParams.setMargins(dp(16), 0, dp(16), dp(16));
        frame.addView(undoBar, undoParams);
        root.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View navDivider = new View(this);
        navDivider.setBackgroundColor(palette.separator);
        root.addView(navDivider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundColor(palette.navBg);
        tabBar.setPadding(dp(8), dp(6), dp(8), dp(8));
        probeTabButton = tabButton("探查", TAB_PROBE);
        flowTabButton = tabButton("流程", TAB_FLOW);
        workflowTabButton = tabButton("工作流", TAB_WORKFLOW);
        settingsTabButton = tabButton("设置", TAB_SETTINGS);
        tabBar.addView(probeTabButton, new LinearLayout.LayoutParams(0, dp(52), 1f));
        tabBar.addView(flowTabButton, new LinearLayout.LayoutParams(0, dp(52), 1f));
        tabBar.addView(workflowTabButton, new LinearLayout.LayoutParams(0, dp(52), 1f));
        tabBar.addView(settingsTabButton, new LinearLayout.LayoutParams(0, dp(52), 1f));
        root.addView(tabBar);
        styleTabs();
        return root;
    }

    /**
     * 底部导航项（v2.3.0 整改）：图标在上、文字在下、横排单行，
     * 固定高度 + 单行省略保护，绝不竖排换行（真机截图问题）。
     */
    private LinearLayout tabButton(String label, int tab) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(dp(2), dp(4), dp(2), dp(2));
        int iconRes = tab == TAB_PROBE ? R.drawable.ic_probe
                : tab == TAB_FLOW ? R.drawable.ic_flow
                : tab == TAB_WORKFLOW ? R.drawable.ic_workflow
                : R.drawable.ic_settings;
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        item.addView(icon, new LinearLayout.LayoutParams(dp(23), dp(23)));
        TextView text = text(OverlayLogic.tabLabel(label), 11,
                R.color.ui_tertiary, WEIGHT_MEDIUM);
        text.setSingleLine(true);
        text.setMaxLines(1);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        textParams.topMargin = dp(3);
        item.addView(text, textParams);
        item.setContentDescription(label);
        item.setOnClickListener(v -> showTab(tab));
        return item;
    }

    private void styleTab(LinearLayout item, boolean selected) {
        if (item == null) {
            return;
        }
        int color = selected ? palette.accent : palette.tertiary;
        ((ImageView) item.getChildAt(0)).setColorFilter(color);
        ((TextView) item.getChildAt(1)).setTextColor(color);
    }

    private LinearLayout buildUndoBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(8), dp(8), dp(8));
        bar.setBackground(round(c(R.color.ui_text), 16));
        bar.setElevation(dp(6));
        TextView label = text("", 14, R.color.ui_bg, WEIGHT_REGULAR);
        bar.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button undo = makeButton();
        undo.setText("撤销");
        stylePill(undo, true);
        undo.setOnClickListener(v -> {
            if (undoAction != null) {
                undoAction.run();
                undoAction = null;
            }
            hideUndoBar();
        });
        bar.addView(undo);
        bar.setVisibility(View.GONE);
        return bar;
    }

    private void showTab(int tab) {
        currentTab = tab;
        showingFlows = tab == TAB_FLOW;
        if (tab == TAB_FLOW) {
            rebuildFlowView();
        } else if (tab == TAB_WORKFLOW) {
            rebuildWorkflowView();
        } else if (tab == TAB_SETTINGS) {
            settingsSubpage = 0;
            rebuildSettingsView();
        } else {
            contentFrame.removeAllViews();
            contentFrame.addView(probeView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            updateServiceStatus();
            render(UiSnapshot.state());
        }
        styleTabs();
    }

    private void styleTabs() {
        if (probeTabButton == null) {
            return;
        }
        styleTab(probeTabButton, currentTab == TAB_PROBE);
        styleTab(flowTabButton, currentTab == TAB_FLOW);
        styleTab(workflowTabButton, currentTab == TAB_WORKFLOW);
        styleTab(settingsTabButton, currentTab == TAB_SETTINGS);
        updateA11yBanner(false);
    }

    private View buildProbeContent() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(c(R.color.ui_bg));
        root.setPadding(dp(16), dp(12), dp(16), dp(10));

        TextView title = text(getString(R.string.screen_title), 28, R.color.ui_text, WEIGHT_BOLD);
        title.setLetterSpacing(-0.02f);
        root.addView(title);

        TextView subtitle = text(
                getString(R.string.screen_subtitle), 13, R.color.ui_secondary, WEIGHT_REGULAR);
        subtitle.setLineSpacing(0, 1.15f);
        root.addView(withTop(subtitle, 4));

        // 紧凑一行状态条（v2.3.0 替代三张大卡）：绿勾=就绪，点未就绪直接开通
        statusCards = new LinearLayout(this);
        statusCards.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(withTop(statusCards, 14));

        Button showOverlay = makeButton();
        showOverlay.setText("显示悬浮窗，开始探查");
        stylePill(showOverlay, true);
        showOverlay.setOnClickListener(v -> showOverlayBall());
        LinearLayout.LayoutParams ctaParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        ctaParams.topMargin = dp(12);
        root.addView(showOverlay, ctaParams);

        frozenBanner = card();
        frozenText = text("", 13, R.color.ui_text, WEIGHT_MEDIUM);
        frozenBanner.addView(frozenText);
        LinearLayout frozenActions = row();
        Button clearFrozen = makeButton();
        clearFrozen.setText("清除冻结");
        stylePill(clearFrozen, false);
        clearFrozen.setOnClickListener(v -> {
            UiSnapshot.clearProbe();
            OpLog.info(this, "清除冻结探查，恢复实时探查");
            toast("已清除冻结探查，恢复实时探查");
            render(UiSnapshot.state());
        });
        frozenActions.addView(clearFrozen);
        frozenBanner.addView(withTop(frozenActions, 8));
        frozenBanner.setVisibility(View.GONE);
        root.addView(withTop(frozenBanner, 12));

        LinearLayout infoCard = card();
        LinearLayout statusRow = row();
        statusDot = new View(this);
        statusDot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        statusDot.setBackground(circle(c(R.color.ui_tertiary)));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(8), dp(8));
        dotParams.setMarginEnd(dp(9));
        statusRow.addView(statusDot, dotParams);

        statusView = text("", 15, R.color.ui_text, WEIGHT_MEDIUM);
        statusRow.addView(statusView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        settingsButton = makeButton();
        settingsButton.setText(R.string.open_accessibility);
        settingsButton.setOnClickListener(v -> ensureAccessibility(() ->
                toast("无障碍已开启")));
        stylePill(settingsButton, true);
        statusRow.addView(settingsButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
        infoCard.addView(statusRow);

        View divider = new View(this);
        divider.setBackgroundColor(c(R.color.ui_separator));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dividerParams.topMargin = dp(12);
        dividerParams.bottomMargin = dp(12);
        infoCard.addView(divider, dividerParams);

        LinearLayout packageRow = row();
        LinearLayout packageColumn = new LinearLayout(this);
        packageColumn.setOrientation(LinearLayout.VERTICAL);
        packageColumn.addView(text(
                getString(R.string.package_label), 13, R.color.ui_secondary, WEIGHT_REGULAR));

        packageView = text("", 14, R.color.ui_text, WEIGHT_REGULAR);
        packageView.setTypeface(Typeface.MONOSPACE);
        packageView.setTextIsSelectable(true);
        packageView.setMaxLines(2);
        packageView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams packageParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        packageParams.topMargin = dp(3);
        packageColumn.addView(packageView, packageParams);
        packageRow.addView(packageColumn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        packageCopyButton = makeButton();
        packageCopyButton.setText(R.string.copy);
        packageCopyButton.setOnClickListener(v -> copy(
                getString(R.string.clipboard_package),
                UiSnapshot.state().packageName
        ));
        stylePill(packageCopyButton, false);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        copyParams.setMarginStart(dp(12));
        packageRow.addView(packageCopyButton, copyParams);
        infoCard.addView(packageRow);
        root.addView(withTop(infoCard, 14));

        LinearLayout namesHeader = row();
        namesHeader.addView(text(
                getString(R.string.names_title), 15, R.color.ui_text, WEIGHT_BOLD));
        countView = text("", 13, R.color.ui_secondary, WEIGHT_REGULAR);
        namesHeader.addView(withStart(countView, 8));
        namesHeader.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        copyAllButton = makeButton();
        copyAllButton.setText(R.string.copy_all);
        copyAllButton.setOnClickListener(v -> copyAll());
        stylePill(copyAllButton, true);
        namesHeader.addView(copyAllButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
        root.addView(withTop(namesHeader, 14));

        FrameLayout listFrame = new FrameLayout(this);
        ListView listView = new ListView(this);
        listView.setBackground(cardBackground());
        listView.setClipToOutline(true);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setPadding(0, dp(2), 0, dp(2));
        listView.setClipToPadding(false);
        listView.setSelector(R.drawable.row_selector);
        listView.setCacheColorHint(Color.TRANSPARENT);
        listView.setVerticalScrollBarEnabled(false);
        adapter = new NodeAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < rows.size()) {
                copy(getString(R.string.clipboard_name), rows.get(position).format());
            }
        });

        emptyView = text(
                getString(R.string.empty_names), 14, R.color.ui_secondary, WEIGHT_REGULAR);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setLineSpacing(0, 1.15f);
        emptyView.setPadding(dp(24), dp(24), dp(24), dp(24));
        emptyView.setBackground(cardBackground());
        listView.setEmptyView(emptyView);
        listFrame.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        listFrame.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        listParams.topMargin = dp(8);
        root.addView(listFrame, listParams);

        TextView footer = text(
                getString(R.string.footer), 12, R.color.ui_tertiary, WEIGHT_REGULAR);
        footer.setGravity(Gravity.CENTER);
        footer.setLineSpacing(0, 1.1f);
        root.addView(withTop(footer, 8));
        return root;
    }

    /** 资源色映射到当前主题调色板（浅色 A 版 / 深色 C 版 + 主题色）。 */
    private int c(int colorRes) {
        return palette == null ? getColor(colorRes) : palette.color(colorRes);
    }

    private void updateServiceStatus() {
        boolean enabled = isServiceEnabled();
        statusView.setText(enabled ? R.string.service_on : R.string.service_off);
        statusDot.setBackground(circle(enabled ? palette.green : palette.tertiary));
        settingsButton.setText(enabled ? R.string.manage_accessibility : R.string.open_accessibility);
        stylePill(settingsButton, !enabled);
    }

    private boolean isServiceEnabled() {
        AccessibilityManager manager =
                (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        List<AccessibilityServiceInfo> services =
                manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        for (AccessibilityServiceInfo service : services) {
            ResolveInfo info = service.getResolveInfo();
            if (info != null && info.serviceInfo != null
                    && getPackageName().equals(info.serviceInfo.packageName)
                    && UiProbeService.class.getName().equals(info.serviceInfo.name)) {
                return true;
            }
        }
        return false;
    }

    private void render(UiSnapshot.State state) {
        currentState = state;
        boolean hasPackage = !state.packageName.isEmpty();
        packageView.setText(hasPackage ? state.packageName : getString(R.string.package_empty));
        packageView.setTextColor(hasPackage ? palette.text : palette.secondary);
        packageCopyButton.setEnabled(hasPackage);
        packageCopyButton.setAlpha(hasPackage ? 1f : 0.35f);

        rows.clear();
        rows.addAll(state.nodes);
        adapter.notifyDataSetChanged();
        countView.setText(getString(R.string.names_count, state.nodes.size()));
        copyAllButton.setEnabled(!state.nodes.isEmpty());
        copyAllButton.setAlpha(state.nodes.isEmpty() ? 0.35f : 1f);
        emptyView.setText(hasPackage ? getString(R.string.empty_page)
                : "还没有探查数据\n点上方「显示悬浮窗」，进目标应用页面后"
                + "点悬浮球展开，选「冻结探查」锁定这一页");
        FreezeState freeze = UiSnapshot.freezeState();
        if (frozenBanner != null) {
            frozenBanner.setVisibility(freeze.isFrozen() ? View.VISIBLE : View.GONE);
            if (freeze.isFrozen()) {
                frozenText.setText("已冻结探查 · " + freeze.frozenPackage() + " · "
                        + new SimpleDateFormat("HH:mm:ss", Locale.CHINA)
                        .format(new Date(freeze.frozenAt()))
                        + "\n只显示这一页详情，页面变化不会刷新");
            }
        }
        rebuildStatusCards();
    }

    /** 紧凑一行状态条（v2.3.0）：无障碍 / 悬浮窗 / 后台运行，点未就绪直接开通。 */
    private void rebuildStatusCards() {
        if (statusCards == null) {
            return;
        }
        statusCards.removeAllViews();
        statusCards.setBackground(cardBackground());
        statusCards.setPadding(dp(6), dp(4), dp(6), dp(4));
        boolean accessibility = isServiceEnabled();
        boolean overlay = OverlayController.canDrawOverlays(this);
        boolean battery = isIgnoringBatteryOptimizations();
        statusCards.addView(statusCard("无障碍", accessibility,
                () -> ensureAccessibility(() -> toast("无障碍已开启"))),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusCards.addView(statusDivider());
        statusCards.addView(statusCard("悬浮窗", overlay,
                () -> ensureOverlay(() -> toast("悬浮窗已允许"))),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusCards.addView(statusDivider());
        statusCards.addView(statusCard("后台运行", battery, () -> {
            if (battery) {
                toast("已允许后台运行，定时与录制更可靠");
            } else {
                pendingPermission = "battery";
                toastLong("请允许忽略电池优化，小米还需在应用设置里开自启动");
                openBatterySettings();
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    private View statusDivider() {
        View divider = new View(this);
        divider.setBackgroundColor(palette.separator);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(1), dp(40));
        params.gravity = Gravity.CENTER_VERTICAL;
        divider.setLayoutParams(params);
        return divider;
    }

    private View statusCard(String label, boolean ready, Runnable onClick) {
        LinearLayout segment = new LinearLayout(this);
        segment.setOrientation(LinearLayout.VERTICAL);
        segment.setGravity(Gravity.CENTER);
        segment.setPadding(dp(2), dp(8), dp(2), dp(8));
        ImageView icon = new ImageView(this);
        icon.setImageResource(ready ? R.drawable.ic_check : R.drawable.ic_clock);
        icon.setColorFilter(ready ? palette.green : palette.tertiary);
        segment.addView(icon, new LinearLayout.LayoutParams(dp(19), dp(19)));
        TextView name = text(label, 13, R.color.ui_text, WEIGHT_MEDIUM);
        name.setSingleLine(true);
        name.setGravity(Gravity.CENTER);
        segment.addView(withTop(name, 3));
        TextView state = text(ready ? "已就绪" : "点此开通", 11,
                ready ? R.color.ui_green : R.color.ui_accent_text, WEIGHT_REGULAR);
        state.setSingleLine(true);
        state.setGravity(Gravity.CENTER);
        segment.addView(withTop(state, 1));
        segment.setContentDescription(label + (ready ? "已就绪" : "未开通，点此开通"));
        segment.setOnClickListener(v -> onClick.run());
        return segment;
    }

    private boolean isIgnoringBatteryOptimizations() {
        android.os.PowerManager manager =
                (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        return manager != null && manager.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void openBatterySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (RuntimeException e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (RuntimeException ignored) {
                toastLong("请到系统设置里允许本应用后台运行");
            }
        }
    }

    private void showOverlayBall() {
        ensureAccessibility(() -> ensureOverlay(() -> {
            if (UiProbeService.showOverlay()) {
                toast("悬浮窗已显示，切到目标应用点悬浮球冻结探查");
                moveTaskToBack(true);
            } else {
                toastLong("悬浮窗显示失败，请确认无障碍与悬浮窗都已开启");
            }
        }));
    }

    private void copyAll() {
        if (currentState == null || currentState.nodes.isEmpty()) {
            return;
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < currentState.nodes.size(); i++) {
            if (i > 0) {
                builder.append("\n\n");
            }
            builder.append(currentState.nodes.get(i).format());
        }
        copy(getString(R.string.clipboard_name), builder.toString());
    }

    private void copy(String label, String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
    }

    private boolean showCrop(UiSnapshot.State state, UiNode node) {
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

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(cardBackground());
        return card;
    }

    /** 卡片底：A 版白卡无边框感 / C 版深卡 + 发丝线（效果图）。 */
    private GradientDrawable cardBackground() {
        GradientDrawable drawable = round(palette.card, palette.cardRadius);
        drawable.setStroke(dp(1), palette.separator);
        return drawable;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private Button makeButton() {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(MEDIUM_TYPEFACE);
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
    private void stylePill(Button button, boolean primary) {
        int background = primary ? palette.accent : palette.tonal;
        int ink = primary ? 0xFFFFFFFF : palette.accent;
        int ripple = primary ? 0x33FFFFFF
                : (palette.accent & 0x00FFFFFF) | 0x26000000;
        button.setTextColor(ink);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(ripple), round(background, palette.btnRadius), null));
    }

    /** 分段控件选中态：卡片底 + 主文字（效果图 seg），未选中透明次级字。 */
    private void styleSegment(Button button, boolean selected) {
        button.setTextColor(selected ? palette.text : palette.secondary);
        button.setBackground(selected
                ? new RippleDrawable(ColorStateList.valueOf(
                        (palette.accent & 0x00FFFFFF) | 0x1A000000),
                        round(palette.card, 9), null)
                : null);
    }

    /** 筛选 chip：选中主文字底，未选中 fill 底（效果图日志筛选）。 */
    private void styleChip(Button button, boolean selected) {
        button.setTextColor(selected ? palette.bg : palette.secondary);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf((palette.accent & 0x00FFFFFF) | 0x26000000),
                round(selected ? palette.text : palette.fill, 999), null));
    }

    /** 虚线描边按钮（添加步骤，效果图 add-step）。 */
    private void styleDashed(Button button) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(0x00000000);
        drawable.setCornerRadius(dp(palette.cardRadius));
        drawable.setStroke(dp(1), palette.separator, dp(4), dp(3));
        button.setTextColor(palette.accent);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf((palette.accent & 0x00FFFFFF) | 0x1A000000),
                drawable, null));
    }

    private TextView text(CharSequence value, float size, int color, int weight) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(c(color));
        Typeface typeface = weight == WEIGHT_BOLD ? Typeface.DEFAULT_BOLD
                : weight == WEIGHT_MEDIUM ? MEDIUM_TYPEFACE : Typeface.DEFAULT;
        text.setTypeface(typeface);
        return text;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    private <T extends View> T withTop(T view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(top);
        view.setLayoutParams(params);
        return view;
    }

    private <T extends View> T withStart(T view, int start) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(dp(start));
        view.setLayoutParams(params);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }


    // ---------- 通用反馈与情境化权限引导（反馈 1/9） ----------

    private void toast(String message) {
        Feedback.toast(this, message);
    }

    private void toastLong(String message) {
        Feedback.toastLong(this, message);
    }

    /** 只在点到需要无障碍的功能时才引导；回来自动检测并提示成功。 */
    private void ensureAccessibility(Runnable onReady) {
        if (isServiceEnabled() && UiProbeService.isRunning()) {
            onReady.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("需要开启无障碍")
                .setMessage("无障碍负责读取控件、记录动作和回放执行。开启后回来会自动检测。")
                .setNegativeButton("先不用", (d, w) -> toast("未开启无障碍，探查与录制暂不可用"))
                .setPositiveButton("去开启", (d, w) -> {
                    pendingPermission = "accessibility";
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                })
                .show();
    }

    private void ensureOverlay(Runnable onReady) {
        if (OverlayController.canDrawOverlays(this)) {
            onReady.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("需要允许悬浮窗")
                .setMessage("悬浮球是探查冻结与录制控制入口。允许后回来会自动检测。")
                .setNegativeButton("先不用", (d, w) -> toast("未允许悬浮窗，无法冻结探查与录制"))
                .setPositiveButton("去允许", (d, w) -> {
                    pendingPermission = "overlay";
                    openOverlaySettings();
                })
                .show();
    }

    /** 从系统设置回来自动检测刚才申请的权限，成功/未成都有提示。 */
    private void checkPendingPermission() {
        if (pendingPermission == null) {
            return;
        }
        String pending = pendingPermission;
        pendingPermission = null;
        switch (pending) {
            case "accessibility":
                toast(isServiceEnabled() ? "无障碍已开启，可以探查和录制了"
                        : "无障碍还没开启，探查与录制暂不可用");
                break;
            case "overlay":
                if (OverlayController.canDrawOverlays(this)) {
                    UiProbeService.showOverlay();
                    toast("悬浮窗已允许，悬浮球已显示");
                } else {
                    toast("悬浮窗还没允许，无法冻结探查与录制");
                }
                break;
            case "battery":
                toast(isIgnoringBatteryOptimizations()
                        ? "已允许后台运行，定时与录制更可靠"
                        : "后台运行还没放行，定时任务可能被系统延迟");
                break;
            case "exact_alarm":
                toast(ScheduleManager.canExact(this)
                        ? "精确闹钟已允许，定时将准时执行"
                        : "未允许精确闹钟，定时可能延迟几分钟");
                break;
            default:
                break;
        }
        updateServiceStatus();
    }

    /** Apple 风格操作表：图标+文字行，危险项红色。 */
    private void showActionSheet(String title, String[] labels, int[] icons,
                                 int dangerIndex, java.util.function.IntConsumer onPick) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(8), dp(4), dp(8), dp(8));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(content)
                .setNegativeButton("取消", null)
                .create();
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            LinearLayout item = row();
            item.setPadding(dp(12), dp(12), dp(12), dp(12));
            item.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(c(R.color.ui_ripple_secondary)),
                    round(palette.fill, palette.btnRadius), null));
            ImageView icon = new ImageView(this);
            icon.setImageResource(icons[i]);
            icon.setColorFilter(index == dangerIndex ? palette.red
                    : c(R.color.ui_accent_text));
            item.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));
            TextView label = text(labels[i], 15,
                    index == dangerIndex ? R.color.ui_text : R.color.ui_text, WEIGHT_MEDIUM);
            if (index == dangerIndex) {
                label.setTextColor(palette.red);
            }
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            labelParams.setMarginStart(dp(12));
            item.addView(label, labelParams);
            item.setContentDescription(labels[i]);
            item.setOnClickListener(v -> {
                dialog.dismiss();
                onPick.accept(index);
            });
            content.addView(withTop(item, i == 0 ? 0 : 6));
        }
        dialog.show();
    }

    /** 可见的「…」菜单按钮（反馈 7：不能只靠长按）。 */
    private ImageView moreButton(String description, View.OnClickListener listener) {
        ImageView button = new ImageView(this);
        button.setImageResource(R.drawable.ic_more);
        button.setColorFilter(c(R.color.ui_secondary));
        button.setContentDescription(description);
        button.setPadding(dp(10), dp(10), dp(10), dp(10));
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(c(R.color.ui_ripple_secondary)),
                circle(0x00000000), null));
        button.setOnClickListener(listener);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
        return button;
    }

    // ---------- 录制结束命名保存（反馈 6） ----------

    private void maybeShowSaveRecordingDialog() {
        Flow pending = RecordingSession.pendingFlow();
        if (pending == null || saveDialogShowing || isFinishing()) {
            return;
        }
        saveDialogShowing = true;
        String defaultName = "流程-" + new SimpleDateFormat("MMdd-HHmm", Locale.CHINA)
                .format(new Date());
        EditText input = editText(defaultName);
        input.setSelectAllOnFocus(true);
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(text("录了 " + pending.steps.size() + " 步，给这个流程起个名字",
                13, R.color.ui_secondary, WEIGHT_REGULAR));
        wrapper.addView(withTop(input, 8));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("保存流程")
                .setView(wrapper)
                .setCancelable(false)
                .setNegativeButton("放弃", (d, w) -> {
                    saveDialogShowing = false;
                    new AlertDialog.Builder(this)
                            .setTitle("放弃这次录制？")
                            .setMessage("「" + pending.steps.size() + " 步」将被丢弃，无法恢复。")
                            .setNegativeButton("取消", (d2, w2) -> maybeShowSaveRecordingDialog())
                            .setPositiveButton("放弃", (d2, w2) -> {
                                RecordingSession.clearPending(this);
                                toast("已放弃这次录制");
                                showTab(TAB_FLOW);
                            })
                            .show();
                })
                .setNeutralButton("继续录制", (d, w) -> {
                    saveDialogShowing = false;
                    Flow resume = RecordingSession.takePendingForResume();
                    toast("继续录制");
                    startRecordingFlow(resume);
                })
                .setPositiveButton("保存", (d, w) -> {
                    saveDialogShowing = false;
                    String name = input.getText().toString().trim();
                    pending.name = name.isEmpty() ? defaultName : name;
                    pending.touch();
                    flows.clear();
                    flows.addAll(FlowStore.loadFlows(this));
                    flows.add(0, pending);
                    saveFlows();
                    RecordingSession.clearPending(this);
                    openFlow = pending;
                    OpLog.info(this, "录制保存为流程「" + pending.name + "」");
                                toast("已保存流程「" + pending.name + "」");
                    showTab(TAB_FLOW);
                })
                .create();
        dialog.setOnDismissListener(d -> saveDialogShowing = false);
        dialog.show();
    }

    // ---------- 回放发起 ----------

    /** 回放前收集变量（含密码掩码），确认后切后台执行，悬浮窗显示进度。 */
    private void startReplay(String title, java.util.List<FlowStep> steps) {
        if (steps.isEmpty()) {
            toastLong("没有可回放的步骤（步骤可能都被禁用了）");
            return;
        }
        ensureAccessibility(() -> ensureOverlay(() -> {
            java.util.List<String> vars = ReplayLogic.neededVariables(steps);
            if (vars.isEmpty()) {
                launchReplay(title, steps, new HashMap<>());
                return;
            }
            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(dp(20), dp(8), dp(20), 0);
            content.addView(text("回放需要输入以下变量，只用于本次回放、不保存",
                    13, R.color.ui_secondary, WEIGHT_REGULAR));
            Map<String, EditText> inputs = new HashMap<>();
            for (String name : vars) {
                content.addView(withTop(text("${" + name + "}", 13,
                        R.color.ui_secondary, WEIGHT_REGULAR), 12));
                EditText input = editText("");
                if ("password".equals(name)) {
                    input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
                }
                inputs.put(name, input);
                content.addView(withTop(input, 4));
            }
            new AlertDialog.Builder(this)
                    .setTitle("回放「" + title + "」")
                    .setView(content)
                    .setNegativeButton("取消", (d, w) -> toast("已取消回放"))
                    .setPositiveButton("开始回放", (d, w) -> {
                        Map<String, String> values = new HashMap<>();
                        for (Map.Entry<String, EditText> entry : inputs.entrySet()) {
                            values.put(entry.getKey(), entry.getValue().getText().toString());
                        }
                        launchReplay(title, steps, values);
                    })
                    .show();
        }));
    }

    private void launchReplay(String title, java.util.List<FlowStep> steps,
                              Map<String, String> values) {
        if (UiProbeService.startReplay(title, steps, values)) {
            toast("开始回放「" + title + "」，悬浮窗可暂停/停止");
            moveTaskToBack(true);
        } else {
            toastLong("回放启动失败：请确认无障碍已开启且没有回放/录制进行中");
        }
    }

    private java.util.List<FlowStep> enabledSteps(Flow flow) {
        ArrayList<FlowStep> result = new ArrayList<>();
        for (FlowStep step : flow.steps) {
            if (step.enabled) {
                result.add(step);
            }
        }
        return result;
    }

    // ---------- 流程页签 ----------

    private void rebuildFlowView() {
        flows.clear();
        flows.addAll(FlowStore.loadFlows(this));
        if (openFlow != null) {
            Flow refreshed = null;
            for (Flow flow : flows) {
                if (flow.id.equals(openFlow.id)) {
                    refreshed = flow;
                    break;
                }
            }
            openFlow = refreshed;
        }
        flowView = openFlow == null ? buildFlowList() : buildFlowDetail(openFlow);
        contentFrame.removeAllViews();
        contentFrame.addView(flowView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void saveFlows() {
        FlowStore.saveFlows(this, flows);
    }

    private ScrollView scrollPage(LinearLayout content) {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(c(R.color.ui_bg));
        scroll.setFillViewport(true);
        content.setPadding(dp(16), dp(12), dp(16), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private View buildFlowList() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = row();
        TextView title = text("流程", 28, R.color.ui_text, WEIGHT_BOLD);
        title.setLetterSpacing(-0.02f);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button recordButton = makeButton();
        recordButton.setText(RecordingSession.isRecording() ? "录制中…" : "开始录制");
        stylePill(recordButton, true);
        recordButton.setOnClickListener(v -> startRecordingFlow(null));
        header.addView(recordButton);
        page.addView(header);

        TextView subtitle = text("悬浮窗录制全部动作，生成可编辑的流程步骤",
                14, R.color.ui_secondary, WEIGHT_REGULAR);
        page.addView(withTop(subtitle, 4));

        Flow draft = RecordingSession.isRecording() ? null : FlowStore.loadDraft(this);
        if (draft != null) {
            LinearLayout banner = card();
            banner.addView(text("未完成录制", 15, R.color.ui_text, WEIGHT_MEDIUM));
            banner.addView(withTop(text("上次录制中断，已自动保存 " + draft.steps.size()
                    + " 步草稿。", 13, R.color.ui_secondary, WEIGHT_REGULAR), 4));
            LinearLayout actions = row();
            Button resume = makeButton();
            resume.setText("继续录制");
            stylePill(resume, true);
            resume.setOnClickListener(v -> startRecordingFlow(draft));
            actions.addView(resume);
            Button discard = makeButton();
            discard.setText("丢弃");
            stylePill(discard, false);
            discard.setOnClickListener(v -> {
                FlowStore.clearDraft(this);
                toast("已丢弃录制草稿");
                rebuildFlowView();
            });
            LinearLayout.LayoutParams discardParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            discardParams.setMarginStart(dp(10));
            actions.addView(discard, discardParams);
            banner.addView(withTop(actions, 10));
            page.addView(withTop(banner, 14));
        }

        if (!isServiceEnabled() || !OverlayController.canDrawOverlays(this)) {
            LinearLayout banner = card();
            banner.addView(text("录制需要两个权限", 15, R.color.ui_text, WEIGHT_MEDIUM));
            banner.addView(withTop(text("无障碍服务负责记录动作，悬浮窗负责录制控制。"
                    + "缺任一权限都无法录制。", 13, R.color.ui_secondary, WEIGHT_REGULAR), 4));
            LinearLayout actions = row();
            if (!isServiceEnabled()) {
                Button button = makeButton();
                button.setText("开启无障碍");
                stylePill(button, true);
                button.setOnClickListener(v ->
                        ensureAccessibility(() -> toast("无障碍已开启")));
                actions.addView(button);
            }
            if (!OverlayController.canDrawOverlays(this)) {
                Button button = makeButton();
                button.setText("开启悬浮窗");
                stylePill(button, true);
                button.setOnClickListener(v ->
                        ensureOverlay(() -> toast("悬浮窗已允许")));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                params.setMarginStart(dp(10));
                actions.addView(button, params);
            }
            banner.addView(withTop(actions, 10));
            page.addView(withTop(banner, 14));
        }

        if (flows.isEmpty()) {
            LinearLayout empty = card();
            TextView emptyText = text("还没有流程\n点「开始录制」，切到目标应用操作，"
                    + "悬浮球点停止后命名保存。", 14, R.color.ui_secondary, WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.2f);
            empty.addView(emptyText);
            page.addView(withTop(empty, 14));
        }

        for (Flow flow : flows) {
            LinearLayout item = card();
            LinearLayout titleRow = row();
            TextView flowTitle = text(flow.name, 16, R.color.ui_text, WEIGHT_BOLD);
            flowTitle.setSingleLine(true);
            flowTitle.setEllipsize(TextUtils.TruncateAt.END);
            titleRow.addView(flowTitle,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            titleRow.addView(moreButton("流程「" + flow.name + "」的更多操作",
                    v -> showFlowMenu(flow)));
            item.addView(titleRow);
            String meta = flow.steps.size() + " 步"
                    + (flow.targetPackage.isEmpty() ? "" : " · " + flow.targetPackage)
                    + " · " + formatTime(flow.updatedAt);
            TextView metaView = text(meta, 12, R.color.ui_secondary, WEIGHT_REGULAR);
            metaView.setTypeface(Typeface.MONOSPACE);
            metaView.setSingleLine(true);
            metaView.setEllipsize(TextUtils.TruncateAt.END);
            item.addView(withTop(metaView, 4));
            View flowDivider = new View(this);
            flowDivider.setBackgroundColor(palette.separator);
            LinearLayout.LayoutParams flowDividerParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            flowDividerParams.topMargin = dp(12);
            item.addView(flowDivider, flowDividerParams);
            LinearLayout flowActions = row();
            Button flowReplay = makeButton();
            flowReplay.setText("回放");
            stylePill(flowReplay, false);
            flowReplay.setOnClickListener(v -> startReplay(flow.name, enabledSteps(flow)));
            flowActions.addView(flowReplay, new LinearLayout.LayoutParams(0, dp(44), 1f));
            Button flowSchedule = makeButton();
            flowSchedule.setText("定时");
            stylePill(flowSchedule, false);
            flowSchedule.setTextColor(palette.text);
            flowSchedule.setBackground(new RippleDrawable(
                    ColorStateList.valueOf((palette.accent & 0x00FFFFFF) | 0x1A000000),
                    round(palette.card, palette.btnRadius), null));
            flowSchedule.setOnClickListener(v ->
                    showScheduleDialog(ScheduleTask.TARGET_FLOW, flow.id, flow.name));
            LinearLayout.LayoutParams flowScheduleParams =
                    new LinearLayout.LayoutParams(0, dp(44), 1f);
            flowScheduleParams.setMarginStart(dp(9));
            flowActions.addView(flowSchedule, flowScheduleParams);
            item.addView(withTop(flowActions, 12));
            item.setOnClickListener(v -> {
                openFlow = flow;
                history.clear();
                rebuildFlowView();
            });
            item.setOnLongClickListener(v -> {
                showFlowMenu(flow);
                return true;
            });
            page.addView(withTop(item, 12));
        }
        return scrollPage(page);
    }

    private void showFlowMenu(Flow flow) {
        String[] labels = {"回放", "设定时任务", "重命名", "复制", "导出 JSON", "删除"};
        int[] icons = {R.drawable.ic_play, R.drawable.ic_clock, R.drawable.ic_edit,
                R.drawable.ic_copy, R.drawable.ic_share, R.drawable.ic_clear};
        showActionSheet(flow.name, labels, icons, 5, which -> {
            switch (which) {
                case 0:
                    startReplay(flow.name, enabledSteps(flow));
                    break;
                case 1:
                    showScheduleDialog(ScheduleTask.TARGET_FLOW, flow.id, flow.name);
                    break;
                case 2:
                    promptText("重命名流程", flow.name, value -> {
                        if (!value.isEmpty()) {
                            flow.name = value;
                            flow.touch();
                            saveFlows();
                            toast("已重命名为「" + value + "」");
                            rebuildFlowView();
                        }
                    });
                    break;
                case 3: {
                    Flow copy = flow.copy();
                    copy.id = UUID.randomUUID().toString();
                    copy.name = flow.name + " 副本";
                    copy.createdAt = System.currentTimeMillis();
                    copy.touch();
                    flows.add(0, copy);
                    saveFlows();
                    toast("已复制为「" + copy.name + "」");
                    rebuildFlowView();
                    break;
                }
                case 4:
                    exportFlow(flow);
                    break;
                default:
                    deleteFlow(flow);
            }
        });
    }

    private void deleteFlow(Flow flow) {
        java.util.List<Workflow> referencing =
                Workflow.referencing(flow.id, FlowStore.loadWorkflows(this));
        if (!referencing.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (Workflow workflow : referencing) {
                if (names.length() > 0) {
                    names.append("、");
                }
                names.append("「").append(workflow.name).append("」");
            }
            new AlertDialog.Builder(this)
                    .setTitle("不能删除这个流程")
                    .setMessage("它被工作流 " + names + " 引用。先到工作流里移除引用，再删除。")
                    .setPositiveButton("知道了", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("删除流程？")
                .setMessage("「" + flow.name + "」将被删除，删除后 5 秒内可撤销。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> {
                    int index = flows.indexOf(flow);
                    flows.remove(flow);
                    if (openFlow == flow) {
                        openFlow = null;
                    }
                    saveFlows();
                    rebuildFlowView();
                    showUndoBar("已删除流程「" + flow.name + "」", () -> {
                        flows.add(Math.max(0, Math.min(index, flows.size())), flow);
                        saveFlows();
                        toast("已恢复流程「" + flow.name + "」");
                        rebuildFlowView();
                    });
                })
                .show();
    }

    private View buildFlowDetail(Flow flow) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = row();
        Button back = makeButton();
        back.setText("‹ 流程");
        stylePill(back, false);
        back.setOnClickListener(v -> {
            openFlow = null;
            rebuildFlowView();
        });
        header.addView(back);
        header.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        Button replay = makeButton();
        replay.setText("回放");
        stylePill(replay, true);
        replay.setOnClickListener(v -> startReplay(flow.name, enabledSteps(flow)));
        header.addView(replay);
        Button schedule = makeButton();
        schedule.setText("定时");
        stylePill(schedule, false);
        schedule.setOnClickListener(v ->
                showScheduleDialog(ScheduleTask.TARGET_FLOW, flow.id, flow.name));
        LinearLayout.LayoutParams scheduleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scheduleParams.setMarginStart(dp(8));
        header.addView(schedule, scheduleParams);
        Button export = makeButton();
        export.setText("导出");
        stylePill(export, false);
        export.setOnClickListener(v -> exportFlow(flow));
        LinearLayout.LayoutParams exportParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        exportParams.setMarginStart(dp(8));
        header.addView(export, exportParams);
        page.addView(header);

        TextView title = text(flow.name, 23, R.color.ui_text, WEIGHT_BOLD);
        title.setOnClickListener(v -> promptText("重命名流程", flow.name, value -> {
            flow.name = value;
            flow.touch();
            saveFlows();
            rebuildFlowView();
        }));
        page.addView(withTop(title, 10));
        page.addView(withTop(text(flow.steps.size() + " 步"
                        + (flow.targetPackage.isEmpty() ? "" : " · " + flow.targetPackage)
                        + " · 点步骤编辑定位，拖动手柄排序，点 … 更多操作",
                12, R.color.ui_secondary, WEIGHT_REGULAR), 4));

        LinearLayout stepsBox = new LinearLayout(this);
        stepsBox.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < flow.steps.size(); i++) {
            stepsBox.addView(buildStepCard(flow, i, stepsBox));
        }
        page.addView(withTop(stepsBox, 6));

        Button addStep = makeButton();
        addStep.setText("＋ 添加步骤");
        styleDashed(addStep);
        addStep.setOnClickListener(v -> showAddStepDialog(flow));
        LinearLayout.LayoutParams addStepParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        addStepParams.topMargin = dp(14);
        page.addView(addStep, addStepParams);

        return scrollPage(page);
    }

    private View buildStepCard(Flow flow, int index, LinearLayout stepsBox) {
        FlowStep step = flow.steps.get(index);
        LinearLayout card = card();
        card.setAlpha(step.enabled ? 1f : 0.45f);

        LinearLayout header = row();
        TextView number = text(String.valueOf(index + 1), 13, R.color.ui_accent_text,
                WEIGHT_BOLD);
        number.setGravity(Gravity.CENTER);
        number.setBackground(circle(palette.tonal));
        header.addView(number, new LinearLayout.LayoutParams(dp(34), dp(34)));
        TextView name = text(step.name, 15, R.color.ui_text, WEIGHT_MEDIUM);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameParams.setMarginStart(dp(10));
        header.addView(name, nameParams);
        header.addView(moreButton("步骤「" + step.name + "」的更多操作",
                v -> showStepMenu(flow, index)));
        ImageView handle = new ImageView(this);
        handle.setImageResource(R.drawable.ic_drag);
        handle.setColorFilter(palette.tertiary);
        handle.setPadding(dp(12), dp(12), dp(12), dp(12));
        handle.setContentDescription("拖动排序");
        header.addView(handle, new LinearLayout.LayoutParams(dp(44), dp(44)));
        card.addView(header);

        StringBuilder detail = new StringBuilder(FlowStep.actionLabel(step.action));
        if (!FlowStep.LOC_NONE.equals(step.locatorMode)) {
            detail.append(" · ").append(FlowStep.locatorModeLabel(step.locatorMode))
                    .append(' ').append(step.locatorValue);
        } else if (step.hasBounds()) {
            detail.append(" · 坐标 ").append(step.boundsText());
        }
        if (step.needsLocator) {
            detail.append(" · 需补定位");
        }
        if (!step.enabled) {
            detail.append(" · 已禁用");
        }
        TextView detailView = text(detail.toString(), 12, R.color.ui_secondary, WEIGHT_REGULAR);
        detailView.setSingleLine(true);
        detailView.setEllipsize(TextUtils.TruncateAt.END);
        detailView.setTypeface(Typeface.MONOSPACE);
        card.addView(withTop(detailView, 4));

        if (!step.inputText.isEmpty()) {
            TextView input = text("内容：" + step.inputText, 13, R.color.ui_secondary,
                    WEIGHT_REGULAR);
            input.setTypeface(Typeface.MONOSPACE);
            card.addView(withTop(input, 3));
        }
        if (!step.note.isEmpty()) {
            card.addView(withTop(text("备注：" + step.note, 13, R.color.ui_secondary,
                    WEIGHT_REGULAR), 3));
        }

        card.setOnClickListener(v -> showEditLocatorDialog(flow, step));
        card.setOnLongClickListener(v -> {
            showStepMenu(flow, index);
            return true;
        });
        attachDragHandle(handle, card, flow, index);
        return withTop(card, 10);
    }

    /** 长按拖动手柄排序：拖动时卡片跟随手指，松手提交并给撤销。 */
    private void attachDragHandle(View handle, View card, Flow flow, int index) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float startY;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = event.getRawY();
                        dragging = false;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dy = event.getRawY() - startY;
                        if (!dragging && Math.abs(dy) > dp(8)) {
                            dragging = true;
                            card.setElevation(dp(8));
                        }
                        if (dragging) {
                            card.setTranslationY(dy);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        float dy = event.getRawY() - startY;
                        card.setTranslationY(0);
                        card.setElevation(0);
                        if (dragging) {
                            int cardHeight = Math.max(1, card.getHeight() + dp(10));
                            int target = index + Math.round(dy / cardHeight);
                            target = Math.max(0, Math.min(flow.steps.size() - 1, target));
                            if (target != index) {
                                history.push(flow.steps);
                                flow.moveStep(index, target);
                                saveFlows();
                                rebuildFlowView();
                                showUndoBar("已调整步骤顺序", () -> { if (history.undoInto(flow)) { saveFlows(); } toast("已撤销排序"); rebuildFlowView(); });
                            }
                        }
                        return true;
                    }
                    default:
                        return false;
                }
            }
        });
    }

    private void showUndoBar(String message, Runnable action) {
        if (undoBar == null) {
            return;
        }
        undoAction = action;
        ((TextView) undoBar.getChildAt(0)).setText(message);
        undoBar.setVisibility(View.VISIBLE);
        if (undoTimeout != null) {
            uiHandler.removeCallbacks(undoTimeout);
        }
        undoTimeout = this::hideUndoBar;
        uiHandler.postDelayed(undoTimeout, 5000);
    }

    private void hideUndoBar() {
        if (undoBar != null) {
            undoBar.setVisibility(View.GONE);
        }
    }

    private void showStepMenu(Flow flow, int index) {
        FlowStep step = flow.steps.get(index);
        ArrayList<String> labels = new ArrayList<>();
        labels.add("编辑定位");
        labels.add("改名");
        labels.add("备注");
        labels.add(step.enabled ? "禁用" : "启用");
        if (FlowStep.ACTION_INPUT.equals(step.action)
                && !FlowStep.isVariable(step.inputText)) {
            labels.add("转为变量");
        }
        labels.add("上移");
        labels.add("下移");
        labels.add("删除");
        new AlertDialog.Builder(this)
                .setTitle(step.name)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    String label = labels.get(which);
                    switch (label) {
                        case "编辑定位":
                            showEditLocatorDialog(flow, step);
                            break;
                        case "改名":
                            promptText("步骤名称", step.name, value -> {
                                if (!value.isEmpty()) {
                                    step.name = value;
                                    flow.touch();
                                    saveFlows();
                                    toast("已改名为「" + value + "」");
                                    rebuildFlowView();
                                }
                            });
                            break;
                        case "备注":
                            promptText("备注", step.note, value -> {
                                step.note = value;
                                flow.touch();
                                saveFlows();
                                toast(value.isEmpty() ? "已清除备注" : "已保存备注");
                                rebuildFlowView();
                            });
                            break;
                        case "禁用":
                        case "启用":
                            step.enabled = !step.enabled;
                            flow.touch();
                            saveFlows();
                            toast(step.enabled ? "已启用该步" : "已禁用该步，回放时跳过");
                            rebuildFlowView();
                            break;
                        case "转为变量":
                            promptText("变量名", "input", value -> {
                                step.inputText = FlowStep.toVariable(value);
                                flow.touch();
                                saveFlows();
                                toast("已转为变量 " + step.inputText + "，回放时输入");
                                rebuildFlowView();
                            });
                            break;
                        case "上移":
                        case "下移": {
                            int target = "上移".equals(label) ? index - 1 : index + 1;
                            if (target >= 0 && target < flow.steps.size()) {
                                history.push(flow.steps);
                                flow.moveStep(index, target);
                                saveFlows();
                                rebuildFlowView();
                                showUndoBar("已调整步骤顺序", () -> { if (history.undoInto(flow)) { saveFlows(); } toast("已撤销排序"); rebuildFlowView(); });
                            }
                            break;
                        }
                        default:
                            history.push(flow.steps);
                            flow.removeStep(index);
                            saveFlows();
                            rebuildFlowView();
                            showUndoBar("已删除步骤", () -> { if (history.undoInto(flow)) { saveFlows(); } toast("已恢复步骤"); rebuildFlowView(); });
                    }
                })
                .show();
    }

    /** 编辑组件定位弹窗：五种定位方式、组件名称、定位内容、默认值提示。 */
    private void showEditLocatorDialog(Flow flow, FlowStep step) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), 0);

        content.addView(text("组件名称", 13, R.color.ui_secondary, WEIGHT_REGULAR));
        EditText nameInput = editText(step.name);
        content.addView(withTop(nameInput, 4));

        content.addView(withTop(text("定位方式", 13, R.color.ui_secondary, WEIGHT_REGULAR), 14));
        String[] modes = {FlowStep.LOC_TEXT, FlowStep.LOC_TEXT_STARTS,
                FlowStep.LOC_TEXT_CONTAINS, FlowStep.LOC_DESCRIPTION, FlowStep.LOC_RESOURCE_ID};
        String[] selectedMode = {step.locatorMode};
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        ArrayList<Button> chipButtons = new ArrayList<>();
        for (String mode : modes) {
            Button chip = makeButton();
            chip.setText(FlowStep.locatorModeLabel(mode));
            chip.setTextSize(13);
            chip.setMinWidth(dp(48));
            chip.setMinimumWidth(dp(48));
            chip.setPadding(dp(10), 0, dp(10), 0);
            chip.setOnClickListener(v -> {
                selectedMode[0] = mode;
                for (int i = 0; i < chipButtons.size(); i++) {
                    stylePill(chipButtons.get(i), modes[i].equals(selectedMode[0]));
                }
            });
            stylePill(chip, mode.equals(selectedMode[0]));
            chipButtons.add(chip);
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (chips.getChildCount() > 0) {
                chipParams.setMarginStart(dp(6));
            }
            chips.addView(chip, chipParams);
        }
        HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
        chipsScroll.addView(chips);
        content.addView(withTop(chipsScroll, 6));

        content.addView(withTop(text("定位内容", 13, R.color.ui_secondary, WEIGHT_REGULAR), 14));
        EditText valueInput = editText(step.locatorValue);
        content.addView(withTop(valueInput, 4));

        if (!FlowStep.LOC_NONE.equals(step.defaultLocatorMode)) {
            content.addView(withTop(text("默认：" + FlowStep.locatorModeLabel(step.defaultLocatorMode)
                            + " · " + step.defaultLocatorValue,
                    12, R.color.ui_tertiary, WEIGHT_REGULAR), 8));
        }
        if (step.needsLocator) {
            content.addView(withTop(text("这一步录制时未识别到组件，请补定位方式与内容。",
                    12, R.color.ui_secondary, WEIGHT_REGULAR), 8));
        }

        new AlertDialog.Builder(this)
                .setTitle("编辑组件")
                .setView(content)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    if (!name.isEmpty()) {
                        step.name = name;
                    }
                    step.locatorMode = selectedMode[0];
                    step.locatorValue = valueInput.getText().toString().trim();
                    step.needsLocator = step.locatorValue.isEmpty();
                    flow.touch();
                    saveFlows();
                    toast(step.needsLocator ? "定位内容为空，这一步仍需补定位"
                            : "已保存定位：" + FlowStep.locatorModeLabel(step.locatorMode)
                            + " · " + step.locatorValue);
                    rebuildFlowView();
                })
                .show();
    }

    private void showAddStepDialog(Flow flow) {
        String[] labels = {"启动应用", "等待", "滑动", "返回", "输入", "断言", "截图"};
        String[] actions = {FlowStep.ACTION_LAUNCH, FlowStep.ACTION_WAIT, FlowStep.ACTION_SWIPE,
                FlowStep.ACTION_BACK, FlowStep.ACTION_INPUT, FlowStep.ACTION_ASSERT,
                FlowStep.ACTION_SCREENSHOT};
        new AlertDialog.Builder(this)
                .setTitle("添加步骤")
                .setItems(labels, (dialog, which) -> {
                    FlowStep step = new FlowStep();
                    step.id = UUID.randomUUID().toString();
                    step.action = actions[which];
                    step.name = labels[which];
                    step.createdAt = System.currentTimeMillis();
                    switch (step.action) {
                        case FlowStep.ACTION_WAIT:
                            step.inputText = "1000";
                            break;
                        case FlowStep.ACTION_SWIPE:
                            step.inputText = "向上滑动约 600px";
                            break;
                        case FlowStep.ACTION_LAUNCH:
                            step.inputText = flow.targetPackage;
                            break;
                        default:
                            break;
                    }
                    history.push(flow.steps);
                    flow.steps.add(step);
                    flow.touch();
                    saveFlows();
                    rebuildFlowView();
                    showUndoBar("已添加步骤", () -> { if (history.undoInto(flow)) { saveFlows(); } toast("已撤销添加"); rebuildFlowView(); });
                })
                .show();
    }

    private void exportFlow(Flow flow) {
        String json = FlowJson.flowToJson(flow);
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("application/json");
        share.putExtra(Intent.EXTRA_SUBJECT, flow.name + ".json");
        share.putExtra(Intent.EXTRA_TEXT, json);
        try {
            startActivity(Intent.createChooser(share, "导出流程 JSON"));
            OpLog.info(this, "导出流程「" + flow.name + "」");
            toast("已打开导出，选择要分享到的应用");
        } catch (RuntimeException e) {
            copy("流程 JSON", json);
            toast("没有可分享的应用，JSON 已复制到剪贴板");
        }
    }

    private void startRecordingFlow(Flow resumeDraft) {
        ensureAccessibility(() -> ensureOverlay(() -> {
            if (UiProbeService.startRecording(this, resumeDraft)) {
                toast("录制中：切到目标应用操作，悬浮球点停止结束");
                moveTaskToBack(true);
            } else {
                toastLong("录制启动失败，请确认无障碍服务正在运行");
            }
        }));
    }

    private void openOverlaySettings() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()));
        try {
            startActivity(intent);
        } catch (RuntimeException e) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        }
    }

    // ---------- 工作流页签（引用组合）与定时任务 ----------

    private void rebuildWorkflowView() {
        workflows.clear();
        workflows.addAll(FlowStore.loadWorkflows(this));
        flows.clear();
        flows.addAll(FlowStore.loadFlows(this));
        if (openWorkflow != null) {
            Workflow refreshed = null;
            for (Workflow workflow : workflows) {
                if (workflow.id.equals(openWorkflow.id)) {
                    refreshed = workflow;
                    break;
                }
            }
            openWorkflow = refreshed;
        }
        View page = openWorkflow != null ? buildWorkflowDetail(openWorkflow)
                : workflowSegment == 1 ? buildScheduleList() : buildWorkflowList();
        contentFrame.removeAllViews();
        contentFrame.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void saveWorkflows() {
        FlowStore.saveWorkflows(this, workflows);
    }

    private LinearLayout segmentBar() {
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(round(c(R.color.ui_fill), 12));
        tabs.setPadding(dp(3), dp(3), dp(3), dp(3));
        Button workflowTab = makeButton();
        workflowTab.setText("工作流");
        styleSegment(workflowTab, workflowSegment == 0);
        workflowTab.setOnClickListener(v -> {
            workflowSegment = 0;
            openWorkflow = null;
            rebuildWorkflowView();
        });
        Button scheduleTab = makeButton();
        scheduleTab.setText("定时任务");
        styleSegment(scheduleTab, workflowSegment == 1);
        scheduleTab.setOnClickListener(v -> {
            workflowSegment = 1;
            openWorkflow = null;
            rebuildWorkflowView();
        });
        tabs.addView(workflowTab, new LinearLayout.LayoutParams(0, dp(36), 1f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(34), 1f);
        params.setMarginStart(dp(6));
        tabs.addView(scheduleTab, params);
        return tabs;
    }

    private View buildWorkflowList() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header = row();
        TextView title = text("工作流", 28, R.color.ui_text, WEIGHT_BOLD);
        title.setLetterSpacing(-0.02f);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button create = makeButton();
        create.setText("新建工作流");
        stylePill(create, true);
        create.setOnClickListener(v -> promptText("工作流名称", "工作流", value -> {
            if (value.isEmpty()) {
                toast("名称不能为空");
                return;
            }
            Workflow workflow = new Workflow();
            workflow.id = UUID.randomUUID().toString();
            workflow.name = value;
            workflow.createdAt = System.currentTimeMillis();
            workflow.updatedAt = workflow.createdAt;
            workflows.add(0, workflow);
            saveWorkflows();
            openWorkflow = workflow;
            toast("已创建工作流「" + value + "」，添加要引用的流程吧");
            rebuildWorkflowView();
        }));
        header.addView(create);
        page.addView(header);
        page.addView(withTop(text("把多个流程按顺序引用组合成一个大工作流，"
                + "改源流程会自动同步", 13, R.color.ui_secondary, WEIGHT_REGULAR), 4));
        page.addView(withTop(segmentBar(), 14));

        if (workflows.isEmpty()) {
            LinearLayout empty = card();
            TextView emptyText = text("还没有工作流\n点「新建工作流」，再把同步、海投等流程"
                    + "按顺序加进来，就能一键回放或定时执行。",
                    14, R.color.ui_secondary, WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.2f);
            empty.addView(emptyText);
            page.addView(withTop(empty, 14));
        }
        for (Workflow workflow : workflows) {
            LinearLayout item = card();
            LinearLayout titleRow = row();
            TextView workflowTitle = text(workflow.name, 16, R.color.ui_text, WEIGHT_BOLD);
            workflowTitle.setSingleLine(true);
            workflowTitle.setEllipsize(TextUtils.TruncateAt.END);
            titleRow.addView(workflowTitle,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            titleRow.addView(moreButton("工作流「" + workflow.name + "」的更多操作",
                    v -> showWorkflowMenu(workflow)));
            item.addView(titleRow);
            String meta = workflow.flowIds.size() + " 个流程 · 共 "
                    + Workflow.totalSteps(workflow, flows) + " 步 · "
                    + formatTime(workflow.updatedAt);
            TextView metaView = text(meta, 12, R.color.ui_secondary, WEIGHT_REGULAR);
            metaView.setTypeface(Typeface.MONOSPACE);
            item.addView(withTop(metaView, 4));
            item.setOnClickListener(v -> {
                openWorkflow = workflow;
                rebuildWorkflowView();
            });
            item.setOnLongClickListener(v -> {
                showWorkflowMenu(workflow);
                return true;
            });
            page.addView(withTop(item, 12));
        }
        return scrollPage(page);
    }

    private void showWorkflowMenu(Workflow workflow) {
        String[] labels = {"回放", "设定时任务", "重命名", "删除"};
        int[] icons = {R.drawable.ic_play, R.drawable.ic_clock,
                R.drawable.ic_edit, R.drawable.ic_clear};
        showActionSheet(workflow.name, labels, icons, 3, which -> {
            switch (which) {
                case 0:
                    replayWorkflow(workflow);
                    break;
                case 1:
                    showScheduleDialog(ScheduleTask.TARGET_WORKFLOW, workflow.id, workflow.name);
                    break;
                case 2:
                    promptText("重命名工作流", workflow.name, value -> {
                        if (!value.isEmpty()) {
                            workflow.name = value;
                            workflow.touch();
                            saveWorkflows();
                            toast("已重命名为「" + value + "」");
                            rebuildWorkflowView();
                        }
                    });
                    break;
                default:
                    new AlertDialog.Builder(this)
                            .setTitle("删除工作流？")
                            .setMessage("「" + workflow.name + "」将被删除，"
                                    + "引用的流程本身不受影响。删除后 5 秒内可撤销。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("删除", (d, w) -> {
                                int index = workflows.indexOf(workflow);
                                workflows.remove(workflow);
                                if (openWorkflow == workflow) {
                                    openWorkflow = null;
                                }
                                saveWorkflows();
                                rebuildWorkflowView();
                                showUndoBar("已删除工作流「" + workflow.name + "」", () -> {
                                    workflows.add(Math.max(0,
                                            Math.min(index, workflows.size())), workflow);
                                    saveWorkflows();
                                    toast("已恢复工作流「" + workflow.name + "」");
                                    rebuildWorkflowView();
                                });
                            })
                            .show();
            }
        });
    }

    private void replayWorkflow(Workflow workflow) {
        Workflow.Expanded expanded = Workflow.expand(workflow, flows);
        if (expanded.missingRefs > 0) {
            toastLong("有 " + expanded.missingRefs + " 个引用流程已不存在，将跳过");
        }
        startReplay(workflow.name, expanded.steps);
    }

    private View buildWorkflowDetail(Workflow workflow) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header = row();
        Button back = makeButton();
        back.setText("‹ 工作流");
        stylePill(back, false);
        back.setOnClickListener(v -> {
            openWorkflow = null;
            rebuildWorkflowView();
        });
        header.addView(back);
        header.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        Button replay = makeButton();
        replay.setText("回放");
        stylePill(replay, true);
        replay.setOnClickListener(v -> replayWorkflow(workflow));
        header.addView(replay);
        Button schedule = makeButton();
        schedule.setText("定时");
        stylePill(schedule, false);
        schedule.setOnClickListener(v -> showScheduleDialog(
                ScheduleTask.TARGET_WORKFLOW, workflow.id, workflow.name));
        LinearLayout.LayoutParams scheduleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scheduleParams.setMarginStart(dp(8));
        header.addView(schedule, scheduleParams);
        page.addView(header);

        TextView title = text(workflow.name, 23, R.color.ui_text, WEIGHT_BOLD);
        page.addView(withTop(title, 10));
        Workflow.Expanded expanded = Workflow.expand(workflow, flows);
        page.addView(withTop(text(workflow.flowIds.size() + " 个引用流程 · 展开共 "
                        + expanded.steps.size() + " 步"
                        + (expanded.missingRefs > 0
                        ? " · " + expanded.missingRefs + " 个引用已失效" : "")
                        + " · 拖动手柄排序，点 … 移除",
                12, R.color.ui_secondary, WEIGHT_REGULAR), 4));

        if (workflow.flowIds.isEmpty()) {
            LinearLayout empty = card();
            TextView emptyText = text("还没有引用流程\n点下方「添加引用流程」，"
                    + "把要串起来的流程按顺序加进来。",
                    14, R.color.ui_secondary, WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            empty.addView(emptyText);
            page.addView(withTop(empty, 14));
        }
        for (int i = 0; i < workflow.flowIds.size(); i++) {
            page.addView(buildWorkflowRefCard(workflow, i));
        }

        Button add = makeButton();
        add.setText("＋ 添加引用流程");
        styleDashed(add);
        add.setOnClickListener(v -> showAddRefDialog(workflow));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        addParams.topMargin = dp(14);
        page.addView(add, addParams);
        return scrollPage(page);
    }

    private View buildWorkflowRefCard(Workflow workflow, int index) {
        String flowId = workflow.flowIds.get(index);
        Flow flow = null;
        for (Flow item : flows) {
            if (item.id.equals(flowId)) {
                flow = item;
                break;
            }
        }
        LinearLayout card = card();
        LinearLayout header = row();
        TextView number = text(String.valueOf(index + 1), 13, R.color.ui_accent_text,
                WEIGHT_BOLD);
        number.setGravity(Gravity.CENTER);
        number.setBackground(circle(palette.tonal));
        header.addView(number, new LinearLayout.LayoutParams(dp(34), dp(34)));
        String name = flow == null ? "已失效的引用" : flow.name;
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameParams.setMarginStart(dp(10));
        header.addView(text(name, 15, R.color.ui_text, WEIGHT_MEDIUM), nameParams);
        final Flow target = flow;
        header.addView(moreButton("引用「" + name + "」的更多操作", v -> {
            String[] labels = target == null
                    ? new String[]{"移除引用"}
                    : new String[]{"打开流程", "上移", "下移", "移除引用"};
            int[] icons = target == null
                    ? new int[]{R.drawable.ic_clear}
                    : new int[]{R.drawable.ic_open, R.drawable.ic_undo,
                    R.drawable.ic_skip, R.drawable.ic_clear};
            showActionSheet(name, labels, icons, labels.length - 1, which -> {
                String label = labels[which];
                switch (label) {
                    case "打开流程":
                        openFlow = target;
                        showTab(TAB_FLOW);
                        break;
                    case "上移":
                    case "下移": {
                        int to = "上移".equals(label) ? index - 1 : index + 1;
                        if (to >= 0 && to < workflow.flowIds.size()) {
                            workflow.moveRef(index, to);
                            saveWorkflows();
                            toast("已调整引用顺序");
                            rebuildWorkflowView();
                        } else {
                            toast("已经到头了");
                        }
                        break;
                    }
                    default:
                        workflow.flowIds.remove(index);
                        workflow.touch();
                        saveWorkflows();
                        toast("已移除引用「" + name + "」，流程本身未删除");
                        rebuildWorkflowView();
                }
            });
        }));
        ImageView handle = new ImageView(this);
        handle.setImageResource(R.drawable.ic_drag);
        handle.setColorFilter(palette.tertiary);
        handle.setPadding(dp(12), dp(12), dp(12), dp(12));
        handle.setContentDescription("拖动排序");
        header.addView(handle, new LinearLayout.LayoutParams(dp(44), dp(44)));
        card.addView(header);
        String meta = flow == null ? "源流程已被删除，点 … 移除这个引用"
                : flow.steps.size() + " 步 · 引用（改源流程自动同步）";
        card.addView(withTop(text(meta, 12, R.color.ui_secondary, WEIGHT_REGULAR), 4));
        attachRefDragHandle(handle, card, workflow, index);
        return withTop(card, 10);
    }

    private void attachRefDragHandle(View handle, View card, Workflow workflow, int index) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float startY;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = event.getRawY();
                        dragging = false;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dy = event.getRawY() - startY;
                        if (!dragging && Math.abs(dy) > dp(8)) {
                            dragging = true;
                            card.setElevation(dp(8));
                        }
                        if (dragging) {
                            card.setTranslationY(dy);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        float dy = event.getRawY() - startY;
                        card.setTranslationY(0);
                        card.setElevation(0);
                        if (dragging) {
                            int cardHeight = Math.max(1, card.getHeight() + dp(10));
                            int target = index + Math.round(dy / cardHeight);
                            target = Math.max(0,
                                    Math.min(workflow.flowIds.size() - 1, target));
                            if (target != index) {
                                workflow.moveRef(index, target);
                                saveWorkflows();
                                toast("已调整引用顺序");
                                rebuildWorkflowView();
                            }
                        }
                        return true;
                    }
                    default:
                        return false;
                }
            }
        });
    }

    private void showAddRefDialog(Workflow workflow) {
        if (flows.isEmpty()) {
            toastLong("还没有流程，先到流程页录一个");
            return;
        }
        String[] labels = new String[flows.size()];
        int[] icons = new int[flows.size()];
        for (int i = 0; i < flows.size(); i++) {
            labels[i] = flows.get(i).name + "（" + flows.get(i).steps.size() + " 步）";
            icons[i] = R.drawable.ic_flow;
        }
        showActionSheet("添加引用流程", labels, icons, -1, which -> {
            Flow flow = flows.get(which);
            if (Workflow.wouldCycle(workflow, flow.id)) {
                toastLong("不能引用自己，会形成循环");
                return;
            }
            workflow.flowIds.add(flow.id);
            workflow.touch();
            saveWorkflows();
            toast("已引用「" + flow.name + "」，排在第 " + workflow.flowIds.size() + " 位");
            rebuildWorkflowView();
        });
    }

    // ---------- 定时任务 ----------

    private View buildScheduleList() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("定时任务", 28, R.color.ui_text, WEIGHT_BOLD);
        title.setLetterSpacing(-0.02f);
        page.addView(title);
        page.addView(withTop(text("到时自动回放流程或工作流；"
                + "在流程/工作流详情点「定时」创建", 13, R.color.ui_secondary,
                WEIGHT_REGULAR), 4));
        page.addView(withTop(segmentBar(), 14));

        if (!ScheduleManager.canExact(this)) {
            LinearLayout banner = card();
            banner.addView(text("精确闹钟未允许", 15, R.color.ui_text, WEIGHT_MEDIUM));
            banner.addView(withTop(text("定时可能延迟几分钟执行。允许后回来会自动检测。",
                    13, R.color.ui_secondary, WEIGHT_REGULAR), 4));
            Button button = makeButton();
            button.setText("去允许精确闹钟");
            stylePill(button, true);
            button.setOnClickListener(v -> {
                pendingPermission = "exact_alarm";
                try {
                    startActivity(new Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + getPackageName())));
                } catch (RuntimeException e) {
                    toastLong("请到系统设置里允许本应用设置精确闹钟");
                }
            });
            banner.addView(withTop(button, 10));
            page.addView(withTop(banner, 14));
        }
        if (!isIgnoringBatteryOptimizations()) {
            LinearLayout banner = card();
            banner.addView(text("后台运行可能被限制", 15, R.color.ui_text, WEIGHT_MEDIUM));
            banner.addView(withTop(text("小米等系统可能延迟或拦截定时回放。"
                    + "建议允许忽略电池优化，并在应用设置里开启自启动。",
                    13, R.color.ui_secondary, WEIGHT_REGULAR), 4));
            Button button = makeButton();
            button.setText("去放行后台运行");
            stylePill(button, false);
            button.setOnClickListener(v -> {
                pendingPermission = "battery";
                openBatterySettings();
            });
            banner.addView(withTop(button, 10));
            page.addView(withTop(banner, 12));
        }

        java.util.List<ScheduleTask> tasks = FlowStore.loadSchedules(this);
        if (tasks.isEmpty()) {
            LinearLayout empty = card();
            TextView emptyText = text("还没有定时任务\n到流程或工作流详情点「定时」，"
                    + "选一次性、每天或间隔重复，到时自动执行。",
                    14, R.color.ui_secondary, WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.2f);
            empty.addView(emptyText);
            page.addView(withTop(empty, 14));
        }
        for (ScheduleTask task : tasks) {
            page.addView(buildScheduleCard(task, tasks));
        }
        return scrollPage(page);
    }

    private View buildScheduleCard(ScheduleTask task, java.util.List<ScheduleTask> tasks) {
        LinearLayout item = card();
        LinearLayout titleRow = row();
        TextView scheduleTitle = text(task.targetName, 15, R.color.ui_text, WEIGHT_BOLD);
        scheduleTitle.setSingleLine(true);
        scheduleTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(scheduleTitle,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch toggle = new Switch(this);
        toggle.setChecked(task.enabled);
        toggle.setContentDescription("定时任务「" + task.targetName + "」开关");
        toggle.setOnCheckedChangeListener((button, checked) -> {
            task.enabled = checked;
            FlowStore.saveSchedules(this, tasks);
            long next = ScheduleManager.schedule(this, task);
            toast(checked
                    ? "已开启定时，下次 " + formatDateTime(next)
                    : "已关闭定时「" + task.targetName + "」");
            rebuildWorkflowView();
        });
        titleRow.addView(toggle);
        titleRow.addView(moreButton("定时任务「" + task.targetName + "」的更多操作", v -> {
            String[] labels = {"立即执行一次", "删除"};
            int[] icons = {R.drawable.ic_play, R.drawable.ic_clear};
            showActionSheet(task.targetName, labels, icons, 1, which -> {
                if (which == 0) {
                    runScheduleNow(task);
                } else {
                    new AlertDialog.Builder(this)
                            .setTitle("删除定时任务？")
                            .setMessage("「" + task.targetName + "」的定时将被删除，"
                                    + "流程/工作流本身不受影响。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("删除", (d, w) -> {
                                ScheduleManager.cancel(this, task.id);
                                tasks.remove(task);
                                FlowStore.saveSchedules(this, tasks);
                                toast("已删除定时任务");
                                rebuildWorkflowView();
                            })
                            .show();
                }
            });
        }));
        item.addView(titleRow);
        long next = task.nextTriggerAt(System.currentTimeMillis());
        String meta = ScheduleTask.modeLabel(task.mode) + " · "
                + (task.enabled
                ? (next > 0 ? "下次 " + formatDateTime(next) : "已过期")
                : "已关闭");
        if (!task.lastResult.isEmpty()) {
            meta += "\n最近：" + task.lastResult
                    + (task.lastRunAt > 0 ? " · " + formatTime(task.lastRunAt) : "");
        }
        item.addView(withTop(text(meta, 12, R.color.ui_secondary, WEIGHT_REGULAR), 4));
        return withTop(item, 12);
    }

    private void runScheduleNow(ScheduleTask task) {
        ensureAccessibility(() -> ensureOverlay(() -> {
            if (UiProbeService.startScheduledReplay(this, task)) {
                toast("开始执行「" + task.targetName + "」");
                moveTaskToBack(true);
            } else {
                toastLong("执行失败：目标不存在或已有回放进行中");
            }
        }));
    }

    /** 创建定时：一次性 / 每天 / 间隔重复。 */
    private void showScheduleDialog(String targetType, String targetId, String targetName) {
        String[] labels = {"一次性（选日期时间）", "每天固定时间", "间隔重复"};
        int[] icons = {R.drawable.ic_clock, R.drawable.ic_clock, R.drawable.ic_retry};
        showActionSheet("给「" + targetName + "」设定时", labels, icons, -1, which -> {
            if (which == 0) {
                Calendar now = Calendar.getInstance();
                new DatePickerDialog(this, (view, year, month, day) -> {
                    new TimePickerDialog(this, (timeView, hour, minute) -> {
                        Calendar cal = Calendar.getInstance();
                        cal.set(year, month, day, hour, minute, 0);
                        cal.set(Calendar.MILLISECOND, 0);
                        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
                            toastLong("时间已过去，请选未来的时间");
                            return;
                        }
                        createSchedule(targetType, targetId, targetName,
                                ScheduleTask.MODE_ONCE, cal.getTimeInMillis(), hour, minute, 60);
                    }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true).show();
                }, now.get(Calendar.YEAR), now.get(Calendar.MONTH),
                        now.get(Calendar.DAY_OF_MONTH)).show();
            } else if (which == 1) {
                Calendar now = Calendar.getInstance();
                new TimePickerDialog(this, (timeView, hour, minute) ->
                        createSchedule(targetType, targetId, targetName,
                                ScheduleTask.MODE_DAILY, 0, hour, minute, 60),
                        now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true).show();
            } else {
                promptText("间隔分钟数", "60", value -> {
                    int minutes;
                    try {
                        minutes = Integer.parseInt(value);
                    } catch (NumberFormatException e) {
                        toastLong("请输入数字分钟数");
                        return;
                    }
                    if (minutes < 1) {
                        toastLong("间隔至少 1 分钟");
                        return;
                    }
                    createSchedule(targetType, targetId, targetName,
                            ScheduleTask.MODE_INTERVAL,
                            System.currentTimeMillis() + minutes * 60_000L, 0, 0, minutes);
                });
            }
        });
    }

    private void createSchedule(String targetType, String targetId, String targetName,
                                String mode, long triggerAt, int hour, int minute,
                                int intervalMinutes) {
        requestNotificationPermission();
        ScheduleTask task = new ScheduleTask();
        task.id = UUID.randomUUID().toString();
        task.targetType = targetType;
        task.targetId = targetId;
        task.targetName = targetName;
        task.mode = mode;
        task.triggerAt = triggerAt;
        task.hour = hour;
        task.minute = minute;
        task.intervalMinutes = intervalMinutes;
        task.enabled = true;
        task.createdAt = System.currentTimeMillis();
        java.util.List<ScheduleTask> tasks = FlowStore.loadSchedules(this);
        tasks.add(0, task);
        FlowStore.saveSchedules(this, tasks);
        long next = ScheduleManager.schedule(this, task);
        String message = "已设定时「" + targetName + "」，下次 " + formatDateTime(next);
        if (!ScheduleManager.canExact(this)) {
            message += "（未允许精确闹钟，可能延迟）";
        }
        toastLong(message);
        workflowSegment = 1;
        openWorkflow = null;
        showTab(TAB_WORKFLOW);
    }

    private void requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 41);
        }
    }

    private String formatDateTime(long millis) {
        if (millis <= 0) {
            return "—";
        }
        return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }

    private interface TextCallback {
        void onText(String value);
    }

    private void promptText(String title, String initial, TextCallback callback) {
        EditText input = editText(initial);
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(wrapper)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (dialog, which) ->
                        callback.onText(input.getText().toString().trim()))
                .show();
    }

    private EditText editText(String value) {
        EditText input = new EditText(this);
        input.setText(value);
        input.setTextSize(15);
        input.setTextColor(c(R.color.ui_text));
        input.setBackground(round(c(R.color.ui_fill), 12));
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setSingleLine(true);
        return input;
    }

    private String formatTime(long millis) {
        if (millis <= 0) {
            return "";
        }
        return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }


    // ---------- v2.2.0 无障碍横幅（所有页面顶部） ----------

    private LinearLayout buildA11yBanner() {
        LinearLayout banner = row();
        banner.setPadding(dp(13), dp(11), dp(13), dp(11));
        banner.setContentDescription("无障碍权限未开启，点此去开启");
        a11yBannerIcon = new ImageView(this);
        a11yBannerIcon.setImageResource(R.drawable.ic_warning);
        banner.addView(a11yBannerIcon, new LinearLayout.LayoutParams(dp(22), dp(22)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("无障碍权限未开启");
        title.setTextSize(14);
        title.setTypeface(MEDIUM_TYPEFACE);
        TextView sub = new TextView(this);
        sub.setText("探查、录制、回放暂不可用，点此去开启");
        sub.setTextSize(12);
        texts.addView(title);
        texts.addView(sub);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(dp(10));
        banner.addView(texts, textParams);
        TextView go = new TextView(this);
        go.setText("去开启");
        go.setTextSize(13);
        go.setTypeface(MEDIUM_TYPEFACE);
        banner.addView(go);
        banner.setOnClickListener(v -> {
            OpLog.warn(this, "点击无障碍横幅，跳转系统无障碍设置");
            pendingPermission = "accessibility";
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (RuntimeException e) {
                toastLong("无法打开无障碍设置，请到系统设置中手动开启");
            }
        });
        // 浅色 A 版：琥珀浅底高亮；深色 C 版：深底 + 黄色警告
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setCornerRadius(dp(palette.cardRadius));
        if (palette.dark) {
            bannerBg.setColor(0x21FBBF24);
            bannerBg.setStroke(dp(1), 0x59FBBF24);
            a11yBannerIcon.setColorFilter(0xFFFFD60A);
            title.setTextColor(0xFFFFE9A8);
            sub.setTextColor(0xFFD8C58F);
            go.setTextColor(0xFFFFD60A);
        } else {
            bannerBg.setColor(0xFFFFF3DF);
            bannerBg.setStroke(dp(1), 0x40B25E00);
            a11yBannerIcon.setColorFilter(0xFFB25E09);
            title.setTextColor(0xFF7A4A00);
            sub.setTextColor(0xFF9A6A1F);
            go.setTextColor(0xFFB25E09);
        }
        banner.setBackground(bannerBg);
        banner.setVisibility(View.GONE);
        return banner;
    }

    /** 横幅随无障碍状态显隐；从未开启变开启时给成功提示并记日志。 */
    private void updateA11yBanner(boolean alreadyToasted) {
        if (a11yBanner == null) {
            return;
        }
        boolean enabled = isServiceEnabled();
        boolean visible = AppSettings.bannerVisible(enabled);
        a11yBanner.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            if (bannerBreathing == null && a11yBannerIcon != null) {
                bannerBreathing = ObjectAnimator.ofFloat(a11yBannerIcon, View.ALPHA, 1f, 0.45f);
                bannerBreathing.setDuration(900);
                bannerBreathing.setRepeatMode(ValueAnimator.REVERSE);
                bannerBreathing.setRepeatCount(ValueAnimator.INFINITE);
                bannerBreathing.start();
            }
        } else if (bannerBreathing != null) {
            bannerBreathing.cancel();
            bannerBreathing = null;
            if (a11yBannerIcon != null) {
                a11yBannerIcon.setAlpha(1f);
            }
        }
        if (lastA11yEnabled != null && !lastA11yEnabled && enabled) {
            OpLog.info(this, "无障碍权限已开启");
            if (!alreadyToasted) {
                toast("无障碍已开启，可以探查和录制了");
            }
        } else if (lastA11yEnabled != null && lastA11yEnabled && !enabled) {
            OpLog.warn(this, "无障碍权限被关闭");
        }
        lastA11yEnabled = enabled;
    }

    // ---------- v2.2.0 设置页 ----------

    private void rebuildSettingsView() {
        View view;
        switch (settingsSubpage) {
            case 1:
                view = buildLogPage();
                break;
            case 2:
                view = buildThemePage();
                break;
            case 3:
                view = buildTextPage("更新日志", CHANGELOG_TEXT);
                break;
            case 4:
                view = buildTextPage("开源许可", LICENSE_TEXT);
                break;
            default:
                view = buildSettingsHome();
                break;
        }
        contentFrame.removeAllViews();
        contentFrame.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private ScrollView settingsScroll(LinearLayout content) {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(palette.bg);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(12), dp(16), dp(24));
        scroll.addView(content);
        return scroll;
    }

    private TextView sectionLabel(String label) {
        return text(label, 13, R.color.ui_secondary, WEIGHT_MEDIUM);
    }

    private View settingsRow(int iconRes, String title, String subtitle, String value,
                             boolean danger, Runnable onClick) {
        LinearLayout item = row();
        item.setPadding(0, dp(12), 0, dp(12));
        FrameLayout iconBox = new FrameLayout(this);
        iconBox.setBackground(round(palette.tonal, 9));
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(danger ? palette.red : palette.accent);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(dp(19), dp(19));
        iconParams.gravity = Gravity.CENTER;
        iconBox.addView(icon, iconParams);
        item.addView(iconBox, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(title, 15, R.color.ui_text, WEIGHT_REGULAR));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = text(subtitle, 12, R.color.ui_secondary, WEIGHT_REGULAR);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(sub);
        }
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(dp(12));
        item.addView(texts, textParams);
        if (value != null && !value.isEmpty()) {
            item.addView(text(value, 13, R.color.ui_secondary, WEIGHT_REGULAR));
        }
        if (onClick != null) {
            ImageView chevron = new ImageView(this);
            chevron.setImageResource(R.drawable.ic_chevron);
            chevron.setColorFilter(palette.tertiary);
            LinearLayout.LayoutParams chevronParams =
                    new LinearLayout.LayoutParams(dp(18), dp(18));
            chevronParams.setMarginStart(dp(6));
            item.addView(chevron, chevronParams);
            item.setOnClickListener(v -> onClick.run());
        }
        item.setContentDescription(title);
        return item;
    }

    private View divider() {
        View view = new View(this);
        view.setBackgroundColor(palette.separator);
        view.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return view;
    }

    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "2.3.0";
        }
    }

    private View buildSettingsHome() {
        LinearLayout content = new LinearLayout(this);
        content.addView(text("设置", 28, R.color.ui_text, WEIGHT_BOLD));

        LinearLayout main = card();
        main.setPadding(dp(16), dp(2), dp(16), dp(2));
        main.addView(settingsRow(R.drawable.ic_info, "版本信息", "UI 辅助测试",
                "v" + appVersion(), false,
                () -> toast("当前版本 v" + appVersion() + "，已是最新")));
        main.addView(divider());
        List<OpLog.Entry> logs = OpLog.readAll(this);
        int errors = OpLog.countLevel(logs, OpLog.ERROR);
        main.addView(settingsRow(R.drawable.ic_log, "操作日志", "分优先级记录，可查找",
                errors > 0 ? errors + " 条错误" : logs.size() + " 条", false,
                () -> {
                    settingsSubpage = 1;
                    rebuildSettingsView();
                }));
        main.addView(divider());
        main.addView(settingsRow(R.drawable.ic_palette, "主题与颜色",
                AppSettings.MODE_LABELS[settings.mode] + " · "
                        + AppSettings.ACCENT_NAMES[settings.accentIndex]
                        + " · 气泡不透明度 " + settings.bubbleOpacity + "%",
                "", false,
                () -> {
                    settingsSubpage = 2;
                    rebuildSettingsView();
                }));
        content.addView(withTop(main, 14));

        content.addView(withTop(sectionLabel("关于 UI 辅助测试"), 18));
        LinearLayout about = card();
        about.setPadding(dp(16), dp(2), dp(16), dp(2));
        about.addView(settingsRow(R.drawable.ic_clock, "更新日志", null,
                "v" + appVersion(), false,
                () -> {
                    settingsSubpage = 3;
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
                    settingsSubpage = 4;
                    rebuildSettingsView();
                }));
        about.addView(divider());
        about.addView(settingsRow(R.drawable.ic_user, "开发者", null, "JunAn", false, null));
        about.addView(divider());
        about.addView(settingsRow(R.drawable.ic_git, "Gitee 主页", "gitee.com/lyh53", "",
                false, () -> openUrl("https://gitee.com/lyh53", "正在打开 Gitee 主页")));
        content.addView(withTop(about, 8));
        return settingsScroll(content);
    }

    private void openUrl(String url, String toastMessage) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            toast(toastMessage);
            OpLog.debug(this, "打开外部链接：" + url);
        } catch (RuntimeException e) {
            toastLong("没有可打开链接的应用：" + url);
        }
    }

    private LinearLayout subpageHeader(String title) {
        LinearLayout header = row();
        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(palette.accent);
        back.setPadding(dp(4), dp(4), dp(4), dp(4));
        back.setContentDescription("返回设置");
        back.setOnClickListener(v -> {
            settingsSubpage = 0;
            rebuildSettingsView();
        });
        header.addView(back, new LinearLayout.LayoutParams(dp(32), dp(32)));
        TextView titleView = text(title, 23, R.color.ui_text, WEIGHT_BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(dp(6));
        header.addView(titleView, titleParams);
        return header;
    }

    private View buildLogPage() {
        LinearLayout content = new LinearLayout(this);
        content.addView(subpageHeader("操作日志"));

        EditText search = new EditText(this);
        search.setHint("查找日志…");
        search.setSingleLine(true);
        search.setText(logKeyword);
        search.setTextColor(palette.text);
        search.setHintTextColor(palette.tertiary);
        search.setBackground(round(palette.fill, 12));
        search.setPadding(dp(14), dp(10), dp(14), dp(10));
        content.addView(withTop(search, 12));

        LinearLayout chips = row();
        String[] labels = {"全部", "错误", "警告", "信息", "调试"};
        for (int i = 0; i < labels.length; i++) {
            final int level = i - 1;
            Button chip = makeButton();
            chip.setText(labels[i]);
            chip.setTextSize(13);
            styleChip(chip, logLevelFilter == level);
            chip.setOnClickListener(v -> {
                logLevelFilter = level;
                logKeyword = search.getText().toString();
                rebuildSettingsView();
            });
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    0, dp(36), 1f);
            if (i > 0) {
                chipParams.setMarginStart(dp(6));
            }
            chips.addView(chip, chipParams);
        }
        content.addView(withTop(chips, 10));

        LinearLayout listCard = card();
        listCard.setPadding(dp(16), dp(6), dp(16), dp(6));
        LinearLayout logList = new LinearLayout(this);
        logList.setOrientation(LinearLayout.VERTICAL);
        listCard.addView(logList);
        content.addView(withTop(listCard, 12));

        Runnable renderLogs = () -> {
            logList.removeAllViews();
            List<OpLog.Entry> result = OpLog.filter(
                    OpLog.readAll(this), logLevelFilter, search.getText().toString());
            if (result.isEmpty()) {
                logList.addView(text("没有符合条件的日志", 14,
                        R.color.ui_secondary, WEIGHT_REGULAR));
                return;
            }
            SimpleDateFormat format = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA);
            for (int i = 0; i < result.size(); i++) {
                OpLog.Entry entry = result.get(i);
                LinearLayout item = new LinearLayout(this);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setPadding(0, dp(8), 0, dp(8));
                LinearLayout head = row();
                TextView tag = text(OpLog.levelLabel(entry.level), 11,
                        R.color.ui_on_accent, WEIGHT_MEDIUM);
                tag.setPadding(dp(8), dp(2), dp(8), dp(2));
                tag.setBackground(round(levelColor(entry.level), 8));
                head.addView(tag);
                TextView time = text(format.format(new Date(entry.time)), 12,
                        R.color.ui_secondary, WEIGHT_REGULAR);
                LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                timeParams.setMarginStart(dp(8));
                head.addView(time, timeParams);
                item.addView(head);
                item.addView(withTop(text(entry.message, 14,
                        R.color.ui_text, WEIGHT_REGULAR), 4));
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
                logKeyword = s.toString();
                renderLogs.run();
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });

        Button clear = makeButton();
        clear.setText("清空日志");
        stylePill(clear, false);
        clear.setTextColor(palette.red);
        clear.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("清空操作日志？")
                .setMessage("清空后无法恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清空", (d, w) -> {
                    OpLog.clear(this);
                    OpLog.info(this, "操作日志已清空");
                    toast("日志已清空");
                    rebuildSettingsView();
                })
                .show());
        content.addView(withTop(clear, 14));
        return settingsScroll(content);
    }

    private int levelColor(int level) {
        switch (level) {
            case OpLog.ERROR:
                return palette.red;
            case OpLog.WARN:
                return palette.dark ? 0xFFB25E09 : 0xFFF07D00;
            case OpLog.INFO:
                return palette.accent;
            default:
                return palette.tertiary;
        }
    }

    private View buildThemePage() {
        LinearLayout content = new LinearLayout(this);
        content.addView(subpageHeader("主题与颜色"));

        content.addView(withTop(sectionLabel("外观模式"), 16));
        LinearLayout modeCard = card();
        modeCard.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout modes = row();
        modes.setBackground(round(palette.fill, 12));
        modes.setPadding(dp(3), dp(3), dp(3), dp(3));
        for (int i = 0; i < AppSettings.MODE_LABELS.length; i++) {
            final int mode = i;
            Button button = makeButton();
            button.setText(AppSettings.MODE_LABELS[i]);
            styleSegment(button, settings.mode == mode);
            button.setOnClickListener(v -> {
                if (settings.mode != mode) {
                    settings.mode = mode;
                    applyAppearance("外观已切换为" + AppSettings.MODE_LABELS[mode]);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(36), 1f);
            if (i > 0) {
                params.setMarginStart(dp(8));
            }
            modes.addView(button, params);
        }
        modeCard.addView(modes);
        content.addView(withTop(modeCard, 8));

        content.addView(withTop(sectionLabel("主题色"), 18));
        LinearLayout accentCard = card();
        LinearLayout swatches = row();
        swatches.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < AppSettings.ACCENTS.length; i++) {
            final int index = i;
            FrameLayout swatch = new FrameLayout(this);
            View dot = new View(this);
            dot.setBackground(circle(AppSettings.ACCENTS[i]));
            FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(dp(36), dp(36),
                    Gravity.CENTER);
            swatch.addView(dot, dotParams);
            if (settings.accentIndex == i) {
                ImageView check = new ImageView(this);
                check.setImageResource(R.drawable.ic_check);
                check.setColorFilter(0xFFFFFFFF);
                swatch.addView(check, new FrameLayout.LayoutParams(dp(20), dp(20),
                        Gravity.CENTER));
            }
            swatch.setContentDescription("主题色" + AppSettings.ACCENT_NAMES[i]);
            swatch.setOnClickListener(v -> {
                if (settings.accentIndex != index) {
                    settings.accentIndex = index;
                    applyAppearance("主题色已切换为" + AppSettings.ACCENT_NAMES[index]);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), 1f);
            swatches.addView(swatch, params);
        }
        accentCard.addView(swatches);
        content.addView(withTop(accentCard, 8));

        content.addView(withTop(sectionLabel("悬浮气泡不透明度"), 18));
        LinearLayout opacityCard = card();
        LinearLayout head = row();
        head.addView(text("不透明度", 15, R.color.ui_text, WEIGHT_REGULAR),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView percent = text(settings.bubbleOpacity + "%", 14,
                R.color.ui_secondary, WEIGHT_MEDIUM);
        head.addView(percent);
        opacityCard.addView(head);
        FrameLayout preview = new FrameLayout(this);
        preview.setBackground(round(palette.fill, 14));
        TextView bubble = text("探查", 13, R.color.ui_on_accent, WEIGHT_BOLD);
        bubble.setGravity(Gravity.CENTER);
        bubble.setBackground(circle(palette.accent));
        bubble.setAlpha(settings.bubbleOpacity / 100f);
        FrameLayout.LayoutParams bubbleParams = new FrameLayout.LayoutParams(dp(46), dp(46),
                Gravity.END | Gravity.BOTTOM);
        bubbleParams.setMargins(0, dp(18), dp(16), dp(14));
        preview.addView(bubble, bubbleParams);
        opacityCard.addView(withTop(preview, 10));
        SeekBar seek = new SeekBar(this);
        seek.setMax(AppSettings.OPACITY_MAX - AppSettings.OPACITY_MIN);
        seek.setProgress(settings.bubbleOpacity - AppSettings.OPACITY_MIN);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                settings.bubbleOpacity = AppSettings.clampOpacity(
                        progress + AppSettings.OPACITY_MIN);
                percent.setText(settings.bubbleOpacity + "%");
                bubble.setAlpha(settings.bubbleOpacity / 100f);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                settings.save(MainActivity.this);
                UiProbeService.applyAppearance();
                OpLog.debug(MainActivity.this,
                        "气泡不透明度设为 " + settings.bubbleOpacity + "%");
                toast("气泡不透明度已设为 " + settings.bubbleOpacity + "%");
            }
        });
        opacityCard.addView(withTop(seek, 10));
        content.addView(withTop(opacityCard, 8));
        return settingsScroll(content);
    }

    /** 保存外观并整体重建界面，悬浮窗同步生效。 */
    private void applyAppearance(String message) {
        settings.save(this);
        palette = settings.palette(this);
        OpLog.info(this, message);
        UiProbeService.applyAppearance();
        setContentView(buildContent());
        currentTab = TAB_SETTINGS;
        settingsSubpage = 2;
        rebuildSettingsView();
        styleTabs();
        updateA11yBanner(false);
        toast(message);
    }

    private View buildTextPage(String title, String body) {
        LinearLayout content = new LinearLayout(this);
        content.addView(subpageHeader(title));
        LinearLayout card = card();
        TextView text = text(body, 14, R.color.ui_text, WEIGHT_REGULAR);
        text.setLineSpacing(0, 1.35f);
        card.addView(text);
        content.addView(withTop(card, 14));
        return settingsScroll(content);
    }

    private static final String CHANGELOG_TEXT =
            "v2.3.0（2026-12-24）\n"
            + "· 全页面设计整改：A 浅色 + C 深色，导航图标在上文字在下横排，"
            + "按钮去胶囊化，状态改紧凑一行条\n"
            + "· 悬浮窗：呼吸光晕小球（录制红/探查蓝/回放绿），"
            + "无操作 5 秒自动贴边半隐藏并收起面板，点面板外收起\n\n"
            + "v2.2.0（2026-12-24）\n"
            + "· 无障碍未开启时所有页面顶部高亮横幅，警告图标呼吸，点击直达系统设置\n"
            + "· 新增设置页：版本、操作日志（分优先级可查找）、主题与颜色、关于\n"
            + "· 主题：浅色 A 版 / 深色 C 版 / 跟随系统，五种主题色，气泡不透明度\n"
            + "· 图标全套换 Iconsax Free Linear 线性风格\n\n"
            + "v2.1.0（2026-12-24）\n"
            + "· 呼吸悬浮球双模块、探查冻结/清除、回放、定时任务、工作流引用组合\n"
            + "· 录制命名保存、可见菜单、情境化引导\n\n"
            + "v2.0.0（2026-12-24）\n"
            + "· 悬浮窗录制全部动作、流程库、五种定位编辑、拖拽排序、草稿恢复\n\n"
            + "v1.2.0\n"
            + "· 控件探查：名称/值/resource-id/bounds 与局部截图，复制 Appium 定位信息";

    private static final String LICENSE_TEXT =
            "UI 辅助测试（UiProbe）\n"
            + "开发者：JunAn\n"
            + "Gitee：https://gitee.com/lyh53/appium-ui-probe\n\n"
            + "本应用图标采用 Iconsax Free 的 Linear 线性图标风格"
            + "（24px 网格、统一描边、圆角端点、单色着色），"
            + "依据 Iconsax Free License 使用，特此保留许可说明与致谢。\n"
            + "Iconsax: https://iconsax.io\n\n"
            + "本应用为本地工具：流程、日志与设置仅保存在本机，不上传任何数据；"
            + "密码输入只记录变量占位，不保存明文。";


    private final class NodeAdapter extends ArrayAdapter<UiNode> {
        NodeAdapter() {
            super(MainActivity.this, 0, rows);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            RowHolder holder;
            if (convertView == null) {
                LinearLayout item = new LinearLayout(MainActivity.this);
                item.setOrientation(LinearLayout.VERTICAL);

                LinearLayout content = new LinearLayout(MainActivity.this);
                content.setOrientation(LinearLayout.VERTICAL);
                content.setPadding(dp(16), dp(12), dp(16), dp(12));

                NodeCropView crop = new NodeCropView(MainActivity.this);
                content.addView(crop, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));

                TextView title = text("", 15, R.color.ui_text, WEIGHT_MEDIUM);
                title.setMaxLines(2);
                title.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                titleParams.topMargin = dp(9);
                content.addView(title, titleParams);

                TextView value = text("", 13, R.color.ui_secondary, WEIGHT_REGULAR);
                value.setMaxLines(2);
                value.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                valueParams.topMargin = dp(3);
                content.addView(value, valueParams);

                TextView meta = text("", 12, R.color.ui_secondary, WEIGHT_REGULAR);
                meta.setTypeface(Typeface.MONOSPACE);
                meta.setMaxLines(2);
                meta.setEllipsize(TextUtils.TruncateAt.END);
                meta.setLineSpacing(0, 1.1f);
                LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                metaParams.topMargin = dp(3);
                content.addView(meta, metaParams);
                item.addView(content);

                View separator = new View(MainActivity.this);
                separator.setBackgroundColor(c(R.color.ui_separator));
                LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
                separatorParams.setMarginStart(dp(16));
                separatorParams.setMarginEnd(dp(16));
                item.addView(separator, separatorParams);

                holder = new RowHolder(crop, title, value, meta);
                item.setTag(holder);
                convertView = item;
            } else {
                holder = (RowHolder) convertView.getTag();
            }

            UiNode node = getItem(position);
            if (node == null) {
                return convertView;
            }

            UiSnapshot.State state = currentState;
            boolean cropVisible = showCrop(state, node);
            holder.crop.setVisibility(cropVisible ? View.VISIBLE : View.GONE);
            if (cropVisible) {
                holder.crop.setData(state.screenshot, state.screenWidth, state.screenHeight, node);
            } else {
                holder.crop.clear();
            }

            String title = !node.name.isEmpty() ? node.name
                    : !node.label.isEmpty() ? node.label : node.value;
            holder.title.setText(title);
            String value = node.value.isEmpty()
                    ? getString(R.string.value_empty) : node.value;
            holder.value.setText(getString(R.string.value_line, value));
            String id = node.resourceId.isEmpty()
                    ? getString(R.string.id_empty) : node.resourceId;
            holder.meta.setText(getString(R.string.node_meta, id, node.boundsText()));
            return convertView;
        }
    }

    private static final class RowHolder {
        final NodeCropView crop;
        final TextView title;
        final TextView value;
        final TextView meta;

        RowHolder(NodeCropView crop, TextView title, TextView value, TextView meta) {
            this.crop = crop;
            this.title = title;
            this.value = value;
            this.meta = meta;
        }
    }
}
