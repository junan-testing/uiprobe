package com.jobmate.uiprobe;

import android.content.Intent;
import android.content.ClipData;
import android.content.res.ColorStateList;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.DragEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.util.DisplayMetrics;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 流程页（v2.4.0 Apple HIG）：流程列表 / 流程详情 / 步骤卡片 / 重命名、复制、导出、
 * 删除撤销；视觉改为大标题 + 胶囊主按钮 + 分组卡片，逻辑与数据格式不变。
 */
final class FlowPage {
    final MainActivity a;
    final ArrayList<FlowFolder> folders = new ArrayList<>();
    String openFolderId = "";
    String flowListQuery = "";
    String folderFlowQuery = "";
    View flowRoot;
    boolean codeExportOpen;

    boolean isSubpage() {
        return a.openFlow != null || !openFolderId.isEmpty();
    }

    FlowPage(MainActivity activity) {
        this.a = activity;
    }

    void rebuildFlowView() {
        rebuildFlowView(-1);
    }

    /**
     * 重建页面；restoreScrollY > 0 时在首帧布局完成后恢复旧 ScrollView 的滚动位置，
     * 拖拽排序后列表保持当前视野，不会跳回顶部。
     */
    void rebuildFlowView(int restoreScrollY) {
        a.flows.clear();
        a.flows.addAll(FlowStore.loadFlows(a));
        folders.clear();
        folders.addAll(FlowStore.loadFolders(a));
        if (!openFolderId.isEmpty() && findFolder(openFolderId) == null) {
            openFolderId = "";
        }
        boolean changed = false;
        for (Flow flow : a.flows) {
            if (!flow.folderId.isEmpty() && findFolder(flow.folderId) == null) {
                flow.folderId = "";
                changed = true;
            }
        }
        if (changed) {
            FlowStore.saveFlows(a, a.flows);
        }
        if (a.openFlow != null) {
            Flow refreshed = null;
            for (Flow flow : a.flows) {
                if (flow.id.equals(a.openFlow.id)) {
                    refreshed = flow;
                    break;
                }
            }
            a.openFlow = refreshed;
        }
        if (a.openFlow == null) {
            codeExportOpen = false;
        }
        if (codeExportOpen && a.openFlow != null) {
            a.flowView = buildCodeExportPage(a.openFlow);
            a.contentFrame.removeAllViews();
            a.contentFrame.addView(a.flowView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            a.updateBottomBar();
            return;
        }
        a.flowView = a.openFlow == null ? buildFlowList() : buildFlowDetail(a.openFlow);
        a.contentFrame.removeAllViews();
        a.contentFrame.addView(a.flowView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        a.updateBottomBar();
        restoreScroll(a.flowView, restoreScrollY);
    }

    /** 新 ScrollView 首帧布局后再滚动，避免 scrollTo 被 0 高度内容截断。 */
    void restoreScroll(View view, int scrollY) {
        if (scrollY <= 0 || !(view instanceof ScrollView)) {
            return;
        }
        ScrollView scroll = (ScrollView) view;
        scroll.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                        scroll.scrollTo(0, scrollY);
                    }
                });
    }

    void saveFlows() {
        FlowStore.saveFlows(a, a.flows);
    }

    /** 当前流程名称集合，用于新建、复制、重命名时的同名校验。 */
    ArrayList<String> flowNames() {
        ArrayList<String> names = new ArrayList<>();
        for (Flow flow : a.flows) {
            names.add(flow.name);
        }
        return names;
    }

    /** 当前文件夹名称集合，用于新建、重命名时的同名校验。 */
    ArrayList<String> folderNames() {
        ArrayList<String> names = new ArrayList<>();
        for (FlowFolder folder : folders) {
            names.add(folder.name);
        }
        return names;
    }

    /** 流程重命名：空名、同名都会被拦下；成功后保存并刷新当前页面。 */
    void renameFlow(Flow flow, String raw) {
        String name = NameLogic.normalize(raw);
        if (name.isEmpty()) {
            a.ui.toast("流程名不能为空");
            return;
        }
        if (name.equals(flow.name)) {
            return;
        }
        ArrayList<String> others = new ArrayList<>();
        for (Flow item : a.flows) {
            if (item != flow) {
                others.add(item.name);
            }
        }
        if (NameLogic.contains(others, name)) {
            a.ui.toast("已存在同名流程「" + name + "」，换一个名称");
            return;
        }
        flow.name = name;
        flow.touch();
        saveFlows();
        a.ui.toast("已重命名为「" + name + "」");
        rebuildFlowView();
    }

    /** 找回重建后的当前流程对象，避免回调继续使用已过期的旧 Flow。 */
    Flow liveFlow(Flow flow) {
        if (flow == null) {
            return null;
        }
        return Flow.findById(a.flows, flow.id);
    }

    /**
     * 拖拽 / 触摸事件分发期间不能同步 removeAllViews：ViewGroup 仍在遍历子视图
     * 派发 DragEvent，立即重建会访问已移除的子视图，在框架层触发闪崩。
     * 状态在回调里先落盘，界面重建统一 post 到事件分发结束后的下一帧。
     */
    void rebuildFlowViewAfterGesture() {
        if (a.contentFrame == null) {
            return;
        }
        int restoreScrollY = flowRoot instanceof ScrollView
                ? ((ScrollView) flowRoot).getScrollY() : -1;
        a.contentFrame.post(() -> {
            if (a.isFinishing() || a.isDestroyed()) {
                return;
            }
            rebuildFlowView(restoreScrollY);
        });
    }

    /** 编辑/新增步骤后重建，保持当前列表滚动位置，焦点不跳回顶部。 */
    void rebuildFlowViewKeepingScroll() {
        int restoreScrollY = flowRoot instanceof ScrollView
                ? ((ScrollView) flowRoot).getScrollY() : -1;
        rebuildFlowView(restoreScrollY);
    }

    ScrollView scrollPage(LinearLayout content) {
        ScrollView scroll = new ScrollView(a);
        scroll.setBackgroundColor(a.probePage.c(R.color.ui_bg));
        scroll.setFillViewport(true);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(a.ui.dp(16), a.ui.dp(12), a.ui.dp(16), a.ui.dp(120));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        flowRoot = scroll;
        return scroll;
    }

    /** 标准小按钮（44 高、14 字）：列表主按钮 / 卡片内操作统一走这里。 */
    Button smallPill(String text, boolean primary, int iconRes) {
        Button button = a.ui.makeButton();
        button.setText(text);
        button.setTextSize(14);
        button.setMinHeight(a.ui.dp(44));
        button.setMinimumHeight(a.ui.dp(44));
        button.setPadding(a.ui.dp(14), 0, a.ui.dp(14), 0);
        a.ui.stylePill(button, primary);
        if (iconRes != 0) {
            a.ui.setPillIcon(button, iconRes);
        }
        return button;
    }

    View buildFlowList() {
        if (!openFolderId.isEmpty()) {
            return buildFolderView();
        }
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = a.ui.row();
        TextView title = a.ui.text("流程", 22, R.color.ui_text, a.WEIGHT_MEDIUM);
        title.setLetterSpacing(-0.01f);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button recordButton = smallPill(RecordingSession.isRecording() ? "录制中…" : "开始录制",
                true, R.drawable.ic_record);
        recordButton.setOnClickListener(v -> startRecordingFlow(null));
        header.addView(recordButton);
        page.addView(header);

        TextView subtitle = a.ui.text("悬浮窗录制全部动作，生成可编辑的流程步骤",
                14, R.color.ui_secondary, a.WEIGHT_REGULAR);
        page.addView(a.ui.withTop(subtitle, 6));

        final LinearLayout flowListBox = new LinearLayout(a);
        flowListBox.setOrientation(LinearLayout.VERTICAL);
        final EditText[] searchHolder = new EditText[1];
        LinearLayout searchBox = a.ui.searchBox("搜索流程或文件夹", flowListQuery,
                searchHolder, query -> {
                    flowListQuery = query;
                    populateFlowListResults(flowListBox);
                });
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchParams.topMargin = a.ui.dp(10);
        page.addView(searchBox, searchParams);

        Flow draft = RecordingSession.isRecording() ? null : FlowStore.loadDraft(a);
        if (draft != null) {
            LinearLayout banner = a.ui.card();
            banner.addView(a.ui.text("未完成录制", 17, R.color.ui_text, a.WEIGHT_BOLD));
            banner.addView(a.ui.withTop(a.ui.text("上次录制中断，已自动保存 " + draft.steps.size()
                    + " 步草稿。", 13, R.color.ui_secondary, a.WEIGHT_REGULAR), 3));
            LinearLayout actions = a.ui.row();
            Button resume = smallPill("继续录制", true, 0);
            resume.setOnClickListener(v -> startRecordingFlow(draft));
            actions.addView(resume);
            Button discard = smallPill("丢弃", false, 0);
            discard.setOnClickListener(v -> {
                FlowStore.clearDraft(a);
                a.ui.toast("已丢弃录制草稿");
                rebuildFlowView();
            });
            LinearLayout.LayoutParams discardParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(44));
            discardParams.setMarginStart(a.ui.dp(8));
            actions.addView(discard, discardParams);
            banner.addView(a.ui.withTop(actions, 12));
            page.addView(a.ui.withTop(banner, 14));
        }

        if (!a.probePage.isServiceEnabled() || !OverlayController.canDrawOverlays(a)) {
            LinearLayout banner = a.ui.card();
            banner.addView(a.ui.text("录制需要两个权限", 17, R.color.ui_text, a.WEIGHT_BOLD));
            banner.addView(a.ui.withTop(a.ui.text("无障碍服务负责记录动作，悬浮窗负责录制控制。"
                    + "缺任一权限都无法录制。", 13, R.color.ui_secondary, a.WEIGHT_REGULAR), 3));
            LinearLayout actions = a.ui.row();
            if (!a.probePage.isServiceEnabled()) {
                Button button = smallPill("开启无障碍", true, 0);
                button.setOnClickListener(v ->
                        a.ensureAccessibility(() -> a.ui.toast("无障碍已开启")));
                actions.addView(button);
            }
            if (!OverlayController.canDrawOverlays(a)) {
                Button button = smallPill("开启悬浮窗", true, 0);
                button.setOnClickListener(v ->
                        a.ensureOverlay(() -> a.ui.toast("悬浮窗已允许")));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(44));
                params.setMarginStart(a.ui.dp(8));
                actions.addView(button, params);
            }
            banner.addView(a.ui.withTop(actions, 12));
            page.addView(a.ui.withTop(banner, 12));
        }

        page.addView(flowListBox);
        populateFlowListResults(flowListBox);
        return scrollPage(page);
    }

    /** 流程页列表：按名称排序 + 搜索；流程在文件夹里时先显示文件夹，点进去只显示匹配项。 */
    void populateFlowListResults(LinearLayout box) {
        box.removeAllViews();
        String query = NameLogic.normalize(flowListQuery).toLowerCase(Locale.ROOT);
        ArrayList<FlowFolder> sortedFolders = new ArrayList<>(folders);
        sortedFolders.sort((left, right) -> NameLogic.compareNames(left.name, right.name));

        ArrayList<Flow> rootFlows = new ArrayList<>();
        for (Flow flow : a.flows) {
            if (flow.folderId == null || flow.folderId.isEmpty()) {
                rootFlows.add(flow);
            }
        }
        rootFlows.sort((left, right) -> NameLogic.compareNames(left.name, right.name));

        ArrayList<FlowFolder> shownFolders = new ArrayList<>();
        ArrayList<String> folderFilters = new ArrayList<>();
        for (FlowFolder folder : sortedFolders) {
            boolean nameMatch = query.isEmpty()
                    || NameLogic.normalize(folder.name).toLowerCase(Locale.ROOT).contains(query);
            ArrayList<Flow> matches = new ArrayList<>();
            for (Flow flow : a.flows) {
                if (folder.id.equals(flow.folderId)
                        && (query.isEmpty()
                        || NameLogic.normalize(flow.name).toLowerCase(Locale.ROOT).contains(query))) {
                    matches.add(flow);
                }
            }
            boolean flowMatch = !query.isEmpty() && !matches.isEmpty();
            if (query.isEmpty() || nameMatch || flowMatch) {
                shownFolders.add(folder);
                folderFilters.add(flowMatch ? flowListQuery : "");
            }
        }

        ArrayList<Flow> shownFlows = new ArrayList<>();
        for (Flow flow : rootFlows) {
            if (query.isEmpty()
                    || NameLogic.normalize(flow.name).toLowerCase(Locale.ROOT).contains(query)) {
                shownFlows.add(flow);
            }
        }

        if (query.isEmpty() || !shownFolders.isEmpty()) {
            LinearLayout folderHead = a.ui.row();
            TextView folderTitle = a.ui.text("文件夹", 17, R.color.ui_text, a.WEIGHT_BOLD);
            folderHead.addView(folderTitle, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button newFolder = smallPill("新建文件夹", false, R.drawable.ic_folder);
            newFolder.setOnClickListener(v -> createFolder());
            folderHead.addView(newFolder);
            box.addView(a.ui.withTop(folderHead, 18));
            if (shownFolders.isEmpty()) {
                TextView none = a.ui.text("还没有文件夹。新建后，长按流程卡拖拽手柄，拖到文件夹卡片上即可归入。",
                        12, R.color.ui_tertiary, a.WEIGHT_REGULAR);
                none.setLineSpacing(0, 1.2f);
                box.addView(a.ui.withTop(none, 6));
            } else {
                for (int i = 0; i < shownFolders.size(); i++) {
                    box.addView(buildFolderCard(shownFolders.get(i), folderFilters.get(i)));
                }
            }
        }

        if (query.isEmpty() && shownFolders.isEmpty() && shownFlows.isEmpty()) {
            LinearLayout empty = a.ui.card();
            String message = a.flows.isEmpty()
                    ? "还没有流程\n点「开始录制」，切到目标应用操作，悬浮球点停止后命名保存。"
                    : "流程页面暂时没有流程\n文件夹里的流程点进去查看，或从文件夹菜单移出。";
            TextView emptyText = a.ui.text(message, 14, R.color.ui_secondary, a.WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.25f);
            emptyText.setPadding(0, a.ui.dp(12), 0, a.ui.dp(12));
            empty.addView(emptyText);
            box.addView(a.ui.withTop(empty, 14));
        } else if (query.isEmpty() && shownFlows.isEmpty()) {
            LinearLayout empty = a.ui.card();
            TextView emptyText = a.ui.text(
                    "流程页面暂时没有流程\n文件夹里的流程点进去查看，或从文件夹菜单移出。",
                    14, R.color.ui_secondary, a.WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.25f);
            emptyText.setPadding(0, a.ui.dp(12), 0, a.ui.dp(12));
            empty.addView(emptyText);
            box.addView(a.ui.withTop(empty, 14));
        } else if (!shownFlows.isEmpty()) {
            for (Flow flow : shownFlows) {
                box.addView(buildFlowCard(flow, !folders.isEmpty()));
            }
            TextView foot = a.ui.text("流程保存在本机 · 长按卡片更多操作 · 拖拽手柄放入文件夹",
                    12, R.color.ui_tertiary, a.WEIGHT_REGULAR);
            foot.setGravity(Gravity.CENTER);
            box.addView(a.ui.withTop(foot, 16));
        } else if (!query.isEmpty() && shownFolders.isEmpty()) {
            LinearLayout empty = a.ui.card();
            TextView emptyText = a.ui.text("没有找到匹配的文件夹或流程",
                    14, R.color.ui_secondary, a.WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setPadding(0, a.ui.dp(16), 0, a.ui.dp(16));
            empty.addView(emptyText);
            box.addView(a.ui.withTop(empty, 14));
        }
    }

    View buildFolderCard(FlowFolder folder) {
        return buildFolderCard(folder, "");
    }

    View buildFolderCard(FlowFolder folder, String openFilter) {
        LinearLayout item = a.ui.card();
        LinearLayout row = a.ui.row();
        ImageView icon = new ImageView(a);
        icon.setImageResource(R.drawable.ic_folder);
        icon.setColorFilter(a.palette.accent);
        row.addView(icon, new LinearLayout.LayoutParams(a.ui.dp(30), a.ui.dp(30)));

        LinearLayout main = new LinearLayout(a);
        main.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mainParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mainParams.setMarginStart(a.ui.dp(10));
        TextView name = a.ui.text(folder.name, 17, R.color.ui_text, a.WEIGHT_BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        main.addView(name);
        String query = NameLogic.normalize(openFilter).toLowerCase(Locale.ROOT);
        String meta = query.isEmpty()
                ? countFolderFlows(folder.id) + " 个流程 · 点击查看"
                : countFolderMatches(folder.id, query) + " 个匹配 · 点击查看";
        main.addView(a.ui.withTop(a.ui.text(
                meta, 13,
                R.color.ui_secondary, a.WEIGHT_REGULAR), 2));
        row.addView(main, mainParams);
        row.addView(a.moreButton("文件夹「" + folder.name + "」的更多操作",
                v -> showFolderMenu(folder)));
        item.addView(row);
        item.setOnClickListener(v -> openFolder(folder, openFilter));
        item.setOnDragListener((v, event) -> handleFolderDrag(v, folder, event));
        return a.ui.withTop(item, 10);
    }

    int countFolderMatches(String folderId, String query) {
        int count = 0;
        for (Flow flow : a.flows) {
            if (folderId.equals(flow.folderId)
                    && NameLogic.normalize(flow.name).toLowerCase(Locale.ROOT)
                    .contains(query)) {
                count++;
            }
        }
        return count;
    }

    View buildFolderView() {
        FlowFolder folder = findFolder(openFolderId);
        if (folder == null) {
            openFolderId = "";
            return buildFlowList();
        }
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout nav = a.ui.row();
        ImageView back = new ImageView(a);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(a.palette.accent);
        back.setPadding(a.ui.dp(8), a.ui.dp(8), a.ui.dp(8), a.ui.dp(8));
        back.setContentDescription("返回流程列表");
        back.setOnClickListener(v -> {
            openFolderId = "";
            rebuildFlowView();
        });
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                a.ui.dp(40), a.ui.dp(40));
        backParams.setMarginStart(-a.ui.dp(8));
        nav.addView(back, backParams);
        TextView title = a.ui.text(folder.name, 22, R.color.ui_text, a.WEIGHT_MEDIUM);
        title.setLetterSpacing(-0.01f);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(a.ui.dp(2));
        nav.addView(title, titleParams);
        nav.addView(a.moreButton("文件夹「" + folder.name + "」的更多操作",
                v -> showFolderMenu(folder)));
        page.addView(nav);
        page.addView(a.ui.withTop(a.ui.text(
                countFolderFlows(folder.id) + " 个流程", 14, R.color.ui_secondary,
                a.WEIGHT_REGULAR), 4));

        final LinearLayout folderContentsBox = new LinearLayout(a);
        folderContentsBox.setOrientation(LinearLayout.VERTICAL);
        final EditText[] folderSearchHolder = new EditText[1];
        LinearLayout folderSearchBox = a.ui.searchBox("搜索当前文件夹内的流程",
                folderFlowQuery, folderSearchHolder, query -> {
                    folderFlowQuery = query;
                    populateFolderContents(folder, folderContentsBox);
                });
        LinearLayout.LayoutParams folderSearchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        folderSearchParams.topMargin = a.ui.dp(10);
        page.addView(folderSearchBox, folderSearchParams);

        Button batch = smallPill("导出", true, R.drawable.ic_download);
        batch.setOnClickListener(v -> exportFolder(folder));
        Button openExport = smallPill("查看导出文件", false, R.drawable.ic_folder);
        openExport.setContentDescription("打开导出文件所在文件夹");
        openExport.setOnClickListener(v -> openFolderExport(folder));
        LinearLayout actions = a.ui.row();
        actions.addView(batch);
        LinearLayout.LayoutParams openParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(44));
        openParams.setMarginStart(a.ui.dp(8));
        actions.addView(openExport, openParams);
        page.addView(a.ui.withTop(actions, 12));
        page.addView(folderContentsBox);
        populateFolderContents(folder, folderContentsBox);
        return scrollPage(page);
    }

    /** 文件夹内列表：按名称排序，并按当前搜索结果过滤。 */
    void populateFolderContents(FlowFolder folder, LinearLayout box) {
        box.removeAllViews();
        ArrayList<Flow> contents = new ArrayList<>();
        for (Flow flow : a.flows) {
            if (folder.id.equals(flow.folderId)) {
                contents.add(flow);
            }
        }
        contents.sort((left, right) -> NameLogic.compareNames(left.name, right.name));
        String query = NameLogic.normalize(folderFlowQuery).toLowerCase(Locale.ROOT);
        ArrayList<Flow> shown = new ArrayList<>();
        for (Flow flow : contents) {
            if (query.isEmpty()
                    || NameLogic.normalize(flow.name).toLowerCase(Locale.ROOT).contains(query)) {
                shown.add(flow);
            }
        }
        if (shown.isEmpty()) {
            LinearLayout empty = a.ui.card();
            String message = contents.isEmpty()
                    ? "这个文件夹还没有流程\n回到流程页，把流程拖到文件夹上，或在流程更多操作里选「移动到」。"
                    : "没有找到匹配的流程";
            TextView emptyText = a.ui.text(message, 14, R.color.ui_secondary,
                    a.WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.25f);
            emptyText.setPadding(0, a.ui.dp(12), 0, a.ui.dp(12));
            empty.addView(emptyText);
            box.addView(a.ui.withTop(empty, 14));
            return;
        }
        for (Flow flow : shown) {
            box.addView(buildFlowCard(flow, false));
        }
    }

    View buildFlowCard(Flow flow, boolean draggable) {
        LinearLayout item = a.ui.card();
        LinearLayout titleRow = a.ui.row();
        titleRow.setGravity(Gravity.TOP);
        LinearLayout main = new LinearLayout(a);
        main.setOrientation(LinearLayout.VERTICAL);
        TextView flowTitle = a.ui.text(flow.name, 17, R.color.ui_text, a.WEIGHT_BOLD);
        flowTitle.setLetterSpacing(-0.01f);
        flowTitle.setSingleLine(true);
        flowTitle.setEllipsize(TextUtils.TruncateAt.END);
        main.addView(flowTitle);
        String meta = flow.steps.size() + " 步 · "
                + (flow.targetPackage.isEmpty() ? "未指定应用" : flow.targetPackage)
                + " · " + a.formatTime(flow.updatedAt);
        TextView metaView = a.ui.text(meta, 13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        metaView.setSingleLine(true);
        metaView.setEllipsize(TextUtils.TruncateAt.END);
        main.addView(a.ui.withTop(metaView, 2));
        titleRow.addView(main, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(a.moreButton("流程「" + flow.name + "」的更多操作",
                v -> showFlowMenu(flow)));
        if (draggable) {
            ImageView handle = new ImageView(a);
            handle.setImageResource(R.drawable.ic_drag);
            handle.setColorFilter(a.palette.tertiary);
            handle.setPadding(a.ui.dp(10), a.ui.dp(10), a.ui.dp(10), a.ui.dp(10));
            handle.setBackground(a.ui.pressable(a.palette.fill, 12, 0xA6));
            handle.setContentDescription("长按拖动流程「" + flow.name + "」到文件夹");
            handle.setOnLongClickListener(v -> {
                ClipData data = ClipData.newPlainText("flowId", flow.id);
                handle.startDragAndDrop(data, new View.DragShadowBuilder(handle), null, 0);
                return true;
            });
            LinearLayout.LayoutParams dragParams =
                    new LinearLayout.LayoutParams(a.ui.dp(40), a.ui.dp(40));
            dragParams.setMarginStart(a.ui.dp(4));
            titleRow.addView(handle, dragParams);
        }
        item.addView(titleRow);

        LinearLayout flowActions = a.ui.row();
        Button flowReplay = smallPill("回放", false, R.drawable.ic_play);
        flowReplay.setOnClickListener(v -> a.startReplay(flow.name, a.enabledSteps(flow)));
        flowActions.addView(flowReplay, new LinearLayout.LayoutParams(0, a.ui.dp(44), 1f));
        Button flowSchedule = smallPill("定时", false, R.drawable.ic_clock);
        flowSchedule.setOnClickListener(v ->
                a.showScheduleDialog(ScheduleTask.TARGET_FLOW, flow.id, flow.name));
        LinearLayout.LayoutParams scheduleParams =
                new LinearLayout.LayoutParams(0, a.ui.dp(44), 1f);
        scheduleParams.setMarginStart(a.ui.dp(8));
        flowActions.addView(flowSchedule, scheduleParams);
        item.addView(a.ui.withTop(flowActions, 12));
        item.setOnClickListener(v -> {
            a.openFlow = flow;
            codeExportOpen = false;
            a.history.clear();
            rebuildFlowView();
        });
        item.setOnLongClickListener(v -> {
            showFlowMenu(flow);
            return true;
        });
        return a.ui.withTop(item, 12);
    }

    boolean handleFolderDrag(View target, FlowFolder folder, DragEvent event) {
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                return true;
            case DragEvent.ACTION_DRAG_ENTERED:
                target.setAlpha(0.62f);
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
                target.setAlpha(1f);
                return true;
            case DragEvent.ACTION_DRAG_ENDED:
                target.setAlpha(1f);
                return true;
            case DragEvent.ACTION_DRAG_LOCATION:
                return true;
            case DragEvent.ACTION_DROP:
                target.setAlpha(1f);
                if (event.getClipData() == null || event.getClipData().getItemCount() == 0) {
                    return true;
                }
                CharSequence id = event.getClipData().getItemAt(0).getText();
                if (id == null) {
                    return true;
                }
                for (Flow flow : a.flows) {
                    if (flow.id.equals(id.toString()) && !folder.id.equals(flow.folderId)) {
                        flow.folderId = folder.id;
                        flow.touch();
                        saveFlows();
                        a.ui.toast("已移入文件夹「" + folder.name + "」");
                        // 拖拽回调内同步重建会移除正在接收 DragEvent 的视图，必须延后。
                        rebuildFlowViewAfterGesture();
                        return true;
                    }
                }
                return true;
            default:
                return false;
        }
    }

    void openFolder(FlowFolder folder) {
        openFolder(folder, "");
    }

    void openFolder(FlowFolder folder, String filter) {
        openFolderId = folder.id;
        folderFlowQuery = filter == null ? "" : filter;
        a.openFlow = null;
        codeExportOpen = false;
        rebuildFlowView();
    }

    FlowFolder findFolder(String id) {
        for (FlowFolder folder : folders) {
            if (folder.id.equals(id)) {
                return folder;
            }
        }
        return null;
    }

    int countFolderFlows(String folderId) {
        int count = 0;
        for (Flow flow : a.flows) {
            if (folderId.equals(flow.folderId)) {
                count++;
            }
        }
        return count;
    }

    void createFolder() {
        String initial = NameLogic.defaultName("文件夹", folderNames(),
                System.currentTimeMillis());
        a.promptText("新建文件夹", initial, value -> {
            String name = NameLogic.normalize(value);
            if (name.isEmpty()) {
                a.ui.toast("文件夹名不能为空");
                return;
            }
            if (NameLogic.contains(folderNames(), name)) {
                a.ui.toast("已存在同名文件夹「" + name + "」，换一个名称");
                return;
            }
            FlowFolder folder = new FlowFolder();
            folder.id = UUID.randomUUID().toString();
            folder.name = name;
            folder.createdAt = System.currentTimeMillis();
            folder.updatedAt = folder.createdAt;
            folders.add(0, folder);
            FlowStore.saveFolders(a, folders);
            a.ui.toast("已新建文件夹「" + name + "」");
            rebuildFlowView();
        });
    }

    void showFolderMenu(FlowFolder folder) {
        String[] labels = {"导出", "查看导出文件", "重命名", "删除"};
        int[] icons = {R.drawable.ic_download, R.drawable.ic_folder,
                R.drawable.ic_edit, R.drawable.ic_clear};
        a.showMoreMenu(folder.name, labels, icons, 3, which -> {
            if (which == 0) {
                exportFolder(folder);
            } else if (which == 1) {
                openFolderExport(folder);
            } else if (which == 2) {
                a.promptText("重命名文件夹", folder.name, value -> {
                    String name = NameLogic.normalize(value);
                    if (name.isEmpty()) {
                        a.ui.toast("文件夹名不能为空");
                        return;
                    }
                    ArrayList<String> others = folderNames();
                    others.remove(folder.name);
                    if (NameLogic.contains(others, name)) {
                        a.ui.toast("已存在同名文件夹「" + name + "」，换一个名称");
                        return;
                    }
                    if (name.equals(folder.name)) {
                        return;
                    }
                    folder.name = name;
                    folder.touch();
                    FlowStore.saveFolders(a, folders);
                    a.ui.toast("已重命名文件夹「" + name + "」");
                    rebuildFlowView();
                });
            } else {
                AppleDialog.confirm(a, "删除文件夹？",
                        "「" + folder.name + "」中的流程会移回流程页面，不会删除流程本身。",
                        "取消", "删除", true, () -> {
                            for (Flow flow : a.flows) {
                                if (folder.id.equals(flow.folderId)) {
                                    flow.folderId = "";
                                    flow.touch();
                                }
                            }
                            folders.remove(folder);
                            FlowStore.saveFlows(a, a.flows);
                            FlowStore.saveFolders(a, folders);
                            if (folder.id.equals(openFolderId)) {
                                openFolderId = "";
                            }
                            a.ui.toast("已删除文件夹，流程已移回流程页面");
                            rebuildFlowView();
                        });
            }
        });
    }

    void showMoveFlowToFolder(Flow flow) {
        String[] labels = new String[folders.size() + 1];
        int[] icons = new int[labels.length];
        labels[0] = "流程页面";
        icons[0] = R.drawable.ic_flow;
        for (int i = 0; i < folders.size(); i++) {
            labels[i + 1] = folders.get(i).name;
            icons[i + 1] = R.drawable.ic_folder;
        }
        a.showActionSheet("移动到", labels, icons, -1, index -> {
            String folderId = index == 0 ? "" : folders.get(index - 1).id;
            if (folderId.equals(flow.folderId)) {
                a.ui.toast("流程已在该位置");
                return;
            }
            flow.folderId = folderId;
            flow.touch();
            saveFlows();
            a.ui.toast(index == 0 ? "已移回流程页面"
                    : "已移入文件夹「" + folders.get(index - 1).name + "」");
            rebuildFlowView();
        });
    }

    void showFlowMenu(Flow flow) {
        String[] labels = {"回放", "设定时任务", "重命名", "复制", "移动到",
                "导出 JSON", "导出自动化代码", "删除"};
        int[] icons = {R.drawable.ic_play, R.drawable.ic_clock, R.drawable.ic_edit,
                R.drawable.ic_copy, R.drawable.ic_folder, R.drawable.ic_share, R.drawable.ic_open,
                R.drawable.ic_clear};
        a.showMoreMenu(flow.name, labels, icons, 7, which -> {
            switch (which) {
                case 0:
                    a.startReplay(flow.name, a.enabledSteps(flow));
                    break;
                case 1:
                    a.showScheduleDialog(ScheduleTask.TARGET_FLOW, flow.id, flow.name);
                    break;
                case 2:
                    a.promptText("重命名流程", flow.name, value -> {
                        renameFlow(flow, value);
                    });
                    break;
                case 3: {
                    Flow copy = flow.copy();
                    copy.id = UUID.randomUUID().toString();
                    copy.name = NameLogic.unique(flow.name + " 副本", flowNames());
                    copy.createdAt = System.currentTimeMillis();
                    copy.touch();
                    a.flows.add(0, copy);
                    saveFlows();
                    a.ui.toast("已复制为「" + copy.name + "」");
                    rebuildFlowView();
                    break;
                }
                case 4:
                    showMoveFlowToFolder(flow);
                    break;
                case 5:
                    exportFlow(flow);
                    break;
                case 6:
                    exportSingleFlowZip(flow);
                    break;
                default:
                    deleteFlow(flow);
            }
        });
    }

    void deleteFlow(Flow flow) {
        java.util.List<Workflow> referencing =
                Workflow.referencing(flow.id, FlowStore.loadWorkflows(a));
        if (!referencing.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (Workflow workflow : referencing) {
                if (names.length() > 0) {
                    names.append("、");
                }
                names.append("「").append(workflow.name).append("」");
            }
            AppleDialog.message(a, "不能删除这个流程",
                    "它被编排 " + names + " 引用。先到编排里移除引用，再删除。");
            return;
        }
        AppleDialog.confirm(a, "删除流程？",
                "「" + flow.name + "」将被删除，删除后 5 秒内可撤销。",
                "取消", "删除", true, () -> {
                    int index = a.flows.indexOf(flow);
                    a.flows.remove(flow);
                    if (a.openFlow == flow) {
                        a.openFlow = null;
                        codeExportOpen = false;
                    }
                    saveFlows();
                    rebuildFlowView();
                    showUndoBar("已删除流程「" + flow.name + "」", () -> {
                        a.flows.add(Math.max(0, Math.min(index, a.flows.size())), flow);
                        saveFlows();
                        a.ui.toast("已恢复流程「" + flow.name + "」");
                        rebuildFlowView();
                    });
                });
    }

    View buildFlowDetail(Flow flow) {
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout nav = a.ui.row();
        ImageView back = new ImageView(a);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(a.palette.accent);
        back.setPadding(a.ui.dp(8), a.ui.dp(8), a.ui.dp(8), a.ui.dp(8));
        back.setContentDescription("返回流程列表");
        back.setOnClickListener(v -> {
            a.openFlow = null;
            codeExportOpen = false;
            rebuildFlowView();
        });
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                a.ui.dp(40), a.ui.dp(40));
        backParams.setMarginStart(-a.ui.dp(8));
        nav.addView(back, backParams);

        TextView title = a.ui.text(flow.name, 20, R.color.ui_text, a.WEIGHT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLetterSpacing(-0.015f);
        title.setOnClickListener(v -> a.promptText("重命名流程", flow.name, value -> {
            renameFlow(flow, value);
        }));
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(a.ui.dp(2));
        titleParams.setMarginEnd(a.ui.dp(8));
        nav.addView(title, titleParams);
        Button replay = smallPill("回放", true, R.drawable.ic_play);
        replay.setOnClickListener(v -> a.startReplay(flow.name, a.enabledSteps(flow)));
        nav.addView(replay);
        page.addView(nav);

        page.addView(a.ui.withTop(a.ui.text(flow.steps.size() + " 步"
                + (flow.targetPackage.isEmpty() ? "" : " · " + flow.targetPackage)
                + " · 点步骤可修改定位与备注", 13, R.color.ui_secondary,
                a.WEIGHT_REGULAR), 6));

        LinearLayout actions = a.ui.row();
        Button schedule = smallPill("定时", false, R.drawable.ic_clock);
        schedule.setOnClickListener(v ->
                a.showScheduleDialog(ScheduleTask.TARGET_FLOW, flow.id, flow.name));
        actions.addView(schedule);
        Button export = smallPill("导出", false, R.drawable.ic_share);
        export.setOnClickListener(v -> showExportOptions(flow));
        LinearLayout.LayoutParams exportParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(44));
        exportParams.setMarginStart(a.ui.dp(8));
        actions.addView(export, exportParams);
        page.addView(a.ui.withTop(actions, 12));

        LinearLayout stepsBox = new LinearLayout(a);
        stepsBox.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < flow.steps.size(); i++) {
            stepsBox.addView(buildStepCard(flow, i, stepsBox));
        }
        page.addView(a.ui.withTop(stepsBox, 4));

        Button addStep = a.ui.makeButton();
        addStep.setText("添加步骤");
        addStep.setTextSize(15);
        a.ui.styleDashed(addStep);
        a.ui.setPillIcon(addStep, R.drawable.ic_plus);
        addStep.setOnClickListener(v -> showAddStepDialog(flow));
        LinearLayout.LayoutParams addStepParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(50));
        addStepParams.topMargin = a.ui.dp(14);
        page.addView(addStep, addStepParams);

        TextView foot = a.ui.text("密码只记变量 · 步骤可拖动排序，删除可撤销",
                12, R.color.ui_tertiary, a.WEIGHT_REGULAR);
        foot.setGravity(Gravity.CENTER);
        page.addView(a.ui.withTop(foot, 16));
        return scrollPage(page);
    }

    View buildCodeExportPage(Flow flow) {
        DisplayMetrics metrics = a.getResources().getDisplayMetrics();
        PageObjectExporter.Bundle bundle = PageObjectExporter.export(
                flow, resolveAppActivity(flow.targetPackage),
                metrics.widthPixels, metrics.heightPixels);
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout nav = a.ui.row();
        ImageView back = new ImageView(a);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(a.palette.accent);
        back.setPadding(a.ui.dp(8), a.ui.dp(8), a.ui.dp(8), a.ui.dp(8));
        back.setContentDescription("返回流程详情");
        back.setOnClickListener(v -> {
            codeExportOpen = false;
            rebuildFlowView();
        });
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                a.ui.dp(40), a.ui.dp(40));
        backParams.setMarginStart(-a.ui.dp(8));
        nav.addView(back, backParams);
        TextView title = a.ui.text("导出自动化代码", 22, R.color.ui_text,
                a.WEIGHT_MEDIUM);
        title.setLetterSpacing(-0.01f);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(a.ui.dp(2));
        nav.addView(title, titleParams);
        page.addView(nav);
        page.addView(a.ui.withTop(a.ui.text(
                "Page Object · appium-po-framework", 13, R.color.ui_secondary,
                a.WEIGHT_REGULAR), 4));

        LinearLayout actions = a.ui.row();
        Button downloadAll = smallPill("下载全部", true, R.drawable.ic_download);
        downloadAll.setOnClickListener(v -> downloadFlowCode(flow, bundle));
        actions.addView(downloadAll);
        Button share = smallPill("分享文本", false, R.drawable.ic_share);
        share.setOnClickListener(v -> shareExportBundle(flow, bundle));
        LinearLayout.LayoutParams shareParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(44));
        shareParams.setMarginStart(a.ui.dp(8));
        actions.addView(share, shareParams);
        page.addView(a.ui.withTop(actions, 12));

        page.addView(a.ui.withTop(a.ui.sectionLabel("文件放到这里"), 22));
        LinearLayout pathCard = a.ui.card();
        TextView paths = monoText(
                "appium-po-framework/\n"
                        + "├─ pages/\n"
                        + "│  └─ " + bundle.pageFileName + "   ← 新文件\n"
                        + "├─ testcases/\n"
                        + "│  └─ " + bundle.testFileName + "   ← 新文件\n"
                        + "└─ config/\n"
                        + "   └─ environment.ini              ← 修改配置",
                12);
        pathCard.addView(paths);
        pathCard.addView(a.ui.withTop(a.ui.text(
                "pages/ 放页面对象，testcases/ 放设备用例；环境配置在 config/environment.ini 里改。",
                13, R.color.ui_secondary, a.WEIGHT_REGULAR), 8));
        pathCard.addView(a.ui.withTop(copyButton("复制路径说明",
                "文件路径", "pages/" + bundle.pageFileName + "\n"
                        + "testcases/" + bundle.testFileName + "\n"
                        + "config/environment.ini"), 10));
        page.addView(a.ui.withTop(pathCard, 8));

        page.addView(a.ui.withTop(a.ui.sectionLabel("需要改的配置"), 22));
        LinearLayout configCard = a.ui.card();
        configCard.addView(monoText(bundle.configSnippet, 12));
        configCard.addView(a.ui.withTop(a.ui.text(
                "FULL_RESET=true 时请在 APP 里填 APK 绝对路径；APP 留空时请把 FULL_RESET 设为 false。",
                13, R.color.ui_secondary, a.WEIGHT_REGULAR), 8));
        configCard.addView(a.ui.withTop(copyButton("复制配置片段",
                "Appium 配置", bundle.configSnippet), 10));
        page.addView(a.ui.withTop(configCard, 8));

        page.addView(a.ui.withTop(a.ui.sectionLabel("使用说明"), 22));
        LinearLayout guideCard = a.ui.card();
        TextView guide = a.ui.text(bundle.guide, 13, R.color.ui_text,
                a.WEIGHT_REGULAR);
        guide.setLineSpacing(0, 1.3f);
        guide.setTextIsSelectable(true);
        guideCard.addView(guide);
        page.addView(a.ui.withTop(guideCard, 8));

        page.addView(a.ui.withTop(a.ui.sectionLabel("页面对象代码"), 22));
        LinearLayout pageCard = codeCard("pages/" + bundle.pageFileName,
                bundle.pageCode, "页面对象");
        page.addView(a.ui.withTop(pageCard, 8));

        page.addView(a.ui.withTop(a.ui.sectionLabel("pytest 用例"), 22));
        LinearLayout testCard = codeCard("testcases/" + bundle.testFileName,
                bundle.testCode, "测试用例");
        page.addView(a.ui.withTop(testCard, 8));

        if (!bundle.warnings.isEmpty()) {
            page.addView(a.ui.withTop(a.ui.sectionLabel("待补全"), 22));
            LinearLayout warnCard = a.ui.card();
            for (String warning : bundle.warnings) {
                TextView row = a.ui.text("• " + warning, 13, R.color.ui_secondary,
                        a.WEIGHT_REGULAR);
                row.setLineSpacing(0, 1.25f);
                warnCard.addView(a.ui.withTop(row, 4));
            }
            page.addView(a.ui.withTop(warnCard, 8));
        }
        return scrollPage(page);
    }

    private void downloadFlowCode(Flow flow, PageObjectExporter.Bundle bundle) {
        LinkedHashMap<String, String> files = new LinkedHashMap<>();
        files.put("pages/" + bundle.pageFileName, bundle.pageCode);
        files.put("testcases/" + bundle.testFileName, bundle.testCode);
        String saved = CodeDownloader.saveFiles(a, "UiProbe/" + bundle.slug, files);
        if (saved == null) {
            a.ui.toastLong("下载失败，请检查存储空间后重试");
            return;
        }
        a.ui.toastLong("已下载 2 个 Python 文件到 " + saved + "（未压缩）");
        OpLog.info(a, "下载自动化代码「" + flow.name + "」2 个文件");
    }

    void exportFolder(FlowFolder folder) {
        ArrayList<Flow> contents = new ArrayList<>();
        for (Flow flow : a.flows) {
            if (folder.id.equals(flow.folderId)) {
                contents.add(flow);
            }
        }
        if (contents.isEmpty()) {
            a.ui.toast("这个文件夹还没有流程，先放入流程再导出");
            return;
        }
        DisplayMetrics metrics = a.getResources().getDisplayMetrics();
        LinkedHashMap<String, String> files = new LinkedHashMap<>();
        Set<String> usedSlugs = new HashSet<>();
        String zipName = EnglishName.slug(folder.name, folder.id) + ".zip";
        StringBuilder guide = new StringBuilder();
        guide.append("# 文件夹导出说明\n\n")
                .append("- 文件夹：").append(folder.name).append("\n")
                .append("- 流程数量：").append(contents.size()).append("\n")
                .append("- 导出形式：单个 zip 压缩包，内部包含 `pages/`、`testcases/` 和本说明文档\n")
                .append("- 压缩包名：").append(zipName).append("\n")
                .append("- 导出位置：`Download/UiProbe/").append(zipName)
                .append("`（Android 10 及以上；Android 9 及以下保存到应用专属下载目录，路径见导出提示）\n\n")
                .append("## 流程与文件对应\n\n")
                .append("| 原流程名 | 页面对象 | 用例文件 | 类名 | 目标应用 |\n")
                .append("| --- | --- | --- | --- | --- |\n");

        StringBuilder detail = new StringBuilder();
        for (Flow flow : contents) {
            String base = PageObjectExporter.slug(flow);
            String slug = base;
            int suffix = 2;
            while (!usedSlugs.add(slug)) {
                slug = base + "_" + suffix++;
            }
            PageObjectExporter.Bundle bundle = PageObjectExporter.exportWithSlug(
                    flow, resolveAppActivity(flow.targetPackage),
                    metrics.widthPixels, metrics.heightPixels, slug);
            files.put("pages/" + bundle.pageFileName, bundle.pageCode);
            files.put("testcases/" + bundle.testFileName, bundle.testCode);
            guide.append("| ").append(flow.name)
                    .append(" | pages/").append(bundle.pageFileName)
                    .append(" | testcases/").append(bundle.testFileName)
                    .append(" | ").append(bundle.className)
                    .append(" | ").append(flow.targetPackage.isEmpty() ? "未指定" : flow.targetPackage)
                    .append(" |\n");
            detail.append("\n### ").append(flow.name).append("\n\n")
                    .append("- 页面对象：`pages/").append(bundle.pageFileName).append("`\n")
                    .append("- 用例：`testcases/").append(bundle.testFileName).append("`\n")
                    .append("- 目标应用：`").append(flow.targetPackage.isEmpty()
                            ? "未指定" : flow.targetPackage).append("`\n")
                    .append("- 配置片段：\n\n```ini\n")
                    .append(bundle.configSnippet.trim()).append("\n```\n");
            if (!bundle.warnings.isEmpty()) {
                detail.append("- 待补全：");
                for (String warning : bundle.warnings) {
                    detail.append("\n  - ").append(warning);
                }
                detail.append("\n");
            }
        }
        guide.append("\n## 需要改的配置\n\n")
                .append("1. 解压后，将 `pages/` 和 `testcases/` 复制到 appium-po-framework 项目对应目录。\n")
                .append("2. 在 `config/environment.ini` 中设置设备、App 包名、Activity 和等待时间。\n")
                .append("3. 本批流程使用的配置片段见下方；同一应用只需保留一份配置。\n\n")
                .append("## 每个文件的说明\n")
                .append(detail);
        files.put("README.md", guide.toString());

        String saved = CodeDownloader.saveZip(a, "UiProbe", zipName, files);
        if (saved == null) {
            a.ui.toastLong("导出失败，请检查存储空间后重试");
            return;
        }
        int pyCount = contents.size() * 2;
        a.ui.toastLong("已导出 " + contents.size() + " 条流程（" + pyCount
                + " 个 .py + README.md）到压缩包 " + saved);
        OpLog.info(a, "导出文件夹「" + folder.name + "」压缩包 " + zipName);
    }

    void openFolderExport(FlowFolder folder) {
        if (!CodeDownloader.openExportDirectory(a, "UiProbe")) {
            a.ui.toastLong("还没有找到导出文件，请先点「导出」，或到文件管理器的 Download/UiProbe 查看");
        }
    }

    /**
     * 输入内容里引用 ${变量名} 时，实时预览定义值；不存在或格式错误标红并提示。
     * 变量必须独占整段输入内容，和回放/导出的解析规则保持一致。
     */
    void bindVariableInput(final EditText input, final TextView status,
                           final List<FlowVariable> variables) {
        final boolean[] updating = {false};
        final Runnable refresh = () -> {
            if (updating[0]) {
                return;
            }
            updating[0] = true;
            try {
                Editable text = input.getText();
                for (VariableSpan span : text.getSpans(0, text.length(), VariableSpan.class)) {
                    text.removeSpan(span);
                }
                VariableLogic.Check check = VariableLogic.check(text.toString(), variables);
                if (check.hasReference && check.highlightEnd > check.highlightStart) {
                    int color = check.error ? a.palette.red
                            : check.warning ? a.palette.amber : a.palette.accent;
                    text.setSpan(new VariableSpan(color), check.highlightStart,
                            Math.min(check.highlightEnd, text.length()),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                status.setText(check.message);
                int statusColor = check.error ? a.palette.red
                        : check.warning ? a.palette.amber
                        : check.valid ? a.palette.accentText : a.palette.secondary;
                status.setTextColor(statusColor);
            } finally {
                updating[0] = false;
            }
        };
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                refresh.run();
            }
        });
        refresh.run();
    }

    static final class VariableSpan extends ForegroundColorSpan {
        VariableSpan(int color) {
            super(color);
        }
    }

    private TextView monoText(String value, float size) {
        TextView view = a.ui.text(value, size, R.color.ui_text, a.WEIGHT_REGULAR);
        view.setTypeface(Typeface.MONOSPACE);
        view.setLineSpacing(0, 1.25f);
        view.setTextIsSelectable(true);
        return view;
    }

    private LinearLayout codeCard(String title, String code, String copyLabel) {
        LinearLayout card = a.ui.card();
        card.addView(a.ui.text(title, 15, R.color.ui_text, a.WEIGHT_BOLD));
        TextView body = monoText(code, 11.5f);
        card.addView(a.ui.withTop(body, 8));
        card.addView(a.ui.withTop(copyButton("复制" + copyLabel,
                copyLabel, code), 10));
        return card;
    }

    private Button copyButton(String label, String copyLabel, String value) {
        Button button = smallPill(label, false, R.drawable.ic_copy);
        button.setOnClickListener(v -> a.probePage.copy(copyLabel, value));
        return button;
    }

    private String resolveAppActivity(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return "";
        }
        try {
            Intent launch = a.getPackageManager().getLaunchIntentForPackage(packageName);
            if (launch != null && launch.getComponent() != null) {
                return launch.getComponent().getClassName();
            }
        } catch (RuntimeException ignored) {
            // 包可见性受限时保留占位，由用户填写。
        }
        return "";
    }

    private void shareExportBundle(Flow flow, PageObjectExporter.Bundle bundle) {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_SUBJECT, flow.name + " Page Object 代码");
        share.putExtra(Intent.EXTRA_TEXT, bundle.allText());
        try {
            a.startActivity(Intent.createChooser(share, "分享自动化代码"));
            OpLog.info(a, "导出自动化代码「" + flow.name + "」");
        } catch (RuntimeException e) {
            a.probePage.copy("自动化代码导出", bundle.allText());
            a.ui.toast("没有可分享的应用，代码已复制到剪贴板");
        }
    }

    View buildStepCard(Flow flow, int index, LinearLayout stepsBox) {
        FlowStep step = flow.steps.get(index);
        LinearLayout card = a.ui.card();
        card.setPadding(a.ui.dp(14), a.ui.dp(13), a.ui.dp(14), a.ui.dp(12));
        card.setAlpha(step.enabled ? 1f : 0.5f);

        LinearLayout header = a.ui.row();
        TextView number = a.ui.text(String.valueOf(index + 1), 13, R.color.ui_accent_text,
                a.WEIGHT_BOLD);
        number.setGravity(Gravity.CENTER);
        number.setBackground(a.ui.circle(a.palette.tonal));
        header.addView(number, new LinearLayout.LayoutParams(a.ui.dp(26), a.ui.dp(26)));

        LinearLayout main = new LinearLayout(a);
        main.setOrientation(LinearLayout.VERTICAL);
        TextView name = a.ui.text(step.name, 17, R.color.ui_text, a.WEIGHT_BOLD);
        name.setLetterSpacing(-0.01f);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        main.addView(name);
        LinearLayout tags = a.ui.row();
        tags.addView(stepTag(FlowStep.actionLabel(step.action),
                actionTagColor(step.action)));
        if (step.needsLocator) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMarginStart(a.ui.dp(6));
            tags.addView(stepTag("需补定位", a.palette.red), params);
        }
        if (!step.enabled) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMarginStart(a.ui.dp(6));
            tags.addView(stepTag("已禁用", a.palette.tertiary), params);
        }
        main.addView(a.ui.withTop(tags, 4));
        LinearLayout.LayoutParams mainParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mainParams.setMarginStart(a.ui.dp(10));
        header.addView(main, mainParams);
        header.addView(a.moreButton("步骤「" + step.name + "」的更多操作",
                v -> showStepMenu(flow, index)));

        ImageView handle = new ImageView(a);
        handle.setImageResource(R.drawable.ic_drag);
        handle.setColorFilter(a.palette.tertiary);
        handle.setPadding(a.ui.dp(10), a.ui.dp(10), a.ui.dp(10), a.ui.dp(10));
        handle.setContentDescription("拖动排序");
        handle.setLayoutParams(new LinearLayout.LayoutParams(a.ui.dp(44), a.ui.dp(44)));
        header.addView(handle);
        card.addView(header);

        String detail = stepDetailText(step);
        if (!detail.isEmpty()) {
            View divider = new View(a);
            divider.setBackgroundColor(a.palette.separator);
            LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, a.ui.dp(0.5f)));
            dividerParams.topMargin = a.ui.dp(9);
            card.addView(divider, dividerParams);
            LinearLayout detailBox = new LinearLayout(a);
            detailBox.setOrientation(LinearLayout.VERTICAL);
            // 与步骤名称的文字起点对齐（卡片左内边距 14dp + 序号 26dp + 间距 10dp = 50dp，
            // 相对卡片内容区缩进 36dp），属性值紧跟在属性名后面。
            detailBox.setPadding(a.ui.dp(36), 0, 0, 0);
            String[] lines = detail.split("\n");
            for (int lineIndex = 0; lineIndex < lines.length; lineIndex++) {
                String line = lines[lineIndex];
                int split = line.indexOf('：');
                String label = split > 0 ? line.substring(0, split) : "内容";
                String value = split >= 0 ? line.substring(split + 1) : line;
                if (value.trim().isEmpty()) {
                    continue;
                }
                SpannableStringBuilder lineText = new SpannableStringBuilder();
                int labelStart = lineText.length();
                lineText.append(label).append("：");
                lineText.setSpan(new ForegroundColorSpan(a.palette.secondary),
                        labelStart, lineText.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                lineText.setSpan(new RelativeSizeSpan(0.95f),
                        labelStart, lineText.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                int valueStart = lineText.length();
                lineText.append(value.trim());
                lineText.setSpan(new ForegroundColorSpan(a.palette.text),
                        valueStart, lineText.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                lineText.setSpan(new StyleSpan(Typeface.BOLD),
                        valueStart, lineText.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                TextView detailView = a.ui.text(lineText, 12.5f, R.color.ui_text,
                        a.WEIGHT_REGULAR);
                detailView.setLineSpacing(0, 1.22f);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                rowParams.topMargin = lineIndex == 0 ? a.ui.dp(8) : a.ui.dp(5);
                detailBox.addView(detailView, rowParams);
            }
            card.addView(detailBox);
        }

        card.setOnClickListener(v -> showSimpleStepEditor(flow, step, null));
        card.setOnLongClickListener(v -> {
            showStepMenu(flow, index);
            return true;
        });
        attachDragHandle(handle, card, flow, index);
        return a.ui.withTop(card, 10);
    }

    /** 动作类型标签：圆角实心色块，不同动作类别用不同颜色。 */
    private TextView stepTag(String text, int color) {
        TextView tag = a.ui.text(text, 11.5f, R.color.ui_text, a.WEIGHT_BOLD);
        tag.setSingleLine(true);
        tag.setEllipsize(TextUtils.TruncateAt.END);
        tag.setGravity(Gravity.CENTER);
        tag.setPadding(a.ui.dp(8), a.ui.dp(3), a.ui.dp(8), a.ui.dp(3));
        tag.setMaxWidth(a.ui.dp(190));
        tag.setTextColor(color == a.palette.amber ? a.palette.text : 0xFFFFFFFF);
        tag.setBackground(a.ui.round(color, 8));
        return tag;
    }

    private int actionTagColor(String action) {
        if (action == null) {
            return a.palette.accent;
        }
        if (action.startsWith("assert")) {
            return a.palette.red;
        }
        if (action.startsWith("wait")) {
            return a.palette.amber;
        }
        if (action.startsWith("swipe") || action.startsWith("scroll")
                || action.equals(FlowStep.ACTION_DRAG)
                || action.equals(FlowStep.ACTION_PINCH)
                || action.equals(FlowStep.ACTION_BACK)
                || action.equals(FlowStep.ACTION_KEY)
                || action.equals(FlowStep.ACTION_IME_ENTER)
                || action.equals(FlowStep.ACTION_HIDE_KEYBOARD)) {
            return a.palette.green;
        }
        if (action.equals(FlowStep.ACTION_LAUNCH)
                || action.equals(FlowStep.ACTION_CLOSE_APP)
                || action.equals(FlowStep.ACTION_RESTART_APP)
                || action.equals(FlowStep.ACTION_CLEAR_APP_DATA)
                || action.equals(FlowStep.ACTION_INSTALL_APP)
                || action.equals(FlowStep.ACTION_UNINSTALL_APP)
                || action.startsWith("get_") || action.startsWith("set_")
                || action.equals(FlowStep.ACTION_IF)
                || action.equals(FlowStep.ACTION_LOOP)
                || action.equals(FlowStep.ACTION_FOREACH)
                || action.equals(FlowStep.ACTION_SUBFLOW)) {
            return a.palette.purple;
        }
        return a.palette.accent;
    }

    /** 横线下只保留本动作执行真正需要的参数，不再混入 bounds 或输入值等无关内容。 */
    private String stepDetailText(FlowStep step) {
        ArrayList<String> lines = new ArrayList<>();
        String action = step.action == null ? "" : step.action;
        if (FlowStep.ACTION_CLICK_COORD.equals(action)) {
            if (step.hasCoordinateFallback()) {
                addDetail(lines, "X坐标",
                        formatPercent(step.coordinateXRatio * 100f) + "%");
                addDetail(lines, "Y坐标",
                        formatPercent(step.coordinateYRatio * 100f) + "%");
            } else if (!step.param("x").isEmpty() || !step.param("y").isEmpty()) {
                addDetail(lines, "X坐标", step.param("x") + "%");
                addDetail(lines, "Y坐标", step.param("y") + "%");
            }
        } else {
            addLocatorDetails(lines, step);
            if (FlowStep.ACTION_LONG_CLICK.equals(action)) {
                addDetail(lines, "时长", step.param("duration").isEmpty()
                        ? "600 毫秒" : step.param("duration") + " 毫秒");
            } else if (FlowStep.ACTION_DOUBLE_CLICK.equals(action)) {
                // 双指/双击只需要定位。
            } else if (FlowStep.ACTION_INPUT.equals(action)) {
                addDetail(lines, "输入文本", step.inputText);
            } else if (FlowStep.ACTION_WAIT.equals(action)) {
                addDetail(lines, "等待时间", waitSecondsText(step.inputText) + " 秒");
            } else if (FlowStep.ACTION_SWIPE.equals(action)
                    || FlowStep.ACTION_SCROLL.equals(action)) {
                if (!step.param("startX").isEmpty()) {
                    addDetail(lines, "起点",
                            step.param("startX") + ", " + step.param("startY"));
                    addDetail(lines, "终点",
                            step.param("endX") + ", " + step.param("endY"));
                    addDetail(lines, "时长", (step.param("duration").isEmpty()
                            ? "300" : step.param("duration")) + " 毫秒");
                } else {
                    addDetail(lines, "手势", step.inputText);
                }
            } else if (FlowStep.ACTION_LAUNCH.equals(action)) {
                String pkg = !step.inputText.isEmpty() ? step.inputText
                        : step.param("package");
                if (pkg.isEmpty()) {
                    pkg = step.packageName;
                }
                addDetail(lines, "包名", pkg);
                addDetail(lines, "Activity", step.param("activity"));
            } else if (FlowStep.ACTION_SWIPE_FIND.equals(action)
                    || FlowStep.ACTION_SCROLL_TO.equals(action)) {
                addDetail(lines, "方向", step.param("direction"));
                if (FlowStep.ACTION_SWIPE_FIND.equals(action)) {
                    addDetail(lines, "次数", step.param("maxCount") + " 次");
                }
            } else if (FlowStep.ACTION_DRAG.equals(action)) {
                addDetail(lines, "终点" + locatorLabel(step.param("locator2Mode")),
                        step.param("locator2Value"));
            } else if (FlowStep.ACTION_PINCH.equals(action)) {
                addDetail(lines, "中心",
                        step.param("centerX") + ", " + step.param("centerY"));
                addDetail(lines, "缩放", step.param("scale"));
            } else if (FlowStep.ACTION_KEY.equals(action)) {
                addDetail(lines, "按键", step.param("key"));
            } else if (FlowStep.ACTION_CLOSE_APP.equals(action)
                    || FlowStep.ACTION_CLEAR_APP_DATA.equals(action)
                    || FlowStep.ACTION_UNINSTALL_APP.equals(action)
                    || FlowStep.ACTION_RESTART_APP.equals(action)) {
                addDetail(lines, "包名", step.param("package"));
                if (FlowStep.ACTION_RESTART_APP.equals(action)) {
                    addDetail(lines, "方式", step.param("mode"));
                }
            } else if (FlowStep.ACTION_INSTALL_APP.equals(action)) {
                addDetail(lines, "包路径", step.param("path"));
            } else if (FlowStep.ACTION_WAIT_APPEAR.equals(action)
                    || FlowStep.ACTION_WAIT_DISAPPEAR.equals(action)
                    || FlowStep.ACTION_WAIT_CLICKABLE.equals(action)) {
                addDetail(lines, "超时", step.param("timeout") + " 毫秒");
            } else if (FlowStep.ACTION_ASSERT_TEXT_CONTAINS.equals(action)
                    || FlowStep.ACTION_ASSERT_TEXT_EQUALS.equals(action)) {
                addDetail(lines, "期望文本", step.param("expected"));
            } else if (FlowStep.ACTION_ASSERT_EXISTS.equals(action)
                    || FlowStep.ACTION_ASSERT_VISIBLE.equals(action)) {
                if (step.flag("negate")) {
                    addDetail(lines, "取反", "是");
                }
            } else if (FlowStep.ACTION_ASSERT_ATTRIBUTE.equals(action)) {
                addDetail(lines, "属性", step.param("attrName"));
                addDetail(lines, "期望值", step.param("expected"));
            } else if (FlowStep.ACTION_ASSERT_TOAST.equals(action)) {
                addDetail(lines, "Toast", step.param("text"));
            } else if (FlowStep.ACTION_ASSERT_ACTIVITY.equals(action)) {
                addDetail(lines, "页面", step.param("expected"));
            } else if (FlowStep.ACTION_ASSERT_SCREENSHOT.equals(action)) {
                addDetail(lines, "基准图", step.param("baseline"));
                addDetail(lines, "相似度", step.param("similarity"));
            } else if (action.startsWith("get_")) {
                addDetail(lines, "变量", step.param("varName"));
                if (FlowStep.ACTION_GET_ATTRIBUTE.equals(action)) {
                    addDetail(lines, "属性", step.param("attrName"));
                }
            } else if (FlowStep.ACTION_SET_VAR.equals(action)) {
                addDetail(lines, "变量", step.param("varName"));
                addDetail(lines, "值", step.param("value"));
            } else if (FlowStep.ACTION_CLOSE_DIALOG.equals(action)) {
                addDetail(lines, "关键词", step.param("keywords"));
            } else if (FlowStep.ACTION_PERMISSION.equals(action)) {
                addDetail(lines, "处理", step.param("decision"));
            } else if (FlowStep.ACTION_NOTIFICATION.equals(action)) {
                addDetail(lines, "操作", step.param("operation"));
                addDetail(lines, "文字", step.param("text"));
            } else if (FlowStep.ACTION_SWITCH_CONTEXT.equals(action)) {
                addDetail(lines, "上下文", step.param("context"));
            } else if (FlowStep.ACTION_SWITCH_WINDOW.equals(action)) {
                addDetail(lines, "窗口", step.param("handle"));
            } else if (FlowStep.ACTION_ROTATE.equals(action)) {
                addDetail(lines, "方向", step.param("orientation"));
            } else if (FlowStep.ACTION_NETWORK.equals(action)) {
                addDetail(lines, "网络", step.param("network"));
            } else if (FlowStep.ACTION_MOCK_LOCATION.equals(action)) {
                addDetail(lines, "纬度", step.param("lat"));
                addDetail(lines, "经度", step.param("lng"));
            } else if (FlowStep.ACTION_PICK_IMAGE.equals(action)) {
                addDetail(lines, "图片序号", step.param("index"));
            } else if (FlowStep.ACTION_UPLOAD_FILE.equals(action)) {
                addDetail(lines, "文件", step.param("path"));
            } else if (FlowStep.ACTION_TAKE_PHOTO.equals(action)
                    || FlowStep.ACTION_SAVE_SCREENSHOT.equals(action)) {
                addDetail(lines, "保存到", step.param("savePath"));
            } else if (FlowStep.ACTION_RECORD_SCREEN.equals(action)) {
                addDetail(lines, "录屏", step.param("toggle"));
                addDetail(lines, "保存到", step.param("savePath"));
            } else if (FlowStep.ACTION_SCRIPT.equals(action)) {
                addDetail(lines, "代码", step.param("code"));
            } else if (FlowStep.ACTION_IF.equals(action)) {
                addDetail(lines, "条件", step.param("condition"));
            } else if (FlowStep.ACTION_LOOP.equals(action)) {
                addDetail(lines, "次数", step.param("count"));
            } else if (FlowStep.ACTION_FOREACH.equals(action)) {
                addDetail(lines, "数据源", step.param("dataSource"));
            } else if (FlowStep.ACTION_SUBFLOW.equals(action)) {
                addDetail(lines, "引用", subflowDisplayName(step));
            } else if (FlowStep.ACTION_FAILURE_POLICY.equals(action)) {
                addDetail(lines, "策略", step.param("policy"));
            } else if (FlowStep.ACTION_COMMENT.equals(action)) {
                addDetail(lines, "说明", step.param("text"));
            } else if (FlowStep.ACTION_SCREENSHOT.equals(action)) {
                // 旧截图动作没有参数。
            } else if (!step.inputText.isEmpty()) {
                addDetail(lines, "内容", step.inputText);
            }
        }
        if (!step.note.isEmpty()
                && !step.note.startsWith("位置：")
                && !step.note.startsWith("坐标兜底：")) {
            addDetail(lines, "备注", step.note);
        }
        return TextUtils.join("\n", lines);
    }

    private String subflowDisplayName(FlowStep step) {
        String name = step.param("flowName");
        if (!name.isEmpty()) {
            return name;
        }
        String id = step.param("flowId");
        for (Flow item : a.flows) {
            if (item.id.equals(id)) {
                return item.name;
            }
        }
        return id;
    }

    private static void addDetail(ArrayList<String> lines, String label, String value) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        lines.add((label == null || label.isEmpty() ? "内容" : label)
                + "：" + value.trim());
    }

    /** 控件定位都按属性名：属性值展示；资源 ID、描述、文本同时存在时都列出。 */
    private static void addLocatorDetails(ArrayList<String> lines, FlowStep step) {
        HashSet<String> seen = new HashSet<>();
        for (FlowStep.Candidate candidate : step.effectiveCandidates()) {
            if (!candidate.usable()) {
                continue;
            }
            String label = locatorLabel(candidate.mode);
            if (seen.add(label + "\u0000" + candidate.value)) {
                addDetail(lines, label, candidate.value);
            }
        }
    }

    private static String locatorLabel(String mode) {
        if (FlowStep.LOC_RESOURCE_ID.equals(mode)) {
            return "控件ID";
        }
        if (FlowStep.LOC_DESCRIPTION.equals(mode)) {
            return "控件描述";
        }
        if (FlowStep.LOC_TEXT.equals(mode)
                || FlowStep.LOC_TEXT_STARTS.equals(mode)
                || FlowStep.LOC_TEXT_CONTAINS.equals(mode)) {
            return "控件文本";
        }
        return "定位";
    }

    /** 拖动排序：拖动时卡片跟随手指，松手提交并给撤销。 */
    void attachDragHandle(View handle, View card, Flow flow, int index) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            float startY;
            boolean dragging;
            DragPreview preview;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = event.getRawY();
                        dragging = false;
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dy = event.getRawY() - startY;
                        if (!dragging && Math.abs(dy) > a.ui.dp(8)) {
                            dragging = true;
                            card.setElevation(a.ui.dp(8));
                            preview = new DragPreview(a, card, index);
                        }
                        if (dragging) {
                            card.setTranslationY(dy);
                            if (preview != null) {
                                preview.update(dy);
                            }
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP: {
                        int target = index;
                        DragPreview ended = preview;
                        preview = null;
                        if (ended != null) {
                            target = ended.targetIndex();
                        }
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                        }
                        if (dragging && card.getParent() != null) {
                            target = Math.max(0, Math.min(flow.steps.size() - 1, target));
                            if (target != index) {
                                // 保留让位与悬浮位移到下一帧重建，避免先跳回原位再重排的闪烁。
                                if (ended != null) {
                                    ended.dismiss(false);
                                }
                                a.history.push(flow.steps);
                                flow.moveStep(index, target);
                                saveFlows();
                                showUndoBar("已调整步骤顺序", () -> {
                                    Flow active = liveFlow(flow);
                                    if (active != null && a.history.undoInto(active)) {
                                        saveFlows();
                                    }
                                    a.ui.toast("已撤销排序");
                                    rebuildFlowView();
                                });
                                rebuildFlowViewAfterGesture();
                                return true;
                            }
                        }
                        if (ended != null) {
                            ended.dismiss();
                        }
                        card.setTranslationY(0);
                        card.setElevation(0);
                        return true;
                    }
                    case MotionEvent.ACTION_CANCEL: {
                        // 被系统取消（滚动接管、窗口切走）时只还原视觉，不提交排序。
                        if (preview != null) {
                            preview.dismiss();
                            preview = null;
                        }
                        card.setTranslationY(0);
                        card.setElevation(0);
                        dragging = false;
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                        }
                        return true;
                    }
                    default:
                        return false;
                }
            }
        });
    }

    void showUndoBar(String message, Runnable action) {
        if (a.undoBar == null) {
            return;
        }
        a.undoAction = action;
        if (a.undoBar.getChildCount() > 0
                && a.undoBar.getChildAt(0) instanceof TextView) {
            ((TextView) a.undoBar.getChildAt(0)).setText(message);
        }
        a.undoBar.setVisibility(View.VISIBLE);
        if (a.undoTimeout != null) {
            a.uiHandler.removeCallbacks(a.undoTimeout);
        }
        a.undoTimeout = () -> hideUndoBar();
        a.uiHandler.postDelayed(a.undoTimeout, 5000);
    }

    void hideUndoBar() {
        if (a.undoTimeout != null) {
            a.uiHandler.removeCallbacks(a.undoTimeout);
            a.undoTimeout = null;
        }
        a.undoAction = null;
        if (a.undoBar != null) {
            a.undoBar.setVisibility(View.GONE);
        }
    }

    void showStepMenu(Flow flow, int index) {
        FlowStep step = flow.steps.get(index);
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Integer> icons = new ArrayList<>();
        labels.add("编辑");
        icons.add(R.drawable.ic_edit);
        labels.add("改名");
        icons.add(R.drawable.ic_edit);
        labels.add("备注");
        icons.add(R.drawable.ic_log);
        labels.add(step.enabled ? "禁用" : "启用");
        icons.add(step.enabled ? R.drawable.ic_pause : R.drawable.ic_play);
        if (FlowStep.ACTION_INPUT.equals(step.action)
                && !FlowStep.isVariable(step.inputText)) {
            labels.add("转为变量");
            icons.add(R.drawable.ic_copy);
        }
        labels.add("上移");
        icons.add(R.drawable.ic_chevron);
        labels.add("下移");
        icons.add(R.drawable.ic_chevron);
        labels.add("删除");
        icons.add(R.drawable.ic_clear);
        String[] labelArray = labels.toArray(new String[0]);
        int[] iconArray = new int[icons.size()];
        for (int i = 0; i < iconArray.length; i++) {
            iconArray[i] = icons.get(i);
        }
        a.showMoreMenu(step.name, labelArray, iconArray,
                labelArray.length - 1, which -> {
                    String label = labelArray[which];
                    switch (label) {
                        case "编辑":
                            showSimpleStepEditor(flow, step, null);
                            break;
                        case "改名":
                            a.promptText("步骤名称", step.name, value -> {
                                if (!value.isEmpty()) {
                                    step.name = value;
                                    flow.touch();
                                    saveFlows();
                                    a.ui.toast("已改名为「" + value + "」");
                                    rebuildFlowView();
                                }
                            });
                            break;
                        case "备注":
                            a.promptText("备注", step.note, value -> {
                                step.note = value;
                                flow.touch();
                                saveFlows();
                                a.ui.toast(value.isEmpty() ? "已清除备注" : "已保存备注");
                                rebuildFlowView();
                            });
                            break;
                        case "禁用":
                        case "启用":
                            step.enabled = !step.enabled;
                            flow.touch();
                            saveFlows();
                            a.ui.toast(step.enabled ? "已启用该步" : "已禁用该步，回放时跳过");
                            rebuildFlowView();
                            break;
                        case "转为变量":
                            a.promptText("变量名", "keyword", value -> {
                                String name = value == null ? "" : value.trim();
                                if (name.startsWith("${") && name.endsWith("}")
                                        && name.length() > 3) {
                                    name = name.substring(2, name.length() - 1).trim();
                                }
                                if (!VariableLogic.isValidName(name)) {
                                    a.ui.toastLong("变量名使用英文字母、数字、下划线，且不能以数字开头");
                                    return;
                                }
                                if (VariableLogic.isBuiltIn(name)) {
                                    step.inputText = FlowStep.toVariable(name);
                                    flow.touch();
                                    saveFlows();
                                    a.ui.toast("已引用内置变量 ${password}");
                                    rebuildFlowView();
                                    return;
                                }
                                List<FlowVariable> variables = FlowStore.loadVariables(a);
                                FlowVariable variable = VariableLogic.find(variables, name);
                                if (variable == null) {
                                    FlowVariable sameName = VariableLogic.findIgnoreCase(
                                            variables, name);
                                    if (sameName != null) {
                                        a.ui.toastLong("变量名已存在：${" + sameName.name + "}");
                                        return;
                                    }
                                    variable = new FlowVariable();
                                    variable.id = UUID.randomUUID().toString();
                                    variable.name = name;
                                    variable.value = step.inputText == null ? "" : step.inputText;
                                    variable.createdAt = System.currentTimeMillis();
                                    variable.touch();
                                    variables.add(variable);
                                    if (!FlowStore.saveVariables(a, variables)) {
                                        a.ui.toastLong("保存变量失败");
                                        return;
                                    }
                                    a.ui.toast("已转为变量 ${" + name + "}，值已保存到变量管理");
                                } else {
                                    a.ui.toast("已转为变量 ${" + name + "}，引用已有值");
                                }
                                step.inputText = FlowStep.toVariable(name);
                                flow.touch();
                                saveFlows();
                                rebuildFlowView();
                            });
                            break;
                        case "上移":
                        case "下移": {
                            int target = "上移".equals(label) ? index - 1 : index + 1;
                            if (target >= 0 && target < flow.steps.size()) {
                                a.history.push(flow.steps);
                                flow.moveStep(index, target);
                                saveFlows();
                                rebuildFlowView();
                                showUndoBar("已调整步骤顺序", () -> {
                                    Flow active = liveFlow(flow);
                                    if (active != null && a.history.undoInto(active)) {
                                        saveFlows();
                                    }
                                    a.ui.toast("已撤销排序");
                                    rebuildFlowView();
                                });
                            }
                            break;
                        }
                        default:
                            a.history.push(flow.steps);
                            flow.removeStep(index);
                            saveFlows();
                            rebuildFlowView();
                            showUndoBar("已删除步骤", () -> {
                                Flow active = liveFlow(flow);
                                if (active != null && a.history.undoInto(active)) {
                                    saveFlows();
                                }
                                a.ui.toast("已恢复步骤");
                                rebuildFlowView();
                            });
                    }
                });
    }

    /**
     * 简单步骤编辑：只展示当前动作真正需要的内容。
     * 点击/输入/断言只看“控件文字 + 控件 ID + 输入内容”，等待只看秒数，
     * 启动只看包名，滑动只看方向 + 距离；不再展示候选、锚点和校验等高级概念。
     */
    void showSimpleStepEditor(Flow flow, FlowStep step, Runnable onCancel) {
        final String action = step.action == null ? "" : step.action;
        if (FlowStep.ACTION_SUBFLOW.equals(action)) {
            showSubflowEditor(flow, step, onCancel);
            return;
        }
        if (!isLegacyEditorAction(action)) {
            showGenericStepEditor(flow, step, onCancel);
            return;
        }
        final boolean isWait = FlowStep.ACTION_WAIT.equals(action);
        final boolean isLaunch = FlowStep.ACTION_LAUNCH.equals(action);
        final boolean isSwipe = FlowStep.ACTION_SWIPE.equals(action)
                || FlowStep.ACTION_SCROLL.equals(action);
        final boolean isInput = FlowStep.ACTION_INPUT.equals(action);
        final boolean isLocator = usesLocatorEditor(step);
        final boolean isClick = isClickLike(step);
        final boolean isLongClick = FlowStep.ACTION_LONG_CLICK.equals(action);

        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);

        content.addView(a.ui.text("步骤名称", 13, R.color.ui_secondary, a.WEIGHT_MEDIUM));
        final EditText nameInput = a.editText(step.name);
        nameInput.setHint("写一个好认的名字，例如：点击搜索");
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48));
        nameParams.topMargin = a.ui.dp(4);
        content.addView(nameInput, nameParams);

        final EditText waitInput;
        if (isWait) {
            content.addView(a.ui.withTop(a.ui.text("等待时间", 13,
                    R.color.ui_secondary, a.WEIGHT_MEDIUM), 14));
            LinearLayout waitRow = a.ui.row();
            waitInput = a.editText(waitSecondsText(step.inputText));
            waitInput.setHint("秒");
            waitInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                    | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
            waitInput.setContentDescription("等待秒数");
            waitRow.addView(waitInput, new LinearLayout.LayoutParams(
                    0, a.ui.dp(48), 1f));
            TextView unit = a.ui.text("秒", 15, R.color.ui_text, a.WEIGHT_MEDIUM);
            LinearLayout.LayoutParams unitParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            unitParams.setMarginStart(a.ui.dp(8));
            waitRow.addView(unit, unitParams);
            content.addView(a.ui.withTop(waitRow, 6));

            LinearLayout quick = a.ui.row();
            int[] seconds = {1, 3, 5, 10};
            for (int value : seconds) {
                Button chip = a.ui.makeButton();
                chip.setText(value + "秒");
                chip.setTextSize(13);
                chip.setMinHeight(a.ui.dp(36));
                chip.setMinimumHeight(a.ui.dp(36));
                chip.setMinWidth(a.ui.dp(56));
                chip.setMinimumWidth(a.ui.dp(56));
                chip.setPadding(a.ui.dp(8), 0, a.ui.dp(8), 0);
                a.ui.stylePill(chip, false);
                chip.setOnClickListener(v -> waitInput.setText(String.valueOf(value)));
                LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                        0, a.ui.dp(36), 1f);
                if (quick.getChildCount() > 0) {
                    chipParams.setMarginStart(a.ui.dp(6));
                }
                quick.addView(chip, chipParams);
            }
            content.addView(a.ui.withTop(quick, 8));
            content.addView(a.ui.withTop(a.ui.text(
                    "填 0.5–60 秒，回放时会等这么久。",
                    12, R.color.ui_tertiary, a.WEIGHT_REGULAR), 6));
        } else {
            waitInput = null;
        }

        final EditText launchInput;
        final EditText activityInput;
        if (isLaunch) {
            content.addView(a.ui.withTop(a.ui.text("要启动哪个应用", 13,
                    R.color.ui_secondary, a.WEIGHT_MEDIUM), 14));
            launchInput = a.editText(!step.inputText.isEmpty()
                    ? step.inputText : step.packageName);
            launchInput.setHint("例如：tv.danmaku.bili");
            launchInput.setContentDescription("应用包名");
            content.addView(launchInput, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
            content.addView(a.ui.withTop(a.ui.text("Activity（可选）", 13,
                    R.color.ui_secondary, a.WEIGHT_MEDIUM), 12));
            activityInput = a.editText(step.param("activity"));
            activityInput.setHint("例如：.ui.MainActivity，留空用默认启动页");
            activityInput.setContentDescription("Activity 类名");
            content.addView(activityInput, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
            content.addView(a.ui.withTop(a.ui.text(
                    "应用包名可从探查页「当前应用」复制。",
                    12, R.color.ui_tertiary, a.WEIGHT_REGULAR), 6));
        } else {
            launchInput = null;
            activityInput = null;
        }

        final EditText longPressDuration;
        if (isLongClick) {
            content.addView(a.ui.withTop(a.ui.text("长按时长（毫秒）", 13,
                    R.color.ui_secondary, a.WEIGHT_MEDIUM), 12));
            String duration = step.param("duration");
            longPressDuration = a.editText(duration.isEmpty() ? "600" : duration);
            longPressDuration.setHint("默认 600");
            longPressDuration.setContentDescription("长按时长毫秒");
            longPressDuration.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            content.addView(longPressDuration, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
        } else {
            longPressDuration = null;
        }

        final EditText swipeStartX;
        final EditText swipeStartY;
        final EditText swipeEndX;
        final EditText swipeEndY;
        final EditText swipeDuration;
        if (isSwipe) {
            String[] seed = swipeSeed(step);
            content.addView(a.ui.withTop(a.ui.text("起点与终点（画面百分比）", 13,
                    R.color.ui_secondary, a.WEIGHT_MEDIUM), 14));
            swipeStartX = coordinateInput(seed[0], "起点 X", "滑动起点 X 百分比");
            swipeStartY = coordinateInput(seed[1], "起点 Y", "滑动起点 Y 百分比");
            content.addView(a.ui.withTop(coordinateRow(swipeStartX, swipeStartY), 6));
            swipeEndX = coordinateInput(seed[2], "终点 X", "滑动终点 X 百分比");
            swipeEndY = coordinateInput(seed[3], "终点 Y", "滑动终点 Y 百分比");
            content.addView(a.ui.withTop(coordinateRow(swipeEndX, swipeEndY), 6));
            content.addView(a.ui.withTop(a.ui.text("时长为毫秒，例如 300", 13,
                    R.color.ui_secondary, a.WEIGHT_MEDIUM), 12));
            swipeDuration = a.editText(seed[4]);
            swipeDuration.setHint("毫秒，例如 300");
            swipeDuration.setContentDescription("滑动时长毫秒");
            swipeDuration.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            content.addView(swipeDuration, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
        } else {
            swipeStartX = null;
            swipeStartY = null;
            swipeEndX = null;
            swipeEndY = null;
            swipeDuration = null;
        }

        final EditText textInput;
        final EditText resourceInput;
        final String[] textMatch;
        final EditText inputContent;
        final EditText xInput;
        final EditText yInput;
        if (isLocator) {
            content.addView(a.ui.withTop(a.ui.text("控件文字（可选）", 13,
                    R.color.ui_secondary, a.WEIGHT_MEDIUM), 14));
            textInput = a.editText(simpleTextValue(step));
            textInput.setHint("例如：登录、搜索、跳过");
            textInput.setContentDescription("控件文字");
            content.addView(textInput, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));

            content.addView(a.ui.withTop(a.ui.text("文字怎么匹配", 13,
                    R.color.ui_secondary, a.WEIGHT_MEDIUM), 12));
            textMatch = new String[]{simpleTextMatch(step)};
            final String[] matchModes = {FlowStep.LOC_TEXT, FlowStep.LOC_TEXT_STARTS,
                    FlowStep.LOC_TEXT_CONTAINS};
            final String[] matchLabels = {"完全一致", "开头", "包含"};
            final ArrayList<Button> matchButtons = new ArrayList<>();
            LinearLayout matchRow = new LinearLayout(a);
            matchRow.setOrientation(LinearLayout.HORIZONTAL);
            matchRow.setBackground(a.ui.round(a.palette.fill, 12));
            matchRow.setPadding(a.ui.dp(3), a.ui.dp(3), a.ui.dp(3), a.ui.dp(3));
            for (int i = 0; i < matchModes.length; i++) {
                final String mode = matchModes[i];
                Button chip = a.ui.makeButton();
                chip.setText(matchLabels[i]);
                chip.setTextSize(13);
                chip.setMinHeight(a.ui.dp(38));
                chip.setMinimumHeight(a.ui.dp(38));
                chip.setMinWidth(0);
                chip.setMinimumWidth(0);
                chip.setPadding(a.ui.dp(4), 0, a.ui.dp(4), 0);
                chip.setOnClickListener(v -> {
                    textMatch[0] = mode;
                    for (int j = 0; j < matchButtons.size(); j++) {
                        a.ui.styleSegment(matchButtons.get(j),
                                matchModes[j].equals(textMatch[0]));
                    }
                });
                a.ui.styleSegment(chip, mode.equals(textMatch[0]));
                matchButtons.add(chip);
                LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                        0, a.ui.dp(38), 1f);
                if (i > 0) {
                    chipParams.setMarginStart(a.ui.dp(2));
                }
                matchRow.addView(chip, chipParams);
            }
            content.addView(a.ui.withTop(matchRow, 6));

            content.addView(a.ui.withTop(a.ui.text("控件 ID（可选）", 13,
                    R.color.ui_secondary, a.WEIGHT_MEDIUM), 12));
            resourceInput = a.editText(simpleResourceId(step));
            resourceInput.setHint("例如：com.example:id/search");
            resourceInput.setContentDescription("控件资源 ID");
            content.addView(resourceInput, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
            content.addView(a.ui.withTop(a.ui.text(
                    "填文字或控件 ID，至少填一个；两个都填时优先按控件 ID 查找。",
                    12, R.color.ui_tertiary, a.WEIGHT_REGULAR), 6));

            if (isInput) {
                content.addView(a.ui.withTop(a.ui.text("输入内容", 13,
                        R.color.ui_secondary, a.WEIGHT_MEDIUM), 12));
                inputContent = a.editText(step.inputText);
                inputContent.setHint("要输入的文字，或 ${变量名}");
                inputContent.setContentDescription("输入内容");
                content.addView(inputContent, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
                content.addView(a.ui.withTop(a.ui.text(
                        "写 ${keyword} 引用变量；值在 设置 → 变量管理 维护，缺失或格式错误会标红。",
                        12, R.color.ui_tertiary, a.WEIGHT_REGULAR), 6));
                final TextView variableStatus = a.ui.text("", 12, R.color.ui_secondary,
                        a.WEIGHT_MEDIUM);
                variableStatus.setLineSpacing(0, 1.15f);
                content.addView(a.ui.withTop(variableStatus, 6));
                List<FlowVariable> variables = FlowStore.loadVariables(a);
                bindVariableInput(inputContent, variableStatus, variables);
                if (!variables.isEmpty()) {
                    content.addView(a.ui.withTop(a.ui.text("引用已有变量", 12,
                            R.color.ui_tertiary, a.WEIGHT_REGULAR), 8));
                    HorizontalScrollView scroll = new HorizontalScrollView(a);
                    scroll.setHorizontalScrollBarEnabled(false);
                    LinearLayout chips = a.ui.row();
                    for (FlowVariable variable : variables) {
                        if (!VariableLogic.isStorableName(variable.name)) {
                            continue;
                        }
                        Button chip = a.ui.makeButton();
                        chip.setText("${" + variable.name + "}");
                        chip.setTextSize(13);
                        chip.setMinHeight(a.ui.dp(34));
                        chip.setMinimumHeight(a.ui.dp(34));
                        chip.setMinWidth(0);
                        chip.setMinimumWidth(0);
                        chip.setPadding(a.ui.dp(12), 0, a.ui.dp(12), 0);
                        a.ui.stylePill(chip, false);
                        chip.setOnClickListener(v -> {
                            inputContent.setText(FlowStep.toVariable(variable.name));
                            inputContent.setSelection(inputContent.getText().length());
                        });
                        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(34));
                        if (chips.getChildCount() > 0) {
                            chipParams.setMarginStart(a.ui.dp(6));
                        }
                        chips.addView(chip, chipParams);
                    }
                    scroll.addView(chips);
                    content.addView(scroll, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(38)));
                }
            } else {
                inputContent = null;
            }

            // 坐标字段始终可见，删除后仍能重新填写，不再依赖 hasBounds/hasCoordinateFallback 才显示。
            boolean showCoordinates = isClick;
            if (showCoordinates) {
                String[] seed = coordinateSeed(flow, step);
                content.addView(a.ui.withTop(a.ui.text("画面位置（可选）", 13,
                        R.color.ui_secondary, a.WEIGHT_MEDIUM), 12));
                xInput = coordinateInput(seed[0], "X 0–100", "画面横坐标百分比");
                yInput = coordinateInput(seed[1], "Y 0–100", "画面纵坐标百分比");
                content.addView(a.ui.withTop(coordinateRow(xInput, yInput), 6));
                content.addView(a.ui.withTop(a.ui.text(
                        "找不到文字或控件 ID 时才填；X/Y 是画面百分比，左上角为 0。",
                        12, R.color.ui_tertiary, a.WEIGHT_REGULAR), 6));
            } else {
                xInput = null;
                yInput = null;
            }
        } else {
            textInput = null;
            resourceInput = null;
            textMatch = null;
            inputContent = null;
            xInput = null;
            yInput = null;
        }

        if (!isLocator && !isWait && !isLaunch && !isSwipe) {
            content.addView(a.ui.withTop(a.ui.text(
                    "这个步骤不需要额外设置，改个名字后点保存就行。",
                    13, R.color.ui_secondary, a.WEIGHT_REGULAR), 14));
        }

        AppleDialog.alert(a, "编辑步骤", null, content,
                new String[]{"取消", "保存"},
                new int[]{AppleDialog.BTN_NORMAL, AppleDialog.BTN_BOLD},
                index -> {
                    if (index != 1) {
                        if (onCancel != null) {
                            onCancel.run();
                        }
                        return;
                    }
                    String newName = nameInput.getText().toString().trim();
                    if (isWait) {
                        Long ms = parseWaitSeconds(waitInput.getText().toString());
                        if (ms == null) {
                            a.ui.toast("等待时间填 0.5–60 秒");
                            return;
                        }
                        step.inputText = String.valueOf(ms);
                        if (newName.isEmpty() || "等待".equals(newName)) {
                            newName = "等待 " + waitSecondsText(step.inputText) + " 秒";
                        }
                    } else if (isLaunch) {
                        String packageName = launchInput.getText().toString().trim();
                        if (packageName.isEmpty()) {
                            a.ui.toast("请填写应用包名");
                            return;
                        }
                        step.inputText = packageName;
                        step.packageName = packageName;
                        step.setParam("package", packageName);
                        step.setParam("activity",
                                activityInput == null ? ""
                                        : activityInput.getText().toString().trim());
                    } else if (isLongClick) {
                        long duration;
                        try {
                            duration = Long.parseLong(
                                    longPressDuration.getText().toString().trim());
                        } catch (RuntimeException e) {
                            a.ui.toast("长按时长填 100–10000 毫秒");
                            return;
                        }
                        if (duration < 100 || duration > 10000) {
                            a.ui.toast("长按时长填 100–10000 毫秒");
                            return;
                        }
                        step.setParam("duration", String.valueOf(duration));
                    } else if (isSwipe) {
                        float[] start = parsePercents(swipeStartX, swipeStartY);
                        if (start == null) {
                            return;
                        }
                        float[] end = parsePercents(swipeEndX, swipeEndY);
                        if (end == null) {
                            return;
                        }
                        if (Math.abs(start[0] - end[0]) < 0.01f
                                && Math.abs(start[1] - end[1]) < 0.01f) {
                            a.ui.toast("滑动起点和终点不能相同");
                            return;
                        }
                        long duration;
                        try {
                            duration = Long.parseLong(
                                    swipeDuration.getText().toString().trim());
                        } catch (RuntimeException e) {
                            a.ui.toast("滑动时长填 100–5000 毫秒");
                            return;
                        }
                        if (duration < 100 || duration > 5000) {
                            a.ui.toast("滑动时长填 100–5000 毫秒");
                            return;
                        }
                        step.setParam("startX", formatPercent(start[0]));
                        step.setParam("startY", formatPercent(start[1]));
                        step.setParam("endX", formatPercent(end[0]));
                        step.setParam("endY", formatPercent(end[1]));
                        step.setParam("duration", String.valueOf(duration));
                        // 新参数已经完整描述手势，清掉旧的“向上滑动约 600px”说明。
                        step.inputText = "";
                    } else if (isLocator) {
                        String text = textInput.getText().toString().trim();
                        String id = resourceInput.getText().toString().trim();
                        boolean keepHiddenDescription = text.isEmpty() && id.isEmpty()
                                && FlowStep.LOC_DESCRIPTION.equals(step.locatorMode)
                                && FlowStep.isLocatorUsable(step.locatorMode, step.locatorValue);
                        if (!keepHiddenDescription) {
                            step.locatorMode = FlowStep.LOC_NONE;
                            step.locatorValue = "";
                            ArrayList<FlowStep.Candidate> candidates = new ArrayList<>();
                            if (!id.isEmpty()) {
                                step.locatorMode = FlowStep.LOC_RESOURCE_ID;
                                step.locatorValue = id;
                                addCandidateUnique(candidates,
                                        new FlowStep.Candidate(FlowStep.LOC_RESOURCE_ID, id));
                            }
                            if (!text.isEmpty()) {
                                if (step.locatorMode.isEmpty()
                                        || FlowStep.LOC_NONE.equals(step.locatorMode)) {
                                    step.locatorMode = textMatch[0];
                                    step.locatorValue = text;
                                }
                                addCandidateUnique(candidates,
                                        new FlowStep.Candidate(textMatch[0], text));
                            }
                            step.candidates = candidates;
                            // 简化编辑不再保留隐藏的无障碍描述兜底；资源 ID 作为可见字段保存。
                            step.description = "";
                            step.resourceId = id;
                            if (FlowStep.LOC_DESCRIPTION.equals(step.defaultLocatorMode)) {
                                step.defaultLocatorMode = FlowStep.LOC_NONE;
                                step.defaultLocatorValue = "";
                            }
                        }
                        if (isInput) {
                            step.inputText = inputContent.getText().toString().trim();
                        }
                        if (xInput != null) {
                            String xs = xInput.getText().toString().trim();
                            String ys = yInput.getText().toString().trim();
                            if (!xs.isEmpty() || !ys.isEmpty()) {
                                float[] percents = parsePercents(xInput, yInput);
                                if (percents == null) {
                                    return;
                                }
                                DisplayMetrics metrics = a.getResources().getDisplayMetrics();
                                if (!RecorderLogic.applyPercentBounds(step, percents[0],
                                        percents[1], metrics.widthPixels,
                                        metrics.heightPixels, a.ui.dp(10))) {
                                    a.ui.toast("画面位置需在 0–100 之间");
                                    return;
                                }
                                applyCoordinateMeta(step, percents[0], percents[1]);
                                clearCoordinateNote(step);
                            } else if (step.hasCoordinateFallback() || step.hasBounds()) {
                                step.coordinateXRatio = -1f;
                                step.coordinateYRatio = -1f;
                                step.left = 0;
                                step.top = 0;
                                step.right = 0;
                                step.bottom = 0;
                                step.referenceOrientation = "";
                                clearCoordinateNote(step);
                            }
                        }
                        if (FlowStep.ACTION_CLICK.equals(step.action)
                                && step.effectiveCandidates().isEmpty()
                                && step.hasCoordinateFallback()) {
                            step.action = FlowStep.ACTION_CLICK_COORD;
                        }
                        step.needsLocator = step.locatorValue.isEmpty()
                                && step.candidates.isEmpty()
                                && !step.hasBounds()
                                && !step.hasCoordinateFallback()
                                && !step.hasAnchor();
                    }
                    if (!newName.isEmpty()) {
                        step.name = newName;
                    }
                    flow.touch();
                    saveFlows();
                    rebuildFlowViewKeepingScroll();
                    if (isLocator && step.needsLocator) {
                        a.ui.toastLong("已保存步骤；还需要填写控件文字或控件 ID");
                    } else {
                        a.ui.toast("已保存步骤");
                    }
                });
    }

    private static boolean isLegacyEditorAction(String action) {
        return FlowStep.ACTION_CLICK.equals(action)
                || FlowStep.ACTION_LONG_CLICK.equals(action)
                || FlowStep.ACTION_INPUT.equals(action)
                || FlowStep.ACTION_WAIT.equals(action)
                || FlowStep.ACTION_LAUNCH.equals(action)
                || FlowStep.ACTION_SWIPE.equals(action)
                || FlowStep.ACTION_SCROLL.equals(action)
                || FlowStep.ACTION_BACK.equals(action)
                || FlowStep.ACTION_IME_ENTER.equals(action)
                || FlowStep.ACTION_SCREENSHOT.equals(action)
                || FlowStep.ACTION_ASSERT.equals(action);
    }

    /**
     * 子流程引用：不填流程 ID，直接从本机流程里选择。
     * 被引用的流程就是一组已经编排好的基本操作，回放时展开执行。
     */
    void showSubflowEditor(Flow currentFlow, FlowStep step, Runnable onCancel) {
        List<Flow> all = FlowStore.loadFlows(a);
        ArrayList<Flow> candidates = new ArrayList<>();
        for (Flow item : all) {
            if (currentFlow != null && item.id.equals(currentFlow.id)) {
                continue;
            }
            candidates.add(item);
        }
        if (candidates.isEmpty()) {
            a.ui.toast("还没有其他流程可以引用，先录制一个基本操作流程");
            if (onCancel != null) {
                onCancel.run();
            }
            return;
        }
        final Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.dimAmount = 0.38f;
            window.setAttributes(lp);
            window.setGravity(Gravity.BOTTOM);
        }
        LinearLayout container = new LinearLayout(a);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackground(a.ui.round(a.palette.card, 24));
        container.setPadding(a.ui.dp(16), a.ui.dp(16), a.ui.dp(16), a.ui.dp(12));
        container.addView(a.ui.text("子流程引用", 19, R.color.ui_text, a.WEIGHT_BOLD));
        container.addView(a.ui.withTop(a.ui.text(
                "选择已有流程，引用其中的基本操作；修改源流程会自动同步",
                13, R.color.ui_secondary, a.WEIGHT_REGULAR), 4));
        MaxHeightScrollView scroll = new MaxHeightScrollView(a);
        scroll.setMaxHeight(Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.58f));
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (Flow item : candidates) {
            Button button = a.ui.makeButton();
            button.setText(item.name + "  ·  " + item.steps.size() + " 步");
            button.setTextSize(14);
            button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            button.setMinHeight(a.ui.dp(48));
            button.setMinimumHeight(a.ui.dp(48));
            button.setPadding(a.ui.dp(14), 0, a.ui.dp(12), 0);
            a.ui.styleGray(button, a.palette.text);
            a.ui.setPillIcon(button, R.drawable.ic_flow);
            button.setContentDescription("引用流程 " + item.name);
            button.setOnClickListener(v -> {
                step.action = FlowStep.ACTION_SUBFLOW;
                step.setParam("flowId", item.id);
                step.setParam("flowName", item.name);
                step.needsLocator = false;
                if (step.name == null || step.name.isEmpty()
                        || "子流程引用".equals(step.name)
                        || step.name.startsWith("引用：")) {
                    step.name = "引用：" + item.name;
                }
                if (currentFlow != null) {
                    currentFlow.touch();
                }
                saveFlows();
                rebuildFlowViewKeepingScroll();
                a.ui.toast("已引用子流程「" + item.name + "」");
                dialog.dismiss();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48));
            params.topMargin = a.ui.dp(7);
            list.addView(button, params);
        }
        container.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Button cancel = a.ui.makeButton();
        cancel.setText("取消");
        cancel.setTextSize(15);
        a.ui.stylePlain(cancel);
        cancel.setOnClickListener(v -> {
            dialog.dismiss();
            if (onCancel != null) {
                onCancel.run();
            }
        });
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48));
        cancelParams.topMargin = a.ui.dp(10);
        container.addView(cancel, cancelParams);
        dialog.setOnCancelListener(d -> {
            if (onCancel != null) {
                onCancel.run();
            }
        });
        dialog.setContentView(container);
        dialog.show();
        Window shown = dialog.getWindow();
        if (shown != null) {
            int width = a.getResources().getDisplayMetrics().widthPixels;
            shown.setLayout(Math.max(a.ui.dp(280), Math.min(a.ui.dp(420), width - a.ui.dp(24))),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    /**
     * 目录驱动的通用参数编辑：新动作只展示清单里声明的关键参数。
     * 点击（坐标）只展示 x/y；其他动作按 ActionCatalog 声明的字段生成表单。
     */
    void showGenericStepEditor(Flow flow, FlowStep step, Runnable onCancel) {
        ActionCatalog.Action def = ActionCatalog.find(step.action);
        if (def == null) {
            a.ui.toast("这个动作没有可编辑参数");
            if (onCancel != null) {
                onCancel.run();
            }
            return;
        }
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(a.ui.text("步骤名称", 13, R.color.ui_secondary, a.WEIGHT_MEDIUM));
        final EditText nameInput = a.editText(step.name);
        nameInput.setHint("例如：" + def.label);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48));
        nameParams.topMargin = a.ui.dp(4);
        content.addView(nameInput, nameParams);

        final LinkedHashMap<String, EditText> fields = new LinkedHashMap<>();
        final LinkedHashMap<String, EditText> locatorText = new LinkedHashMap<>();
        final LinkedHashMap<String, EditText> locatorId = new LinkedHashMap<>();
        final LinkedHashMap<String, String[]> choices = new LinkedHashMap<>();
        final LinkedHashMap<String, boolean[]> flags = new LinkedHashMap<>();
        for (ActionCatalog.Param param : def.params) {
            content.addView(a.ui.withTop(a.ui.text(param.label, 13,
                    R.color.ui_secondary, a.WEIGHT_MEDIUM), 12));
            if (ActionCatalog.LOCATOR.equals(param.type)) {
                EditText text = a.editText(simpleTextValue(step));
                text.setHint("控件文字（可选）");
                text.setContentDescription(def.label + " 控件文字");
                content.addView(text, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
                content.addView(a.ui.withTop(a.ui.text("控件 ID（可选）", 12,
                        R.color.ui_secondary, a.WEIGHT_MEDIUM), 8));
                EditText id = a.editText(simpleResourceId(step));
                id.setHint("com.example:id/search");
                id.setContentDescription(def.label + " 控件 ID");
                content.addView(id, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
                locatorText.put(param.key, text);
                locatorId.put(param.key, id);
            } else if (ActionCatalog.LOCATOR2.equals(param.type)) {
                String initial = step.param("locator2Value");
                if (initial.isEmpty()) {
                    initial = step.param("locator2");
                }
                EditText input = a.editText(initial);
                input.setHint("终点控件文字或 ID（含 :id/ 时按资源 ID）");
                input.setContentDescription(def.label + " " + param.label);
                content.addView(input, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
                fields.put(param.key, input);
            } else if (ActionCatalog.CHOICE.equals(param.type)) {
                String current = step.param(param.key);
                if (current.isEmpty()) {
                    current = param.defaultValue;
                }
                final String[] state = {current};
                choices.put(param.key, state);
                LinearLayout group = new LinearLayout(a);
                boolean grid = param.options.length <= 4;
                group.setOrientation(grid ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
                group.setBackground(a.ui.round(a.palette.fill, 12));
                group.setPadding(a.ui.dp(3), a.ui.dp(3), a.ui.dp(3), a.ui.dp(3));
                ArrayList<Button> buttons = new ArrayList<>();
                for (int i = 0; i < param.options.length; i++) {
                    final String option = param.options[i];
                    Button button = a.ui.makeButton();
                    button.setText(option);
                    button.setTextSize(12.5f);
                    button.setMinHeight(a.ui.dp(38));
                    button.setMinimumHeight(a.ui.dp(38));
                    button.setMinWidth(0);
                    button.setMinimumWidth(0);
                    button.setPadding(a.ui.dp(6), 0, a.ui.dp(6), 0);
                    a.ui.styleSegment(button, option.equals(state[0]));
                    button.setOnClickListener(v -> {
                        state[0] = option;
                        for (int j = 0; j < buttons.size(); j++) {
                            a.ui.styleSegment(buttons.get(j),
                                    param.options[j].equals(state[0]));
                        }
                    });
                    buttons.add(button);
                    LinearLayout.LayoutParams params;
                    if (grid) {
                        params = new LinearLayout.LayoutParams(0, a.ui.dp(38), 1f);
                        if (i > 0) {
                            params.setMarginStart(a.ui.dp(2));
                        }
                    } else {
                        params = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(40));
                        if (i > 0) {
                            params.topMargin = a.ui.dp(2);
                        }
                    }
                    group.addView(button, params);
                }
                content.addView(a.ui.withTop(group, 6));
            } else if (ActionCatalog.BOOL.equals(param.type)) {
                final boolean[] state = {step.flag(param.key)
                        || "1".equals(param.defaultValue)};
                flags.put(param.key, state);
                final String[] labels = {"是", "否"};
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setBackground(a.ui.round(a.palette.fill, 12));
                row.setPadding(a.ui.dp(3), a.ui.dp(3), a.ui.dp(3), a.ui.dp(3));
                final Button[] buttons = new Button[2];
                for (int i = 0; i < 2; i++) {
                    final boolean value = i == 0;
                    Button button = a.ui.makeButton();
                    button.setText(labels[i]);
                    button.setTextSize(13);
                    button.setMinHeight(a.ui.dp(38));
                    button.setMinimumHeight(a.ui.dp(38));
                    a.ui.styleSegment(button, state[0] == value);
                    button.setOnClickListener(v -> {
                        state[0] = value;
                        a.ui.styleSegment(buttons[0], state[0]);
                        a.ui.styleSegment(buttons[1], !state[0]);
                    });
                    buttons[i] = button;
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                            0, a.ui.dp(38), 1f);
                    if (i > 0) {
                        params.setMarginStart(a.ui.dp(2));
                    }
                    row.addView(button, params);
                }
                content.addView(a.ui.withTop(row, 6));
            } else {
                String initial = step.param(param.key);
                if (initial.isEmpty()) {
                    initial = param.defaultValue;
                }
                if (FlowStep.ACTION_CLICK_COORD.equals(step.action)
                        && ("x".equals(param.key) || "y".equals(param.key))
                        && step.hasCoordinateFallback()) {
                    float ratio = "x".equals(param.key)
                            ? step.coordinateXRatio : step.coordinateYRatio;
                    initial = formatPercent(ratio * 100f);
                }
                boolean codeField = "code".equals(param.key)
                        || "condition".equals(param.key);
                EditText input = codeField
                        ? createCodeEditor(initial, param.hint, param)
                        : ActionCatalog.MULTILINE.equals(param.type)
                        ? multilineInput(initial, param.hint, 3)
                        : a.editText(initial);
                if (codeField) {
                    content.addView(input, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                    addCodeHintChips(content, input, param);
                } else if (!ActionCatalog.MULTILINE.equals(param.type)) {
                    input.setContentDescription(param.label);
                    if (ActionCatalog.NUMBER.equals(param.type)) {
                        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                    } else if (ActionCatalog.DECIMAL.equals(param.type)) {
                        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                                | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
                    }
                    content.addView(input, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
                } else {
                    content.addView(input, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                fields.put(param.key, input);
            }
        }

        AppleDialog.alert(a, "编辑步骤", null, content,
                new String[]{"取消", "保存"},
                new int[]{AppleDialog.BTN_NORMAL, AppleDialog.BTN_BOLD},
                index -> {
                    if (index != 1) {
                        if (onCancel != null) {
                            onCancel.run();
                        }
                        return;
                    }
                    for (ActionCatalog.Param param : def.params) {
                        if (ActionCatalog.LOCATOR.equals(param.type)) {
                            EditText text = locatorText.get(param.key);
                            EditText id = locatorId.get(param.key);
                            applyPrimaryLocator(step,
                                    text == null ? "" : text.getText().toString().trim(),
                                    id == null ? "" : id.getText().toString().trim());
                        } else if (ActionCatalog.LOCATOR2.equals(param.type)) {
                            EditText input = fields.get(param.key);
                            String raw = input == null ? ""
                                    : input.getText().toString().trim();
                            FlowStep.Candidate candidate = FlowStep.locatorFromText(raw);
                            step.setParam("locator2Mode", candidate.mode);
                            step.setParam("locator2Value", candidate.value);
                            step.setParam("locator2", raw);
                        } else if (ActionCatalog.CHOICE.equals(param.type)) {
                            String value = choices.get(param.key)[0];
                            step.setParam(param.key, value);
                        } else if (ActionCatalog.BOOL.equals(param.type)) {
                            step.setFlag(param.key, flags.get(param.key)[0]);
                        } else {
                            EditText input = fields.get(param.key);
                            String value = input == null ? ""
                                    : input.getText().toString().trim();
                            if (ActionCatalog.NUMBER.equals(param.type)
                                    && !value.isEmpty()) {
                                try {
                                    Long.parseLong(value);
                                } catch (NumberFormatException e) {
                                    a.ui.toast(param.label + " 需要填整数");
                                    return;
                                }
                            }
                            if (ActionCatalog.DECIMAL.equals(param.type)
                                    && !value.isEmpty()) {
                                try {
                                    Float.parseFloat(value);
                                } catch (NumberFormatException e) {
                                    a.ui.toast(param.label + " 需要填数字");
                                    return;
                                }
                            }
                            step.setParam(param.key, value);
                        }
                    }
                    if (FlowStep.ACTION_CLICK_COORD.equals(step.action)) {
                        float x;
                        float y;
                        try {
                            x = Float.parseFloat(step.param("x"));
                            y = Float.parseFloat(step.param("y"));
                        } catch (NumberFormatException e) {
                            a.ui.toast("X、Y 需填 0–100 的数字");
                            return;
                        }
                        if (!Float.isFinite(x) || !Float.isFinite(y)
                                || x < 0f || x > 100f || y < 0f || y > 100f) {
                            a.ui.toast("X、Y 需在 0–100 之间");
                            return;
                        }
                        DisplayMetrics metrics = a.getResources().getDisplayMetrics();
                        RecorderLogic.applyPercentBounds(step, x, y,
                                metrics.widthPixels, metrics.heightPixels, a.ui.dp(10));
                        applyCoordinateMeta(step, x, y);
                        step.needsLocator = false;
                    } else if (def.needsLocator) {
                        step.needsLocator = step.locatorValue.isEmpty()
                                && step.candidates.isEmpty()
                                && !step.hasAnchor()
                                && !step.hasCoordinateFallback();
                    }
                    String newName = nameInput.getText().toString().trim();
                    if (!newName.isEmpty()) {
                        step.name = newName;
                    }
                    flow.touch();
                    saveFlows();
                    rebuildFlowViewKeepingScroll();
                    a.ui.toast(step.needsLocator
                            ? "已保存步骤；还需要填写控件文字或控件 ID" : "已保存步骤");
                });
    }

    private static final Pattern CODE_TOKEN = Pattern.compile(
            "//[^\\n]*|/\\*[\\s\\S]*?\\*/|\"(?:\\\\.|[^\"\\\\\\n])*\""
                    + "|'(?:\\\\.|[^'\\\\\\n])*'|`(?:\\\\.|[^`\\\\])*`"
                    + "|\\b(?:var|let|const|if|else|for|while|function|return"
                    + "|true|false|null|undefined|await|async|try|catch|new|this"
                    + "|break|continue|typeof|in|of|text|id|desc|class|value"
                    + "|clickable|editable|bounds|condition|substeps)\\b"
                    + "|\\b\\d+(?:\\.\\d+)?\\b");

    /** 流程控制里的代码/条件输入：深色 IDE 背景 + 等宽字体 + 语法着色。 */
    private EditText createCodeEditor(String initial, String hint,
                                      ActionCatalog.Param param) {
        EditText input = a.editText(initial);
        input.setContentDescription(param.label);
        input.setSingleLine(false);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        boolean condition = "condition".equals(param.key);
        input.setMinLines(condition ? 2 : 5);
        input.setMaxLines(condition ? 6 : 12);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setHorizontallyScrolling(false);
        input.setTypeface(Typeface.MONOSPACE);
        input.setTextSize(13);
        input.setTextColor(0xFFD4D4D4);
        input.setHintTextColor(0xFF7A7A7A);
        input.setHint(hint != null && !hint.isEmpty() ? hint
                : condition ? "例如：text:登录 && id:btn_login"
                : "在这里写 JS 或代码片段");
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xFF1E1E1E);
        background.setCornerRadius(a.ui.dp(12));
        background.setStroke(Math.max(1, a.ui.dp(0.5f)), 0xFF3C3C3C);
        input.setBackground(background);
        input.setPadding(a.ui.dp(12), a.ui.dp(10), a.ui.dp(12), a.ui.dp(10));
        input.setLineSpacing(0, 1.25f);
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                applyCodeHighlight(s);
            }
        });
        applyCodeHighlight(input.getText());
        return input;
    }

    private void applyCodeHighlight(Editable text) {
        for (ForegroundColorSpan span : text.getSpans(0, text.length(),
                ForegroundColorSpan.class)) {
            text.removeSpan(span);
        }
        Matcher matcher = CODE_TOKEN.matcher(text);
        while (matcher.find()) {
            String token = matcher.group();
            int color;
            if (token.startsWith("//") || token.startsWith("/*")) {
                color = 0xFF6A9955;
            } else if (token.startsWith("\"") || token.startsWith("'")
                    || token.startsWith("`")) {
                color = 0xFFCE9178;
            } else if (Character.isDigit(token.charAt(0))) {
                color = 0xFFB5CEA8;
            } else {
                color = 0xFF569CD6;
            }
            text.setSpan(new ForegroundColorSpan(color), matcher.start(),
                    matcher.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /** 基本代码提示：常用片段可点击插入到光标位置。 */
    private void addCodeHintChips(LinearLayout content, EditText input,
                                  ActionCatalog.Param param) {
        boolean condition = "condition".equals(param.key);
        String[] snippets = condition
                ? new String[]{"text:", "id:", "desc:", "==", "!=", "&&", "||"}
                : new String[]{
                "console.log(\"\")",
                "var value = \"\";",
                "if (condition) {\n    \n}",
                "for (var i = 0; i < 10; i++) {\n    \n}",
                "// 注释"
        };
        content.addView(a.ui.withTop(a.ui.text(
                "代码提示（点击插入）", 12, R.color.ui_secondary,
                a.WEIGHT_MEDIUM), 10));
        HorizontalScrollView scroll = new HorizontalScrollView(a);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = a.ui.row();
        for (String snippet : snippets) {
            Button chip = a.ui.makeButton();
            chip.setText(snippet.replace("\n", " "));
            chip.setTextSize(12);
            chip.setTypeface(Typeface.MONOSPACE);
            chip.setMinHeight(a.ui.dp(34));
            chip.setMinimumHeight(a.ui.dp(34));
            chip.setMinWidth(0);
            chip.setMinimumWidth(0);
            chip.setPadding(a.ui.dp(10), 0, a.ui.dp(10), 0);
            a.ui.stylePill(chip, false);
            chip.setContentDescription("插入代码片段 " + snippet);
            chip.setOnClickListener(v -> {
                int start = Math.max(0, input.getSelectionStart());
                int end = Math.max(0, input.getSelectionEnd());
                if (input.getSelectionStart() < 0 || input.getSelectionEnd() < 0) {
                    start = end = input.getText().length();
                }
                int from = Math.min(start, end);
                int to = Math.max(start, end);
                input.getText().replace(from, to, snippet);
                int cursor = from + snippet.length();
                if (!condition && snippet.contains("\"\"")) {
                    cursor = from + snippet.indexOf("\"\"") + 1;
                }
                input.setSelection(Math.min(cursor, input.getText().length()));
            });
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(34));
            if (row.getChildCount() > 0) {
                chipParams.setMarginStart(a.ui.dp(6));
            }
            row.addView(chip, chipParams);
        }
        scroll.addView(row);
        content.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(38)));
    }

    /** 通用编辑里的主定位保存，规则与简化编辑保持一致。 */
    private static void applyPrimaryLocator(FlowStep step, String text, String id) {
        boolean keepHiddenDescription = text.isEmpty() && id.isEmpty()
                && FlowStep.LOC_DESCRIPTION.equals(step.locatorMode)
                && FlowStep.isLocatorUsable(step.locatorMode, step.locatorValue);
        if (keepHiddenDescription) {
            return;
        }
        step.locatorMode = FlowStep.LOC_NONE;
        step.locatorValue = "";
        ArrayList<FlowStep.Candidate> candidates = new ArrayList<>();
        if (!id.isEmpty()) {
            step.locatorMode = FlowStep.LOC_RESOURCE_ID;
            step.locatorValue = id;
            candidates.add(new FlowStep.Candidate(FlowStep.LOC_RESOURCE_ID, id));
        }
        if (!text.isEmpty()) {
            if (FlowStep.LOC_NONE.equals(step.locatorMode)
                    || step.locatorMode.isEmpty()) {
                step.locatorMode = FlowStep.LOC_TEXT;
                step.locatorValue = text;
            }
            candidates.add(new FlowStep.Candidate(FlowStep.LOC_TEXT, text));
        }
        step.candidates = candidates;
        step.description = "";
        step.resourceId = id;
        if (FlowStep.LOC_DESCRIPTION.equals(step.defaultLocatorMode)) {
            step.defaultLocatorMode = FlowStep.LOC_NONE;
            step.defaultLocatorValue = "";
        }
    }

    private static boolean isTextLocator(String mode) {
        return FlowStep.LOC_TEXT.equals(mode)
                || FlowStep.LOC_TEXT_STARTS.equals(mode)
                || FlowStep.LOC_TEXT_CONTAINS.equals(mode);
    }

    private static String simpleTextValue(FlowStep step) {
        if (isTextLocator(step.locatorMode)) {
            return step.locatorValue == null ? "" : step.locatorValue;
        }
        for (FlowStep.Candidate candidate : step.effectiveCandidates()) {
            if (isTextLocator(candidate.mode)) {
                return candidate.value;
            }
        }
        return "";
    }

    private static String simpleResourceId(FlowStep step) {
        if (FlowStep.LOC_RESOURCE_ID.equals(step.locatorMode)) {
            return step.locatorValue == null ? "" : step.locatorValue;
        }
        for (FlowStep.Candidate candidate : step.effectiveCandidates()) {
            if (FlowStep.LOC_RESOURCE_ID.equals(candidate.mode)) {
                return candidate.value;
            }
        }
        return "";
    }

    private static String simpleTextMatch(FlowStep step) {
        if (isTextLocator(step.locatorMode)) {
            return step.locatorMode;
        }
        for (FlowStep.Candidate candidate : step.effectiveCandidates()) {
            if (isTextLocator(candidate.mode)) {
                return candidate.mode;
            }
        }
        return FlowStep.LOC_TEXT;
    }

    private static String swipeDirectionOf(String inputText) {
        String s = inputText == null ? "" : inputText;
        if (s.contains("向下") || s.contains("下")) {
            return "向下";
        }
        if (s.contains("向左") || s.contains("左")) {
            return "向左";
        }
        if (s.contains("向右") || s.contains("右")) {
            return "向右";
        }
        return "向上";
    }

    private static int swipeDistanceOf(String inputText) {
        int[] vector = ReplayLogic.swipeVector(inputText);
        return Math.max(Math.abs(vector[0]), Math.abs(vector[1]));
    }

    /** 新滑动参数优先；旧流程用方向+距离按屏幕比例换算出起点/终点。 */
    private String[] swipeSeed(FlowStep step) {
        String sx = step.param("startX");
        String sy = step.param("startY");
        String ex = step.param("endX");
        String ey = step.param("endY");
        String duration = step.param("duration");
        if (sx.isEmpty() || sy.isEmpty() || ex.isEmpty() || ey.isEmpty()) {
            int[] vector = ReplayLogic.swipeVector(step.inputText);
            DisplayMetrics metrics = a.getResources().getDisplayMetrics();
            float width = Math.max(1, metrics.widthPixels);
            float height = Math.max(1, metrics.heightPixels);
            float x0 = 50f;
            float y0 = 50f;
            float x1 = Math.max(0f, Math.min(100f, x0 + vector[0] * 100f / width));
            float y1 = Math.max(0f, Math.min(100f, y0 + vector[1] * 100f / height));
            sx = formatPercent(x0);
            sy = formatPercent(y0);
            ex = formatPercent(x1);
            ey = formatPercent(y1);
        }
        if (duration.isEmpty()) {
            duration = "300";
        }
        return new String[]{sx, sy, ex, ey, duration};
    }

    static String waitSecondsText(String inputText) {
        try {
            long ms = Long.parseLong(inputText == null ? "" : inputText.trim());
            if (ms % 1000 == 0) {
                return String.valueOf(ms / 1000);
            }
            return String.format(Locale.US, "%.1f", ms / 1000f);
        } catch (RuntimeException e) {
            return "1";
        }
    }

    static Long parseWaitSeconds(String text) {
        try {
            double seconds = Double.parseDouble(text.trim().replace('，', '.')
                    .replace(',', '.'));
            if (seconds <= 0 || seconds > 60) {
                return null;
            }
            return Math.round(seconds * 1000);
        } catch (RuntimeException e) {
            return null;
        }
    }

    void showAddStepDialog(Flow flow) {
        final Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.dimAmount = 0.38f;
            window.setAttributes(lp);
            window.setGravity(Gravity.BOTTOM);
        }
        LinearLayout container = new LinearLayout(a);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackground(a.ui.round(a.palette.card, 24));
        container.setPadding(a.ui.dp(14), a.ui.dp(16), a.ui.dp(14), a.ui.dp(10));
        container.addView(a.ui.text("添加步骤", 19, R.color.ui_text, a.WEIGHT_BOLD));
        container.addView(a.ui.withTop(a.ui.text(
                "先选分类，再选具体控件", 13, R.color.ui_secondary,
                a.WEIGHT_REGULAR), 4));

        final String[] expanded = {null};
        final Runnable[] rebuild = new Runnable[1];
        final EditText[] searchHolder = new EditText[1];
        LinearLayout searchBox = a.ui.searchBox(
                "搜索步骤，例如：点击、截图、断言、滑动", "", searchHolder,
                query -> {
                    if (rebuild[0] != null) {
                        rebuild[0].run();
                    }
                });
        final EditText searchInput = searchHolder[0];
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchParams.topMargin = a.ui.dp(10);
        container.addView(searchBox, searchParams);

        MaxHeightScrollView scroll = new MaxHeightScrollView(a);
        scroll.setMaxHeight(Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.70f));
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);
        LinearLayout tree = new LinearLayout(a);
        tree.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(tree, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        rebuild[0] = () -> {
            tree.removeAllViews();
            String query = searchInput.getText().toString().trim()
                    .toLowerCase(Locale.ROOT);
            for (String category : ActionCatalog.CATEGORIES) {
                List<ActionCatalog.Action> actions = ActionCatalog.actionsIn(category);
                if (!query.isEmpty()) {
                    ArrayList<ActionCatalog.Action> matched = new ArrayList<>();
                    for (ActionCatalog.Action action : actions) {
                        if (action.label.toLowerCase(Locale.ROOT).contains(query)
                                || action.id.toLowerCase(Locale.ROOT).contains(query)
                                || category.toLowerCase(Locale.ROOT).contains(query)) {
                            matched.add(action);
                        }
                    }
                    actions = matched;
                    if (actions.isEmpty()) {
                        continue;
                    }
                    TextView section = a.ui.text(category, 12, R.color.ui_secondary,
                            a.WEIGHT_BOLD);
                    LinearLayout.LayoutParams sectionParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    sectionParams.topMargin = a.ui.dp(10);
                    sectionParams.setMarginStart(a.ui.dp(6));
                    tree.addView(section, sectionParams);
                    for (ActionCatalog.Action action : actions) {
                        addCatalogActionButton(tree, dialog, flow, action);
                    }
                    continue;
                }
                final String categoryName = category;
                boolean open = category.equals(expanded[0]);
                tree.addView(buildCategoryRow(category, actions.size(), open, v -> {
                    expanded[0] = categoryName.equals(expanded[0]) ? null : categoryName;
                    rebuild[0].run();
                }), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                if (!open) {
                    continue;
                }
                for (ActionCatalog.Action action : actions) {
                    addCatalogActionButton(tree, dialog, flow, action);
                }
            }
            if (tree.getChildCount() == 0) {
                TextView empty = a.ui.text("没有找到匹配的步骤，换个关键词试试",
                        14, R.color.ui_secondary, a.WEIGHT_REGULAR);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(a.ui.dp(16), a.ui.dp(24), a.ui.dp(16), a.ui.dp(24));
                tree.addView(empty, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        };
        rebuild[0].run();

        dialog.setContentView(container);
        dialog.show();
        Window shown = dialog.getWindow();
        if (shown != null) {
            int width = a.getResources().getDisplayMetrics().widthPixels;
            shown.setLayout(Math.max(a.ui.dp(280), Math.min(a.ui.dp(420), width - a.ui.dp(24))),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void addCatalogActionButton(LinearLayout parent, Dialog dialog, Flow flow,
                                        ActionCatalog.Action action) {
        LinearLayout item = a.ui.row();
        item.setMinimumHeight(a.ui.dp(48));
        item.setPadding(a.ui.dp(10), a.ui.dp(6), a.ui.dp(8), a.ui.dp(6));
        item.setBackground(a.ui.pressable(a.palette.card, 12, 0xB3));
        FrameLayout iconBox = new FrameLayout(a);
        iconBox.setBackground(a.ui.round(a.palette.tonal, 9));
        ImageView icon = new ImageView(a);
        icon.setImageResource(actionIcon(action.id));
        icon.setColorFilter(a.palette.accent);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(
                a.ui.dp(18), a.ui.dp(18));
        iconParams.gravity = Gravity.CENTER;
        iconBox.addView(icon, iconParams);
        item.addView(iconBox, new LinearLayout.LayoutParams(
                a.ui.dp(30), a.ui.dp(30)));
        TextView title = a.ui.text(action.label, 15, R.color.ui_text,
                a.WEIGHT_MEDIUM);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(a.ui.dp(10));
        item.addView(title, titleParams);
        ImageView chevron = new ImageView(a);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(a.palette.tertiary);
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(
                a.ui.dp(16), a.ui.dp(16));
        chevronParams.setMarginStart(a.ui.dp(4));
        item.addView(chevron, chevronParams);
        item.setContentDescription("添加步骤：" + action.label);
        item.setOnClickListener(v -> {
            dialog.dismiss();
            addStepFromCatalog(flow, action);
        });
        LinearLayout.LayoutParams childParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        childParams.topMargin = a.ui.dp(2);
        childParams.setMarginStart(a.ui.dp(8));
        childParams.setMarginEnd(a.ui.dp(2));
        parent.addView(item, childParams);
    }

    /** 分类折叠树的行：图标 + 分类名 + 数量 + 展开箭头，风格与设置页列表行一致。 */
    private View buildCategoryRow(String category, int count, boolean expanded,
                                  View.OnClickListener onClick) {
        LinearLayout item = a.ui.row();
        item.setMinimumHeight(a.ui.dp(54));
        item.setPadding(a.ui.dp(10), a.ui.dp(8), a.ui.dp(8), a.ui.dp(8));
        item.setBackground(a.ui.pressable(expanded
                ? a.palette.tonal : a.palette.card, 14, 0xB3));
        FrameLayout iconBox = new FrameLayout(a);
        iconBox.setBackground(a.ui.round(expanded
                ? a.palette.accent : a.palette.tonal, 10));
        ImageView icon = new ImageView(a);
        icon.setImageResource(categoryIcon(category));
        icon.setColorFilter(expanded ? 0xFFFFFFFF : a.palette.accent);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(
                a.ui.dp(20), a.ui.dp(20));
        iconParams.gravity = Gravity.CENTER;
        iconBox.addView(icon, iconParams);
        item.addView(iconBox, new LinearLayout.LayoutParams(
                a.ui.dp(34), a.ui.dp(34)));
        TextView title = a.ui.text(category, 15,
                expanded ? R.color.ui_accent_text : R.color.ui_text,
                a.WEIGHT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(a.ui.dp(10));
        item.addView(title, titleParams);
        TextView countView = a.ui.text(count + " 项", 12, R.color.ui_secondary,
                a.WEIGHT_REGULAR);
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        countParams.setMarginStart(a.ui.dp(6));
        item.addView(countView, countParams);
        ImageView chevron = new ImageView(a);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(expanded ? a.palette.accent : a.palette.tertiary);
        chevron.setRotation(expanded ? 90f : 0f);
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(
                a.ui.dp(18), a.ui.dp(18));
        chevronParams.setMarginStart(a.ui.dp(4));
        item.addView(chevron, chevronParams);
        item.setContentDescription(category + (expanded
                ? "，已展开，点击收起" : "，点击展开"));
        item.setOnClickListener(onClick);
        item.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                v.setAlpha(0.62f);
            } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                v.setAlpha(1f);
            }
            return false;
        });
        return item;
    }

    private static int categoryIcon(String category) {
        if (ActionCatalog.CAT_BASIC.equals(category)) {
            return R.drawable.ic_edit;
        }
        if (ActionCatalog.CAT_APP.equals(category)) {
            return R.drawable.ic_open;
        }
        if (ActionCatalog.CAT_WAIT_ASSERT.equals(category)) {
            return R.drawable.ic_check;
        }
        if (ActionCatalog.CAT_VAR.equals(category)) {
            return R.drawable.ic_copy;
        }
        if (ActionCatalog.CAT_DEVICE.equals(category)) {
            return R.drawable.ic_probe;
        }
        return R.drawable.ic_flow;
    }

    /** 从折叠分类树选中动作后创建步骤并打开对应编辑器。 */
    private void addStepFromCatalog(Flow flow, ActionCatalog.Action def) {
        FlowStep step = new FlowStep();
        step.id = UUID.randomUUID().toString();
        step.action = def.id;
        step.name = def.label;
        step.createdAt = System.currentTimeMillis();
        for (ActionCatalog.Param param : def.params) {
            if (!ActionCatalog.LOCATOR.equals(param.type)
                    && !param.defaultValue.isEmpty()) {
                step.setParam(param.key, param.defaultValue);
            }
        }
        switch (step.action) {
            case FlowStep.ACTION_WAIT:
                step.inputText = step.param("ms").isEmpty()
                        ? "1000" : step.param("ms");
                break;
            case FlowStep.ACTION_SWIPE:
                step.inputText = "";
                break;
            case FlowStep.ACTION_LAUNCH:
                step.inputText = flow.targetPackage;
                if (step.param("package").isEmpty()) {
                    step.setParam("package", flow.targetPackage);
                }
                break;
            default:
                break;
        }
        step.needsLocator = def.needsLocator;
        a.history.push(flow.steps);
        flow.steps.add(step);
        if (FlowStep.ACTION_LAUNCH.equals(step.action)) {
            flow.steps.add(FlowStep.launchApprovalWait(step.inputText));
        }
        flow.touch();
        saveFlows();
        boolean configureNow = def.needsLocator || !def.params.isEmpty();
        if (configureNow) {
            showSimpleStepEditor(flow, step, () -> {
                Flow active = liveFlow(flow);
                if (active != null && a.history.undoInto(active)) {
                    saveFlows();
                }
                a.ui.toast("已取消添加");
                rebuildFlowViewKeepingScroll();
            });
            return;
        }
        rebuildFlowViewKeepingScroll();
        showUndoBar("已添加步骤", () -> {
            Flow active = liveFlow(flow);
            if (active != null && a.history.undoInto(active)) {
                saveFlows();
            }
            a.ui.toast("已撤销添加");
            rebuildFlowViewKeepingScroll();
        });
    }

    /** 动作列表图标按动作类别复用现有图标，不引入新资源。 */
    private static int actionIcon(String action) {
        if (action == null) {
            return R.drawable.ic_edit;
        }
        if (action.startsWith("assert")) {
            return R.drawable.ic_check;
        }
        if (action.startsWith("wait")) {
            return R.drawable.ic_clock;
        }
        if (action.startsWith("get_") || action.startsWith("set_")
                || action.equals(FlowStep.ACTION_IF)
                || action.equals(FlowStep.ACTION_LOOP)
                || action.equals(FlowStep.ACTION_FOREACH)
                || action.equals(FlowStep.ACTION_SUBFLOW)
                || action.equals(FlowStep.ACTION_SCRIPT)) {
            return R.drawable.ic_flow;
        }
        if (action.equals(FlowStep.ACTION_BACK) || action.equals(FlowStep.ACTION_KEY)
                || action.equals(FlowStep.ACTION_HIDE_KEYBOARD)) {
            return R.drawable.ic_back;
        }
        if (action.equals(FlowStep.ACTION_SCREENSHOT)
                || action.equals(FlowStep.ACTION_SAVE_SCREENSHOT)
                || action.equals(FlowStep.ACTION_TAKE_PHOTO)
                || action.equals(FlowStep.ACTION_RECORD_SCREEN)
                || action.equals(FlowStep.ACTION_INSTALL_APP)) {
            return R.drawable.ic_share;
        }
        if (action.startsWith("swipe") || action.equals(FlowStep.ACTION_SCROLL)
                || action.equals(FlowStep.ACTION_DRAG)
                || action.equals(FlowStep.ACTION_PINCH)
                || action.equals(FlowStep.ACTION_SCROLL_TO)) {
            return R.drawable.ic_retry;
        }
        if (action.equals(FlowStep.ACTION_LAUNCH) || action.equals(FlowStep.ACTION_CLOSE_APP)
                || action.equals(FlowStep.ACTION_RESTART_APP)
                || action.equals(FlowStep.ACTION_CLEAR_APP_DATA)
                || action.equals(FlowStep.ACTION_UNINSTALL_APP)) {
            return R.drawable.ic_open;
        }
        if (action.equals(FlowStep.ACTION_COMMENT)) {
            return R.drawable.ic_log;
        }
        return R.drawable.ic_edit;
    }

    /** 普通点击步骤先建空步骤并直接打开定位编辑；取消时撤销这次添加。 */
    void showAddClickStep(Flow flow) {
        FlowStep step = new FlowStep();
        step.id = UUID.randomUUID().toString();
        step.action = FlowStep.ACTION_CLICK;
        step.name = "点击";
        step.packageName = flow.targetPackage == null ? "" : flow.targetPackage;
        step.createdAt = System.currentTimeMillis();
        step.needsLocator = true;
        a.history.push(flow.steps);
        flow.steps.add(step);
        flow.touch();
        saveFlows();
        showSimpleStepEditor(flow, step, () -> {
            Flow active = liveFlow(flow);
            if (active != null && a.history.undoInto(active)) {
                saveFlows();
                rebuildFlowViewKeepingScroll();
                a.ui.toast("已取消添加点击步骤");
            }
        });
    }

    /**
     * 为没有无障碍源码节点的图标控件补一个坐标点击步骤。
     * 坐标按屏幕宽高百分比填写，例如 BOSS 职位页右上角搜索入口约为 X=92%、Y=8.9%。
     */
    void showAddCoordinateClickDialog(Flow flow) {
        String[] seed = coordinateSeed(flow, null);
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(a.ui.text("坐标按屏幕宽高百分比填写，左上角为 0,0。",
                13, R.color.ui_secondary, a.WEIGHT_REGULAR));
        final EditText xInput = coordinateInput(seed[0], "X 0–100", "坐标兜底 X 百分比");
        final EditText yInput = coordinateInput(seed[1], "Y 0–100", "坐标兜底 Y 百分比");
        content.addView(a.ui.withTop(coordinateRow(xInput, yInput), 10));
        content.addView(a.ui.withTop(a.ui.text(
                "BOSS 职位页右上角搜索图标可先试 92 / 8.9，实际以当前屏幕为准。",
                12, R.color.ui_tertiary, a.WEIGHT_REGULAR), 8));
        final EditText validateInput = a.editText(
                "com.hpbr.bosszhipin".equals(flow.targetPackage)
                        ? "资源ID=com.hpbr.bosszhipin:id/et_search" : "");
        validateInput.setHint("资源ID=… / 文本=…");
        validateInput.setContentDescription("点击后校验定位");
        content.addView(a.ui.withTop(a.ui.text("点击后校验（可选）", 13,
                R.color.ui_secondary, a.WEIGHT_MEDIUM), 12));
        content.addView(validateInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
        content.addView(a.ui.withTop(a.ui.text(
                "点击后最多等 1.5 秒，该元素未出现就暂停；BOSS 默认校验搜索框 et_search。",
                12, R.color.ui_tertiary, a.WEIGHT_REGULAR), 6));
        AppleDialog.alert(a, "点击（坐标）", null, content,
                new String[]{"取消", "添加"},
                new int[]{AppleDialog.BTN_NORMAL, AppleDialog.BTN_BOLD},
                index -> {
                    if (index != 1) {
                        return;
                    }
                    float[] percents = parsePercents(xInput, yInput);
                    if (percents == null) {
                        return;
                    }
                    DisplayMetrics metrics = a.getResources().getDisplayMetrics();
                    FlowStep step = new FlowStep();
                    if (!RecorderLogic.applyPercentBounds(step, percents[0], percents[1],
                            metrics.widthPixels, metrics.heightPixels, a.ui.dp(10))) {
                        a.ui.toast("坐标需在 0–100 之间");
                        return;
                    }
                    applyCoordinateMeta(step, percents[0], percents[1]);
                    step.id = UUID.randomUUID().toString();
                    step.action = FlowStep.ACTION_CLICK;
                    step.name = "点击（坐标）";
                    step.needsLocator = false;
                    step.note = "坐标兜底：X=" + formatPercent(percents[0])
                            + "% · Y=" + formatPercent(percents[1]) + "%";
                    step.createdAt = System.currentTimeMillis();
                    String validationText = validateInput.getText().toString().trim();
                    if (!validationText.isEmpty()) {
                        FlowStep.Candidate validation = parseCandidateLine(validationText);
                        if (validation == null) {
                            a.ui.toast("校验格式：类型=内容");
                            return;
                        }
                        step.validateMode = validation.mode;
                        step.validateValue = validation.value;
                    }
                    a.history.push(flow.steps);
                    flow.steps.add(step);
                    flow.touch();
                    saveFlows();
                    rebuildFlowViewKeepingScroll();
                    a.ui.toast("已添加坐标点击，可拖动调整顺序");
                    showUndoBar("已添加坐标点击", () -> {
                        Flow active = liveFlow(flow);
                        if (active != null && a.history.undoInto(active)) {
                            saveFlows();
                        }
                        a.ui.toast("已撤销添加");
                        rebuildFlowViewKeepingScroll();
                    });
                });
    }

    private EditText coordinateInput(String initial, String hint, String description) {
        EditText input = a.editText(initial);
        input.setHint(hint);
        input.setContentDescription(description);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return input;
    }

    private EditText multilineInput(String initial, String hint, int minLines) {
        EditText input = a.editText(initial);
        input.setSingleLine(false);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(minLines);
        input.setMaxLines(minLines + 3);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setHint(hint);
        input.setContentDescription("候选定位列表");
        return input;
    }

    private LinearLayout coordinateRow(EditText xInput, EditText yInput) {
        LinearLayout row = a.ui.row();
        row.addView(xInput, new LinearLayout.LayoutParams(
                0, a.ui.dp(48), 1f));
        LinearLayout.LayoutParams yParams = new LinearLayout.LayoutParams(
                0, a.ui.dp(48), 1f);
        yParams.setMarginStart(a.ui.dp(8));
        row.addView(yInput, yParams);
        return row;
    }

    private float[] parsePercents(EditText xInput, EditText yInput) {
        String xs = xInput.getText().toString().trim();
        String ys = yInput.getText().toString().trim();
        if (xs.isEmpty() || ys.isEmpty()) {
            a.ui.toast("请同时填写 X 和 Y 百分比");
            return null;
        }
        try {
            float x = Float.parseFloat(xs);
            float y = Float.parseFloat(ys);
            if (!Float.isFinite(x) || !Float.isFinite(y)
                    || x < 0f || x > 100f || y < 0f || y > 100f) {
                a.ui.toast("坐标需在 0–100 之间");
                return null;
            }
            return new float[]{x, y};
        } catch (NumberFormatException e) {
            a.ui.toast("坐标格式不正确");
            return null;
        }
    }

    private float[] parseOptionalPercents(EditText xInput, EditText yInput,
                                          float fallback) {
        String xs = xInput.getText().toString().trim();
        String ys = yInput.getText().toString().trim();
        if (xs.isEmpty() && ys.isEmpty()) {
            return new float[]{fallback, fallback};
        }
        return parsePercents(xInput, yInput);
    }

    /** 已有 bounds 时反算百分比；BOSS 无 bounds 的缺定位点击给一个可修改的起点。 */
    private String[] coordinateSeed(Flow flow, FlowStep step) {
        DisplayMetrics metrics = a.getResources().getDisplayMetrics();
        if (step != null && step.hasCoordinateFallback()) {
            return new String[]{
                    formatPercent(step.coordinateXRatio * 100f),
                    formatPercent(step.coordinateYRatio * 100f)
            };
        }
        if (step != null && step.hasBounds()
                && metrics.widthPixels > 0 && metrics.heightPixels > 0) {
            float x = (step.left + step.right) / 2f * 100f / metrics.widthPixels;
            float y = (step.top + step.bottom) / 2f * 100f / metrics.heightPixels;
            return new String[]{formatPercent(x), formatPercent(y)};
        }
        if (flow != null && "com.hpbr.bosszhipin".equals(flow.targetPackage)) {
            return new String[]{"92", "8.9"};
        }
        return new String[]{"", ""};
    }

    /** 保存时同时写入旧像素 bounds（兼容）和新的应用窗口比例。 */
    private void applyCoordinateMeta(FlowStep step, float xPercent, float yPercent) {
        step.coordinateSpace = FlowStep.SPACE_APP_WINDOW;
        step.coordinateXRatio = xPercent / 100f;
        step.coordinateYRatio = yPercent / 100f;
        step.referenceOrientation = currentOrientation();
    }

    private static String formatPercent(float value) {
        return String.format(Locale.US, "%.1f", value);
    }

    /** 旧版本把坐标写进了备注；删除坐标时一并清掉，卡片不再显示残留位置。 */
    private static void clearCoordinateNote(FlowStep step) {
        if (step == null || step.note == null) {
            return;
        }
        if (step.note.startsWith("位置：") || step.note.startsWith("坐标兜底：")) {
            step.note = "";
        }
    }

    private static boolean isClickLike(FlowStep step) {
        return FlowStep.ACTION_CLICK.equals(step.action)
                || FlowStep.ACTION_LONG_CLICK.equals(step.action);
    }

    private static boolean usesLocatorEditor(FlowStep step) {
        return isClickLike(step)
                || FlowStep.ACTION_INPUT.equals(step.action)
                || FlowStep.ACTION_ASSERT.equals(step.action);
    }

    private static String modeToken(String mode) {
        switch (mode == null ? "" : mode) {
            case FlowStep.LOC_RESOURCE_ID:
                return "资源ID";
            case FlowStep.LOC_DESCRIPTION:
                return "描述";
            case FlowStep.LOC_TEXT:
                return "文本";
            case FlowStep.LOC_TEXT_STARTS:
                return "文本开头";
            case FlowStep.LOC_TEXT_CONTAINS:
                return "文本包含";
            default:
                return "";
        }
    }

    private static String modeFromToken(String raw) {
        String token = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        switch (token) {
            case "资源id":
            case "resource_id":
            case "id":
                return FlowStep.LOC_RESOURCE_ID;
            case "描述":
            case "accessibility_id":
            case "description":
                return FlowStep.LOC_DESCRIPTION;
            case "文本":
            case "text":
                return FlowStep.LOC_TEXT;
            case "文本开头":
            case "text_starts_with":
                return FlowStep.LOC_TEXT_STARTS;
            case "文本包含":
            case "text_contains":
                return FlowStep.LOC_TEXT_CONTAINS;
            default:
                return "";
        }
    }

    private static String candidateText(FlowStep step) {
        StringBuilder out = new StringBuilder();
        for (FlowStep.Candidate candidate : step.effectiveCandidates()) {
            if (candidate.mode.equals(step.locatorMode)
                    && candidate.value.equals(step.locatorValue)) {
                continue;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(modeToken(candidate.mode)).append('=').append(candidate.value);
        }
        return out.toString();
    }

    private static String candidateLine(String mode, String value) {
        String token = modeToken(mode);
        return token.isEmpty() ? "" : token + "=" + value;
    }

    static FlowStep.Candidate parseCandidateLine(String line) {
        String text = line == null ? "" : line.trim();
        if (text.isEmpty()) {
            return null;
        }
        int split = text.indexOf('=');
        if (split < 0) {
            split = text.indexOf('＝');
        }
        if (split < 0) {
            return null;
        }
        String mode = modeFromToken(text.substring(0, split));
        String value = text.substring(split + 1).trim();
        if (!FlowStep.isLocatorUsable(mode, value)) {
            return null;
        }
        return new FlowStep.Candidate(mode, value);
    }

    static ArrayList<FlowStep.Candidate> parseCandidateLines(String text) {
        ArrayList<FlowStep.Candidate> result = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) {
            return result;
        }
        for (String line : text.split("\\r?\\n")) {
            if (line.trim().isEmpty()) {
                continue;
            }
            FlowStep.Candidate candidate = parseCandidateLine(line);
            if (candidate == null) {
                return null;
            }
            addCandidateUnique(result, candidate);
        }
        return result;
    }

    private static void addCandidateUnique(ArrayList<FlowStep.Candidate> list,
                                           FlowStep.Candidate candidate) {
        for (FlowStep.Candidate existing : list) {
            if (existing.mode.equals(candidate.mode)
                    && existing.value.equals(candidate.value)) {
                return;
            }
        }
        list.add(candidate);
    }

    private String currentOrientation() {
        DisplayMetrics metrics = a.getResources().getDisplayMetrics();
        return metrics.widthPixels <= metrics.heightPixels ? "portrait" : "landscape";
    }

    void exportFlow(Flow flow) {
        String json = FlowJson.flowToJson(flow);
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("application/json");
        share.putExtra(Intent.EXTRA_SUBJECT, flow.name + ".json");
        share.putExtra(Intent.EXTRA_TEXT, json);
        try {
            a.startActivity(Intent.createChooser(share, "导出流程 JSON"));
            OpLog.info(a, "导出流程「" + flow.name + "」");
            a.ui.toast("已打开导出，选择要分享到的应用");
        } catch (RuntimeException e) {
            a.probePage.copy("流程 JSON", json);
            a.ui.toast("没有可分享的应用，JSON 已复制到剪贴板");
        }
    }

    void showExportOptions(Flow flow) {
        a.showActionSheet("导出", new String[]{"导出 JSON 备份", "导出自动化代码"},
                new int[]{R.drawable.ic_share, R.drawable.ic_open}, -1, index -> {
                    if (index == 0) {
                        exportFlow(flow);
                    } else {
                        exportSingleFlowZip(flow);
                    }
                });
    }

    /** 供系统返回键使用：先退导出页，再退流程详情。 */
    boolean handleBack() {
        if (codeExportOpen) {
            codeExportOpen = false;
            rebuildFlowView();
            return true;
        }
        if (a.openFlow != null) {
            a.openFlow = null;
            rebuildFlowView();
            return true;
        }
        if (!openFolderId.isEmpty()) {
            openFolderId = "";
            rebuildFlowView();
            return true;
        }
        return false;
    }

    /** 单流程导出与批量导出同格式：pages/ + testcases/ + README.md 打成一个 zip。 */
    void exportSingleFlowZip(Flow flow) {
        DisplayMetrics metrics = a.getResources().getDisplayMetrics();
        String slug = PageObjectExporter.slug(flow);
        PageObjectExporter.Bundle bundle = PageObjectExporter.exportWithSlug(
                flow, resolveAppActivity(flow.targetPackage),
                metrics.widthPixels, metrics.heightPixels, slug);
        LinkedHashMap<String, String> files = new LinkedHashMap<>();
        files.put("pages/" + bundle.pageFileName, bundle.pageCode);
        files.put("testcases/" + bundle.testFileName, bundle.testCode);
        StringBuilder guide = new StringBuilder();
        guide.append("# 流程导出说明\n\n")
                .append("- 流程：").append(flow.name).append("\n")
                .append("- 导出形式：单个 zip 压缩包，内部包含 `pages/`、`testcases/` 和本说明文档\n")
                .append("- 压缩包名：").append(slug).append(".zip\n")
                .append("- 导出位置：`Download/UiProbe/").append(slug)
                .append(".zip`（Android 10 及以上）\n\n")
                .append("## 文件对应\n\n")
                .append("| 流程名 | 页面对象 | 用例文件 | 类名 | 目标应用 |\n")
                .append("| --- | --- | --- | --- | --- |\n")
                .append("| ").append(flow.name)
                .append(" | pages/").append(bundle.pageFileName)
                .append(" | testcases/").append(bundle.testFileName)
                .append(" | ").append(bundle.className)
                .append(" | ").append(flow.targetPackage.isEmpty()
                        ? "未指定" : flow.targetPackage).append(" |\n\n")
                .append("## 使用\n\n")
                .append("1. 解压后，将 `pages/` 和 `testcases/` 复制到 appium-po-framework 项目对应目录。\n")
                .append("2. 在 `config/environment.ini` 中设置设备、App 包名、Activity 和等待时间。\n")
                .append("3. 本流程使用的配置片段：\n\n```ini\n")
                .append(bundle.configSnippet.trim()).append("\n```\n");
        if (!bundle.warnings.isEmpty()) {
            guide.append("\n## 待补全\n\n");
            for (String warning : bundle.warnings) {
                guide.append("- ").append(warning).append("\n");
            }
        }
        files.put("README.md", guide.toString());
        String saved = CodeDownloader.saveZip(a, "UiProbe", slug + ".zip", files);
        if (saved == null) {
            a.ui.toastLong("导出失败，请检查存储空间后重试");
            return;
        }
        a.ui.toastLong("已导出流程「" + flow.name + "」（pages/ + testcases/ + README.md）到 "
                + saved);
        OpLog.info(a, "导出流程自动化代码「" + flow.name + "」压缩包 " + slug + ".zip");
    }

    void startRecordingFlow(Flow resumeDraft) {
        a.ensureAccessibility(() -> a.ensureOverlay(() -> {
            if (UiProbeService.startRecording(a, resumeDraft)) {
                a.ui.toast("录制中：切到目标应用操作，悬浮球点停止结束");
                a.moveTaskToBack(true);
            } else {
                a.ui.toastLong("录制启动失败，请确认无障碍服务正在运行");
            }
        }));
    }

    void openOverlaySettings() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + a.getPackageName()));
        try {
            a.startActivity(intent);
        } catch (RuntimeException e) {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        }
    }
}
