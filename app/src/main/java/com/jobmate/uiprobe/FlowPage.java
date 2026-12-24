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

/** 由 MainActivity 拆出的FlowPage：仅搬移，不改行为与数据格式。 */
final class FlowPage {
    final MainActivity a;

    FlowPage(MainActivity activity) {
        this.a = activity;
    }

    void rebuildFlowView() {
        a.flows.clear();
        a.flows.addAll(FlowStore.loadFlows(a));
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
        a.flowView = a.openFlow == null ? buildFlowList() : buildFlowDetail(a.openFlow);
        a.contentFrame.removeAllViews();
        a.contentFrame.addView(a.flowView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }


    void saveFlows() {
        FlowStore.saveFlows(a, a.flows);
    }


    ScrollView scrollPage(LinearLayout content) {
        ScrollView scroll = new ScrollView(a);
        scroll.setBackgroundColor(a.probePage.c(R.color.ui_bg));
        scroll.setFillViewport(true);
        content.setPadding(a.ui.dp(16), a.ui.dp(12), a.ui.dp(16), a.ui.dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }


    View buildFlowList() {
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = a.ui.row();
        TextView title = a.ui.text("流程", 28, R.color.ui_text, a.WEIGHT_BOLD);
        title.setLetterSpacing(-0.02f);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button recordButton = a.ui.makeButton();
        recordButton.setText(RecordingSession.isRecording() ? "录制中…" : "开始录制");
        a.ui.stylePill(recordButton, true);
        recordButton.setOnClickListener(v -> startRecordingFlow(null));
        header.addView(recordButton);
        page.addView(header);

        TextView subtitle = a.ui.text("悬浮窗录制全部动作，生成可编辑的流程步骤",
                14, R.color.ui_secondary, a.WEIGHT_REGULAR);
        page.addView(a.ui.withTop(subtitle, 4));

        Flow draft = RecordingSession.isRecording() ? null : FlowStore.loadDraft(a);
        if (draft != null) {
            LinearLayout banner = a.ui.card();
            banner.addView(a.ui.text("未完成录制", 15, R.color.ui_text, a.WEIGHT_MEDIUM));
            banner.addView(a.ui.withTop(a.ui.text("上次录制中断，已自动保存 " + draft.steps.size()
                    + " 步草稿。", 13, R.color.ui_secondary, a.WEIGHT_REGULAR), 4));
            LinearLayout actions = a.ui.row();
            Button resume = a.ui.makeButton();
            resume.setText("继续录制");
            a.ui.stylePill(resume, true);
            resume.setOnClickListener(v -> startRecordingFlow(draft));
            actions.addView(resume);
            Button discard = a.ui.makeButton();
            discard.setText("丢弃");
            a.ui.stylePill(discard, false);
            discard.setOnClickListener(v -> {
                FlowStore.clearDraft(a);
                a.ui.toast("已丢弃录制草稿");
                rebuildFlowView();
            });
            LinearLayout.LayoutParams discardParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            discardParams.setMarginStart(a.ui.dp(10));
            actions.addView(discard, discardParams);
            banner.addView(a.ui.withTop(actions, 10));
            page.addView(a.ui.withTop(banner, 14));
        }

        if (!a.probePage.isServiceEnabled() || !OverlayController.canDrawOverlays(a)) {
            LinearLayout banner = a.ui.card();
            banner.addView(a.ui.text("录制需要两个权限", 15, R.color.ui_text, a.WEIGHT_MEDIUM));
            banner.addView(a.ui.withTop(a.ui.text("无障碍服务负责记录动作，悬浮窗负责录制控制。"
                    + "缺任一权限都无法录制。", 13, R.color.ui_secondary, a.WEIGHT_REGULAR), 4));
            LinearLayout actions = a.ui.row();
            if (!a.probePage.isServiceEnabled()) {
                Button button = a.ui.makeButton();
                button.setText("开启无障碍");
                a.ui.stylePill(button, true);
                button.setOnClickListener(v ->
                        a.ensureAccessibility(() -> a.ui.toast("无障碍已开启")));
                actions.addView(button);
            }
            if (!OverlayController.canDrawOverlays(a)) {
                Button button = a.ui.makeButton();
                button.setText("开启悬浮窗");
                a.ui.stylePill(button, true);
                button.setOnClickListener(v ->
                        a.ensureOverlay(() -> a.ui.toast("悬浮窗已允许")));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                params.setMarginStart(a.ui.dp(10));
                actions.addView(button, params);
            }
            banner.addView(a.ui.withTop(actions, 10));
            page.addView(a.ui.withTop(banner, 14));
        }

        if (a.flows.isEmpty()) {
            LinearLayout empty = a.ui.card();
            TextView emptyText = a.ui.text("还没有流程\n点「开始录制」，切到目标应用操作，"
                    + "悬浮球点停止后命名保存。", 14, R.color.ui_secondary, a.WEIGHT_REGULAR);
            emptyText.setGravity(Gravity.CENTER);
            emptyText.setLineSpacing(0, 1.2f);
            empty.addView(emptyText);
            page.addView(a.ui.withTop(empty, 14));
        }

        for (Flow flow : a.flows) {
            LinearLayout item = a.ui.card();
            LinearLayout titleRow = a.ui.row();
            TextView flowTitle = a.ui.text(flow.name, 16, R.color.ui_text, a.WEIGHT_BOLD);
            flowTitle.setSingleLine(true);
            flowTitle.setEllipsize(TextUtils.TruncateAt.END);
            titleRow.addView(flowTitle,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            titleRow.addView(a.moreButton("流程「" + flow.name + "」的更多操作",
                    v -> showFlowMenu(flow)));
            item.addView(titleRow);
            String meta = flow.steps.size() + " 步"
                    + (flow.targetPackage.isEmpty() ? "" : " · " + flow.targetPackage)
                    + " · " + a.formatTime(flow.updatedAt);
            TextView metaView = a.ui.text(meta, 12, R.color.ui_secondary, a.WEIGHT_REGULAR);
            metaView.setTypeface(Typeface.MONOSPACE);
            metaView.setSingleLine(true);
            metaView.setEllipsize(TextUtils.TruncateAt.END);
            item.addView(a.ui.withTop(metaView, 4));
            View flowDivider = new View(a);
            flowDivider.setBackgroundColor(a.palette.separator);
            LinearLayout.LayoutParams flowDividerParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(1));
            flowDividerParams.topMargin = a.ui.dp(12);
            item.addView(flowDivider, flowDividerParams);
            LinearLayout flowActions = a.ui.row();
            Button flowReplay = a.ui.makeButton();
            flowReplay.setText("回放");
            a.ui.stylePill(flowReplay, false);
            flowReplay.setOnClickListener(v -> a.startReplay(flow.name, a.enabledSteps(flow)));
            flowActions.addView(flowReplay, new LinearLayout.LayoutParams(0, a.ui.dp(44), 1f));
            Button flowSchedule = a.ui.makeButton();
            flowSchedule.setText("定时");
            a.ui.stylePill(flowSchedule, false);
            flowSchedule.setTextColor(a.palette.text);
            flowSchedule.setBackground(new RippleDrawable(
                    ColorStateList.valueOf((a.palette.accent & 0x00FFFFFF) | 0x1A000000),
                    a.ui.round(a.palette.card, a.palette.btnRadius), null));
            flowSchedule.setOnClickListener(v ->
                    a.showScheduleDialog(ScheduleTask.TARGET_FLOW, flow.id, flow.name));
            LinearLayout.LayoutParams flowScheduleParams =
                    new LinearLayout.LayoutParams(0, a.ui.dp(44), 1f);
            flowScheduleParams.setMarginStart(a.ui.dp(9));
            flowActions.addView(flowSchedule, flowScheduleParams);
            item.addView(a.ui.withTop(flowActions, 12));
            item.setOnClickListener(v -> {
                a.openFlow = flow;
                a.history.clear();
                rebuildFlowView();
            });
            item.setOnLongClickListener(v -> {
                showFlowMenu(flow);
                return true;
            });
            page.addView(a.ui.withTop(item, 12));
        }
        return scrollPage(page);
    }


    void showFlowMenu(Flow flow) {
        String[] labels = {"回放", "设定时任务", "重命名", "复制", "导出 JSON", "删除"};
        int[] icons = {R.drawable.ic_play, R.drawable.ic_clock, R.drawable.ic_edit,
                R.drawable.ic_copy, R.drawable.ic_share, R.drawable.ic_clear};
        a.showActionSheet(flow.name, labels, icons, 5, which -> {
            switch (which) {
                case 0:
                    a.startReplay(flow.name, a.enabledSteps(flow));
                    break;
                case 1:
                    a.showScheduleDialog(ScheduleTask.TARGET_FLOW, flow.id, flow.name);
                    break;
                case 2:
                    a.promptText("重命名流程", flow.name, value -> {
                        if (!value.isEmpty()) {
                            flow.name = value;
                            flow.touch();
                            saveFlows();
                            a.ui.toast("已重命名为「" + value + "」");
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
                    a.flows.add(0, copy);
                    saveFlows();
                    a.ui.toast("已复制为「" + copy.name + "」");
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
            new AlertDialog.Builder(a)
                    .setTitle("不能删除这个流程")
                    .setMessage("它被工作流 " + names + " 引用。先到工作流里移除引用，再删除。")
                    .setPositiveButton("知道了", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(a)
                .setTitle("删除流程？")
                .setMessage("「" + flow.name + "」将被删除，删除后 5 秒内可撤销。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> {
                    int index = a.flows.indexOf(flow);
                    a.flows.remove(flow);
                    if (a.openFlow == flow) {
                        a.openFlow = null;
                    }
                    saveFlows();
                    rebuildFlowView();
                    showUndoBar("已删除流程「" + flow.name + "」", () -> {
                        a.flows.add(Math.max(0, Math.min(index, a.flows.size())), flow);
                        saveFlows();
                        a.ui.toast("已恢复流程「" + flow.name + "」");
                        rebuildFlowView();
                    });
                })
                .show();
    }


    View buildFlowDetail(Flow flow) {
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = a.ui.row();
        Button back = a.ui.makeButton();
        back.setText("‹ 流程");
        a.ui.stylePill(back, false);
        back.setOnClickListener(v -> {
            a.openFlow = null;
            rebuildFlowView();
        });
        header.addView(back);
        header.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        Button replay = a.ui.makeButton();
        replay.setText("回放");
        a.ui.stylePill(replay, true);
        replay.setOnClickListener(v -> a.startReplay(flow.name, a.enabledSteps(flow)));
        header.addView(replay);
        Button schedule = a.ui.makeButton();
        schedule.setText("定时");
        a.ui.stylePill(schedule, false);
        schedule.setOnClickListener(v ->
                a.showScheduleDialog(ScheduleTask.TARGET_FLOW, flow.id, flow.name));
        LinearLayout.LayoutParams scheduleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scheduleParams.setMarginStart(a.ui.dp(8));
        header.addView(schedule, scheduleParams);
        Button export = a.ui.makeButton();
        export.setText("导出");
        a.ui.stylePill(export, false);
        export.setOnClickListener(v -> exportFlow(flow));
        LinearLayout.LayoutParams exportParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        exportParams.setMarginStart(a.ui.dp(8));
        header.addView(export, exportParams);
        page.addView(header);

        TextView title = a.ui.text(flow.name, 23, R.color.ui_text, a.WEIGHT_BOLD);
        title.setOnClickListener(v -> a.promptText("重命名流程", flow.name, value -> {
            flow.name = value;
            flow.touch();
            saveFlows();
            rebuildFlowView();
        }));
        page.addView(a.ui.withTop(title, 10));
        page.addView(a.ui.withTop(a.ui.text(flow.steps.size() + " 步"
                        + (flow.targetPackage.isEmpty() ? "" : " · " + flow.targetPackage)
                        + " · 点步骤编辑定位，拖动手柄排序，点 … 更多操作",
                12, R.color.ui_secondary, a.WEIGHT_REGULAR), 4));

        LinearLayout stepsBox = new LinearLayout(a);
        stepsBox.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < flow.steps.size(); i++) {
            stepsBox.addView(buildStepCard(flow, i, stepsBox));
        }
        page.addView(a.ui.withTop(stepsBox, 6));

        Button addStep = a.ui.makeButton();
        addStep.setText("＋ 添加步骤");
        a.ui.styleDashed(addStep);
        addStep.setOnClickListener(v -> showAddStepDialog(flow));
        LinearLayout.LayoutParams addStepParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(50));
        addStepParams.topMargin = a.ui.dp(14);
        page.addView(addStep, addStepParams);

        return scrollPage(page);
    }


    View buildStepCard(Flow flow, int index, LinearLayout stepsBox) {
        FlowStep step = flow.steps.get(index);
        LinearLayout card = a.ui.card();
        card.setAlpha(step.enabled ? 1f : 0.45f);

        LinearLayout header = a.ui.row();
        TextView number = a.ui.text(String.valueOf(index + 1), 13, R.color.ui_accent_text,
                a.WEIGHT_BOLD);
        number.setGravity(Gravity.CENTER);
        number.setBackground(a.ui.circle(a.palette.tonal));
        header.addView(number, new LinearLayout.LayoutParams(a.ui.dp(34), a.ui.dp(34)));
        TextView name = a.ui.text(step.name, 15, R.color.ui_text, a.WEIGHT_MEDIUM);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameParams.setMarginStart(a.ui.dp(10));
        header.addView(name, nameParams);
        header.addView(a.moreButton("步骤「" + step.name + "」的更多操作",
                v -> showStepMenu(flow, index)));
        ImageView handle = new ImageView(a);
        handle.setImageResource(R.drawable.ic_drag);
        handle.setColorFilter(a.palette.tertiary);
        handle.setPadding(a.ui.dp(12), a.ui.dp(12), a.ui.dp(12), a.ui.dp(12));
        handle.setContentDescription("拖动排序");
        header.addView(handle, new LinearLayout.LayoutParams(a.ui.dp(44), a.ui.dp(44)));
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
        TextView detailView = a.ui.text(detail.toString(), 12, R.color.ui_secondary, a.WEIGHT_REGULAR);
        detailView.setSingleLine(true);
        detailView.setEllipsize(TextUtils.TruncateAt.END);
        detailView.setTypeface(Typeface.MONOSPACE);
        card.addView(a.ui.withTop(detailView, 4));

        if (!step.inputText.isEmpty()) {
            TextView input = a.ui.text("内容：" + step.inputText, 13, R.color.ui_secondary,
                    a.WEIGHT_REGULAR);
            input.setTypeface(Typeface.MONOSPACE);
            card.addView(a.ui.withTop(input, 3));
        }
        if (!step.note.isEmpty()) {
            card.addView(a.ui.withTop(a.ui.text("备注：" + step.note, 13, R.color.ui_secondary,
                    a.WEIGHT_REGULAR), 3));
        }

        card.setOnClickListener(v -> showEditLocatorDialog(flow, step));
        card.setOnLongClickListener(v -> {
            showStepMenu(flow, index);
            return true;
        });
        attachDragHandle(handle, card, flow, index);
        return a.ui.withTop(card, 10);
    }
    /** 长按拖动手柄排序：拖动时卡片跟随手指，松手提交并给撤销。 */
    void attachDragHandle(View handle, View card, Flow flow, int index) {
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
                            target = Math.max(0, Math.min(flow.steps.size() - 1, target));
                            if (target != index) {
                                a.history.push(flow.steps);
                                flow.moveStep(index, target);
                                saveFlows();
                                rebuildFlowView();
                                showUndoBar("已调整步骤顺序", () -> { if (a.history.undoInto(flow)) { saveFlows(); } a.ui.toast("已撤销排序"); rebuildFlowView(); });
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


    void showUndoBar(String message, Runnable action) {
        if (a.undoBar == null) {
            return;
        }
        a.undoAction = action;
        ((TextView) a.undoBar.getChildAt(0)).setText(message);
        a.undoBar.setVisibility(View.VISIBLE);
        if (a.undoTimeout != null) {
            a.uiHandler.removeCallbacks(a.undoTimeout);
        }
        a.undoTimeout = () -> hideUndoBar();
        a.uiHandler.postDelayed(a.undoTimeout, 5000);
    }


    void hideUndoBar() {
        if (a.undoBar != null) {
            a.undoBar.setVisibility(View.GONE);
        }
    }


    void showStepMenu(Flow flow, int index) {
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
        new AlertDialog.Builder(a)
                .setTitle(step.name)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    String label = labels.get(which);
                    switch (label) {
                        case "编辑定位":
                            showEditLocatorDialog(flow, step);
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
                            a.promptText("变量名", "input", value -> {
                                step.inputText = FlowStep.toVariable(value);
                                flow.touch();
                                saveFlows();
                                a.ui.toast("已转为变量 " + step.inputText + "，回放时输入");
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
                                showUndoBar("已调整步骤顺序", () -> { if (a.history.undoInto(flow)) { saveFlows(); } a.ui.toast("已撤销排序"); rebuildFlowView(); });
                            }
                            break;
                        }
                        default:
                            a.history.push(flow.steps);
                            flow.removeStep(index);
                            saveFlows();
                            rebuildFlowView();
                            showUndoBar("已删除步骤", () -> { if (a.history.undoInto(flow)) { saveFlows(); } a.ui.toast("已恢复步骤"); rebuildFlowView(); });
                    }
                })
                .show();
    }
    /** 编辑组件定位弹窗：五种定位方式、组件名称、定位内容、默认值提示。 */
    void showEditLocatorDialog(Flow flow, FlowStep step) {
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(a.ui.dp(20), a.ui.dp(8), a.ui.dp(20), 0);

        content.addView(a.ui.text("组件名称", 13, R.color.ui_secondary, a.WEIGHT_REGULAR));
        EditText nameInput = a.editText(step.name);
        content.addView(a.ui.withTop(nameInput, 4));

        content.addView(a.ui.withTop(a.ui.text("定位方式", 13, R.color.ui_secondary, a.WEIGHT_REGULAR), 14));
        String[] modes = {FlowStep.LOC_TEXT, FlowStep.LOC_TEXT_STARTS,
                FlowStep.LOC_TEXT_CONTAINS, FlowStep.LOC_DESCRIPTION, FlowStep.LOC_RESOURCE_ID};
        String[] selectedMode = {step.locatorMode};
        LinearLayout chips = new LinearLayout(a);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        ArrayList<Button> chipButtons = new ArrayList<>();
        for (String mode : modes) {
            Button chip = a.ui.makeButton();
            chip.setText(FlowStep.locatorModeLabel(mode));
            chip.setTextSize(13);
            chip.setMinWidth(a.ui.dp(48));
            chip.setMinimumWidth(a.ui.dp(48));
            chip.setPadding(a.ui.dp(10), 0, a.ui.dp(10), 0);
            chip.setOnClickListener(v -> {
                selectedMode[0] = mode;
                for (int i = 0; i < chipButtons.size(); i++) {
                    a.ui.stylePill(chipButtons.get(i), modes[i].equals(selectedMode[0]));
                }
            });
            a.ui.stylePill(chip, mode.equals(selectedMode[0]));
            chipButtons.add(chip);
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (chips.getChildCount() > 0) {
                chipParams.setMarginStart(a.ui.dp(6));
            }
            chips.addView(chip, chipParams);
        }
        HorizontalScrollView chipsScroll = new HorizontalScrollView(a);
        chipsScroll.addView(chips);
        content.addView(a.ui.withTop(chipsScroll, 6));

        content.addView(a.ui.withTop(a.ui.text("定位内容", 13, R.color.ui_secondary, a.WEIGHT_REGULAR), 14));
        EditText valueInput = a.editText(step.locatorValue);
        content.addView(a.ui.withTop(valueInput, 4));

        if (!FlowStep.LOC_NONE.equals(step.defaultLocatorMode)) {
            content.addView(a.ui.withTop(a.ui.text("默认：" + FlowStep.locatorModeLabel(step.defaultLocatorMode)
                            + " · " + step.defaultLocatorValue,
                    12, R.color.ui_tertiary, a.WEIGHT_REGULAR), 8));
        }
        if (step.needsLocator) {
            content.addView(a.ui.withTop(a.ui.text("这一步录制时未识别到组件，请补定位方式与内容。",
                    12, R.color.ui_secondary, a.WEIGHT_REGULAR), 8));
        }

        new AlertDialog.Builder(a)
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
                    a.ui.toast(step.needsLocator ? "定位内容为空，这一步仍需补定位"
                            : "已保存定位：" + FlowStep.locatorModeLabel(step.locatorMode)
                            + " · " + step.locatorValue);
                    rebuildFlowView();
                })
                .show();
    }


    void showAddStepDialog(Flow flow) {
        String[] labels = {"启动应用", "等待", "滑动", "返回", "输入", "断言", "截图"};
        String[] actions = {FlowStep.ACTION_LAUNCH, FlowStep.ACTION_WAIT, FlowStep.ACTION_SWIPE,
                FlowStep.ACTION_BACK, FlowStep.ACTION_INPUT, FlowStep.ACTION_ASSERT,
                FlowStep.ACTION_SCREENSHOT};
        new AlertDialog.Builder(a)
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
                    a.history.push(flow.steps);
                    flow.steps.add(step);
                    flow.touch();
                    saveFlows();
                    rebuildFlowView();
                    showUndoBar("已添加步骤", () -> { if (a.history.undoInto(flow)) { saveFlows(); } a.ui.toast("已撤销添加"); rebuildFlowView(); });
                })
                .show();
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
