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

    // 流程页签状态
    FrameLayout contentFrame;
    View probeView;
    View flowView;
    LinearLayout probeTabButton;
    LinearLayout flowTabButton;
    LinearLayout workflowTabButton;
    LinearLayout settingsTabButton;
    LinearLayout a11yBanner;
    ImageView a11yBannerIcon;
    ObjectAnimator bannerBreathing;
    AppSettings settings;
    AppSettings.Palette palette;
    Boolean lastA11yEnabled;
    int settingsSubpage; // 0 设置首页 1 日志 2 主题 3 更新日志 4 开源许可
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
        handleIntent(getIntent());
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
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(probePage.c(R.color.ui_bg));
        a11yBanner = buildA11yBanner();
        LinearLayout.LayoutParams bannerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bannerParams.setMargins(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(2));
        root.addView(a11yBanner, bannerParams);

        FrameLayout frame = new FrameLayout(this);
        contentFrame = new FrameLayout(this);
        probeView = probePage.buildProbeContent();
        contentFrame.addView(probeView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(contentFrame, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        undoBar = buildUndoBar();
        FrameLayout.LayoutParams undoParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        undoParams.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(16));
        frame.addView(undoBar, undoParams);
        root.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View navDivider = new View(this);
        navDivider.setBackgroundColor(palette.separator);
        root.addView(navDivider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(1)));
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundColor(palette.navBg);
        tabBar.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(8));
        probeTabButton = tabButton("探查", TAB_PROBE);
        flowTabButton = tabButton("流程", TAB_FLOW);
        workflowTabButton = tabButton("工作流", TAB_WORKFLOW);
        settingsTabButton = tabButton("设置", TAB_SETTINGS);
        tabBar.addView(probeTabButton, new LinearLayout.LayoutParams(0, ui.dp(52), 1f));
        tabBar.addView(flowTabButton, new LinearLayout.LayoutParams(0, ui.dp(52), 1f));
        tabBar.addView(workflowTabButton, new LinearLayout.LayoutParams(0, ui.dp(52), 1f));
        tabBar.addView(settingsTabButton, new LinearLayout.LayoutParams(0, ui.dp(52), 1f));
        root.addView(tabBar);
        styleTabs();
        return root;
    }

    /**
     * 底部导航项（v2.3.0 整改）：图标在上、文字在下、横排单行，
     * 固定高度 + 单行省略保护，绝不竖排换行（真机截图问题）。
     */
    LinearLayout tabButton(String label, int tab) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(ui.dp(2), ui.dp(4), ui.dp(2), ui.dp(2));
        int iconRes = tab == TAB_PROBE ? R.drawable.ic_probe
                : tab == TAB_FLOW ? R.drawable.ic_flow
                : tab == TAB_WORKFLOW ? R.drawable.ic_workflow
                : R.drawable.ic_settings;
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        item.addView(icon, new LinearLayout.LayoutParams(ui.dp(23), ui.dp(23)));
        TextView text = ui.text(OverlayLogic.tabLabel(label), 11,
                R.color.ui_tertiary, WEIGHT_MEDIUM);
        text.setSingleLine(true);
        text.setMaxLines(1);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        textParams.topMargin = ui.dp(3);
        item.addView(text, textParams);
        item.setContentDescription(label);
        item.setOnClickListener(v -> showTab(tab));
        return item;
    }

    void styleTab(LinearLayout item, boolean selected) {
        if (item == null) {
            return;
        }
        int color = selected ? palette.accent : palette.tertiary;
        ((ImageView) item.getChildAt(0)).setColorFilter(color);
        ((TextView) item.getChildAt(1)).setTextColor(color);
    }

    LinearLayout buildUndoBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(16), ui.dp(8), ui.dp(8), ui.dp(8));
        bar.setBackground(ui.round(probePage.c(R.color.ui_text), 16));
        bar.setElevation(ui.dp(6));
        TextView label = ui.text("", 14, R.color.ui_bg, WEIGHT_REGULAR);
        bar.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button undo = ui.makeButton();
        undo.setText("撤销");
        ui.stylePill(undo, true);
        undo.setOnClickListener(v -> {
            if (undoAction != null) {
                undoAction.run();
                undoAction = null;
            }
            flowPage.hideUndoBar();
        });
        bar.addView(undo);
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























    // ---------- 通用反馈与情境化权限引导（反馈 1/9） ----------



    /** 只在点到需要无障碍的功能时才引导；回来自动检测并提示成功。 */
    void ensureAccessibility(Runnable onReady) {
        if (probePage.isServiceEnabled() && UiProbeService.isRunning()) {
            onReady.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("需要开启无障碍")
                .setMessage("无障碍负责读取控件、记录动作和回放执行。开启后回来会自动检测。")
                .setNegativeButton("先不用", (d, w) -> ui.toast("未开启无障碍，探查与录制暂不可用"))
                .setPositiveButton("去开启", (d, w) -> {
                    pendingPermission = "accessibility";
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                })
                .show();
    }

    void ensureOverlay(Runnable onReady) {
        if (OverlayController.canDrawOverlays(this)) {
            onReady.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("需要允许悬浮窗")
                .setMessage("悬浮球是探查冻结与录制控制入口。允许后回来会自动检测。")
                .setNegativeButton("先不用", (d, w) -> ui.toast("未允许悬浮窗，无法冻结探查与录制"))
                .setPositiveButton("去允许", (d, w) -> {
                    pendingPermission = "overlay";
                    flowPage.openOverlaySettings();
                })
                .show();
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

    /** Apple 风格操作表：图标+文字行，危险项红色。 */
    void showActionSheet(String title, String[] labels, int[] icons,
                                 int dangerIndex, java.util.function.IntConsumer onPick) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(8));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(content)
                .setNegativeButton("取消", null)
                .create();
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            LinearLayout item = ui.row();
            item.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
            item.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(probePage.c(R.color.ui_ripple_secondary)),
                    ui.round(palette.fill, palette.btnRadius), null));
            ImageView icon = new ImageView(this);
            icon.setImageResource(icons[i]);
            icon.setColorFilter(index == dangerIndex ? palette.red
                    : probePage.c(R.color.ui_accent_text));
            item.addView(icon, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
            TextView label = ui.text(labels[i], 15,
                    index == dangerIndex ? R.color.ui_text : R.color.ui_text, WEIGHT_MEDIUM);
            if (index == dangerIndex) {
                label.setTextColor(palette.red);
            }
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            labelParams.setMarginStart(ui.dp(12));
            item.addView(label, labelParams);
            item.setContentDescription(labels[i]);
            item.setOnClickListener(v -> {
                dialog.dismiss();
                onPick.accept(index);
            });
            content.addView(ui.withTop(item, i == 0 ? 0 : 6));
        }
        dialog.show();
    }

    /** 可见的「…」菜单按钮（反馈 7：不能只靠长按）。 */
    ImageView moreButton(String description, View.OnClickListener listener) {
        ImageView button = new ImageView(this);
        button.setImageResource(R.drawable.ic_more);
        button.setColorFilter(probePage.c(R.color.ui_secondary));
        button.setContentDescription(description);
        button.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(probePage.c(R.color.ui_ripple_secondary)),
                ui.circle(0x00000000), null));
        button.setOnClickListener(listener);
        button.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)));
        return button;
    }

    // ---------- 录制结束命名保存（反馈 6） ----------

    void maybeShowSaveRecordingDialog() {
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
        wrapper.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        wrapper.addView(ui.text("录了 " + pending.steps.size() + " 步，给这个流程起个名字",
                13, R.color.ui_secondary, WEIGHT_REGULAR));
        wrapper.addView(ui.withTop(input, 8));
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
                                ui.toast("已放弃这次录制");
                                showTab(TAB_FLOW);
                            })
                            .show();
                })
                .setNeutralButton("继续录制", (d, w) -> {
                    saveDialogShowing = false;
                    Flow resume = RecordingSession.takePendingForResume();
                    ui.toast("继续录制");
                    flowPage.startRecordingFlow(resume);
                })
                .setPositiveButton("保存", (d, w) -> {
                    saveDialogShowing = false;
                    String name = input.getText().toString().trim();
                    pending.name = name.isEmpty() ? defaultName : name;
                    pending.touch();
                    flows.clear();
                    flows.addAll(FlowStore.loadFlows(this));
                    flows.add(0, pending);
                    flowPage.saveFlows();
                    RecordingSession.clearPending(this);
                    openFlow = pending;
                    OpLog.info(this, "录制保存为流程「" + pending.name + "」");
                                ui.toast("已保存流程「" + pending.name + "」");
                    showTab(TAB_FLOW);
                })
                .create();
        dialog.setOnDismissListener(d -> saveDialogShowing = false);
        dialog.show();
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
            content.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
            content.addView(ui.text("回放需要输入以下变量，只用于本次回放、不保存",
                    13, R.color.ui_secondary, WEIGHT_REGULAR));
            Map<String, EditText> inputs = new HashMap<>();
            for (String name : vars) {
                content.addView(ui.withTop(ui.text("${" + name + "}", 13,
                        R.color.ui_secondary, WEIGHT_REGULAR), 12));
                EditText input = editText("");
                if ("password".equals(name)) {
                    input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
                }
                inputs.put(name, input);
                content.addView(ui.withTop(input, 4));
            }
            new AlertDialog.Builder(this)
                    .setTitle("回放「" + title + "」")
                    .setView(content)
                    .setNegativeButton("取消", (d, w) -> ui.toast("已取消回放"))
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

    // ---------- 流程页签 ----------
















    // ---------- 工作流页签（引用组合）与定时任务 ----------











    // ---------- 定时任务 ----------

    View buildScheduleList() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        TextView title = ui.text("定时任务", 28, R.color.ui_text, WEIGHT_BOLD);
        title.setLetterSpacing(-0.02f);
        page.addView(title);
        page.addView(ui.withTop(ui.text("到时自动回放流程或工作流；"
                + "在流程/工作流详情点「定时」创建", 13, R.color.ui_secondary,
                WEIGHT_REGULAR), 4));
        page.addView(ui.withTop(workflowPage.segmentBar(), 14));

        if (!ScheduleManager.canExact(this)) {
            LinearLayout banner = ui.card();
            banner.addView(ui.text("精确闹钟未允许", 15, R.color.ui_text, WEIGHT_MEDIUM));
            banner.addView(ui.withTop(ui.text("定时可能延迟几分钟执行。允许后回来会自动检测。",
                    13, R.color.ui_secondary, WEIGHT_REGULAR), 4));
            Button button = ui.makeButton();
            button.setText("去允许精确闹钟");
            ui.stylePill(button, true);
            button.setOnClickListener(v -> {
                pendingPermission = "exact_alarm";
                try {
                    startActivity(new Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + getPackageName())));
                } catch (RuntimeException e) {
                    ui.toastLong("请到系统设置里允许本应用设置精确闹钟");
                }
            });
            banner.addView(ui.withTop(button, 10));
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
            banner.addView(ui.withTop(button, 10));
            page.addView(ui.withTop(banner, 12));
        }

        java.util.List<ScheduleTask> tasks = FlowStore.loadSchedules(this);
        if (tasks.isEmpty()) {
            LinearLayout empty = ui.card();
            TextView emptyText = ui.text("还没有定时任务\n到流程或工作流详情点「定时」，"
                    + "选一次性、每天或间隔重复，到时自动执行。",
                    14, R.color.ui_secondary, WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.2f);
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
        TextView scheduleTitle = ui.text(task.targetName, 15, R.color.ui_text, WEIGHT_BOLD);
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
            ui.toast(checked
                    ? "已开启定时，下次 " + formatDateTime(next)
                    : "已关闭定时「" + task.targetName + "」");
            workflowPage.rebuildWorkflowView();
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
                                ui.toast("已删除定时任务");
                                workflowPage.rebuildWorkflowView();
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
        item.addView(ui.withTop(ui.text(meta, 12, R.color.ui_secondary, WEIGHT_REGULAR), 4));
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
                new DatePickerDialog(this, (view, year, month, day) -> {
                    new TimePickerDialog(this, (timeView, hour, minute) -> {
                        Calendar cal = Calendar.getInstance();
                        cal.set(year, month, day, hour, minute, 0);
                        cal.set(Calendar.MILLISECOND, 0);
                        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
                            ui.toastLong("时间已过去，请选未来的时间");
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
        EditText input = editText(initial);
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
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

    EditText editText(String value) {
        EditText input = new EditText(this);
        input.setText(value);
        input.setTextSize(15);
        input.setTextColor(probePage.c(R.color.ui_text));
        input.setBackground(ui.round(probePage.c(R.color.ui_fill), 12));
        input.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        input.setSingleLine(true);
        return input;
    }

    String formatTime(long millis) {
        if (millis <= 0) {
            return "";
        }
        return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }


    // ---------- v2.2.0 无障碍横幅（所有页面顶部） ----------

    LinearLayout buildA11yBanner() {
        LinearLayout banner = ui.row();
        banner.setPadding(ui.dp(13), ui.dp(11), ui.dp(13), ui.dp(11));
        banner.setContentDescription("无障碍权限未开启，点此去开启");
        a11yBannerIcon = new ImageView(this);
        a11yBannerIcon.setImageResource(R.drawable.ic_warning);
        banner.addView(a11yBannerIcon, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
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
        textParams.setMarginStart(ui.dp(10));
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
                ui.toastLong("无法打开无障碍设置，请到系统设置中手动开启");
            }
        });
        // 浅色 A 版：琥珀浅底高亮；深色 C 版：深底 + 黄色警告
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setCornerRadius(ui.dp(palette.cardRadius));
        if (palette.dark) {
            bannerBg.setColor(0x21FBBF24);
            bannerBg.setStroke(ui.dp(1), 0x59FBBF24);
            a11yBannerIcon.setColorFilter(0xFFFFD60A);
            title.setTextColor(0xFFFFE9A8);
            sub.setTextColor(0xFFD8C58F);
            go.setTextColor(0xFFFFD60A);
        } else {
            bannerBg.setColor(0xFFFFF3DF);
            bannerBg.setStroke(ui.dp(1), 0x40B25E00);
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
    void updateA11yBanner(boolean alreadyToasted) {
        if (a11yBanner == null) {
            return;
        }
        boolean enabled = probePage.isServiceEnabled();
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
                ui.toast("无障碍已开启，可以探查和录制了");
            }
        } else if (lastA11yEnabled != null && lastA11yEnabled && !enabled) {
            OpLog.warn(this, "无障碍权限被关闭");
        }
        lastA11yEnabled = enabled;
    }

    // ---------- v2.2.0 设置页 ----------














    static final String CHANGELOG_TEXT =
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

    static final String LICENSE_TEXT =
            "UI 辅助测试（UiProbe）\n"
            + "开发者：JunAn\n"
            + "Gitee：https://gitee.com/lyh53/appium-ui-probe\n\n"
            + "本应用图标采用 Iconsax Free 的 Linear 线性图标风格"
            + "（24px 网格、统一描边、圆角端点、单色着色），"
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
                LinearLayout item = new LinearLayout(MainActivity.this);
                item.setOrientation(LinearLayout.VERTICAL);

                LinearLayout content = new LinearLayout(MainActivity.this);
                content.setOrientation(LinearLayout.VERTICAL);
                content.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));

                NodeCropView crop = new NodeCropView(MainActivity.this);
                content.addView(crop, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)));

                TextView title = ui.text("", 15, R.color.ui_text, WEIGHT_MEDIUM);
                title.setMaxLines(2);
                title.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                titleParams.topMargin = ui.dp(9);
                content.addView(title, titleParams);

                TextView value = ui.text("", 13, R.color.ui_secondary, WEIGHT_REGULAR);
                value.setMaxLines(2);
                value.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                valueParams.topMargin = ui.dp(3);
                content.addView(value, valueParams);

                TextView meta = ui.text("", 12, R.color.ui_secondary, WEIGHT_REGULAR);
                meta.setTypeface(Typeface.MONOSPACE);
                meta.setMaxLines(2);
                meta.setEllipsize(TextUtils.TruncateAt.END);
                meta.setLineSpacing(0, 1.1f);
                LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                metaParams.topMargin = ui.dp(3);
                content.addView(meta, metaParams);
                item.addView(content);

                View separator = new View(MainActivity.this);
                separator.setBackgroundColor(probePage.c(R.color.ui_separator));
                LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(1));
                separatorParams.setMarginStart(ui.dp(16));
                separatorParams.setMarginEnd(ui.dp(16));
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
            boolean cropVisible = probePage.showCrop(state, node);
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

    // 页面构建已委托到 ProbePage/FlowPage/WorkflowPage/SettingsPage/UiKit（行为不变）

}
