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
import android.app.AlertDialog;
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
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class MainActivity extends Activity {
    static final String EXTRA_OPEN_FLOWS = "open_flows";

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
    private Button probeTabButton;
    private Button flowTabButton;
    private boolean showingFlows;
    private final ArrayList<Flow> flows = new ArrayList<>();
    private Flow openFlow;
    private final Flow.History history = new Flow.History();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private LinearLayout undoBar;
    private Runnable undoTimeout;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureWindow();
        setContentView(buildContent());
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_OPEN_FLOWS, false)) {
            showTab(true);
        }
        maybeShowPermissionGuide();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_FLOWS, false)) {
            showTab(true);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiSnapshot.attach(this);
        updateServiceStatus();
        render(UiSnapshot.state());
        if (showingFlows) {
            rebuildFlowView();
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
        window.setStatusBarColor(getColor(R.color.ui_bg));
        window.setNavigationBarColor(getColor(R.color.ui_bg));
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int flags = night ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        window.getDecorView().setSystemUiVisibility(flags);
    }

    private View buildContent() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.ui_bg));

        contentFrame = new FrameLayout(this);
        probeView = buildProbeContent();
        contentFrame.addView(probeView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(contentFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundColor(getColor(R.color.ui_card));
        tabBar.setPadding(dp(24), dp(8), dp(24), dp(10));
        probeTabButton = makeButton();
        probeTabButton.setText("探查");
        probeTabButton.setOnClickListener(v -> showTab(false));
        flowTabButton = makeButton();
        flowTabButton.setText("流程");
        flowTabButton.setOnClickListener(v -> showTab(true));
        tabBar.addView(probeTabButton, new LinearLayout.LayoutParams(0, dp(44), 1f));
        LinearLayout.LayoutParams flowTabParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
        flowTabParams.setMarginStart(dp(12));
        tabBar.addView(flowTabButton, flowTabParams);
        root.addView(tabBar);
        styleTabs();
        return root;
    }

    private void showTab(boolean flowsTab) {
        showingFlows = flowsTab;
        if (flowsTab) {
            rebuildFlowView();
        } else {
            contentFrame.removeAllViews();
            contentFrame.addView(probeView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        styleTabs();
    }

    private void styleTabs() {
        if (probeTabButton == null) {
            return;
        }
        stylePill(probeTabButton, !showingFlows);
        stylePill(flowTabButton, showingFlows);
    }

    private View buildProbeContent() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.ui_bg));
        root.setPadding(dp(16), dp(12), dp(16), dp(10));

        TextView title = text(getString(R.string.screen_title), 30, R.color.ui_text, WEIGHT_BOLD);
        title.setLetterSpacing(-0.02f);
        root.addView(title);

        TextView subtitle = text(
                getString(R.string.screen_subtitle), 14, R.color.ui_secondary, WEIGHT_REGULAR);
        subtitle.setLineSpacing(0, 1.15f);
        root.addView(withTop(subtitle, 4));

        LinearLayout infoCard = card();
        LinearLayout statusRow = row();
        statusDot = new View(this);
        statusDot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        statusDot.setBackground(circle(getColor(R.color.ui_tertiary)));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(8), dp(8));
        dotParams.setMarginEnd(dp(9));
        statusRow.addView(statusDot, dotParams);

        statusView = text("", 15, R.color.ui_text, WEIGHT_MEDIUM);
        statusRow.addView(statusView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        settingsButton = makeButton();
        settingsButton.setText(R.string.open_accessibility);
        settingsButton.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        stylePill(settingsButton, true);
        statusRow.addView(settingsButton);
        infoCard.addView(statusRow);

        View divider = new View(this);
        divider.setBackgroundColor(getColor(R.color.ui_separator));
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
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        copyParams.setMarginStart(dp(12));
        packageRow.addView(packageCopyButton, copyParams);
        infoCard.addView(packageRow);
        root.addView(withTop(infoCard, 14));

        LinearLayout namesHeader = row();
        namesHeader.addView(text(
                getString(R.string.names_title), 17, R.color.ui_text, WEIGHT_MEDIUM));
        countView = text("", 13, R.color.ui_secondary, WEIGHT_REGULAR);
        namesHeader.addView(withStart(countView, 8));
        namesHeader.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        copyAllButton = makeButton();
        copyAllButton.setText(R.string.copy_all);
        copyAllButton.setOnClickListener(v -> copyAll());
        stylePill(copyAllButton, true);
        namesHeader.addView(copyAllButton);
        root.addView(withTop(namesHeader, 14));

        FrameLayout listFrame = new FrameLayout(this);
        ListView listView = new ListView(this);
        listView.setBackground(round(getColor(R.color.ui_card), 16));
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
        emptyView.setBackground(round(getColor(R.color.ui_card), 16));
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

    private void updateServiceStatus() {
        boolean enabled = isServiceEnabled();
        statusView.setText(enabled ? R.string.service_on : R.string.service_off);
        statusDot.setBackground(circle(getColor(
                enabled ? R.color.ui_green : R.color.ui_tertiary)));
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
        packageView.setTextColor(getColor(hasPackage ? R.color.ui_text : R.color.ui_secondary));
        packageCopyButton.setEnabled(hasPackage);
        packageCopyButton.setAlpha(hasPackage ? 1f : 0.35f);

        rows.clear();
        rows.addAll(state.nodes);
        adapter.notifyDataSetChanged();
        countView.setText(getString(R.string.names_count, state.nodes.size()));
        copyAllButton.setEnabled(!state.nodes.isEmpty());
        copyAllButton.setAlpha(state.nodes.isEmpty() ? 0.35f : 1f);
        emptyView.setText(hasPackage ? R.string.empty_page : R.string.empty_names);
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
        card.setBackground(round(getColor(R.color.ui_card), 16));
        return card;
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
        button.setMinWidth(dp(64));
        button.setMinimumWidth(dp(64));
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setStateListAnimator(null);
        return button;
    }

    private void stylePill(Button button, boolean primary) {
        int background = getColor(primary ? R.color.ui_accent_fill : R.color.ui_fill);
        int ink = getColor(primary ? R.color.ui_on_accent : R.color.ui_accent_text);
        int ripple = getColor(
                primary ? R.color.ui_ripple_primary : R.color.ui_ripple_secondary);
        button.setTextColor(ink);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(ripple), round(background, 22), null));
    }

    private TextView text(CharSequence value, float size, int color, int weight) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(getColor(color));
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
        scroll.setBackgroundColor(getColor(R.color.ui_bg));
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
        TextView title = text("流程", 30, R.color.ui_text, WEIGHT_BOLD);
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
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
                actions.addView(button);
            }
            if (!OverlayController.canDrawOverlays(this)) {
                Button button = makeButton();
                button.setText("开启悬浮窗");
                stylePill(button, true);
                button.setOnClickListener(v -> openOverlaySettings());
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
                    + "悬浮窗点停止即可生成流程。", 14, R.color.ui_secondary, WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.2f);
            empty.addView(emptyText);
            page.addView(withTop(empty, 14));
        }

        for (Flow flow : flows) {
            LinearLayout item = card();
            item.addView(text(flow.name, 16, R.color.ui_text, WEIGHT_MEDIUM));
            String meta = flow.steps.size() + " 步"
                    + (flow.targetPackage.isEmpty() ? "" : " · " + flow.targetPackage)
                    + " · " + formatTime(flow.updatedAt);
            TextView metaView = text(meta, 12, R.color.ui_secondary, WEIGHT_REGULAR);
            metaView.setTypeface(Typeface.MONOSPACE);
            item.addView(withTop(metaView, 4));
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
        String[] items = {"重命名", "复制", "导出 JSON", "删除"};
        new AlertDialog.Builder(this)
                .setTitle(flow.name)
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            promptText("重命名流程", flow.name, value -> {
                                flow.name = value;
                                flow.touch();
                                saveFlows();
                                rebuildFlowView();
                            });
                            break;
                        case 1: {
                            Flow copy = flow.copy();
                            copy.id = UUID.randomUUID().toString();
                            copy.name = flow.name + " 副本";
                            copy.createdAt = System.currentTimeMillis();
                            copy.touch();
                            flows.add(0, copy);
                            saveFlows();
                            rebuildFlowView();
                            break;
                        }
                        case 2:
                            exportFlow(flow);
                            break;
                        default:
                            new AlertDialog.Builder(this)
                                    .setTitle("删除流程？")
                                    .setMessage("「" + flow.name + "」将被删除，无法恢复。")
                                    .setNegativeButton("取消", null)
                                    .setPositiveButton("删除", (d, w) -> {
                                        flows.remove(flow);
                                        if (openFlow == flow) {
                                            openFlow = null;
                                        }
                                        saveFlows();
                                        rebuildFlowView();
                                    })
                                    .show();
                    }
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
        Button export = makeButton();
        export.setText("导出");
        stylePill(export, false);
        export.setOnClickListener(v -> exportFlow(flow));
        header.addView(export);
        page.addView(header);

        TextView title = text(flow.name, 24, R.color.ui_text, WEIGHT_BOLD);
        title.setOnClickListener(v -> promptText("重命名流程", flow.name, value -> {
            flow.name = value;
            flow.touch();
            saveFlows();
            rebuildFlowView();
        }));
        page.addView(withTop(title, 10));
        page.addView(withTop(text(flow.steps.size() + " 步"
                        + (flow.targetPackage.isEmpty() ? "" : " · " + flow.targetPackage)
                        + " · 长按拖动手柄排序，点步骤编辑定位",
                12, R.color.ui_secondary, WEIGHT_REGULAR), 4));

        LinearLayout stepsBox = new LinearLayout(this);
        stepsBox.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < flow.steps.size(); i++) {
            stepsBox.addView(buildStepCard(flow, i, stepsBox));
        }
        page.addView(withTop(stepsBox, 6));

        Button addStep = makeButton();
        addStep.setText("添加步骤");
        stylePill(addStep, true);
        addStep.setOnClickListener(v -> showAddStepDialog(flow));
        page.addView(withTop(addStep, 16));

        FrameLayout frame = new FrameLayout(this);
        frame.addView(scrollPage(page), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        undoBar = new LinearLayout(this);
        undoBar.setOrientation(LinearLayout.HORIZONTAL);
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.setPadding(dp(16), dp(8), dp(8), dp(8));
        undoBar.setBackground(round(getColor(R.color.ui_text), 16));
        TextView undoText = text("已修改步骤顺序", 14, R.color.ui_bg, WEIGHT_REGULAR);
        undoBar.addView(undoText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button undoButton = makeButton();
        undoButton.setText("撤销");
        stylePill(undoButton, true);
        undoButton.setOnClickListener(v -> {
            if (history.undoInto(flow)) {
                saveFlows();
            }
            hideUndoBar();
            rebuildFlowView();
        });
        undoBar.addView(undoButton);
        undoBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams undoParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        undoParams.setMargins(dp(16), 0, dp(16), dp(16));
        frame.addView(undoBar, undoParams);
        return frame;
    }

    private View buildStepCard(Flow flow, int index, LinearLayout stepsBox) {
        FlowStep step = flow.steps.get(index);
        LinearLayout card = card();
        card.setAlpha(step.enabled ? 1f : 0.45f);

        LinearLayout header = row();
        TextView number = text(String.valueOf(index + 1), 13, R.color.ui_accent_text,
                WEIGHT_BOLD);
        number.setGravity(Gravity.CENTER);
        number.setBackground(circle(getColor(R.color.ui_fill)));
        header.addView(number, new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView name = text(step.name, 15, R.color.ui_text, WEIGHT_MEDIUM);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameParams.setMarginStart(dp(10));
        header.addView(name, nameParams);
        TextView handle = text("≡", 20, R.color.ui_tertiary, WEIGHT_REGULAR);
        handle.setGravity(Gravity.CENTER);
        handle.setContentDescription("拖动排序");
        header.addView(handle, new LinearLayout.LayoutParams(dp(48), dp(48)));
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
                                showUndoBar("已调整步骤顺序");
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

    private void showUndoBar(String message) {
        if (undoBar == null) {
            return;
        }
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
                                step.name = value;
                                flow.touch();
                                saveFlows();
                                rebuildFlowView();
                            });
                            break;
                        case "备注":
                            promptText("备注", step.note, value -> {
                                step.note = value;
                                flow.touch();
                                saveFlows();
                                rebuildFlowView();
                            });
                            break;
                        case "禁用":
                        case "启用":
                            step.enabled = !step.enabled;
                            flow.touch();
                            saveFlows();
                            rebuildFlowView();
                            break;
                        case "转为变量":
                            promptText("变量名", "input", value -> {
                                step.inputText = FlowStep.toVariable(value);
                                flow.touch();
                                saveFlows();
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
                                showUndoBar("已调整步骤顺序");
                            }
                            break;
                        }
                        default:
                            history.push(flow.steps);
                            flow.removeStep(index);
                            saveFlows();
                            rebuildFlowView();
                            showUndoBar("已删除步骤");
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
                    showUndoBar("已添加步骤");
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
        } catch (RuntimeException e) {
            copy("流程 JSON", json);
        }
    }

    private void startRecordingFlow(Flow resumeDraft) {
        if (!isServiceEnabled() || !UiProbeService.isRunning()) {
            Toast.makeText(this, "请先开启无障碍服务", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }
        if (!OverlayController.canDrawOverlays(this)) {
            Toast.makeText(this, "请先允许悬浮窗", Toast.LENGTH_LONG).show();
            openOverlaySettings();
            return;
        }
        if (UiProbeService.startRecording(this, resumeDraft)) {
            Toast.makeText(this, "录制中：切到目标应用操作，悬浮窗点停止结束",
                    Toast.LENGTH_LONG).show();
            moveTaskToBack(true);
        }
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

    /** 首次三步权限引导：无障碍 → 悬浮窗 → 小米后台白名单，可跳过并说明降级。 */
    private void maybeShowPermissionGuide() {
        android.content.SharedPreferences prefs =
                getSharedPreferences("uiprobe", MODE_PRIVATE);
        if (prefs.getBoolean("guide_done", false)) {
            return;
        }
        prefs.edit().putBoolean("guide_done", true).apply();
        showGuideStep(0);
    }

    private void showGuideStep(int step) {
        String[] titles = {"第 1 步：开启无障碍服务", "第 2 步：允许悬浮窗",
                "第 3 步：后台运行白名单"};
        String[] messages = {
                "无障碍服务负责读取控件并记录点击、输入等动作。跳过则只能查看界面，无法探查与录制。",
                "悬浮窗是录制时的控制面板（暂停、撤销、停止）。跳过则无法开始录制，探查功能不受影响。",
                "小米等系统会限制后台进程。建议在系统设置中允许本应用自启动，并把省电策略设为无限制，避免录制被杀。跳过可能导致录制中断（草稿会自动保存）。"};
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(titles[step])
                .setMessage(messages[step])
                .setNegativeButton("跳过", (dialog, which) -> {
                    if (step < 2) {
                        showGuideStep(step + 1);
                    }
                });
        if (step == 0) {
            builder.setPositiveButton("去开启", (dialog, which) -> {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                showGuideStep(1);
            });
        } else if (step == 1) {
            builder.setPositiveButton("去允许", (dialog, which) -> {
                openOverlaySettings();
                showGuideStep(2);
            });
        } else {
            builder.setPositiveButton("知道了", null);
        }
        builder.show();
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
        input.setTextColor(getColor(R.color.ui_text));
        input.setBackground(round(getColor(R.color.ui_fill), 12));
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
                content.setPadding(dp(14), dp(12), dp(14), dp(12));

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

                TextView meta = text("", 11, R.color.ui_tertiary, WEIGHT_REGULAR);
                meta.setMaxLines(2);
                meta.setEllipsize(TextUtils.TruncateAt.END);
                meta.setLineSpacing(0, 1.1f);
                LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                metaParams.topMargin = dp(3);
                content.addView(meta, metaParams);
                item.addView(content);

                View separator = new View(MainActivity.this);
                separator.setBackgroundColor(getColor(R.color.ui_separator));
                LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
                separatorParams.setMarginStart(dp(14));
                separatorParams.setMarginEnd(dp(14));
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
