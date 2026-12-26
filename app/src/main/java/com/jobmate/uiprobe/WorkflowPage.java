package com.jobmate.uiprobe;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.UUID;
import java.util.ArrayList;
import java.util.Locale;

/**
 * 工作流页（v2.4.0 Apple HIG）：大标题 + 胶囊主按钮 + 系统分段控件
 * 「工作流 / 定时任务」+ 引用卡片；引用展开、排序、移除与逻辑保持不变。
 */
final class WorkflowPage {
    final MainActivity a;
    String workflowQuery = "";

    WorkflowPage(MainActivity activity) {
        this.a = activity;
    }

    boolean isSubpage() {
        return a.openWorkflow != null;
    }

    void rebuildWorkflowView() {
        rebuildWorkflowView(-1);
    }

    /** 重建工作流页；restoreScrollY > 0 时在首帧布局后恢复旧滚动位置。 */
    void rebuildWorkflowView(int restoreScrollY) {
        a.workflows.clear();
        a.workflows.addAll(FlowStore.loadWorkflows(a));
        a.flows.clear();
        a.flows.addAll(FlowStore.loadFlows(a));
        if (a.openWorkflow != null) {
            Workflow refreshed = null;
            for (Workflow workflow : a.workflows) {
                if (workflow.id.equals(a.openWorkflow.id)) {
                    refreshed = workflow;
                    break;
                }
            }
            a.openWorkflow = refreshed;
        }
        View page = a.openWorkflow != null ? buildWorkflowDetail(a.openWorkflow)
                : a.workflowSegment == 1 ? a.buildScheduleList() : buildWorkflowList();
        a.contentFrame.removeAllViews();
        a.contentFrame.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        a.updateBottomBar();
        a.flowPage.restoreScroll(page, restoreScrollY);
    }

    /** 系统返回键从工作流详情回到工作流列表。 */
    boolean handleBack() {
        if (a.openWorkflow != null) {
            a.openWorkflow = null;
            rebuildWorkflowView();
            return true;
        }
        return false;
    }

    void saveWorkflows() {
        FlowStore.saveWorkflows(a, a.workflows);
    }

    /** 当前工作流名称集合，用于新建与重命名时的同名校验。 */
    private ArrayList<String> workflowNames() {
        ArrayList<String> names = new ArrayList<>();
        for (Workflow workflow : a.workflows) {
            names.add(workflow.name);
        }
        return names;
    }

    /** IosSegmented：fill 底槽 44 高 12 圆角 + 选中项 card 底 10 圆角（内边距 3）。 */
    LinearLayout segmentBar() {
        LinearLayout tabs = new LinearLayout(a);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(a.ui.round(a.probePage.c(R.color.ui_fill), 12));
        tabs.setPadding(a.ui.dp(3), a.ui.dp(3), a.ui.dp(3), a.ui.dp(3));
        Button workflowTab = a.ui.makeButton();
        workflowTab.setText("编排");
        workflowTab.setTextSize(13);
        workflowTab.setMinHeight(a.ui.dp(38));
        workflowTab.setMinimumHeight(a.ui.dp(38));
        a.ui.styleSegment(workflowTab, a.workflowSegment == 0);
        workflowTab.setOnClickListener(v -> {
            a.workflowSegment = 0;
            a.openWorkflow = null;
            rebuildWorkflowView();
        });
        Button scheduleTab = a.ui.makeButton();
        scheduleTab.setText("定时任务");
        scheduleTab.setTextSize(13);
        scheduleTab.setMinHeight(a.ui.dp(38));
        scheduleTab.setMinimumHeight(a.ui.dp(38));
        a.ui.styleSegment(scheduleTab, a.workflowSegment == 1);
        scheduleTab.setOnClickListener(v -> {
            a.workflowSegment = 1;
            a.openWorkflow = null;
            rebuildWorkflowView();
        });
        tabs.addView(workflowTab, new LinearLayout.LayoutParams(0, a.ui.dp(38), 1f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, a.ui.dp(38), 1f);
        params.setMarginStart(a.ui.dp(2));
        tabs.addView(scheduleTab, params);
        return tabs;
    }

    View buildWorkflowList() {
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header = a.ui.row();
        TextView title = a.ui.text("编排", 22, R.color.ui_text, a.WEIGHT_MEDIUM);
        title.setLetterSpacing(-0.01f);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button create = a.flowPage.smallPill("新建", true, R.drawable.ic_plus);
        create.setOnClickListener(v -> {
            String initial = NameLogic.defaultName("工作流", workflowNames(),
                    System.currentTimeMillis());
            a.promptText("工作流名称", initial, value -> {
                String name = NameLogic.normalize(value);
                if (name.isEmpty()) {
                    a.ui.toast("工作流名称不能为空");
                    return;
                }
                if (NameLogic.contains(workflowNames(), name)) {
                    a.ui.toast("已存在同名工作流「" + name + "」，换一个名称");
                    return;
                }
                Workflow workflow = new Workflow();
                workflow.id = UUID.randomUUID().toString();
                workflow.name = name;
                workflow.createdAt = System.currentTimeMillis();
                workflow.updatedAt = workflow.createdAt;
                a.workflows.add(0, workflow);
                saveWorkflows();
                a.openWorkflow = workflow;
                a.ui.toast("已创建工作流「" + name + "」，添加要引用的流程吧");
                rebuildWorkflowView();
            });
        });
        header.addView(create);
        page.addView(header);
        page.addView(a.ui.withTop(segmentBar(), 14));
        page.addView(a.ui.withTop(a.ui.text("把多个流程按顺序引用组合成业务编排，"
                + "修改源流程会自动同步", 14, R.color.ui_secondary, a.WEIGHT_REGULAR), 8));

        final LinearLayout resultsBox = new LinearLayout(a);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        final EditText[] searchHolder = new EditText[1];
        LinearLayout searchBox = a.ui.searchBox("搜索编排名称", workflowQuery,
                searchHolder, query -> {
                    workflowQuery = query;
                    populateWorkflowList(resultsBox);
                });
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchParams.topMargin = a.ui.dp(10);
        page.addView(searchBox, searchParams);
        page.addView(resultsBox);
        populateWorkflowList(resultsBox);
        return a.flowPage.scrollPage(page);
    }

    /** 编排列表按名称排序，并按搜索框过滤。 */
    void populateWorkflowList(LinearLayout box) {
        box.removeAllViews();
        ArrayList<Workflow> sorted = new ArrayList<>(a.workflows);
        sorted.sort((left, right) -> NameLogic.compareNames(left.name, right.name));
        ArrayList<Workflow> shown = new ArrayList<>();
        String query = NameLogic.normalize(workflowQuery).toLowerCase(Locale.ROOT);
        for (Workflow workflow : sorted) {
            if (query.isEmpty()
                    || NameLogic.normalize(workflow.name).toLowerCase(Locale.ROOT)
                    .contains(query)) {
                shown.add(workflow);
            }
        }
        if (a.workflows.isEmpty()) {
            LinearLayout empty = a.ui.card();
            TextView emptyText = a.ui.text("还没有编排\n点「新建」，再把同步、海投等流程"
                    + "按顺序加进来，就能一键回放或定时执行。",
                    14, R.color.ui_secondary, a.WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.25f);
            emptyText.setPadding(0, a.ui.dp(10), 0, a.ui.dp(10));
            empty.addView(emptyText);
            box.addView(a.ui.withTop(empty, 14));
            return;
        }
        if (shown.isEmpty()) {
            LinearLayout empty = a.ui.card();
            TextView emptyText = a.ui.text("没有找到匹配的编排",
                    14, R.color.ui_secondary, a.WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setPadding(0, a.ui.dp(16), 0, a.ui.dp(16));
            empty.addView(emptyText);
            box.addView(a.ui.withTop(empty, 14));
            return;
        }
        for (Workflow workflow : shown) {
            LinearLayout item = a.ui.card();
            LinearLayout titleRow = a.ui.row();
            titleRow.setGravity(Gravity.TOP);
            LinearLayout main = new LinearLayout(a);
            main.setOrientation(LinearLayout.VERTICAL);
            TextView workflowTitle = a.ui.text(workflow.name, 17, R.color.ui_text, a.WEIGHT_BOLD);
            workflowTitle.setLetterSpacing(-0.01f);
            workflowTitle.setSingleLine(true);
            workflowTitle.setEllipsize(TextUtils.TruncateAt.END);
            main.addView(workflowTitle);
            String meta = workflow.flowIds.size() + " 个流程 · 共 "
                    + Workflow.totalSteps(workflow, a.flows) + " 步 · "
                    + a.formatTime(workflow.updatedAt);
            TextView metaView = a.ui.text(meta, 13, R.color.ui_secondary, a.WEIGHT_REGULAR);
            metaView.setSingleLine(true);
            metaView.setEllipsize(TextUtils.TruncateAt.END);
            main.addView(a.ui.withTop(metaView, 2));
            titleRow.addView(main, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            titleRow.addView(a.moreButton("编排「" + workflow.name + "」的更多操作",
                    v -> showWorkflowMenu(workflow)));
            item.addView(titleRow);

            LinearLayout actions = a.ui.row();
            Button replay = a.flowPage.smallPill("回放", false, R.drawable.ic_play);
            replay.setOnClickListener(v -> replayWorkflow(workflow));
            actions.addView(replay, new LinearLayout.LayoutParams(0, a.ui.dp(44), 1f));
            Button schedule = a.flowPage.smallPill("定时", false, R.drawable.ic_clock);
            schedule.setOnClickListener(v -> a.showScheduleDialog(
                    ScheduleTask.TARGET_WORKFLOW, workflow.id, workflow.name));
            LinearLayout.LayoutParams scheduleParams =
                    new LinearLayout.LayoutParams(0, a.ui.dp(44), 1f);
            scheduleParams.setMarginStart(a.ui.dp(8));
            actions.addView(schedule, scheduleParams);
            item.addView(a.ui.withTop(actions, 12));

            item.setOnClickListener(v -> {
                a.openWorkflow = workflow;
                rebuildWorkflowView();
            });
            item.setOnLongClickListener(v -> {
                showWorkflowMenu(workflow);
                return true;
            });
            box.addView(a.ui.withTop(item, 12));
        }
        TextView foot = a.ui.text("删除被引用的流程会被拦截并列出引用方",
                12, R.color.ui_tertiary, a.WEIGHT_REGULAR);
        foot.setGravity(Gravity.CENTER);
        box.addView(a.ui.withTop(foot, 16));
    }

    void showWorkflowMenu(Workflow workflow) {
        String[] labels = {"回放", "设定时任务", "重命名", "删除"};
        int[] icons = {R.drawable.ic_play, R.drawable.ic_clock,
                R.drawable.ic_edit, R.drawable.ic_clear};
        a.showMoreMenu(workflow.name, labels, icons, 3, which -> {
            switch (which) {
                case 0:
                    replayWorkflow(workflow);
                    break;
                case 1:
                    a.showScheduleDialog(ScheduleTask.TARGET_WORKFLOW, workflow.id, workflow.name);
                    break;
                case 2:
                    a.promptText("重命名工作流", workflow.name, value -> {
                        String name = NameLogic.normalize(value);
                        if (name.isEmpty()) {
                            a.ui.toast("工作流名称不能为空");
                            return;
                        }
                        ArrayList<String> others = new ArrayList<>();
                        for (Workflow item : a.workflows) {
                            if (item != workflow) {
                                others.add(item.name);
                            }
                        }
                        if (NameLogic.contains(others, name)) {
                            a.ui.toast("已存在同名工作流「" + name + "」，换一个名称");
                            return;
                        }
                        if (name.equals(workflow.name)) {
                            return;
                        }
                        workflow.name = name;
                        workflow.touch();
                        saveWorkflows();
                        a.ui.toast("已重命名为「" + name + "」");
                        rebuildWorkflowView();
                    });
                    break;
                default:
                    AppleDialog.confirm(a, "删除编排？",
                            "「" + workflow.name + "」将被删除，引用的流程本身不受影响。删除后 5 秒内可撤销。",
                            "取消", "删除", true, () -> {
                                int index = a.workflows.indexOf(workflow);
                                a.workflows.remove(workflow);
                                if (a.openWorkflow == workflow) {
                                    a.openWorkflow = null;
                                }
                                saveWorkflows();
                                rebuildWorkflowView();
                                a.flowPage.showUndoBar("已删除编排「" + workflow.name + "」", () -> {
                                    a.workflows.add(Math.max(0,
                                            Math.min(index, a.workflows.size())), workflow);
                                    saveWorkflows();
                                    a.ui.toast("已恢复编排「" + workflow.name + "」");
                                    rebuildWorkflowView();
                                });
                            });
            }
        });
    }

    void replayWorkflow(Workflow workflow) {
        Workflow.Expanded expanded = Workflow.expand(workflow, a.flows);
        if (expanded.missingRefs > 0) {
            a.ui.toastLong("有 " + expanded.missingRefs + " 个引用流程已不存在，将跳过");
        }
        a.startReplay(workflow.name, expanded.steps);
    }

    View buildWorkflowDetail(Workflow workflow) {
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        LinearLayout nav = a.ui.row();
        ImageView back = new ImageView(a);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(a.palette.accent);
        back.setPadding(a.ui.dp(8), a.ui.dp(8), a.ui.dp(8), a.ui.dp(8));
        back.setContentDescription("返回编排列表");
        back.setOnClickListener(v -> {
            a.openWorkflow = null;
            rebuildWorkflowView();
        });
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                a.ui.dp(40), a.ui.dp(40));
        backParams.setMarginStart(-a.ui.dp(8));
        nav.addView(back, backParams);
        TextView title = a.ui.text(workflow.name, 20, R.color.ui_text, a.WEIGHT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLetterSpacing(-0.015f);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(a.ui.dp(2));
        titleParams.setMarginEnd(a.ui.dp(8));
        nav.addView(title, titleParams);
        Button replay = a.flowPage.smallPill("回放", true, R.drawable.ic_play);
        replay.setOnClickListener(v -> replayWorkflow(workflow));
        nav.addView(replay);
        page.addView(nav);

        Workflow.Expanded expanded = Workflow.expand(workflow, a.flows);
        page.addView(a.ui.withTop(a.ui.text(workflow.flowIds.size() + " 个引用流程 · 展开共 "
                + expanded.steps.size() + " 步"
                + (expanded.missingRefs > 0
                ? " · " + expanded.missingRefs + " 个引用已失效" : "")
                + " · 拖动手柄排序，点 … 移除",
                13, R.color.ui_secondary, a.WEIGHT_REGULAR), 6));

        LinearLayout actions = a.ui.row();
        Button schedule = a.flowPage.smallPill("定时", false, R.drawable.ic_clock);
        schedule.setOnClickListener(v -> a.showScheduleDialog(
                ScheduleTask.TARGET_WORKFLOW, workflow.id, workflow.name));
        actions.addView(schedule);
        page.addView(a.ui.withTop(actions, 12));

        if (workflow.flowIds.isEmpty()) {
            LinearLayout empty = a.ui.card();
            TextView emptyText = a.ui.text("还没有引用流程\n点下方「添加引用流程」，"
                    + "把要串起来的流程按顺序加进来。",
                    14, R.color.ui_secondary, a.WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.25f);
            emptyText.setPadding(0, a.ui.dp(10), 0, a.ui.dp(10));
            empty.addView(emptyText);
            page.addView(a.ui.withTop(empty, 14));
        }
        LinearLayout refBox = new LinearLayout(a);
        refBox.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < workflow.flowIds.size(); i++) {
            refBox.addView(buildWorkflowRefCard(workflow, i));
        }
        page.addView(refBox);

        Button add = a.ui.makeButton();
        add.setText("添加引用流程");
        add.setTextSize(15);
        a.ui.styleDashed(add);
        a.ui.setPillIcon(add, R.drawable.ic_plus);
        add.setOnClickListener(v -> showAddRefDialog(workflow));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(50));
        addParams.topMargin = a.ui.dp(14);
        page.addView(add, addParams);
        return a.flowPage.scrollPage(page);
    }

    View buildWorkflowRefCard(Workflow workflow, int index) {
        String flowId = workflow.flowIds.get(index);
        Flow flow = null;
        for (Flow item : a.flows) {
            if (item.id.equals(flowId)) {
                flow = item;
                break;
            }
        }
        LinearLayout card = a.ui.card();
        card.setPadding(a.ui.dp(14), a.ui.dp(13), a.ui.dp(14), a.ui.dp(12));
        LinearLayout header = a.ui.row();
        TextView number = a.ui.text(String.valueOf(index + 1), 13, R.color.ui_accent_text,
                a.WEIGHT_BOLD);
        number.setGravity(Gravity.CENTER);
        number.setBackground(a.ui.circle(a.palette.tonal));
        header.addView(number, new LinearLayout.LayoutParams(a.ui.dp(26), a.ui.dp(26)));
        String name = flow == null ? "已失效的引用" : flow.name;
        TextView nameView = a.ui.text(name, 17, R.color.ui_text, a.WEIGHT_BOLD);
        nameView.setLetterSpacing(-0.01f);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameParams.setMarginStart(a.ui.dp(10));
        header.addView(nameView, nameParams);
        final Flow target = flow;
        header.addView(a.moreButton("引用「" + name + "」的更多操作", v -> {
            String[] labels = target == null
                    ? new String[]{"移除引用"}
                    : new String[]{"打开流程", "上移", "下移", "移除引用"};
            int[] icons = target == null
                    ? new int[]{R.drawable.ic_clear}
                    : new int[]{R.drawable.ic_open, R.drawable.ic_undo,
                    R.drawable.ic_skip, R.drawable.ic_clear};
            a.showMoreMenu(name, labels, icons, labels.length - 1, which -> {
                String label = labels[which];
                switch (label) {
                    case "打开流程":
                        a.openFlow = target;
                        a.showTab(a.TAB_FLOW);
                        break;
                    case "上移":
                    case "下移": {
                        int to = "上移".equals(label) ? index - 1 : index + 1;
                        if (to >= 0 && to < workflow.flowIds.size()) {
                            workflow.moveRef(index, to);
                            saveWorkflows();
                            a.ui.toast("已调整引用顺序");
                            rebuildWorkflowView();
                        } else {
                            a.ui.toast("已经到头了");
                        }
                        break;
                    }
                    default:
                        workflow.flowIds.remove(index);
                        workflow.touch();
                        saveWorkflows();
                        a.ui.toast("已移除引用「" + name + "」，流程本身未删除");
                        rebuildWorkflowView();
                }
            });
        }));
        ImageView handle = new ImageView(a);
        handle.setImageResource(R.drawable.ic_drag);
        handle.setColorFilter(a.palette.tertiary);
        handle.setPadding(a.ui.dp(10), a.ui.dp(10), a.ui.dp(10), a.ui.dp(10));
        handle.setContentDescription("拖动排序");
        handle.setLayoutParams(new LinearLayout.LayoutParams(a.ui.dp(44), a.ui.dp(44)));
        header.addView(handle);
        card.addView(header);
        String meta = flow == null ? "源流程已被删除，点 … 移除这个引用"
                : flow.steps.size() + " 步 · 引用（改源流程自动同步）";
        card.addView(a.ui.withTop(a.ui.text(meta, 13, R.color.ui_secondary,
                a.WEIGHT_REGULAR), 4));
        attachRefDragHandle(handle, card, workflow, index);
        return a.ui.withTop(card, 10);
    }

    void attachRefDragHandle(View handle, View card, Workflow workflow, int index) {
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
                            target = Math.max(0,
                                    Math.min(workflow.flowIds.size() - 1, target));
                            if (target != index) {
                                if (ended != null) {
                                    ended.dismiss(false);
                                }
                                workflow.moveRef(index, target);
                                saveWorkflows();
                                a.ui.toast("已调整引用顺序");
                                // 手势分发结束后再重建，避免同步移除正在被触摸的卡片。
                                rebuildWorkflowViewAfterGesture();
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

    void rebuildWorkflowViewAfterGesture() {
        if (a.contentFrame == null) {
            return;
        }
        int restoreScrollY = a.flowPage.flowRoot instanceof android.widget.ScrollView
                ? ((android.widget.ScrollView) a.flowPage.flowRoot).getScrollY() : -1;
        a.contentFrame.post(() -> {
            if (a.isFinishing() || a.isDestroyed()) {
                return;
            }
            rebuildWorkflowView(restoreScrollY);
        });
    }

    void showAddRefDialog(Workflow workflow) {
        if (a.flows.isEmpty()) {
            a.ui.toastLong("还没有流程，先到流程页录一个");
            return;
        }
        String[] labels = new String[a.flows.size()];
        int[] icons = new int[a.flows.size()];
        for (int i = 0; i < a.flows.size(); i++) {
            labels[i] = a.flows.get(i).name + "（" + a.flows.get(i).steps.size() + " 步）";
            icons[i] = R.drawable.ic_flow;
        }
        a.showActionSheet("添加引用流程", labels, icons, -1, which -> {
            Flow flow = a.flows.get(which);
            if (Workflow.wouldCycle(workflow, flow.id)) {
                a.ui.toastLong("不能引用自己，会形成循环");
                return;
            }
            workflow.flowIds.add(flow.id);
            workflow.touch();
            saveWorkflows();
            a.ui.toast("已引用「" + flow.name + "」，排在第 " + workflow.flowIds.size() + " 位");
            rebuildWorkflowView();
        });
    }
}
