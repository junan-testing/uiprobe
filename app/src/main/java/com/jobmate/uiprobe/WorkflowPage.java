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

/** 由 MainActivity 拆出的WorkflowPage：仅搬移，不改行为与数据格式。 */
final class WorkflowPage {
    final MainActivity a;

    WorkflowPage(MainActivity activity) {
        this.a = activity;
    }

    void rebuildWorkflowView() {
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
    }


    void saveWorkflows() {
        FlowStore.saveWorkflows(a, a.workflows);
    }


    LinearLayout segmentBar() {
        LinearLayout tabs = new LinearLayout(a);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(a.ui.round(a.probePage.c(R.color.ui_fill), 12));
        tabs.setPadding(a.ui.dp(3), a.ui.dp(3), a.ui.dp(3), a.ui.dp(3));
        Button workflowTab = a.ui.makeButton();
        workflowTab.setText("工作流");
        a.ui.styleSegment(workflowTab, a.workflowSegment == 0);
        workflowTab.setOnClickListener(v -> {
            a.workflowSegment = 0;
            a.openWorkflow = null;
            rebuildWorkflowView();
        });
        Button scheduleTab = a.ui.makeButton();
        scheduleTab.setText("定时任务");
        a.ui.styleSegment(scheduleTab, a.workflowSegment == 1);
        scheduleTab.setOnClickListener(v -> {
            a.workflowSegment = 1;
            a.openWorkflow = null;
            rebuildWorkflowView();
        });
        tabs.addView(workflowTab, new LinearLayout.LayoutParams(0, a.ui.dp(36), 1f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, a.ui.dp(34), 1f);
        params.setMarginStart(a.ui.dp(6));
        tabs.addView(scheduleTab, params);
        return tabs;
    }


    View buildWorkflowList() {
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header = a.ui.row();
        TextView title = a.ui.text("工作流", 28, R.color.ui_text, a.WEIGHT_BOLD);
        title.setLetterSpacing(-0.02f);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button create = a.ui.makeButton();
        create.setText("新建工作流");
        a.ui.stylePill(create, true);
        create.setOnClickListener(v -> a.promptText("工作流名称", "工作流", value -> {
            if (value.isEmpty()) {
                a.ui.toast("名称不能为空");
                return;
            }
            Workflow workflow = new Workflow();
            workflow.id = UUID.randomUUID().toString();
            workflow.name = value;
            workflow.createdAt = System.currentTimeMillis();
            workflow.updatedAt = workflow.createdAt;
            a.workflows.add(0, workflow);
            saveWorkflows();
            a.openWorkflow = workflow;
            a.ui.toast("已创建工作流「" + value + "」，添加要引用的流程吧");
            rebuildWorkflowView();
        }));
        header.addView(create);
        page.addView(header);
        page.addView(a.ui.withTop(a.ui.text("把多个流程按顺序引用组合成一个大工作流，"
                + "改源流程会自动同步", 13, R.color.ui_secondary, a.WEIGHT_REGULAR), 4));
        page.addView(a.ui.withTop(segmentBar(), 14));

        if (a.workflows.isEmpty()) {
            LinearLayout empty = a.ui.card();
            TextView emptyText = a.ui.text("还没有工作流\n点「新建工作流」，再把同步、海投等流程"
                    + "按顺序加进来，就能一键回放或定时执行。",
                    14, R.color.ui_secondary, a.WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.2f);
            empty.addView(emptyText);
            page.addView(a.ui.withTop(empty, 14));
        }
        for (Workflow workflow : a.workflows) {
            LinearLayout item = a.ui.card();
            LinearLayout titleRow = a.ui.row();
            TextView workflowTitle = a.ui.text(workflow.name, 16, R.color.ui_text, a.WEIGHT_BOLD);
            workflowTitle.setSingleLine(true);
            workflowTitle.setEllipsize(TextUtils.TruncateAt.END);
            titleRow.addView(workflowTitle,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            titleRow.addView(a.moreButton("工作流「" + workflow.name + "」的更多操作",
                    v -> showWorkflowMenu(workflow)));
            item.addView(titleRow);
            String meta = workflow.flowIds.size() + " 个流程 · 共 "
                    + Workflow.totalSteps(workflow, a.flows) + " 步 · "
                    + a.formatTime(workflow.updatedAt);
            TextView metaView = a.ui.text(meta, 12, R.color.ui_secondary, a.WEIGHT_REGULAR);
            metaView.setTypeface(Typeface.MONOSPACE);
            item.addView(a.ui.withTop(metaView, 4));
            item.setOnClickListener(v -> {
                a.openWorkflow = workflow;
                rebuildWorkflowView();
            });
            item.setOnLongClickListener(v -> {
                showWorkflowMenu(workflow);
                return true;
            });
            page.addView(a.ui.withTop(item, 12));
        }
        return a.flowPage.scrollPage(page);
    }


    void showWorkflowMenu(Workflow workflow) {
        String[] labels = {"回放", "设定时任务", "重命名", "删除"};
        int[] icons = {R.drawable.ic_play, R.drawable.ic_clock,
                R.drawable.ic_edit, R.drawable.ic_clear};
        a.showActionSheet(workflow.name, labels, icons, 3, which -> {
            switch (which) {
                case 0:
                    replayWorkflow(workflow);
                    break;
                case 1:
                    a.showScheduleDialog(ScheduleTask.TARGET_WORKFLOW, workflow.id, workflow.name);
                    break;
                case 2:
                    a.promptText("重命名工作流", workflow.name, value -> {
                        if (!value.isEmpty()) {
                            workflow.name = value;
                            workflow.touch();
                            saveWorkflows();
                            a.ui.toast("已重命名为「" + value + "」");
                            rebuildWorkflowView();
                        }
                    });
                    break;
                default:
                    new AlertDialog.Builder(a)
                            .setTitle("删除工作流？")
                            .setMessage("「" + workflow.name + "」将被删除，"
                                    + "引用的流程本身不受影响。删除后 5 秒内可撤销。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("删除", (d, w) -> {
                                int index = a.workflows.indexOf(workflow);
                                a.workflows.remove(workflow);
                                if (a.openWorkflow == workflow) {
                                    a.openWorkflow = null;
                                }
                                saveWorkflows();
                                rebuildWorkflowView();
                                a.flowPage.showUndoBar("已删除工作流「" + workflow.name + "」", () -> {
                                    a.workflows.add(Math.max(0,
                                            Math.min(index, a.workflows.size())), workflow);
                                    saveWorkflows();
                                    a.ui.toast("已恢复工作流「" + workflow.name + "」");
                                    rebuildWorkflowView();
                                });
                            })
                            .show();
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
        LinearLayout header = a.ui.row();
        Button back = a.ui.makeButton();
        back.setText("‹ 工作流");
        a.ui.stylePill(back, false);
        back.setOnClickListener(v -> {
            a.openWorkflow = null;
            rebuildWorkflowView();
        });
        header.addView(back);
        header.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        Button replay = a.ui.makeButton();
        replay.setText("回放");
        a.ui.stylePill(replay, true);
        replay.setOnClickListener(v -> replayWorkflow(workflow));
        header.addView(replay);
        Button schedule = a.ui.makeButton();
        schedule.setText("定时");
        a.ui.stylePill(schedule, false);
        schedule.setOnClickListener(v -> a.showScheduleDialog(
                ScheduleTask.TARGET_WORKFLOW, workflow.id, workflow.name));
        LinearLayout.LayoutParams scheduleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scheduleParams.setMarginStart(a.ui.dp(8));
        header.addView(schedule, scheduleParams);
        page.addView(header);

        TextView title = a.ui.text(workflow.name, 23, R.color.ui_text, a.WEIGHT_BOLD);
        page.addView(a.ui.withTop(title, 10));
        Workflow.Expanded expanded = Workflow.expand(workflow, a.flows);
        page.addView(a.ui.withTop(a.ui.text(workflow.flowIds.size() + " 个引用流程 · 展开共 "
                        + expanded.steps.size() + " 步"
                        + (expanded.missingRefs > 0
                        ? " · " + expanded.missingRefs + " 个引用已失效" : "")
                        + " · 拖动手柄排序，点 … 移除",
                12, R.color.ui_secondary, a.WEIGHT_REGULAR), 4));

        if (workflow.flowIds.isEmpty()) {
            LinearLayout empty = a.ui.card();
            TextView emptyText = a.ui.text("还没有引用流程\n点下方「添加引用流程」，"
                    + "把要串起来的流程按顺序加进来。",
                    14, R.color.ui_secondary, a.WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            empty.addView(emptyText);
            page.addView(a.ui.withTop(empty, 14));
        }
        for (int i = 0; i < workflow.flowIds.size(); i++) {
            page.addView(buildWorkflowRefCard(workflow, i));
        }

        Button add = a.ui.makeButton();
        add.setText("＋ 添加引用流程");
        a.ui.styleDashed(add);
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
        LinearLayout header = a.ui.row();
        TextView number = a.ui.text(String.valueOf(index + 1), 13, R.color.ui_accent_text,
                a.WEIGHT_BOLD);
        number.setGravity(Gravity.CENTER);
        number.setBackground(a.ui.circle(a.palette.tonal));
        header.addView(number, new LinearLayout.LayoutParams(a.ui.dp(34), a.ui.dp(34)));
        String name = flow == null ? "已失效的引用" : flow.name;
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameParams.setMarginStart(a.ui.dp(10));
        header.addView(a.ui.text(name, 15, R.color.ui_text, a.WEIGHT_MEDIUM), nameParams);
        final Flow target = flow;
        header.addView(a.moreButton("引用「" + name + "」的更多操作", v -> {
            String[] labels = target == null
                    ? new String[]{"移除引用"}
                    : new String[]{"打开流程", "上移", "下移", "移除引用"};
            int[] icons = target == null
                    ? new int[]{R.drawable.ic_clear}
                    : new int[]{R.drawable.ic_open, R.drawable.ic_undo,
                    R.drawable.ic_skip, R.drawable.ic_clear};
            a.showActionSheet(name, labels, icons, labels.length - 1, which -> {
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
        handle.setPadding(a.ui.dp(12), a.ui.dp(12), a.ui.dp(12), a.ui.dp(12));
        handle.setContentDescription("拖动排序");
        header.addView(handle, new LinearLayout.LayoutParams(a.ui.dp(44), a.ui.dp(44)));
        card.addView(header);
        String meta = flow == null ? "源流程已被删除，点 … 移除这个引用"
                : flow.steps.size() + " 步 · 引用（改源流程自动同步）";
        card.addView(a.ui.withTop(a.ui.text(meta, 12, R.color.ui_secondary, a.WEIGHT_REGULAR), 4));
        attachRefDragHandle(handle, card, workflow, index);
        return a.ui.withTop(card, 10);
    }


    void attachRefDragHandle(View handle, View card, Workflow workflow, int index) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            float startY;
            boolean dragging;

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
                        if (!dragging && Math.abs(dy) > a.ui.dp(8)) {
                            dragging = true;
                            card.setElevation(a.ui.dp(8));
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
                            int cardHeight = Math.max(1, card.getHeight() + a.ui.dp(10));
                            int target = index + Math.round(dy / cardHeight);
                            target = Math.max(0,
                                    Math.min(workflow.flowIds.size() - 1, target));
                            if (target != index) {
                                workflow.moveRef(index, target);
                                saveWorkflows();
                                a.ui.toast("已调整引用顺序");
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
