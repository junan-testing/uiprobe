package com.jobmate.uiprobe;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 悬浮窗（v2.1.0 重构）：App LOGO 圆形悬浮球 + 呼吸动画，
 * 点击展开面板，顶部双模块「探查 / 录制」，按钮全部 icon 化
 * （图标+小字说明，长按弹提示）。回放时面板切为进度/失败提示。
 * 每个操作都有 toast 或状态变化反馈。
 */
final class OverlayController implements RecordingSession.Listener {
    interface Callback {
        void onStartRecording();

        void onStopRecording();

        void onFreezeProbe();

        void onClearProbe();

        void onOpenProbePage();

        void onReplayPauseToggle();

        void onReplayStop();
    }

    private static final int RED = 0xFFD92D20;
    private static final int GREEN = 0xFF1A9E54;
    private static final int GREY = 0xFF8E9AAF;

    // v2.2.0 外观跟随设置：主题色 / 深浅色 / 气泡不透明度
    private AppSettings.Palette palette() {
        return AppSettings.load(context).palette(context);
    }

    private int accent() {
        return palette().accent;
    }

    private int ink() {
        return palette().text;
    }

    private int secondary() {
        return palette().secondary;
    }

    /** 设置变更后实时生效：不透明度 + 面板/悬浮球配色重建。 */
    void refreshAppearance() {
        if (!attached || root == null) {
            return;
        }
        float alpha = AppSettings.load(context).bubbleOpacity / 100f;
        if (ball != null) {
            ball.setAlpha(alpha);
        }
        if (panel != null) {
            panel.setAlpha(alpha);
            panel.setBackground(round(panelBg(), palette().cardRadius + 4));
        }
        refresh();
    }

    private int panelBg() {
        return (palette().card & 0x00FFFFFF) | 0xF7000000;
    }

    private final Context context;
    private final WindowManager windowManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Callback callback;

    private LinearLayout root;
    private WindowManager.LayoutParams params;
    private FrameLayout ball;
    private View ring;
    private View ballCore;
    private ImageView ballIcon;
    /** 已贴边半隐藏（无操作 5 秒后），点球恢复。 */
    private boolean docked;
    private long lastInteractionMs;
    private LinearLayout panel;
    private LinearLayout panelBody;
    private boolean expanded;
    private boolean attached;
    private boolean probeModule = true;
    private ValueAnimator breathing;

    private boolean replaying;
    private String replayStatus = "";
    private String replayStepName = "";
    private int replayIndex;
    private int replayTotal;
    private boolean replayPaused;
    /** 失败/变量提示显示中：定时刷新不能冲掉提示与输入框。 */
    private boolean promptActive;

    /** 无操作 5 秒：收起面板并贴边半隐藏；不中断录制/回放/定时。 */
    private final Runnable dockRunnable = () -> {
        if (!attached || root == null) {
            return;
        }
        if (OverlayLogic.shouldDock(System.currentTimeMillis(),
                lastInteractionMs, promptActive)) {
            dock();
        } else {
            scheduleDockCheck();
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 600);
        }
    };

    OverlayController(Context context, Callback callback) {
        this.context = context;
        this.callback = callback;
        this.windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }

    static boolean canDrawOverlays(Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || Settings.canDrawOverlays(context);
    }

    void show() {
        if (attached) {
            refresh();
            return;
        }
        if (!canDrawOverlays(context)) {
            return;
        }
        root = buildView();
        refreshAppearance();
        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        int width = context.getResources().getDisplayMetrics().widthPixels;
        params.x = Math.max(dp(8), width - dp(72));
        params.y = dp(160);
        try {
            windowManager.addView(root, params);
            attached = true;
        } catch (RuntimeException e) {
            attached = false;
            return;
        }
        RecordingSession.setListener(this);
        handler.post(ticker);
        touchInteraction();
        refresh();
    }

    void hide() {
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(dockRunnable);
        stopBreathing();
        RecordingSession.setListener(null);
        if (attached && root != null) {
            try {
                windowManager.removeView(root);
            } catch (RuntimeException ignored) {
                // 窗口已被系统移除时忽略。
            }
        }
        attached = false;
        root = null;
    }

    boolean isAttached() {
        return attached;
    }

    /** 与悬浮窗交互（点球/面板/拖动）重置 5 秒贴边计时。 */
    private void touchInteraction() {
        lastInteractionMs = System.currentTimeMillis();
        scheduleDockCheck();
    }

    private void scheduleDockCheck() {
        handler.removeCallbacks(dockRunnable);
        if (attached) {
            handler.postDelayed(dockRunnable,
                    OverlayLogic.dockDelayMs(System.currentTimeMillis(),
                            lastInteractionMs) + 50L);
        }
    }

    /** 贴边半隐藏并收起面板；录制/回放/定时状态不受影响。 */
    private void dock() {
        expanded = false;
        docked = true;
        refresh();
        // 面板收起后窗口变窄，布局完成后再按小球宽度算吸附位置
        root.post(() -> {
            if (!attached || !docked) {
                return;
            }
            int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
            int viewWidth = root.getWidth() > 0 ? root.getWidth() : dp(58);
            params.x = OverlayLogic.dockedX(screenWidth, viewWidth, params.x, dp(23));
            updateLayout();
        });
    }

    private void undock() {
        if (!docked) {
            return;
        }
        docked = false;
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int viewWidth = root.getWidth() > 0 ? root.getWidth() : dp(58);
        params.x = OverlayLogic.clampX(screenWidth, viewWidth, params.x, dp(8));
        updateLayout();
    }

    private void expandPanel() {
        undock();
        expanded = true;
        touchInteraction();
        refresh();
        // 面板展开后窗口变宽，布局后夹回屏幕内避免面板溢出右边缘
        root.post(() -> {
            if (!attached || !expanded) {
                return;
            }
            int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
            int viewWidth = root.getWidth() > 0 ? root.getWidth() : dp(300);
            int clamped = OverlayLogic.clampX(screenWidth, viewWidth, params.x, dp(8));
            if (clamped != params.x) {
                params.x = clamped;
                updateLayout();
            }
        });
    }

    private void collapsePanel() {
        expanded = false;
        touchInteraction();
        refresh();
    }

    @Override
    public void onRecordingChanged() {
        handler.post(this::refresh);
    }

    // ---------- 回放驱动 ----------

    void setReplayState(int index, int total, String stepName, String status, boolean paused) {
        replaying = true;
        replayIndex = index;
        replayTotal = total;
        replayStepName = stepName;
        replayStatus = status;
        replayPaused = paused;
        expanded = true;
        handler.post(() -> {
            undock();
            touchInteraction();
            refresh();
        });
    }

    void clearReplayState() {
        replaying = false;
        replayStatus = "";
        handler.post(this::refresh);
    }

    /** 回放失败提示：面板内重试/跳过/停止，不静默乱点。 */
    void showFailurePrompt(String stepName, String reason, ReplayEngine.Decision decision) {
        handler.post(() -> {
            expanded = true;
            promptActive = true;
            undock();
            touchInteraction();
            rebuildPanel();
            panelBody.removeAllViews();
            panelBody.addView(text("这一步没成功", 15, ink(), true));
            panelBody.addView(withTop(text(stepName + "\n" + reason, 13, secondary(), false), 4));
            LinearLayout actions = row();
            actions.addView(iconButton(R.drawable.ic_retry, "重试", accent(), v -> {
                Feedback.toast(context, "重试这一步");
                promptActive = false;
                decision.retry();
                refresh();
            }));
            actions.addView(withStart(iconButton(R.drawable.ic_skip, "跳过", ink(), v -> {
                Feedback.toast(context, "已跳过这一步");
                promptActive = false;
                decision.skip();
                refresh();
            }), 10));
            actions.addView(withStart(iconButton(R.drawable.ic_stop, "停止", RED, v -> {
                Feedback.toast(context, "回放已停止");
                promptActive = false;
                decision.stop();
            }), 10));
            panelBody.addView(withTop(actions, 12));
            refreshBall();
        });
    }

    /** 变量/密码输入：掩码输入，值只进内存不落盘。 */
    void showVariablePrompt(String name, boolean password,
                            ReplayEngine.ValueCallback callback) {
        handler.post(() -> {
            expanded = true;
            promptActive = true;
            undock();
            touchInteraction();
            rebuildPanel();
            panelBody.removeAllViews();
            panelBody.addView(text(password ? "输入密码" : "输入变量 ${" + name + "}",
                    15, ink(), true));
            panelBody.addView(withTop(text(
                    password ? "密码只用于本次回放，不会保存" : "只用于本次回放",
                    12, secondary(), false), 4));
            EditText input = new EditText(context);
            input.setSingleLine(true);
            input.setTextSize(15);
            input.setTextColor(ink());
            input.setBackground(round(palette().fill, 12));
            input.setPadding(dp(12), dp(10), dp(12), dp(10));
            if (password) {
                input.setInputType(InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            }
            panelBody.addView(withTop(input, 10));
            LinearLayout actions = row();
            actions.addView(iconButton(R.drawable.ic_check, "确定", GREEN, v -> {
                setFocusable(false);
                Feedback.toast(context, password ? "密码已输入，继续回放" : "变量已输入，继续回放");
                promptActive = false;
                callback.onValue(input.getText().toString());
                refresh();
            }));
            actions.addView(withStart(iconButton(R.drawable.ic_close, "取消", RED, v -> {
                setFocusable(false);
                Feedback.toast(context, "已取消输入");
                promptActive = false;
                callback.onCancel();
                refresh();
            }), 10));
            panelBody.addView(withTop(actions, 12));
            setFocusable(true);
            input.requestFocus();
            refreshBall();
        });
    }

    private void setFocusable(boolean focusable) {
        if (params == null) {
            return;
        }
        if (focusable) {
            params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
        } else {
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
        }
        updateLayout();
    }

    // ---------- 视图构建 ----------

    private LinearLayout buildView() {
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setGravity(Gravity.END);

        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable panelDrawable = round(panelBg(), palette().cardRadius + 4);
        panelDrawable.setStroke(dp(1), palette().separator);
        panel.setBackground(panelDrawable);
        panel.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                touchInteraction();
            }
            return false;
        });
        panel.setElevation(dp(8));
        LinearLayout.LayoutParams panelParams = new LinearLayout.LayoutParams(
                dp(288), LinearLayout.LayoutParams.WRAP_CONTENT);
        panelParams.bottomMargin = dp(10);
        container.addView(panel, panelParams);

        // 46dp 状态色小球 + 呼吸光晕（效果图），图标随状态切换
        ball = new FrameLayout(context);
        ring = new View(context);
        ring.setBackground(haloDrawable(accent()));
        ball.addView(ring, new FrameLayout.LayoutParams(dp(58), dp(58)));
        ballCore = new View(context);
        ballCore.setBackground(circle(accent()));
        FrameLayout.LayoutParams coreParams = new FrameLayout.LayoutParams(dp(46), dp(46));
        coreParams.gravity = Gravity.CENTER;
        ball.addView(ballCore, coreParams);
        ballIcon = new ImageView(context);
        ballIcon.setImageResource(R.drawable.ic_probe);
        ballIcon.setColorFilter(0xFFFFFFFF);
        ballIcon.setContentDescription("UI辅助测试悬浮窗，点按展开探查与录制");
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(dp(23), dp(23));
        iconParams.gravity = Gravity.CENTER;
        ball.addView(ballIcon, iconParams);
        ball.setElevation(dp(8));
        LinearLayout.LayoutParams ballParams = new LinearLayout.LayoutParams(dp(58), dp(58));
        container.addView(ball, ballParams);
        makeBallDraggable(container);
        // 点面板外区域收起：只监听外部触摸不拦截，目标应用照常收到点击，
        // 录制中该点击按既有逻辑正常记录（本应用包名事件本就被忽略）。
        container.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE
                    && expanded && !promptActive) {
                collapsePanel();
            }
            return false;
        });
        return container;
    }

    private void rebuildPanel() {
        if (panel == null) {
            return;
        }
        panel.removeAllViews();
        panel.setVisibility(expanded ? View.VISIBLE : View.GONE);
        if (!expanded) {
            return;
        }
        if (replaying) {
            panelBody = new LinearLayout(context);
            panelBody.setOrientation(LinearLayout.VERTICAL);
            panel.addView(panelBody);
            buildReplayBody();
            return;
        }
        LinearLayout tabs = new LinearLayout(context);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(round(palette().fill, 12));
        tabs.setPadding(dp(3), dp(3), dp(3), dp(3));
        TextView probeTab = tabButton("探查", probeModule);
        probeTab.setOnClickListener(v -> {
            touchInteraction();
            probeModule = true;
            refresh();
        });
        TextView recordTab = tabButton("录制", !probeModule);
        recordTab.setOnClickListener(v -> {
            touchInteraction();
            probeModule = false;
            refresh();
        });
        tabs.addView(probeTab, new LinearLayout.LayoutParams(0, dp(36), 1f));
        tabs.addView(recordTab, new LinearLayout.LayoutParams(0, dp(36), 1f));
        panel.addView(tabs);

        panelBody = new LinearLayout(context);
        panelBody.setOrientation(LinearLayout.VERTICAL);
        panel.addView(withTop(panelBody, 12));
        if (probeModule) {
            buildProbeBody();
        } else {
            buildRecordBody();
        }
        maybeShowBubbleTip();
    }

    private void buildProbeBody() {
        FreezeState freeze = UiSnapshot.freezeState();
        UiSnapshot.State state = UiSnapshot.state();
        String status;
        if (freeze.isFrozen()) {
            status = "已冻结 · " + freeze.frozenPackage() + "\n"
                    + new SimpleDateFormat("HH:mm:ss", Locale.CHINA)
                    .format(new Date(freeze.frozenAt()))
                    + " · " + state.nodes.size() + " 个控件，页面变化不会刷新";
        } else if (!state.packageName.isEmpty()) {
            status = "实时探查 · " + state.packageName + "\n" + state.nodes.size()
                    + " 个控件，点冻结锁定当前页";
        } else {
            status = "还没有探查数据\n切到目标应用页面，点冻结锁定这一页";
        }
        panelBody.addView(text(status, 13, secondary(), false));
        LinearLayout actions = row();
        actions.addView(iconButton(R.drawable.ic_freeze,
                freeze.isFrozen() ? "重新冻结" : "冻结探查", accent(),
                v -> callback.onFreezeProbe()));
        actions.addView(withStart(iconButton(R.drawable.ic_clear, "清除", RED, v -> {
            callback.onClearProbe();
            refresh();
        }), 10));
        actions.addView(withStart(iconButton(R.drawable.ic_open, "查看详情", ink(),
                v -> callback.onOpenProbePage()), 10));
        panelBody.addView(withTop(actions, 12));
    }

    private void buildRecordBody() {
        if (!RecordingSession.isRecording()) {
            panelBody.addView(text("录制流程\n开始后切到目标应用正常操作，"
                    + "点击、输入、滑动、返回都会记下来", 13, secondary(), false));
            LinearLayout actions = row();
            actions.addView(iconButton(R.drawable.ic_record, "开始录制", RED, v -> {
                callback.onStartRecording();
                refresh();
            }));
            panelBody.addView(withTop(actions, 12));
            return;
        }
        long elapsed = RecordingSession.elapsedMs() / 1000;
        String status = String.format(Locale.US, "%02d:%02d · %d 步%s",
                elapsed / 60, elapsed % 60, RecordingSession.stepCount(),
                RecordingSession.isPaused() ? " · 已暂停" : " · 录制中");
        TextView statusView = text(status, 15, ink(), true);
        statusView.setTypeface(Typeface.MONOSPACE);
        panelBody.addView(statusView);
        panelBody.addView(withTop(text(RecordingSession.lastStepSummary(),
                12, secondary(), false), 4));
        LinearLayout actions = row();
        boolean paused = RecordingSession.isPaused();
        actions.addView(iconButton(paused ? R.drawable.ic_play : R.drawable.ic_pause,
                paused ? "继续" : "暂停", accent(), v -> {
                    if (RecordingSession.isPaused()) {
                        RecordingSession.resume();
                        Feedback.toast(context, "继续录制");
                    } else {
                        RecordingSession.pause();
                        Feedback.toast(context, "已暂停录制，操作不会被记录");
                    }
                    refresh();
                }));
        actions.addView(withStart(iconButton(R.drawable.ic_undo, "撤销一步", ink(), v -> {
            int before = RecordingSession.stepCount();
            RecordingSession.undoLastStep();
            Feedback.toast(context, RecordingSession.stepCount() < before
                    ? "已撤销上一步" : "没有可撤销的步骤");
            refresh();
        }), 10));
        actions.addView(withStart(iconButton(R.drawable.ic_stop, "停止", RED,
                v -> callback.onStopRecording()), 10));
        panelBody.addView(withTop(actions, 12));
    }

    private void buildReplayBody() {
        panelBody.addView(text("回放中 · 第 " + (replayIndex + 1) + "/" + replayTotal + " 步",
                15, ink(), true));
        panelBody.addView(withTop(text(replayStepName, 13, ink(), false), 4));
        panelBody.addView(withTop(text(replayStatus, 12, secondary(), false), 3));
        LinearLayout actions = row();
        actions.addView(iconButton(replayPaused ? R.drawable.ic_play : R.drawable.ic_pause,
                replayPaused ? "继续" : "暂停", accent(), v -> callback.onReplayPauseToggle()));
        actions.addView(withStart(iconButton(R.drawable.ic_stop, "停止", RED,
                v -> callback.onReplayStop()), 10));
        panelBody.addView(withTop(actions, 12));
    }

    /** 首次展开的一次性气泡提示（反馈 9）。 */
    private void maybeShowBubbleTip() {
        SharedPreferences prefs = context.getSharedPreferences("uiprobe", Context.MODE_PRIVATE);
        if (prefs.getBoolean("overlay_tip_done", false)) {
            return;
        }
        TextView tip = text("小提示：探查页点「冻结」锁定当前页；录制页点红圈开始录。"
                + "点这里关闭提示。", 12, accent(), false);
        tip.setBackground(round(palette().fill, 12));
        tip.setPadding(dp(10), dp(8), dp(10), dp(8));
        tip.setOnClickListener(v -> {
            prefs.edit().putBoolean("overlay_tip_done", true).apply();
            tip.setVisibility(View.GONE);
            Feedback.toast(context, "提示已关闭");
        });
        panelBody.addView(withTop(tip, 12));
    }

    // ---------- 状态与呼吸 ----------

    private void refresh() {
        if (!attached || root == null || promptActive) {
            return;
        }
        if (RecordingSession.isRecording() && !replaying) {
            probeModule = false;
        }
        rebuildPanel();
        refreshBall();
    }

    private void refreshBall() {
        if (ball == null) {
            return;
        }
        int color;
        int iconRes;
        boolean breathe;
        if (RecordingSession.isRecording() && !RecordingSession.isPaused()) {
            color = RED;
            iconRes = R.drawable.ic_record;
            breathe = true;
        } else if (RecordingSession.isPaused()) {
            color = GREY;
            iconRes = R.drawable.ic_pause;
            breathe = false;
        } else if (replaying) {
            color = GREEN;
            iconRes = R.drawable.ic_play;
            breathe = !replayPaused;
        } else if (UiSnapshot.freezeState().isFrozen()) {
            color = accent();
            iconRes = R.drawable.ic_freeze;
            breathe = false;
        } else {
            color = accent();
            iconRes = R.drawable.ic_probe;
            breathe = true;
        }
        ring.setBackground(haloDrawable(color));
        ballCore.setBackground(circle(color));
        ballIcon.setImageResource(iconRes);
        if (breathe) {
            startBreathing();
        } else {
            stopBreathing();
            ball.setScaleX(1f);
            ball.setScaleY(1f);
        }
    }

    private void startBreathing() {
        if (breathing != null && breathing.isRunning()) {
            return;
        }
        breathing = ValueAnimator.ofFloat(0f, 1f);
        breathing.setDuration(1100);
        breathing.setRepeatMode(ValueAnimator.REVERSE);
        breathing.setRepeatCount(ValueAnimator.INFINITE);
        breathing.setInterpolator(new AccelerateDecelerateInterpolator());
        breathing.addUpdateListener(animation -> {
            float fraction = (float) animation.getAnimatedValue();
            float scale = 1f + 0.05f * fraction;
            ball.setScaleX(scale);
            ball.setScaleY(scale);
            ring.setScaleX(0.82f + 0.18f * fraction);
            ring.setScaleY(0.82f + 0.18f * fraction);
            ring.setAlpha(0.75f - 0.55f * fraction);
        });
        breathing.start();
    }

    private void stopBreathing() {
        if (breathing != null) {
            breathing.cancel();
            breathing = null;
        }
        if (ring != null) {
            ring.setAlpha(0.35f);
            ring.setScaleX(0.9f);
            ring.setScaleY(0.9f);
        }
    }

    // ---------- 拖动与小组件 ----------

    private void makeBallDraggable(LinearLayout container) {
        ball.setOnTouchListener(new View.OnTouchListener() {
            private int startX;
            private int startY;
            private float touchX;
            private float touchY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        touchInteraction();
                        undock();
                        startX = params.x;
                        startY = params.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - touchX);
                        int dy = Math.round(event.getRawY() - touchY);
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) {
                            moved = true;
                        }
                        if (moved) {
                            params.x = startX + dx;
                            params.y = Math.max(0, startY + dy);
                            updateLayout();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (moved) {
                            snapToEdge(container);
                            touchInteraction();
                        } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                            if (expanded) {
                                collapsePanel();
                            } else {
                                expandPanel();
                            }
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void snapToEdge(LinearLayout container) {
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int viewWidth = container.getWidth() > 0 ? container.getWidth() : dp(64);
        params.x = OverlayLogic.clampX(screenWidth, viewWidth,
                params.x + viewWidth / 2 < screenWidth / 2
                        ? dp(8) : screenWidth - viewWidth - dp(8), dp(8));
        updateLayout();
    }

    private void updateLayout() {
        if (attached && root != null) {
            try {
                windowManager.updateViewLayout(root, params);
            } catch (RuntimeException ignored) {
                // 拖动中窗口被移除时忽略。
            }
        }
    }

    private TextView tabButton(String label, boolean selected) {
        TextView tab = text(label, 14, selected ? ink() : secondary(), selected);
        tab.setGravity(Gravity.CENTER);
        tab.setBackground(round(selected ? palette().card : 0x00000000, 9));
        tab.setContentDescription(label + "模块");
        return tab;
    }

    /** icon 按钮：图标 + 小字说明，长按弹提示。 */
    private LinearLayout iconButton(int iconRes, String label, int tint,
                                    View.OnClickListener listener) {
        LinearLayout button = new LinearLayout(context);
        button.setOrientation(LinearLayout.VERTICAL);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(10), dp(8), dp(10), dp(6));
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf((accent() & 0x00FFFFFF) | 0x26000000),
                round(palette().fill, palette().btnRadius + 2), null));
        button.setContentDescription(label);
        ImageView icon = new ImageView(context);
        icon.setImageResource(iconRes);
        icon.setColorFilter(tint);
        button.addView(icon, new LinearLayout.LayoutParams(dp(23), dp(23)));
        TextView caption = text(label, 11, ink(), false);
        caption.setGravity(Gravity.CENTER);
        button.addView(withTop(caption, 3));
        button.setOnClickListener(v -> {
            touchInteraction();
            listener.onClick(v);
        });
        button.setOnLongClickListener(v -> {
            Feedback.toast(context, label);
            return true;
        });
        return button;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    /** 呼吸光晕：状态色半透明圆，缩放+透明度往复。 */
    private GradientDrawable haloDrawable(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor((color & 0x00FFFFFF) | 0x40000000);
        return drawable;
    }

    private GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        drawable.setStroke(dp(2), 0xE6FFFFFF);
        return drawable;
    }

    private <T extends View> T withTop(T view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(top);
        view.setLayoutParams(params);
        return view;
    }

    private <T extends View> T withStart(T view, int start) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(dp(start));
        view.setLayoutParams(params);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
