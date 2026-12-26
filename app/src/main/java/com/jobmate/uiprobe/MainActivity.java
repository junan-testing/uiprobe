package com.jobmate.uiprobe;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 主界面（v2.5.0）：应用壳顶部全局无障碍提示条 + 22 主标题页面 +
 * 悬浮玻璃胶囊标签栏；生命周期、权限引导、录制保存、回放与定时逻辑保持不变。
 */
public final class MainActivity extends Activity {
    static final String EXTRA_OPEN_FLOWS = "open_flows";
    static final String EXTRA_OPEN_PROBE = "open_probe";
    static final String EXTRA_SAVE_RECORDING = "save_recording";
    static final String EXTRA_OPEN_WORKFLOWS = "open_workflows";

    static final int TAB_PROBE = 0;
    static final int TAB_FLOW = 1;
    static final int TAB_WORKFLOW = 2;
    static final int TAB_SETTINGS = 3;

    static final int WEIGHT_REGULAR = 0;
    static final int WEIGHT_MEDIUM = 1;
    static final int WEIGHT_BOLD = 2;
    static final Typeface MEDIUM_TYPEFACE =
            Typeface.create("sans-serif-medium", Typeface.NORMAL);

    final UiKit ui = new UiKit(this);
    final ProbePage probePage = new ProbePage(this);
    final FlowPage flowPage = new FlowPage(this);
    final WorkflowPage workflowPage = new WorkflowPage(this);
    final SettingsPage settingsPage = new SettingsPage(this);

    final ArrayList<UiNode> rows = new ArrayList<>();
    ArrayAdapter<UiNode> adapter;
    UiSnapshot.State currentState;
    TextView statusView;
    TextView packageView;
    TextView countView;
    TextView emptyView;
    View statusDot;
    Button settingsButton;
    Button packageCopyButton;
    Button copyAllButton;

    // 页面容器与底部玻璃标签栏
    FrameLayout contentFrame;
    FrameLayout appContainer;
    SplashView splashView;
    static boolean splashShown;
    LinearLayout bottomTabBar;
    View probeView;
    View flowView;
    LinearLayout probeTabButton;
    LinearLayout flowTabButton;
    LinearLayout workflowTabButton;
    LinearLayout settingsTabButton;
    LinearLayout a11yBanner;
    TextView a11yBannerText;
    ImageView a11yBannerIcon;
    View a11yHalo;
    ValueAnimator a11yBreath;
    AppSettings settings;
    AppSettings.Palette palette;
    Boolean lastA11yEnabled;
    int settingsSubpage; // 0 首页 1 日志 2 主题 3 更新日志 4 开源许可 5 Apache 全文 6 关于 7 使用说明 8 数据与隐私 9 变量管理
    int logLevelFilter = -1;
    String logKeyword = "";
    int currentTab = TAB_PROBE;
    boolean showingFlows;
    LinearLayout frozenBanner;
    TextView frozenText;
    LinearLayout statusCards;
    final ArrayList<Workflow> workflows = new ArrayList<>();
    Workflow openWorkflow;
    int workflowSegment;
    String pendingPermission;
    Runnable undoAction;
    boolean saveDialogShowing;
    final ArrayList<Flow> flows = new ArrayList<>();
    Flow openFlow;
    final Flow.History history = new Flow.History();
    final Handler uiHandler = new Handler(Looper.getMainLooper());
    LinearLayout undoBar;
    Runnable undoTimeout;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = AppSettings.load(this);
        palette = settings.palette(this);
        configureWindow();
        setContentView(buildContent());
        if (getIntent() == null
                || !getIntent().getBooleanExtra(EXTRA_SAVE_RECORDING, false)) {
            showSplashIfNeeded();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
                        if (!navigateBack()) {
                            finishAfterTransition();
                        }
                    });
        }
        handleIntent(getIntent());
    }

    private void showSplashIfNeeded() {
        if (splashShown || appContainer == null) {
            return;
        }
        splashShown = true;
        SplashView view = new SplashView(this, palette, () -> {
            if (splashView != null) {
                appContainer.removeView(splashView);
                splashView = null;
            }
        });
        splashView = view;
        appContainer.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    void handleIntent(Intent intent) {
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
        probePage.updateServiceStatus();
        probePage.render(UiSnapshot.state());
        boolean pendingA11y = "accessibility".equals(pendingPermission);
        checkPendingPermission();
        maybeShowSaveRecordingDialog();
        updateA11yBanner(pendingA11y);
        if (currentTab == TAB_FLOW) {
            flowPage.rebuildFlowView();
        } else if (currentTab == TAB_WORKFLOW) {
            workflowPage.rebuildWorkflowView();
        } else if (currentTab == TAB_SETTINGS) {
            settingsPage.rebuildSettingsView();
        }
    }

    /** 系统返回键与页面左上角返回保持同一层级，不再把人困在子页面。 */
    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (!navigateBack()) {
            super.onBackPressed();
        }
    }

    private boolean navigateBack() {
        if (splashView != null) {
            splashView.skip();
            return true;
        }
        if (currentTab == TAB_FLOW && flowPage.handleBack()) {
            return true;
        }
        if (currentTab == TAB_WORKFLOW && workflowPage.handleBack()) {
            return true;
        }
        if (currentTab == TAB_SETTINGS && settingsPage.handleBack()) {
            return true;
        }
        return false;
    }

    @Override
    protected void onPause() {
        UiSnapshot.detach(this);
        stopBannerBreath();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        UiSnapshot.detach(this);
        stopBannerBreath();
        super.onDestroy();
    }

    void onSnapshotChanged() {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) {
                probePage.render(UiSnapshot.state());
            }
        });
    }

    void configureWindow() {
        Window window = getWindow();
        window.setStatusBarColor(palette.bg);
        window.setNavigationBarColor(palette.bg);
        int flags = palette.dark ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        window.getDecorView().setSystemUiVisibility(flags);
    }

    View buildContent() {
        stopBannerBreath();
        a11yHalo = null;
        a11yBannerIcon = null;
        // v2.5：无障碍提示条放到应用壳顶部，所有页面共用同一位置。
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(palette.bg);
        a11yBanner = buildA11yBanner();
        LinearLayout.LayoutParams bannerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bannerParams.setMargins(ui.dp(16), ui.dp(8), ui.dp(16), 0);
        shell.addView(a11yBanner, bannerParams);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(palette.bg);
        shell.addView(root, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        contentFrame = new FrameLayout(this);
        root.addView(contentFrame, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setGravity(Gravity.CENTER_VERTICAL);
        int barBg = palette.navBg;
        GradientDrawable bg = ui.round(barBg, 999);
        bg.setStroke(Math.max(1, ui.dp(0.5f)), palette.glassBorder);
        tabBar.setBackground(bg);
        tabBar.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        tabBar.setElevation(ui.dp(14));
        probeTabButton = tabButton("探查", TAB_PROBE);
        flowTabButton = tabButton("流程", TAB_FLOW);
        workflowTabButton = tabButton("编排", TAB_WORKFLOW);
        settingsTabButton = tabButton("设置", TAB_SETTINGS);
        tabBar.addView(probeTabButton);
        tabBar.addView(flowTabButton);
        tabBar.addView(workflowTabButton);
        tabBar.addView(settingsTabButton);
        FrameLayout.LayoutParams tabParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        tabParams.bottomMargin = ui.dp(18);
        root.addView(tabBar, tabParams);
        bottomTabBar = tabBar;
        undoBar = buildUndoBar();
        FrameLayout.LayoutParams undoParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        undoParams.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(92));
        root.addView(undoBar, undoParams);
        probeView = probePage.buildProbeContent();
        contentFrame.addView(probeView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        styleTabs();
        FrameLayout container = new FrameLayout(this);
        container.addView(shell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        appContainer = container;
        return container;
    }

    /**
     * 悬浮玻璃胶囊标签栏项：图标在上胶囊 + 文字在下，单行不换行。
     */
    LinearLayout tabButton(String label, int tab) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(ui.dp(6), ui.dp(2), ui.dp(6), ui.dp(2));
        item.setContentDescription(label);
        FrameLayout iconWrap = new FrameLayout(this);
        int iconRes = tab == TAB_PROBE ? R.drawable.ic_probe
                : tab == TAB_FLOW ? R.drawable.ic_flow
                : tab == TAB_WORKFLOW ? R.drawable.ic_workflow
                : R.drawable.ic_settings;
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(
                ui.dp(24), ui.dp(24), Gravity.CENTER);
        iconWrap.addView(icon, iconParams);
        item.addView(iconWrap, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(28)));
        TextView text = ui.text(OverlayLogic.tabLabel(label), 10,
                R.color.ui_secondary, WEIGHT_MEDIUM);
        text.setSingleLine(true);
        text.setMaxLines(1);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        textParams.topMargin = ui.dp(2);
        item.addView(text, textParams);
        item.setOnClickListener(v -> showTab(tab));
        return item;
    }

    void styleTab(LinearLayout item, boolean selected) {
        if (item == null) {
            return;
        }
        FrameLayout iconWrap = (FrameLayout) item.getChildAt(0);
        ImageView icon = (ImageView) iconWrap.getChildAt(0);
        TextView text = (TextView) item.getChildAt(1);
        int color = selected ? palette.accent : palette.secondary;
        icon.setColorFilter(color);
        text.setTextColor(color);
        text.setTypeface(selected ? Typeface.DEFAULT_BOLD : MEDIUM_TYPEFACE);
        iconWrap.setBackground(selected ? ui.round(palette.tonal, 999) : null);
    }

    /** 底部撤销条：玻璃胶囊 + 文案 + 强调色「撤销」，5 秒后自动收起。 */
    LinearLayout buildUndoBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMinimumHeight(ui.dp(52));
        bar.setPadding(ui.dp(16), ui.dp(4), ui.dp(4), ui.dp(4));
        GradientDrawable bg = ui.round(palette.glass, 999);
        bg.setStroke(Math.max(1, ui.dp(0.5f)), palette.glassBorder);
        bar.setBackground(bg);
        bar.setElevation(ui.dp(12));
        TextView message = ui.text("", 14, R.color.ui_text, WEIGHT_MEDIUM);
        message.setSingleLine(true);
        message.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(message, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button undo = ui.makeButton();
        undo.setText("撤销");
        undo.setTextSize(14);
        ui.stylePlain(undo);
        undo.setMinWidth(ui.dp(64));
        undo.setMinimumWidth(ui.dp(64));
        undo.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        undo.setContentDescription("撤销上一步操作");
        undo.setOnClickListener(v -> {
            Runnable action = undoAction;
            flowPage.hideUndoBar();
            if (action != null) {
                action.run();
            }
        });
        bar.addView(undo, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(44)));
        bar.setVisibility(View.GONE);
        return bar;
    }

    void showTab(int tab) {
        currentTab = tab;
        showingFlows = tab == TAB_FLOW;
        if (tab == TAB_FLOW) {
            flowPage.rebuildFlowView();
        } else if (tab == TAB_WORKFLOW) {
            workflowPage.rebuildWorkflowView();
        } else if (tab == TAB_SETTINGS) {
            settingsSubpage = 0;
            settingsPage.rebuildSettingsView();
        } else {
            contentFrame.removeAllViews();
            contentFrame.addView(probeView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            probePage.updateServiceStatus();
            probePage.render(UiSnapshot.state());
        }
        styleTabs();
        updateBottomBar();
    }

    /** 子页面（流程详情/代码页、工作流详情、设置子页）统一隐藏底部导航。 */
    void updateBottomBar() {
        if (bottomTabBar == null) {
            return;
        }
        boolean subpage = (currentTab == TAB_FLOW && flowPage.isSubpage())
                || (currentTab == TAB_WORKFLOW && workflowPage.isSubpage())
                || (currentTab == TAB_SETTINGS && settingsPage.isSubpage());
        bottomTabBar.setVisibility(subpage ? View.GONE : View.VISIBLE);
        if (undoBar != null && undoBar.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams params =
                    (FrameLayout.LayoutParams) undoBar.getLayoutParams();
            params.bottomMargin = ui.dp(subpage ? 18 : 92);
            undoBar.setLayoutParams(params);
        }
    }

    void styleTabs() {
        if (probeTabButton == null) {
            return;
        }
        styleTab(probeTabButton, currentTab == TAB_PROBE);
        styleTab(flowTabButton, currentTab == TAB_FLOW);
        styleTab(workflowTabButton, currentTab == TAB_WORKFLOW);
        styleTab(settingsTabButton, currentTab == TAB_SETTINGS);
        updateA11yBanner(false);
    }

    // ---------- 情境化权限引导 ----------

    /** 只在点到需要无障碍的功能时才引导；回来自动检测并提示成功。 */
    void ensureAccessibility(Runnable onReady) {
        if (probePage.isServiceEnabled() && UiProbeService.isRunning()) {
            onReady.run();
            return;
        }
        AppleDialog.confirm(this, "需要开启无障碍",
                "无障碍负责读取控件、记录动作和回放执行。开启后回来会自动检测。",
                "先不用", "去开启", false, () -> {
                    pendingPermission = "accessibility";
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                });
    }

    void ensureOverlay(Runnable onReady) {
        if (OverlayController.canDrawOverlays(this)) {
            onReady.run();
            return;
        }
        AppleDialog.confirm(this, "需要允许悬浮窗",
                "悬浮球是探查冻结与录制控制入口。允许后回来会自动检测。",
                "先不用", "去允许", false, () -> {
                    pendingPermission = "overlay";
                    flowPage.openOverlaySettings();
                });
    }

    /** 从系统设置回来自动检测刚才申请的权限，成功/未成都有提示。 */
    void checkPendingPermission() {
        if (pendingPermission == null) {
            return;
        }
        String pending = pendingPermission;
        pendingPermission = null;
        switch (pending) {
            case "accessibility":
                ui.toast(probePage.isServiceEnabled() ? "无障碍已开启，可以探查和录制了"
                        : "无障碍还没开启，探查与录制暂不可用");
                break;
            case "overlay":
                if (OverlayController.canDrawOverlays(this)) {
                    UiProbeService.showOverlay();
                    ui.toast("悬浮窗已允许，悬浮球已显示");
                } else {
                    ui.toast("悬浮窗还没允许，无法冻结探查与录制");
                }
                break;
            case "battery":
                ui.toast(probePage.isIgnoringBatteryOptimizations()
                        ? "已允许后台运行，定时与录制更可靠"
                        : "后台运行还没放行，定时任务可能被系统延迟");
                break;
            case "exact_alarm":
                ui.toast(ScheduleManager.canExact(this)
                        ? "精确闹钟已允许，定时将准时执行"
                        : "未允许精确闹钟，定时可能延迟几分钟");
                break;
            default:
                break;
        }
        probePage.updateServiceStatus();
    }

    /** Apple 底部操作表：图标 + 文字行，危险项红色。 */
    void showActionSheet(String title, String[] labels, int[] icons,
                         int dangerIndex, java.util.function.IntConsumer onPick) {
        AppleDialog.sheet(this, title, null, labels, icons, dangerIndex,
                index -> onPick.accept(index));
    }

    /** 卡片右上「更多操作」：统一标题 + 当前条目名作副标题。 */
    void showMoreMenu(String itemName, String[] labels, int[] icons,
                      int dangerIndex, java.util.function.IntConsumer onPick) {
        AppleDialog.sheet(this, "更多操作", itemName, labels, icons, dangerIndex,
                index -> onPick.accept(index));
    }

    /** 可见的「…」菜单按钮：40dp 浅底圆角块，替代透明小点。 */
    ImageView moreButton(String description, View.OnClickListener listener) {
        ImageView button = new ImageView(this);
        button.setImageResource(R.drawable.ic_more);
        button.setColorFilter(palette.secondary);
        button.setContentDescription(description);
        button.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        button.setBackground(ui.pressable(palette.fill, 12, 0xA6));
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40));
        params.gravity = Gravity.CENTER_VERTICAL;
        button.setLayoutParams(params);
        return button;
    }

    // ---------- 录制结束命名保存 ----------

    void maybeShowSaveRecordingDialog() {
        Flow pending = RecordingSession.pendingFlow();
        if (pending == null || saveDialogShowing || isFinishing()) {
            return;
        }
        saveDialogShowing = true;
        ArrayList<Flow> existingFlows = new ArrayList<>(FlowStore.loadFlows(this));
        ArrayList<String> existingNames = new ArrayList<>();
        for (Flow flow : existingFlows) {
            existingNames.add(flow.name);
        }
        String defaultName = NameLogic.defaultName("流程", existingNames,
                System.currentTimeMillis());
        EditText input = editText(defaultName);
        input.setSelectAllOnFocus(true);
        LinearLayout custom = new LinearLayout(this);
        custom.setOrientation(LinearLayout.VERTICAL);
        custom.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)));
        final ArrayList<FlowFolder> saveFolders =
                new ArrayList<>(FlowStore.loadFolders(this));
        final String[] saveFolderId = {pending.folderId == null ? "" : pending.folderId};
        String initialFolderName = "流程页面";
        boolean pendingFolderFound = saveFolderId[0].isEmpty();
        for (FlowFolder folder : saveFolders) {
            if (folder.id.equals(saveFolderId[0])) {
                initialFolderName = folder.name;
                pendingFolderFound = true;
                break;
            }
        }
        if (!pendingFolderFound) {
            saveFolderId[0] = "";
        }
        Button location = ui.makeButton();
        location.setTextSize(14);
        location.setText("保存到：" + initialFolderName);
        location.setContentDescription("选择流程保存位置");
        ui.styleGray(location, palette.accentText);
        location.setMinHeight(ui.dp(44));
        location.setMinimumHeight(ui.dp(44));
        location.setOnClickListener(v -> {
            String[] labels = new String[saveFolders.size() + 1];
            int[] icons = new int[labels.length];
            labels[0] = "流程页面";
            icons[0] = R.drawable.ic_flow;
            for (int i = 0; i < saveFolders.size(); i++) {
                labels[i + 1] = saveFolders.get(i).name;
                icons[i + 1] = R.drawable.ic_folder;
            }
            AppleDialog.sheet(this, "保存位置", null, labels, icons, -1, which -> {
                saveFolderId[0] = which == 0 ? "" : saveFolders.get(which - 1).id;
                location.setText("保存到：" + labels[which]);
            });
        });
        LinearLayout.LayoutParams locationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(44));
        locationParams.topMargin = ui.dp(10);
        custom.addView(location, locationParams);
        AppleDialog.alert(this, "保存流程",
                "录了 " + pending.steps.size() + " 步，给这个流程起个名字", custom,
                new String[]{"继续录制", "保存", "放弃"},
                new int[]{AppleDialog.BTN_NORMAL, AppleDialog.BTN_BOLD,
                        AppleDialog.BTN_DESTRUCTIVE},
                index -> {
                    saveDialogShowing = false;
                    if (index == 0) {
                        Flow resume = RecordingSession.takePendingForResume();
                        ui.toast("继续录制");
                        flowPage.startRecordingFlow(resume);
                    } else if (index == 1) {
                        String name = NameLogic.normalize(input.getText().toString());
                        if (name.isEmpty()) {
                            name = defaultName;
                        }
                        if (NameLogic.contains(existingNames, name)) {
                            ui.toast("已存在同名流程「" + name + "」，换一个名称");
                            maybeShowSaveRecordingDialog();
                            return;
                        }
                        pending.name = name;
                        pending.folderId = saveFolderId[0];
                        pending.touch();
                        flows.clear();
                        flows.addAll(FlowStore.loadFlows(this));
                        flows.add(0, pending);
                        flowPage.saveFlows();
                        RecordingSession.clearPending(this);
                        openFlow = pending;
                        flowPage.openFolderId = pending.folderId;
                        OpLog.info(this, "录制保存为流程「" + pending.name + "」");
                        ui.toast("已保存流程「" + pending.name + "」");
                        showTab(TAB_FLOW);
                    } else {
                        AppleDialog.confirm(this, "放弃这次录制？",
                                "「" + pending.steps.size() + " 步」将被丢弃，无法恢复。",
                                "取消", "放弃", true, () -> {
                                    RecordingSession.clearPending(this);
                                    OpLog.warn(this, "放弃本次录制（" + pending.steps.size() + " 步）");
                                    ui.toast("已放弃这次录制");
                                    showTab(TAB_FLOW);
                                });
                    }
                });
    }

    // ---------- 回放发起 ----------

    /** 回放前收集变量（含密码掩码），确认后切后台执行，悬浮窗显示进度。 */
    void startReplay(String title, java.util.List<FlowStep> steps) {
        if (steps.isEmpty()) {
            ui.toastLong("没有可回放的步骤（步骤可能都被禁用了）");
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
            Map<String, EditText> inputs = new HashMap<>();
            List<FlowVariable> managedVariables = FlowStore.loadVariables(this);
            for (String name : vars) {
                FlowVariable managed = VariableLogic.find(managedVariables, name);
                boolean isPassword = "password".equals(name);
                TextView label = ui.text(
                        "${" + name + "}" + (managed == null && !isPassword ? "（未定义）" : ""),
                        13, R.color.ui_secondary,
                        WEIGHT_MEDIUM);
                label.setTypeface(Typeface.MONOSPACE);
                if (managed == null && !isPassword) {
                    label.setTextColor(palette.red);
                }
                if (content.getChildCount() > 0) {
                    content.addView(ui.withTop(label, 10));
                } else {
                    content.addView(label);
                }
                EditText input = editText(isPassword ? ""
                        : managed == null ? "" : managed.value);
                input.setHint(isPassword ? "输入密码（仅本次回放使用）" : "输入变量值");
                input.setHintTextColor(palette.tertiary);
                if (isPassword) {
                    input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
                }
                inputs.put(name, input);
                content.addView(ui.withTop(input, 4), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)));
            }
            AppleDialog.alert(this, "回放「" + title + "」",
                    "变量值来自「变量管理」，本次可修改、不会写回；password 不保存。", content,
                    new String[]{"取消", "开始回放"},
                    new int[]{AppleDialog.BTN_NORMAL, AppleDialog.BTN_BOLD},
                    index -> {
                        if (index == 1) {
                            Map<String, String> values = new HashMap<>();
                            for (Map.Entry<String, EditText> entry : inputs.entrySet()) {
                                values.put(entry.getKey(), entry.getValue().getText().toString());
                            }
                            launchReplay(title, steps, values);
                        } else {
                            ui.toast("已取消回放");
                        }
                    });
        }));
    }

    void launchReplay(String title, java.util.List<FlowStep> steps,
                      Map<String, String> values) {
        if (UiProbeService.startReplay(title, steps, values)) {
            ui.toast("开始回放「" + title + "」，悬浮窗可暂停/停止");
            moveTaskToBack(true);
        } else {
            ui.toastLong("回放启动失败：请确认无障碍已开启且没有回放/录制进行中");
        }
    }

    java.util.List<FlowStep> enabledSteps(Flow flow) {
        ArrayList<FlowStep> result = new ArrayList<>();
        for (FlowStep step : flow.steps) {
            if (step.enabled) {
                result.add(step);
            }
        }
        return result;
    }

    // ---------- 工作流页签（引用组合）与定时任务 ----------

    // ---------- 定时任务 ----------

    View buildScheduleList() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(ui.text("编排", 22, R.color.ui_text, WEIGHT_MEDIUM));
        page.addView(ui.withTop(workflowPage.segmentBar(), 14));
        page.addView(ui.withTop(ui.text("到点自动执行流程或编排，失败会在悬浮窗提示重试",
                14, R.color.ui_secondary, WEIGHT_REGULAR), 8));

        if (!ScheduleManager.canExact(this)) {
            LinearLayout banner = ui.card();
            banner.addView(ui.text("精确闹钟未允许", 15, R.color.ui_text, WEIGHT_MEDIUM));
            banner.addView(ui.withTop(ui.text("定时可能延迟几分钟执行。允许后回来会自动检测。",
                    13, R.color.ui_secondary, WEIGHT_REGULAR), 4));
            Button button = ui.makeButton();
            button.setText("去允许精确闹钟");
            ui.stylePill(button, true);
            button.setMinimumHeight(ui.dp(44));
            button.setOnClickListener(v -> {
                pendingPermission = "exact_alarm";
                try {
                    startActivity(new Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            android.net.Uri.parse("package:" + getPackageName())));
                } catch (RuntimeException e) {
                    ui.toastLong("请到系统设置里允许本应用设置精确闹钟");
                }
            });
            banner.addView(ui.withTop(button, 12));
            page.addView(ui.withTop(banner, 14));
        }
        if (!probePage.isIgnoringBatteryOptimizations()) {
            LinearLayout banner = ui.card();
            banner.addView(ui.text("后台运行可能被限制", 15, R.color.ui_text, WEIGHT_MEDIUM));
            banner.addView(ui.withTop(ui.text("小米等系统可能延迟或拦截定时回放。"
                    + "建议允许忽略电池优化，并在应用设置里开启自启动。",
                    13, R.color.ui_secondary, WEIGHT_REGULAR), 4));
            Button button = ui.makeButton();
            button.setText("去放行后台运行");
            ui.stylePill(button, false);
            button.setOnClickListener(v -> {
                pendingPermission = "battery";
                probePage.openBatterySettings();
            });
            banner.addView(ui.withTop(button, 12));
            page.addView(ui.withTop(banner, 12));
        }

        java.util.List<ScheduleTask> tasks = FlowStore.loadSchedules(this);
        if (tasks.isEmpty()) {
            LinearLayout empty = ui.card();
            TextView emptyText = ui.text("还没有定时任务\n到流程或编排详情点「定时」，"
                    + "选一次性、每天或间隔重复，到时自动执行。",
                    14, R.color.ui_secondary, WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.25f);
            empty.addView(emptyText);
            page.addView(ui.withTop(empty, 14));
        }
        for (ScheduleTask task : tasks) {
            page.addView(buildScheduleCard(task, tasks));
        }
        return flowPage.scrollPage(page);
    }

    View buildScheduleCard(ScheduleTask task, java.util.List<ScheduleTask> tasks) {
        LinearLayout item = ui.card();
        LinearLayout titleRow = ui.row();
        TextView scheduleTitle = ui.text(task.targetName, 17, R.color.ui_text, WEIGHT_BOLD);
        scheduleTitle.setSingleLine(true);
        scheduleTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(scheduleTitle,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch toggle = new Switch(this);
        toggle.setChecked(task.enabled);
        toggle.setContentDescription("定时任务「" + task.targetName + "」开关");
        ColorStateList track = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{palette.green, palette.fill});
        toggle.setTrackTintList(track);
        toggle.setThumbTintList(ColorStateList.valueOf(0xFFFFFFFF));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            task.enabled = checked;
            FlowStore.saveSchedules(this, tasks);
            long next = ScheduleManager.schedule(this, task);
            ui.toast(checked
                    ? "已开启定时，下次 " + formatDateTime(next)
                    : "已关闭定时「" + task.targetName + "」");
            workflowPage.rebuildWorkflowView();
        });
        titleRow.addView(toggle);
        titleRow.addView(moreButton("定时任务「" + task.targetName + "」的更多操作", v -> {
            String[] labels = {"立即执行一次", "删除"};
            int[] icons = {R.drawable.ic_play, R.drawable.ic_clear};
            showMoreMenu(task.targetName, labels, icons, 1, which -> {
                if (which == 0) {
                    runScheduleNow(task);
                } else {
                    AppleDialog.confirm(this, "删除定时任务？",
                            "「" + task.targetName + "」的定时将被删除，流程/编排本身不受影响。",
                            "取消", "删除", true, () -> {
                                ScheduleManager.cancel(this, task.id);
                                tasks.remove(task);
                                FlowStore.saveSchedules(this, tasks);
                                ui.toast("已删除定时任务");
                                workflowPage.rebuildWorkflowView();
                            });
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
        TextView metaView = ui.text(meta, 13, R.color.ui_secondary, WEIGHT_REGULAR);
        metaView.setLineSpacing(0, 1.2f);
        item.addView(ui.withTop(metaView, 4));
        return ui.withTop(item, 12);
    }

    void runScheduleNow(ScheduleTask task) {
        ensureAccessibility(() -> ensureOverlay(() -> {
            if (UiProbeService.startScheduledReplay(this, task)) {
                ui.toast("开始执行「" + task.targetName + "」");
                moveTaskToBack(true);
            } else {
                ui.toastLong("执行失败：目标不存在或已有回放进行中");
            }
        }));
    }

    /** 创建定时：一次性 / 每天 / 间隔重复。 */
    void showScheduleDialog(String targetType, String targetId, String targetName) {
        String[] labels = {"一次性（选日期时间）", "每天固定时间", "间隔重复"};
        int[] icons = {R.drawable.ic_clock, R.drawable.ic_clock, R.drawable.ic_retry};
        showActionSheet("给「" + targetName + "」设定时", labels, icons, -1, which -> {
            if (which == 0) {
                Calendar now = Calendar.getInstance();
                new android.app.DatePickerDialog(this, (view, year, month, day) -> {
                    Calendar cur = Calendar.getInstance();
                    new android.app.TimePickerDialog(this, (timeView, hour, minute) -> {
                        Calendar cal = Calendar.getInstance();
                        cal.set(year, month, day, hour, minute, 0);
                        cal.set(Calendar.MILLISECOND, 0);
                        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
                            ui.toastLong("时间已过去，请选未来的时间");
                            return;
                        }
                        createSchedule(targetType, targetId, targetName,
                                ScheduleTask.MODE_ONCE, cal.getTimeInMillis(), hour, minute, 60);
                    }, cur.get(Calendar.HOUR_OF_DAY), cur.get(Calendar.MINUTE), true).show();
                }, now.get(Calendar.YEAR), now.get(Calendar.MONTH),
                        now.get(Calendar.DAY_OF_MONTH)).show();
            } else if (which == 1) {
                Calendar now = Calendar.getInstance();
                new android.app.TimePickerDialog(this, (timeView, hour, minute) ->
                        createSchedule(targetType, targetId, targetName,
                                ScheduleTask.MODE_DAILY, 0, hour, minute, 60),
                        now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true).show();
            } else {
                promptText("间隔分钟数", "60", value -> {
                    int minutes;
                    try {
                        minutes = Integer.parseInt(value);
                    } catch (NumberFormatException e) {
                        ui.toastLong("请输入数字分钟数");
                        return;
                    }
                    if (minutes < 1) {
                        ui.toastLong("间隔至少 1 分钟");
                        return;
                    }
                    createSchedule(targetType, targetId, targetName,
                            ScheduleTask.MODE_INTERVAL,
                            System.currentTimeMillis() + minutes * 60_000L, 0, 0, minutes);
                });
            }
        });
    }

    void createSchedule(String targetType, String targetId, String targetName,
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
        ui.toastLong(message);
        workflowSegment = 1;
        openWorkflow = null;
        showTab(TAB_WORKFLOW);
    }

    void requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 41);
        }
    }

    String formatDateTime(long millis) {
        if (millis <= 0) {
            return "—";
        }
        return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }

    interface TextCallback {
        void onText(String value);
    }

    void promptText(String title, String initial, TextCallback callback) {
        AppleDialog.prompt(this, title, initial, callback::onText);
    }

    EditText editText(String value) {
        return AppleDialog.editText(this, value, null, false);
    }

    String formatTime(long millis) {
        if (millis <= 0) {
            return "";
        }
        return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }

    // ---------- 无障碍提醒（标题下方单行浅琥珀，不抢标题层级） ----------

    LinearLayout buildA11yBanner() {
        LinearLayout banner = ui.row();
        banner.setMinimumHeight(ui.dp(52));
        banner.setPadding(ui.dp(10), ui.dp(6), ui.dp(12), ui.dp(6));
        banner.setBackground(ui.outlined(palette.amberSoft, 18,
                ui.withAlpha(palette.amber, 0x33)));
        banner.setContentDescription("无障碍权限未开启，点此去开启");
        FrameLayout iconBox = new FrameLayout(this);
        a11yHalo = new View(this);
        a11yHalo.setBackground(ui.circle(ui.withAlpha(palette.amber, 0x66)));
        FrameLayout.LayoutParams haloParams = new FrameLayout.LayoutParams(
                ui.dp(36), ui.dp(36), Gravity.CENTER);
        iconBox.addView(a11yHalo, haloParams);
        a11yBannerIcon = new ImageView(this);
        a11yBannerIcon.setImageResource(R.drawable.ic_warning);
        a11yBannerIcon.setColorFilter(palette.amber);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(
                ui.dp(19), ui.dp(19), Gravity.CENTER);
        iconBox.addView(a11yBannerIcon, iconParams);
        banner.addView(iconBox, new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)));
        a11yBannerText = ui.text("无障碍未开启，探查与录制暂不可用",
                13.5f, R.color.ui_secondary, WEIGHT_MEDIUM);
        a11yBannerText.setSingleLine(true);
        a11yBannerText.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(ui.dp(8));
        banner.addView(a11yBannerText, textParams);
        TextView go = ui.text("去开启 ›", 12.5f, R.color.ui_text, WEIGHT_MEDIUM);
        go.setTextColor(palette.amber);
        go.setSingleLine(true);
        banner.addView(go);
        banner.setOnClickListener(v -> {
            OpLog.warn(this, "点击无障碍横幅，跳转系统无障碍设置");
            pendingPermission = "accessibility";
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (RuntimeException e) {
                ui.toastLong("无法打开无障碍设置，请到系统设置中手动开启");
            }
        });
        banner.setVisibility(View.GONE);
        return banner;
    }

    /** 权限提示呼吸：仅图标光晕与图标轻微缩放，周期 2.8s；系统关闭动画时静止。 */
    void startBannerBreath() {
        if (a11yHalo == null || (a11yBreath != null && a11yBreath.isRunning())) {
            return;
        }
        float scale = 1f;
        try {
            scale = Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        } catch (RuntimeException ignored) {
            // 读取失败按默认开启动画处理。
        }
        if (scale <= 0f) {
            a11yHalo.setAlpha(0.42f);
            return;
        }
        a11yBreath = ValueAnimator.ofFloat(0f, 1f);
        a11yBreath.setDuration(2800);
        a11yBreath.setRepeatMode(ValueAnimator.REVERSE);
        a11yBreath.setRepeatCount(ValueAnimator.INFINITE);
        a11yBreath.setInterpolator(new AccelerateDecelerateInterpolator());
        a11yBreath.addUpdateListener(animation -> {
            float f = (float) animation.getAnimatedValue();
            float haloScale = 0.86f + 0.26f * f;
            a11yHalo.setScaleX(haloScale);
            a11yHalo.setScaleY(haloScale);
            a11yHalo.setAlpha(0.25f + 0.43f * f);
            if (a11yBannerIcon != null) {
                float iconScale = 1f + 0.045f * f;
                a11yBannerIcon.setScaleX(iconScale);
                a11yBannerIcon.setScaleY(iconScale);
            }
        });
        a11yBreath.start();
    }

    void stopBannerBreath() {
        if (a11yBreath != null) {
            a11yBreath.cancel();
            a11yBreath = null;
        }
        if (a11yHalo != null) {
            a11yHalo.setAlpha(0.42f);
            a11yHalo.setScaleX(1f);
            a11yHalo.setScaleY(1f);
        }
        if (a11yBannerIcon != null) {
            a11yBannerIcon.setScaleX(1f);
            a11yBannerIcon.setScaleY(1f);
        }
    }

    /** 横幅随无障碍状态显隐；状态变化时给提示并记日志。 */
    void updateA11yBanner(boolean alreadyToasted) {
        if (a11yBanner == null) {
            return;
        }
        boolean enabled = probePage.isServiceEnabled();
        boolean visible = AppSettings.bannerVisible(enabled);
        a11yBanner.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            startBannerBreath();
        } else {
            stopBannerBreath();
        }
        probePage.rebuildStatusCards();
        if (lastA11yEnabled != null && !lastA11yEnabled && enabled) {
            OpLog.info(this, "无障碍权限已开启");
            if (!alreadyToasted) {
                ui.toast("无障碍已开启，可以探查和录制了");
            }
        } else if (lastA11yEnabled != null && lastA11yEnabled && !enabled) {
            OpLog.warn(this, "无障碍权限被关闭");
        }
        lastA11yEnabled = enabled;
    }

    // ---------- 文案：更新日志 / 开源许可 ----------

    static final String CHANGELOG_TEXT =
            "v2.16.0（2026-12-26）\n"
            + "· 添加步骤搜索框与分类树样式统一；多选项改为分段控件\n"
            + "· 流程代码/条件输入改为深色 IDE 编辑器，支持语法着色和代码片段提示\n"
            + "· 流程、编排按名称排序并支持搜索；文件夹内右键只显示匹配流程\n"
            + "· 调整步骤属性行缩进；框架导出适配 BasePage 与 Appium 6 API\n\n"
            + "v2.15.1（2026-12-26）\n"
            + "· 添加步骤搜索框改为带图标描边卡片；分类树按钮使用分段控件样式与展开箭头，动作子项改为浅强调色胶囊，不再像禁用状态\n\n"
            + "v2.15.0（2026-12-26）\n"
            + "· 回放结束悬浮窗不再显示完成提示，并自动收起为悬浮球\n"
            + "· 悬浮窗回放流程超过 2 条显示滚动条，可滚动选择\n"
            + "· 单流程导出与批量导出一致为 zip 压缩包，不再进入代码导出页面\n"
            + "· 添加步骤后保持滚动位置；动作类型改为彩色圆角标签；横线下只保留必要参数\n"
            + "· 点击步骤可重新编辑坐标，删除后同步清理 bounds 与卡片位置显示\n"
            + "· 补全 59 个动作组件及关键参数编辑、JSON 持久化、回放与导出支持\n"
            + "· 探查页控件支持按文本、资源 ID、描述、类名等属性搜索\n"
            + "· 添加步骤改为分类折叠树，一次只展开一个分类，并支持搜索步骤\n"
            + "· 子流程引用改为选择本机已有流程；卡片参数改为「属性名：属性值」显示\n\n"
            + "v2.14.0（2026-12-26）\n"
            + "· 拖动步骤/编排引用显示虚线占位与卡片让位，滚动位置保持，不再跳回顶部\n"
            + "· 回放结束后悬浮窗自动收起为悬浮球，结果提示保留\n"
            + "· 导出定位顺序改为资源 ID → 无障碍描述 → XPath → 文本\n"
            + "· 流程/文件夹/工作流新建与重命名防同名，默认名称为类型-HHmmss\n"
            + "· 工作流新建弹窗恢复「工作流名称」，默认名以「工作流」开头\n\n"
            + "v2.13.1（2026-12-26）\n"
            + "· 修复拖动步骤/编排引用松手后闪崩：改为事件分发结束后再重建页面\n"
            + "· 修复流程拖入文件夹松手后闪崩：拖拽回调不再同步移除视图\n"
            + "· 拖动取消不提交排序；松开后恢复滚动接管；撤销使用重建后的当前流程对象\n\n"
            + "v2.13.0（2026-12-26）\n"
            + "· 录制默认定位改为 resource-id → 无障碍描述 → 文本，旧流程加载时自动提升 resource-id\n"
            + "· 设置首页增加分类小标题：应用、流程与变量、帮助与隐私、其他\n"
            + "· 新增变量管理：新建、编辑值、重命名并同步流程引用、删除\n"
            + "· 输入步骤可引用 ${变量} / 转为变量，编辑时预览变量值，缺失或格式错误自动标红提示；回放前预填变量值\n\n"
            + "v2.12.0（2026-12-26）\n"
            + "· 文件夹批量导出改为 zip 压缩包，保留 pages/、testcases/、README.md 结构\n"
            + "· 导出文件按扩展名设置 MIME，.py / .md / .zip 不再显示为 TXT\n"
            + "· 文件夹更多操作新增「导出」「查看导出文件」；导出目录快捷打开 Download/UiProbe\n\n"
            + "v2.11.0（2026-12-26）\n"
            + "· 应用改名「UI探针」，仓库名同步为 uiprobe\n"
            + "· 设置新增「使用说明」：权限、探查、录制、编辑、文件夹、回放、导出均有循环动画示例\n"
            + "· 设置新增「数据与隐私」：说明本机数据、权限用途、密码处理、导出与删除方式\n\n"
            + "v2.10.0（2026-12-26）\n"
            + "· 步骤编辑/添加简化：不再显示无障碍 ID，等待可设秒数，编辑文案改「编辑」\n"
            + "· 提示条去掉 App 图标；悬浮窗出现后探查按钮置灰；批量导出新增「查看导出文件」\n"
            + "· 修复 MIUI 系统插件被误录制为启动应用造成 B 站流程重复启动\n\n"
            + "v2.9.0（2026-12-26）\n"
            + "· 流程文件夹、录制后选保存位置、无压缩下载两个 Python 文件和文件夹批量导出\n"
            + "· 导出代码按流程名生成英文命名；导航「工作流」改「编排」；日志与悬浮窗回放模块调整\n\n"
            + "v2.8.0（2026-12-26）\n"
            + "· 猫猫品牌图标与 3 秒可跳过启动动画；子页面隐藏底部导航\n"
            + "· 定位优先级、普通点击与回车步骤、子页面返回层级完善\n\n"
            + "v2.7.0（2026-12-25）\n"
            + "· 多候选定位：录制自动收集资源ID/描述/文本候选，支持手动追加与调整顺序\n"
            + "· 兜底策略：语义候选失败后按锚点、应用窗口比例、旧像素坐标依次尝试；支持点击后校验\n"
            + "· 换机型或横竖屏变化时，坐标兜底检测方向不一致并提示校准\n"
            + "· Page Object 导出多候选链、锚点/窗口比例兜底和校验等待\n\n"
            + "v2.6.1（2026-12-25）\n"
            + "· 系统返回键逐级返回流程详情、自动化代码页、编排详情和设置子页，并兼容 Android 13+ 返回手势\n"
            + "· 修复录制 BOSS 纯图标搜索入口时点击步骤被静默丢弃；点击编辑支持屏幕百分比坐标兜底，添加步骤新增「点击（坐标）」\n"
            + "· 坐标点击导出为按屏幕比例计算的 mobile: clickGesture\n\n"
            + "v2.6.0（2026-12-25）\n"
            + "· 新增「导出自动化代码」：保留 JSON 导出，生成 Page Object、pytest、配置与文件路径说明\n"
            + "· 面板独立窗口：打开面板不移动悬浮球；手动拖到边缘吸附并折叠；回放期间不自动贴边\n"
            + "· 探查控件名单行省略；定位抽屉移除文本内容/组件类型；设置页关于页重组与边距修正\n"
            + "· 主题页移除图标风格，新增面板不透明度与真实气泡/面板预览\n\n"
            + "v2.5.3（2026-12-25）\n"
            + "· 悬浮窗点击「开始录制」或「停止」后立即贴边收起，避免面板遮挡目标应用\n\n"
            + "v2.5.2（2026-12-25）\n"
            + "· 修复回放点击回归：普通点击恢复全节点查找，输入框上的点击与输入步骤才使用可编辑节点与稳定属性\n"
            + "· 录制时跳过输入法窗口造成的假启动和 0px 滚动；没有定位也没有坐标的空点击不再写入流程\n"
            + "· 旧流程回放前自动清理输入法假启动、同应用重复启动、空点击和 0px 滚动（不修改已保存流程）\n\n"
            + "v2.5.1（2026-12-25）\n"
            + "· 修复定位抽屉被系统默认浮窗主题压成窄竖条：内容视图显示后重新应用全宽与底部布局\n"
            + "· 启动应用后自动追加「等待同意打开 APP」等待步骤（3 秒）；"
            + "旧流程回放时自动补等待，不修改已保存流程数据\n"
            + "· 修复输入步骤定位：不再使用录制时刚输入的内容作为定位值；"
            + "输入框优先 resource-id / 内容描述，旧流程回放做兼容兜底，并支持输入法窗口节点\n\n"
            + "v2.5.0（2026-12-25）\n"
            + "· 页面体系重构：无障碍提醒固定到应用壳顶部、各页不再重复挂载；"
            + "主页面标题收紧为 22 Medium，统一 16dp 页面边距和 14dp 副题；"
            + "无障碍未开启时状态条不再重复显示\n"
            + "· 弹窗与更多操作重做：24 圆角左对齐 Alert、48 高圆角按钮；"
            + "操作表改为标题 + 条目名、左对齐图标分组列表，危险项独立分组；"
            + "更多按钮改为 40dp 方形浅底\n"
            + "· 定位与代码抽屉：控件卡右上「定位」打开最简 XPath / UiSelector、"
            + "完整祖先层级、单属性复制和 Python 代码三页签；支持上一项/下一项及复制反馈\n"
            + "· 回放启动修复：新录制重置前台包并记录启动应用步骤；"
            + "Android 11+ 清单增加 MAIN + LAUNCHER 查询，回放可发现目标应用\n\n"
            + "v2.4.1（2026-12-25）\n"
            + "· 修复点击「开始录制」或展开录制悬浮面板时闪崩、"
            + "系统提示「无障碍服务出现故障」：全部 34 个 Iconsax Bulk 图标的矢量路径"
            + "按 Android 解析规则规范化，弧线参数与 0/1 标记逐个空格分隔\n"
            + "· 图标加载增加异常兜底：单个坏图标只降级为纯文字按钮，不再拖垮主线程与无障碍服务\n"
            + "· 修复悬浮球贴边半隐藏后点不开面板：按下即移动窗口导致点击被误判为拖动，"
            + "改为真正拖动后才取消贴边\n"
            + "· 六类静态审查新增 2 条规则（共 105 条）：全部 VectorDrawable 路径严格语法校验、"
            + "图标加载异常兜底检查\n\n"
            + "v2.4.0（2026-12-24）\n"
            + "· 按《海投助手设计规范》v2.17.0 + Apple HIG 重设计：浅色 #F4F6FB / 深色 #0B0E14，"
            + "卡片与按钮圆角 14，弹窗 22，分段控件 12/10，六套主题预设（雾蓝/黛青/暮紫/松石/琥珀/石墨）\n"
            + "· 字体层级 34 / 22 / 17 / 15 / 13 / 12 / 11，按钮 16 SemiBold，列表行 17/13，最小触控 44dp\n"
            + "· 探查页控件改高卡片：名称、值、属性五行全部换行不截断，"
            + "标题与控件列表同处一条滚动，直接下滑连续查看\n"
            + "· 悬浮窗重排：玻璃面板（限高屏高 60% 内部滚动），胶囊分段「探查 / 录制」，"
            + "全宽主按钮 + 等宽灰底次按钮，录制计时器 + 暂停/停止 + 撤销一步\n"
            + "· 无障碍提醒移到大标题下方：52 高单行浅橙提示条，仅图标光晕呼吸不抢标题层级\n"
            + "· 弹窗与操作表统一规范：居中卡片 Alert（圆角 22、正文滚动上限 420dp、破坏性红色）"
            + " + 底部操作表 + 删除/清空/放弃二次确认\n"
            + "· 设置页重写：分组内嵌列表、日志搜索/分段/计数、主题页六套预设与恢复默认；"
            + "开源协议选用 Apache-2.0，许可页含 Apache 摘要、图标许可、隐私说明，可离线查看协议全文\n"
            + "· 图标全套换 Iconsax Free Bulk 双色填充风格\n\n"
            + "v2.3.1（2026-12-24）\n"
            + "· 全页面结构重构：MainActivity 拆为四个页面类 + UiKit；OpLog 兼容 minSdk 26\n"
            + "· 六类测试规范与每轮构建/测试简洁报告\n\n"
            + "v2.3.0（2026-12-24）\n"
            + "· 全页面设计整改、状态改紧凑一行条、悬浮窗呼吸光晕小球与 5 秒贴边\n\n"
            + "v2.2.0（2026-12-24）\n"
            + "· 无障碍未开启时顶部横幅；设置页；主题与气泡不透明度\n\n"
            + "v2.1.0（2026-12-24）\n"
            + "· 呼吸悬浮球双模块、冻结探查、回放、定时任务、编排引用组合\n\n"
            + "v2.0.0（2026-12-24）\n"
            + "· 悬浮窗录制全部动作、流程库、五种定位编辑、草稿恢复\n\n"
            + "v1.2.0\n"
            + "· 控件探查：名称/值/resource-id/bounds 与局部截图，复制 Appium 定位信息";

    static final String LICENSE_TEXT =
            "UI探针（UiProbe）\n"
            + "开发者：JunAn\n"
            + "Gitee：https://gitee.com/lyh53/uiprobe\n\n"
            + "本应用以 Apache License 2.0 开源发布，"
            + "允许商用、修改与再分发；需保留版权与许可声明，"
            + "修改过的文件注明改动，并附带 NOTICE 文件。\n\n"
            + "本应用图标采用 Iconsax Free 的 Bulk 双色填充风格"
            + "（24px 网格、实色主体 + 40% 底色层次），"
            + "依据 Iconsax Free License 使用，特此保留许可说明与致谢。\n"
            + "Iconsax: https://iconsax.io\n\n"
            + "本应用为本地工具：流程、日志与设置仅保存在本机，不上传任何数据；"
            + "密码输入只记录变量占位，不保存明文。";

    final class NodeAdapter extends ArrayAdapter<UiNode> {
        NodeAdapter() {
            super(MainActivity.this, 0, rows);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            RowHolder holder;
            if (convertView == null) {
                LinearLayout wrapper = new LinearLayout(MainActivity.this);
                wrapper.setOrientation(LinearLayout.VERTICAL);
                wrapper.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(12));
                // 卡片内新增「定位」按钮后，仍让 ListView 接收整行点击复制。
                wrapper.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);

                LinearLayout card = new LinearLayout(MainActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(11));
                card.setBackground(ui.cardBackground());
                wrapper.addView(card, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout top = new LinearLayout(MainActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.TOP);
                FrameLayout cropBox = new FrameLayout(MainActivity.this);
                GradientDrawable cropBg = ui.round(palette.fill, 10);
                cropBg.setStroke(Math.max(1, ui.dp(0.5f)), palette.separator);
                cropBox.setBackground(cropBg);
                cropBox.setClipToOutline(true);
                NodeCropView crop = new NodeCropView(MainActivity.this);
                cropBox.addView(crop, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                LinearLayout.LayoutParams cropParams = new LinearLayout.LayoutParams(
                        ui.dp(94), ui.dp(56));
                top.addView(cropBox, cropParams);

                LinearLayout main = new LinearLayout(MainActivity.this);
                main.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams mainParams = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                mainParams.setMarginStart(ui.dp(12));
                TextView title = ui.text("", 17, R.color.ui_text, WEIGHT_BOLD);
                title.setLetterSpacing(-0.01f);
                title.setSingleLine(true);
                title.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout titleRow = new LinearLayout(MainActivity.this);
                titleRow.setOrientation(LinearLayout.HORIZONTAL);
                titleRow.setGravity(Gravity.TOP);
                titleRow.addView(title, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                Button locatorButton = ui.makeButton();
                locatorButton.setText("定位");
                locatorButton.setTextSize(13);
                locatorButton.setMinWidth(0);
                locatorButton.setMinimumWidth(0);
                locatorButton.setMinHeight(ui.dp(44));
                locatorButton.setMinimumHeight(ui.dp(44));
                locatorButton.setPadding(ui.dp(10), 0, ui.dp(10), 0);
                locatorButton.setTextColor(palette.accentText);
                locatorButton.setTypeface(MEDIUM_TYPEFACE);
                locatorButton.setBackground(ui.pressable(palette.tonal, 12, 0xB3));
                LinearLayout.LayoutParams locatorParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(44));
                locatorParams.setMarginStart(ui.dp(8));
                titleRow.addView(locatorButton, locatorParams);
                main.addView(titleRow);
                TextView value = ui.text("", 15, R.color.ui_secondary, WEIGHT_REGULAR);
                value.setMaxLines(2);
                value.setEllipsize(TextUtils.TruncateAt.END);
                main.addView(ui.withTop(value, 2));
                LinearLayout chips = new LinearLayout(MainActivity.this);
                chips.setOrientation(LinearLayout.HORIZONTAL);
                TextView chipClick = chip("可点击", true);
                TextView chipEdit = chip("可输入", true);
                TextView chipClass = chip("", false);
                chips.addView(chipClick);
                LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                chipParams.setMarginStart(ui.dp(6));
                chips.addView(chipEdit, chipParams);
                LinearLayout.LayoutParams chipClassParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                chipClassParams.setMarginStart(ui.dp(6));
                chips.addView(chipClass, chipClassParams);
                main.addView(ui.withTop(chips, 7));
                top.addView(main, mainParams);
                card.addView(top);

                View attrDivider = new View(MainActivity.this);
                attrDivider.setBackgroundColor(palette.separator);
                LinearLayout.LayoutParams attrDividerParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(0.5f)));
                attrDividerParams.topMargin = ui.dp(11);
                card.addView(attrDivider, attrDividerParams);

                LinearLayout attrs = new LinearLayout(MainActivity.this);
                attrs.setOrientation(LinearLayout.VERTICAL);
                attrs.setPadding(0, ui.dp(3), 0, ui.dp(3));
                TextView idVal = attrRow(attrs, "资源 ID", true);
                TextView clsVal = attrRow(attrs, "类名", true);
                TextView boundsVal = attrRow(attrs, "位置", true);
                TextView clickVal = attrRow(attrs, "可点击", false);
                TextView editVal = attrRow(attrs, "可输入", false);
                card.addView(attrs);

                View footDivider = new View(MainActivity.this);
                footDivider.setBackgroundColor(palette.separator);
                LinearLayout.LayoutParams footDividerParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(0.5f)));
                footDividerParams.topMargin = ui.dp(6);
                card.addView(footDivider, footDividerParams);
                LinearLayout foot = new LinearLayout(MainActivity.this);
                foot.setOrientation(LinearLayout.HORIZONTAL);
                foot.setPadding(0, ui.dp(7), 0, 0);
                TextView footHint = ui.text("点按复制完整信息", 12, R.color.ui_tertiary,
                        WEIGHT_REGULAR);
                foot.addView(footHint, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView footIndex = ui.text("", 12, R.color.ui_tertiary, WEIGHT_REGULAR);
                foot.addView(footIndex);
                card.addView(foot);

                holder = new RowHolder(cropBox, crop, title, value, chipClick, chipEdit,
                        chipClass, idVal, clsVal, boundsVal, clickVal, editVal,
                        footIndex, locatorButton);
                wrapper.setTag(holder);
                convertView = wrapper;
            } else {
                holder = (RowHolder) convertView.getTag();
            }

            UiNode node = getItem(position);
            if (node == null) {
                return convertView;
            }

            UiSnapshot.State state = currentState;
            boolean cropVisible = state != null && probePage.showCrop(state, node);
            holder.cropBox.setVisibility(cropVisible ? View.VISIBLE : View.GONE);
            if (cropVisible) {
                holder.crop.setData(state.screenshot, state.screenWidth, state.screenHeight, node);
            } else {
                holder.crop.clear();
            }

            String title = !node.name.isEmpty() ? node.name
                    : !node.label.isEmpty() ? node.label : node.value;
            holder.title.setText(title);
            String value = node.value.isEmpty() ? "—" : node.value;
            holder.value.setText(getString(R.string.value_line, value));
            holder.chipClick.setVisibility(node.clickable ? View.VISIBLE : View.GONE);
            holder.chipEdit.setVisibility(node.editable ? View.VISIBLE : View.GONE);
            String shortClass = node.className.isEmpty() ? ""
                    : node.className.substring(node.className.lastIndexOf('.') + 1);
            holder.chipClass.setVisibility(shortClass.isEmpty() ? View.GONE : View.VISIBLE);
            holder.chipClass.setText(shortClass);
            holder.idVal.setText(node.resourceId.isEmpty()
                    ? getString(R.string.id_empty) : node.resourceId);
            holder.clsVal.setText(node.className.isEmpty() ? "—" : node.className);
            holder.boundsVal.setText(node.boundsText());
            holder.clickVal.setText(node.clickable ? "是" : "否");
            holder.editVal.setText(node.editable ? "是" : "否");
            holder.footIndex.setText((position + 1) + " / " + rows.size());
            holder.locatorButton.setContentDescription("查看 " + title + " 的定位候选");
            holder.locatorButton.setOnClickListener(v -> openLocatorSheet(position));
            return convertView;
        }

        private TextView chip(String label, boolean tint) {
            TextView view = new TextView(MainActivity.this);
            view.setText(label);
            view.setTextSize(11);
            view.setTypeface(MEDIUM_TYPEFACE);
            view.setSingleLine(true);
            view.setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2));
            view.setTextColor(tint ? palette.accent : palette.secondary);
            view.setBackground(ui.round(tint ? palette.tonal : palette.fill, 999));
            return view;
        }

        private TextView attrRow(LinearLayout parent, String key, boolean mono) {
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, ui.dp(4), 0, ui.dp(4));
            TextView keyView = new TextView(MainActivity.this);
            keyView.setText(key);
            keyView.setTextSize(13);
            keyView.setTextColor(palette.secondary);
            row.addView(keyView, new LinearLayout.LayoutParams(ui.dp(62),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView valueView = new TextView(MainActivity.this);
            valueView.setTextSize(mono ? 12.5f : 14);
            valueView.setTextColor(palette.text);
            if (mono) {
                valueView.setTypeface(Typeface.MONOSPACE);
            }
            valueView.setLineSpacing(0, 1.1f);
            row.addView(valueView, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            parent.addView(row);
            return valueView;
        }
    }

    void openLocatorSheet(int position) {
        if (position < 0 || position >= rows.size()) {
            return;
        }
        new LocatorSheet(this, new ArrayList<>(rows), position).show();
    }

    private static final class RowHolder {
        final FrameLayout cropBox;
        final NodeCropView crop;
        final TextView title;
        final TextView value;
        final TextView chipClick;
        final TextView chipEdit;
        final TextView chipClass;
        final TextView idVal;
        final TextView clsVal;
        final TextView boundsVal;
        final TextView clickVal;
        final TextView editVal;
        final TextView footIndex;
        final Button locatorButton;

        RowHolder(FrameLayout cropBox, NodeCropView crop, TextView title, TextView value,
                  TextView chipClick, TextView chipEdit, TextView chipClass,
                  TextView idVal, TextView clsVal, TextView boundsVal,
                  TextView clickVal, TextView editVal, TextView footIndex,
                  Button locatorButton) {
            this.cropBox = cropBox;
            this.crop = crop;
            this.title = title;
            this.value = value;
            this.chipClick = chipClick;
            this.chipEdit = chipEdit;
            this.chipClass = chipClass;
            this.idVal = idVal;
            this.clsVal = clsVal;
            this.boundsVal = boundsVal;
            this.clickVal = clickVal;
            this.editVal = editVal;
            this.footIndex = footIndex;
            this.locatorButton = locatorButton;
        }
    }
}
