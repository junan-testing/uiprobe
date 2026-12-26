package com.jobmate.uiprobe;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 悬浮窗（v2.4.0，《海投助手设计规范》v2.17.0）：46dp 状态色悬浮球 + 呼吸光晕，
 * 面板为玻璃卡片（圆角 24、限高屏高 60% 内部滚动）：胶囊分段「探查 / 录制」、
 * 全宽主操作按钮 + 等宽灰底次按钮；录制中计时器 + 暂停/停止 + 撤销一步；
 * 回放/失败/变量输入沿用原逻辑，所有操作有 toast 或状态反馈。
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

        void onStartReplay(String flowId);
    }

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

    private int danger() {
        return palette().red;
    }

    /** 设置变更后实时生效：不透明度 + 面板/悬浮球配色重建。 */
    void refreshAppearance() {
        if (!attached || root == null) {
            return;
        }
        AppSettings settings = AppSettings.load(context);
        if (ball != null) {
            ball.setAlpha(settings.bubbleOpacity / 100f);
        }
        if (panel != null) {
            panel.setAlpha(settings.panelOpacity / 100f);
            panel.setBackground(panelDrawable());
        }
        refresh();
    }

    private int panelBg() {
        return palette().glass;
    }

    private GradientDrawable panelDrawable() {
        GradientDrawable bg = round(panelBg(), 24);
        bg.setStroke(Math.max(1, Math.round(dp(0.5f))), palette().glassBorder);
        return bg;
    }

    private final Context context;
    private final WindowManager windowManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Callback callback;

    private LinearLayout root;
    private WindowManager.LayoutParams params;
    private WindowManager.LayoutParams panelParams;
    private boolean panelFocusable;
    private FrameLayout ball;
    private View ring;
    private View ballCore;
    private ImageView ballIcon;
    /** 已贴边半隐藏（无操作 5 秒后），点球恢复。 */
    private boolean docked;
    private long lastInteractionMs;
    private LinearLayout panel;
    private LinearLayout panelBody;
    private MaxHeightScrollView panelScroll;
    /** 录制面板计时/步数文本：ticker 原地更新，避免整面板重建丢点击。 */
    private TextView recordTimerView;
    private TextView recordCountView;
    private boolean expanded;
    private boolean attached;
    private boolean probeModule = true;
    private boolean replayModule;
    private String selectedReplayFlowId = "";
    private String statusNotice = "";
    /** 面板展开后锁定左上角，切换选项卡只重建内容，不重新贴边定位。 */
    private boolean panelPlaced;
    private ValueAnimator breathing;

    private boolean replaying;
    private String replayStatus = "";
    private String replayStepName = "";
    private int replayIndex;
    private int replayTotal;
    private boolean replayPaused;
    /** 失败/变量提示显示中：定时刷新不能冲掉提示与输入框。 */
    private boolean promptActive;

    /** 无操作 5 秒：收起面板并贴边半隐藏；不中断录制，回放期间不自动触发。 */
    private final Runnable dockRunnable = () -> {
        if (!attached || root == null) {
            return;
        }
        if (OverlayLogic.shouldDock(System.currentTimeMillis(),
                lastInteractionMs, promptActive, replaying)) {
            dock();
        } else {
            scheduleDockCheck();
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            // 录制中面板展开时只原地刷新计时/步数，不整面板重建：
            // 每 600ms removeAllViews + addView 不仅抖动，还会让正在按下的按钮丢失点击。
            if (expanded && !replaying && !promptActive && RecordingSession.isRecording()
                    && recordTimerView != null && recordCountView != null) {
                updateRecordTick();
            } else {
                refresh();
            }
            handler.postDelayed(this, 600);
        }
    };

    /** 仅更新录制面板上的计时与步数文本（不重建视图）。 */
    private void updateRecordTick() {
        long elapsed = RecordingSession.elapsedMs() / 1000;
        boolean paused = RecordingSession.isPaused();
        recordTimerView.setText(String.format(Locale.US, "%02d:%02d", elapsed / 60, elapsed % 60));
        recordCountView.setText("· " + RecordingSession.stepCount() + " 步 · "
                + (paused ? "已暂停" : "录制中"));
    }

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
        panel = buildPanelView();
        panel.setVisibility(View.GONE);
        panelParams = new WindowManager.LayoutParams(
                1,
                1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.START;
        panelParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        int width = context.getResources().getDisplayMetrics().widthPixels;
        params.x = Math.max(dp(8), width - dp(72));
        params.y = dp(160);
        try {
            // 面板窗口先挂载、球窗口后挂载，保证重叠时悬浮球始终在上层。
            windowManager.addView(panel, panelParams);
            windowManager.addView(root, params);
            attached = true;
        } catch (RuntimeException e) {
            attached = false;
            try {
                if (panel != null && panel.getParent() != null) {
                    windowManager.removeView(panel);
                }
                if (root != null && root.getParent() != null) {
                    windowManager.removeView(root);
                }
            } catch (RuntimeException ignored) {
            }
            return;
        }
        RecordingSession.setListener(this);
        handler.post(ticker);
        touchInteraction();
        refreshAppearance();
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
        if (attached && panel != null) {
            try {
                windowManager.removeView(panel);
            } catch (RuntimeException ignored) {
                // 面板窗口可能已被系统移除。
            }
        }
        attached = false;
        panelFocusable = false;
        root = null;
        panel = null;
        panelParams = null;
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
        panelPlaced = false;
        docked = true;
        refresh();
        root.post(() -> {
            if (!attached || !docked) {
                return;
            }
            int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
            // 用固定的球宽 58dp，避免收纳瞬间 root 仍是旧面板宽度导致停靠位置漂移。
            params.x = OverlayLogic.dockedX(screenWidth, dp(58), params.x, dp(23));
            updateLayout();
        });
    }

    private void undock() {
        if (!docked) {
            return;
        }
        docked = false;
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        params.x = OverlayLogic.clampX(screenWidth, dp(58), params.x, dp(8));
        updateLayout();
    }

    private void expandPanel() {
        expanded = true;
        panelPlaced = false;
        touchInteraction();
        refresh();
    }

    private void collapsePanel() {
        expanded = false;
        panelPlaced = false;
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
            touchInteraction();
            refresh();
        });
    }

    void clearReplayState() {
        replaying = false;
        replayStatus = "";
        handler.post(() -> {
            touchInteraction();
            refresh();
        });
    }

    /**
     * 回放结束：面板自动收起只保留悬浮球。
     * 面板内不展示“回放完成/结束”之类的提示，结果由外部日志与系统提示承担。
     */
    void finishReplay() {
        replaying = false;
        replayPaused = false;
        promptActive = false;
        replayStatus = "";
        replayStepName = "";
        statusNotice = "";
        expanded = false;
        panelPlaced = false;
        handler.post(() -> {
            if (!attached) {
                return;
            }
            if (docked) {
                undock();
            }
            touchInteraction();
            refresh();
        });
    }

    /** 录制/回放结束后在面板顶部显示结果；不自动弹出面板，重新展开或结束回放时可见。 */
    void showNotice(String message) {
        statusNotice = message == null ? "" : message.trim();
        handler.post(this::refresh);
    }

    void clearNotice() {
        if (statusNotice.isEmpty()) {
            return;
        }
        statusNotice = "";
        handler.post(this::refresh);
    }

    /** 回放失败提示：面板内重试/跳过/停止，不静默乱点。 */
    void showFailurePrompt(String stepName, String reason, ReplayEngine.Decision decision) {
        handler.post(() -> {
            expanded = true;
            promptActive = true;
            touchInteraction();
            rebuildPanel();
            panelBody.removeAllViews();
            panelBody.addView(statusHead("这一步没成功", danger(), false));
            TextView detail = text(stepName + "\n" + reason, 13, secondary(), false);
            detail.setLineSpacing(0, 1.25f);
            panelBody.addView(withTop(detail, 4));
            Button retry = actionButton("重试", 0, 16);
            retry.setOnClickListener(v -> {
                Feedback.toast(context, "重试这一步");
                promptActive = false;
                decision.retry();
                refresh();
            });
            panelBody.addView(withTop(retry, 12));
            LinearLayout row = row();
            Button skip = actionButton("跳过", 0, 14);
            styleGray(skip, ink());
            skip.setOnClickListener(v -> {
                Feedback.toast(context, "已跳过这一步");
                promptActive = false;
                decision.skip();
                refresh();
            });
            Button stop = actionButton("停止", 0, 14);
            styleDanger(stop);
            stop.setOnClickListener(v -> {
                Feedback.toast(context, "回放已停止");
                promptActive = false;
                decision.stop();
            });
            row.addView(skip, new LinearLayout.LayoutParams(0, dp(44), 1f));
            LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
            stopParams.setMarginStart(dp(8));
            row.addView(stop, stopParams);
            panelBody.addView(withTop(row, 8));
            syncPanelWindow();
            refreshBall();
        });
    }

    /** 变量/密码输入：掩码输入，值只进内存不落盘。 */
    void showVariablePrompt(String name, boolean password,
                            ReplayEngine.ValueCallback callback) {
        handler.post(() -> {
            expanded = true;
            promptActive = true;
            touchInteraction();
            rebuildPanel();
            panelBody.removeAllViews();
            panelBody.addView(text(password ? "输入密码" : "输入变量 ${" + name + "}",
                    17, ink(), true));
            panelBody.addView(withTop(text(
                    password ? "密码只用于本次回放，不会保存" : "只用于本次回放",
                    13, secondary(), false), 4));
            EditText input = new EditText(context);
            input.setSingleLine(true);
            input.setTextSize(16);
            input.setTextColor(ink());
            input.setHintTextColor(palette().placeholder);
            input.setHint(password ? "输入密码" : "输入变量值");
            GradientDrawable inputBg = round(palette().inputBg, 12);
            inputBg.setStroke(Math.max(1, dp(1)), palette().separator);
            input.setBackground(inputBg);
            input.setPadding(dp(14), dp(12), dp(14), dp(12));
            input.setContentDescription(password ? "密码输入框" : "变量 " + name + " 输入框");
            if (password) {
                input.setInputType(InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            }
            panelBody.addView(withTop(input, 10),
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
            LinearLayout actions = row();
            Button cancel = actionButton("取消", 0, 14);
            styleGray(cancel, ink());
            cancel.setOnClickListener(v -> {
                setFocusable(false);
                Feedback.toast(context, "已取消输入");
                promptActive = false;
                callback.onCancel();
                refresh();
            });
            Button confirm = actionButton("确定", 0, 14);
            stylePrimary(confirm);
            confirm.setOnClickListener(v -> {
                setFocusable(false);
                Feedback.toast(context, password ? "密码已输入，继续回放" : "变量已输入，继续回放");
                promptActive = false;
                callback.onValue(input.getText().toString());
                refresh();
            });
            actions.addView(cancel, new LinearLayout.LayoutParams(0, dp(44), 1f));
            LinearLayout.LayoutParams okParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
            okParams.setMarginStart(dp(8));
            actions.addView(confirm, okParams);
            panelBody.addView(withTop(actions, 12));
            syncPanelWindow();
            setFocusable(true);
            input.requestFocus();
            refreshBall();
        });
    }

    private void setFocusable(boolean focusable) {
        panelFocusable = focusable;
        if (panelParams == null || !attached || panel == null) {
            return;
        }
        if (focusable) {
            panelParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            panelParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
        } else {
            panelParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            panelParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
        }
        updatePanelWindow();
    }

    // ---------- 视图构建 ----------

    private LinearLayout buildPanelView() {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(dp(14), dp(8), dp(14), dp(14));
        view.setBackground(panelDrawable());
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                touchInteraction();
            } else if (action == MotionEvent.ACTION_OUTSIDE
                    && expanded && !promptActive) {
                float rawX = event.getRawX();
                float rawY = event.getRawY();
                float ballX = params == null ? -1 : params.x;
                float ballY = params == null ? -1 : params.y;
                boolean onBall = params != null
                        && rawX >= ballX && rawX <= ballX + dp(58)
                        && rawY >= ballY && rawY <= ballY + dp(58);
                if (!onBall) {
                    collapsePanel();
                }
            }
            return false;
        });
        view.setElevation(dp(16));
        return view;
    }

    private LinearLayout buildView() {
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setGravity(Gravity.END);

        // 46dp 状态色小球 + 呼吸光晕，图标随状态切换
        ball = new FrameLayout(context);
        ring = new View(context);
        ring.setBackground(haloDrawable(accent()));
        ball.addView(ring, new FrameLayout.LayoutParams(dp(58), dp(58)));
        ballCore = new View(context);
        ballCore.setBackground(circle(0xFF000000));
        FrameLayout.LayoutParams coreParams = new FrameLayout.LayoutParams(dp(46), dp(46));
        coreParams.gravity = Gravity.CENTER;
        ball.addView(ballCore, coreParams);
        ballIcon = new ImageView(context);
        ballIcon.setImageResource(R.drawable.ic_brand_ball);
        ballIcon.setContentDescription("UI探针悬浮窗，点按展开探查与录制");
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(dp(40), dp(40));
        iconParams.gravity = Gravity.CENTER;
        ball.addView(ballIcon, iconParams);
        ball.setElevation(dp(12));
        LinearLayout.LayoutParams ballParams = new LinearLayout.LayoutParams(dp(58), dp(58));
        container.addView(ball, ballParams);
        makeBallDraggable(container);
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
        recordTimerView = null;
        recordCountView = null;
        panel.setVisibility(expanded ? View.VISIBLE : View.GONE);
        if (!expanded) {
            syncPanelWindow();
            return;
        }
        View grabber = new View(context);
        grabber.setBackground(round(palette().tertiary, 999));
        LinearLayout.LayoutParams grabberParams = new LinearLayout.LayoutParams(dp(36), dp(4));
        grabberParams.gravity = Gravity.CENTER_HORIZONTAL;
        grabberParams.topMargin = dp(2);
        grabberParams.bottomMargin = dp(9);
        panel.addView(grabber, grabberParams);

        LinearLayout tabs = null;
        if (!replaying) {
            tabs = new LinearLayout(context);
            tabs.setOrientation(LinearLayout.HORIZONTAL);
            tabs.setBackground(round(palette().fill, 12));
            tabs.setPadding(dp(3), dp(3), dp(3), dp(3));
            Button probeTab = segmentButton("探查", probeModule && !replayModule);
            probeTab.setOnClickListener(v -> {
                touchInteraction();
                probeModule = true;
                replayModule = false;
                refresh();
            });
            Button recordTab = segmentButton("录制", !probeModule && !replayModule);
            recordTab.setOnClickListener(v -> {
                touchInteraction();
                probeModule = false;
                replayModule = false;
                refresh();
            });
            Button replayTab = segmentButton("回放", replayModule);
            replayTab.setOnClickListener(v -> {
                touchInteraction();
                replayModule = true;
                refresh();
            });
            tabs.addView(probeTab, new LinearLayout.LayoutParams(0, dp(38), 1f));
            LinearLayout.LayoutParams recordParams = new LinearLayout.LayoutParams(0, dp(38), 1f);
            recordParams.setMarginStart(dp(2));
            tabs.addView(recordTab, recordParams);
            LinearLayout.LayoutParams replayParams = new LinearLayout.LayoutParams(0, dp(38), 1f);
            replayParams.setMarginStart(dp(2));
            tabs.addView(replayTab, replayParams);
            panel.addView(tabs);
        }

        if (!statusNotice.isEmpty()) {
            TextView notice = text(statusNotice, 12, palette().accentText, true);
            notice.setLineSpacing(0, 1.15f);
            notice.setPadding(dp(10), dp(8), dp(10), dp(8));
            notice.setBackground(round(palette().tonal, 10));
            LinearLayout.LayoutParams noticeParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            noticeParams.topMargin = dp(10);
            panel.addView(notice, noticeParams);
        }

        panelBody = new LinearLayout(context);
        panelBody.setOrientation(LinearLayout.VERTICAL);
        panelScroll = new MaxHeightScrollView(context);
        int maxHeight = Math.max(dp(140),
                Math.round(context.getResources().getDisplayMetrics().heightPixels * 0.60f)
                        - dp(84));
        panelScroll.setMaxHeight(maxHeight);
        panelScroll.setVerticalScrollBarEnabled(false);
        panelScroll.addView(panelBody, new MaxHeightScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        scrollParams.topMargin = dp(12);
        panel.addView(panelScroll, scrollParams);

        if (replaying) {
            buildReplayBody();
        } else if (replayModule) {
            buildReplayListBody();
        } else if (probeModule) {
            buildProbeBody();
            maybeShowBubbleTip();
        } else {
            buildRecordBody();
            maybeShowBubbleTip();
        }
        syncPanelWindow();
    }

    /**
     * 面板使用独立悬浮窗口，位置只相对悬浮球计算；壳窗口只负责球。
     * 这样打开/关闭面板不会改变球窗口的 x/y，也不会把球推到屏幕另一侧。
     */
    private void syncPanelWindow() {
        if (!attached || panel == null || panelParams == null || params == null) {
            return;
        }
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        if (!expanded) {
            panelPlaced = false;
            panel.setVisibility(View.GONE);
            panelParams.width = 1;
            panelParams.height = 1;
            panelParams.x = 0;
            panelParams.y = 0;
            panelParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            panelParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
            updatePanelWindow();
            return;
        }

        panel.setVisibility(View.VISIBLE);
        int panelWidth = Math.max(dp(200), Math.min(dp(300), screenWidth - dp(16)));
        panelParams.width = panelWidth;
        panelParams.height = WindowManager.LayoutParams.WRAP_CONTENT;
        panelParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if (panelFocusable) {
            panelParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            panelParams.softInputMode =
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
        } else {
            panelParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            panelParams.softInputMode =
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
        }

        panel.measure(View.MeasureSpec.makeMeasureSpec(
                        panelWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int panelHeight = panel.getMeasuredHeight();
        int margin = dp(8);
        int gap = dp(10);
        int ballSize = dp(58);
        int ballX = params.x;
        int ballY = params.y;
        if (!panelPlaced) {
            int x = ballX + ballSize / 2 < screenWidth / 2
                    ? ballX : ballX + ballSize - panelWidth;
            x = Math.max(margin, Math.min(x, Math.max(margin,
                    screenWidth - panelWidth - margin)));

            int above = ballY - gap - panelHeight;
            int below = ballY + ballSize + gap;
            int y = above;
            if (y < margin) {
                y = below;
            }
            int maxY = Math.max(margin, screenHeight - panelHeight - margin);
            y = Math.max(margin, Math.min(y, maxY));
            panelParams.x = x;
            panelParams.y = y;
            panelPlaced = true;
        }
        updatePanelWindow();
    }

    private void updatePanelWindow() {
        if (!attached || panel == null || panelParams == null) {
            return;
        }
        try {
            windowManager.updateViewLayout(panel, panelParams);
        } catch (RuntimeException ignored) {
            // 面板窗口在刷新瞬间可能被系统移除。
        }
    }

    private void buildProbeBody() {
        FreezeState freeze = UiSnapshot.freezeState();
        UiSnapshot.State state = UiSnapshot.state();
        if (freeze.isFrozen()) {
            panelBody.addView(statusHead("已冻结探查", palette().accent, true));
            String desc = freeze.frozenPackage() + " · "
                    + new SimpleDateFormat("HH:mm:ss", Locale.CHINA)
                    .format(new Date(freeze.frozenAt()))
                    + " · " + state.nodes.size() + " 个控件，页面变化不会刷新";
            TextView detail = text(desc, 13, secondary(), false);
            detail.setLineSpacing(0, 1.25f);
            panelBody.addView(withTop(detail, 4));
        } else if (!state.packageName.isEmpty()) {
            panelBody.addView(statusHead("实时探查 · " + state.packageName,
                    palette().green, true));
            panelBody.addView(withTop(text(state.nodes.size()
                    + " 个控件 · 点冻结锁定当前页", 13, secondary(), false), 4));
        } else {
            panelBody.addView(statusHead("还没有探查数据", palette().amber, true));
            panelBody.addView(withTop(text(
                    "切到目标应用页面，点冻结锁定这一页", 13, secondary(), false), 4));
        }
        Button freezeButton = actionButton(freeze.isFrozen() ? "重新冻结" : "冻结探查",
                R.drawable.ic_freeze, 16);
        stylePrimary(freezeButton);
        freezeButton.setOnClickListener(v -> callback.onFreezeProbe());
        panelBody.addView(withTop(freezeButton, 12));
        LinearLayout row = row();
        Button clear = actionButton("清除", R.drawable.ic_clear, 14);
        styleDanger(clear);
        clear.setOnClickListener(v -> {
            callback.onClearProbe();
            refresh();
        });
        Button open = actionButton("查看详情", R.drawable.ic_open, 14);
        styleGray(open, ink());
        open.setOnClickListener(v -> {
            callback.onOpenProbePage();
            collapsePanel();
        });
        row.addView(clear, new LinearLayout.LayoutParams(0, dp(44), 1f));
        LinearLayout.LayoutParams openParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
        openParams.setMarginStart(dp(8));
        row.addView(open, openParams);
        panelBody.addView(withTop(row, 8));
    }

    private void buildRecordBody() {
        if (!RecordingSession.isRecording()) {
            TextView hint = text("开始录制后切到目标应用正常操作，点击、输入、滑动、返回都会记下来。",
                    13, secondary(), false);
            hint.setLineSpacing(0, 1.25f);
            hint.setPadding(dp(12), dp(10), dp(12), dp(10));
            hint.setBackground(round(palette().fill, 12));
            panelBody.addView(hint);
            Button start = actionButton("开始录制", R.drawable.ic_record, 16);
            stylePrimary(start);
            start.setOnClickListener(v -> {
                callback.onStartRecording();
                // 录制真正开始后立即收起并贴边，避免面板遮住目标应用。
                if (RecordingSession.isRecording()) {
                    dock();
                } else {
                    refresh();
                }
            });
            panelBody.addView(withTop(start, 12));
            return;
        }
        long elapsed = RecordingSession.elapsedMs() / 1000;
        boolean paused = RecordingSession.isPaused();
        LinearLayout timerRow = row();
        View dot = new View(context);
        dot.setBackground(circle(paused ? palette().secondary : danger()));
        if (paused) {
            dot.setAlpha(0.3f);
        }
        timerRow.addView(dot, new LinearLayout.LayoutParams(dp(9), dp(9)));
        recordTimerView = text(String.format(Locale.US, "%02d:%02d",
                elapsed / 60, elapsed % 60), 30, ink(), true);
        TextView timer = recordTimerView;
        timer.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams timerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        timerParams.setMarginStart(dp(8));
        timerRow.addView(timer, timerParams);
        recordCountView = text("· " + RecordingSession.stepCount() + " 步 · "
                + (paused ? "已暂停" : "录制中"), 13, secondary(), false);
        TextView count = recordCountView;
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        countParams.setMarginStart(dp(8));
        timerRow.addView(count, countParams);
        panelBody.addView(timerRow);
        String last = RecordingSession.lastStepSummary();
        if (last != null && !last.isEmpty()) {
            panelBody.addView(withTop(text("上一步：" + last, 13, secondary(), false), 3));
        }
        LinearLayout row = row();
        Button pause = actionButton(paused ? "继续" : "暂停",
                paused ? R.drawable.ic_play : R.drawable.ic_pause, 14);
        styleSoft(pause, palette().accentText);
        pause.setOnClickListener(v -> {
            if (RecordingSession.isPaused()) {
                RecordingSession.resume();
                Feedback.toast(context, "继续录制");
            } else {
                RecordingSession.pause();
                Feedback.toast(context, "已暂停录制，操作不会被记录");
            }
            refresh();
        });
        Button stop = actionButton("停止", R.drawable.ic_stop, 14);
        styleDanger(stop);
        stop.setOnClickListener(v -> {
            callback.onStopRecording();
            if (!RecordingSession.isRecording()) {
                dock();
            }
        });
        row.addView(pause, new LinearLayout.LayoutParams(0, dp(44), 1f));
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
        stopParams.setMarginStart(dp(8));
        row.addView(stop, stopParams);
        panelBody.addView(withTop(row, 12));
        Button undo = actionButton("撤销一步", R.drawable.ic_undo, 14);
        styleGray(undo, ink());
        undo.setOnClickListener(v -> {
            int before = RecordingSession.stepCount();
            RecordingSession.undoLastStep();
            Feedback.toast(context, RecordingSession.stepCount() < before
                    ? "已撤销上一步" : "没有可撤销的步骤");
            refresh();
        });
        panelBody.addView(withTop(undo, 8));
    }

    private void buildReplayBody() {
        panelBody.addView(statusHead("回放中 · 第 " + (replayIndex + 1) + "/" + replayTotal
                + " 步", palette().accent, true));
        panelBody.addView(withTop(text(replayStepName, 15, ink(), true), 4));
        panelBody.addView(withTop(text(replayStatus, 13, secondary(), false), 3));
        LinearLayout row = row();
        Button pause = actionButton(replayPaused ? "继续" : "暂停",
                replayPaused ? R.drawable.ic_play : R.drawable.ic_pause, 14);
        styleSoft(pause, palette().accentText);
        pause.setOnClickListener(v -> callback.onReplayPauseToggle());
        Button stop = actionButton("停止", R.drawable.ic_stop, 14);
        styleDanger(stop);
        stop.setOnClickListener(v -> callback.onReplayStop());
        row.addView(pause, new LinearLayout.LayoutParams(0, dp(44), 1f));
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
        stopParams.setMarginStart(dp(8));
        row.addView(stop, stopParams);
        panelBody.addView(withTop(row, 12));
    }

    private void buildReplayListBody() {
        List<Flow> flows = FlowStore.loadFlows(context);
        flows.sort((left, right) -> NameLogic.compareNames(left.name, right.name));
        if (flows.size() > 2) {
            panelScroll.setMaxHeight(dp(220));
            panelScroll.setVerticalScrollBarEnabled(true);
            panelScroll.setScrollbarFadingEnabled(false);
            panelScroll.requestLayout();
        }
        boolean selectedExists = false;
        for (Flow flow : flows) {
            if (flow.id.equals(selectedReplayFlowId)) {
                selectedExists = true;
                break;
            }
        }
        if (!selectedExists) {
            selectedReplayFlowId = "";
        }
        panelBody.addView(text("点击选择流程，再点「开始回放」", 13, secondary(), false));
        if (flows.isEmpty()) {
            TextView empty = text("还没有流程。先到流程页录制一条，再回来回放。",
                    13, secondary(), false);
            empty.setLineSpacing(0, 1.2f);
            empty.setPadding(dp(12), dp(10), dp(12), dp(10));
            empty.setBackground(round(palette().fill, 12));
            panelBody.addView(withTop(empty, 8));
            return;
        }
        for (Flow flow : flows) {
            boolean selected = flow.id.equals(selectedReplayFlowId);
            int enabledCount = 0;
            for (FlowStep step : flow.steps) {
                if (step.enabled) {
                    enabledCount++;
                }
            }
            LinearLayout item = new LinearLayout(context);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(12), dp(9), dp(12), dp(9));
            item.setBackground(pressable(selected ? palette().tonal : palette().fill, 12, 0xA6));
            item.setClickable(true);
            item.setContentDescription("回放流程「" + flow.name + "」"
                    + (selected ? "，已选中" : ""));
            item.addView(text(flow.name, 15, ink(), true));
            String meta = enabledCount + " 步"
                    + (flow.targetPackage.isEmpty() ? " · 未指定应用" : " · " + flow.targetPackage);
            if (selected) {
                meta += " · 已选择";
            }
            item.addView(withTop(text(meta, 12, secondary(), false), 2));
            item.setOnClickListener(v -> {
                touchInteraction();
                selectedReplayFlowId = flow.id;
                statusNotice = "";
                refresh();
            });
            panelBody.addView(withTop(item, 8));
        }
        boolean selected = !selectedReplayFlowId.isEmpty();
        Button start = actionButton(selected ? "开始回放" : "请先选择流程",
                R.drawable.ic_play, 16);
        if (selected) {
            stylePrimary(start);
        } else {
            styleGray(start, secondary());
        }
        start.setOnClickListener(v -> {
            touchInteraction();
            if (selectedReplayFlowId.isEmpty()) {
                Feedback.toast(context, "请先选择一个流程");
                return;
            }
            statusNotice = "";
            callback.onStartReplay(selectedReplayFlowId);
        });
        panelBody.addView(withTop(start, 12));
    }

    /** 首次展开的一次性气泡提示（反馈 9）。 */
    private void maybeShowBubbleTip() {
        SharedPreferences prefs = context.getSharedPreferences("uiprobe", Context.MODE_PRIVATE);
        if (prefs.getBoolean("overlay_tip_done", false)) {
            return;
        }
        TextView tip = text("小提示：探查页点「冻结」锁定当前页；录制页点红圈开始录。"
                + "点这里关闭提示。", 12, palette().accentText, false);
        tip.setLineSpacing(0, 1.2f);
        tip.setBackground(round(palette().tonal, 12));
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
            replayModule = false;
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
        boolean brand = false;
        if (RecordingSession.isRecording() && !RecordingSession.isPaused()) {
            color = danger();
            iconRes = R.drawable.ic_record;
            breathe = true;
        } else if (RecordingSession.isPaused()) {
            color = palette().secondary;
            iconRes = R.drawable.ic_pause;
            breathe = false;
        } else if (replaying) {
            color = palette().green;
            iconRes = R.drawable.ic_play;
            breathe = !replayPaused;
        } else if (UiSnapshot.freezeState().isFrozen()) {
            color = accent();
            iconRes = R.drawable.ic_freeze;
            breathe = false;
        } else {
            color = accent();
            iconRes = R.drawable.ic_brand_ball;
            breathe = true;
            brand = true;
        }
        ring.setBackground(haloDrawable(color));
        ballCore.setBackground(circle(brand ? 0xFF000000 : color));
        ballIcon.setImageResource(iconRes);
        if (brand) {
            ballIcon.clearColorFilter();
            setBallIconSize(40);
        } else {
            ballIcon.setColorFilter(0xFFFFFFFF);
            setBallIconSize(23);
        }
        if (breathe) {
            startBreathing();
        } else {
            stopBreathing();
            ball.setScaleX(1f);
            ball.setScaleY(1f);
        }
    }

    private void setBallIconSize(int sizeDp) {
        ViewGroup.LayoutParams params = ballIcon.getLayoutParams();
        int size = dp(sizeDp);
        if (params.width == size && params.height == size) {
            return;
        }
        params.width = size;
        params.height = size;
        ballIcon.setLayoutParams(params);
    }

    private void startBreathing() {
        if (breathing != null && breathing.isRunning()) {
            return;
        }
        breathing = ValueAnimator.ofFloat(0f, 1f);
        breathing.setDuration(2200);
        breathing.setRepeatMode(ValueAnimator.REVERSE);
        breathing.setRepeatCount(ValueAnimator.INFINITE);
        breathing.setInterpolator(new AccelerateDecelerateInterpolator());
        breathing.addUpdateListener(animation -> {
            float fraction = (float) animation.getAnimatedValue();
            float scale = 1f + 0.045f * fraction;
            ball.setScaleX(scale);
            ball.setScaleY(scale);
            ring.setScaleX(0.86f + 0.26f * fraction);
            ring.setScaleY(0.86f + 0.26f * fraction);
            ring.setAlpha(0.68f - 0.43f * fraction);
        });
        breathing.start();
    }

    private void stopBreathing() {
        if (breathing != null) {
            breathing.cancel();
            breathing = null;
        }
        if (ring != null) {
            ring.setAlpha(0.42f);
            ring.setScaleX(0.92f);
            ring.setScaleY(0.92f);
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
                        startX = params.x;
                        startY = params.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - touchX);
                        int dy = Math.round(event.getRawY() - touchY);
                        if (!moved && (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6))) {
                            // 真正开始拖动才取消贴边：按下即移动窗口会让后续事件坐标偏移，
                            // 把点击误判成拖动，贴边半隐藏时点不开面板。
                            moved = true;
                            undock();
                            startX = params.x;
                            startY = params.y;
                            touchX = event.getRawX();
                            touchY = event.getRawY();
                            dx = 0;
                            dy = 0;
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
        int viewWidth = dp(58);
        int margin = dp(8);
        int threshold = dp(16);
        if (params.x <= threshold
                || params.x + viewWidth >= screenWidth - threshold) {
            dock();
            return;
        }
        docked = false;
        params.x = OverlayLogic.clampX(screenWidth, viewWidth, params.x, margin);
        updateLayout();
        if (expanded) {
            panelPlaced = false;
            syncPanelWindow();
        }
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

    /** 分段按钮：44 外层内 38 高、13sp，选中项卡片底 + 主文字 SemiBold。 */
    private Button segmentButton(String label, boolean selected) {
        Button button = baseButton(13);
        button.setText(label);
        button.setTextColor(selected ? palette().text : secondary());
        button.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        button.setBackground(pressable(selected ? palette().segmentOn : 0x00000000, 10,
                selected ? 0xCC : 0x00));
        button.setContentDescription(label + "模块" + (selected ? "，已选中" : ""));
        return button;
    }

    private Button actionButton(String label, int iconRes, int textSize) {
        Button button = baseButton(textSize);
        button.setText(label);
        if (iconRes != 0) {
            android.graphics.drawable.Drawable icon;
            try {
                icon = context.getResources().getDrawable(iconRes, context.getTheme()).mutate();
            } catch (RuntimeException e) {
                Log.w("UiProbe", "图标资源加载失败，已降级为纯文字按钮：" + iconRes, e);
                return button;
            }
            int size = dp(18);
            icon.setBounds(0, 0, size, size);
            button.setCompoundDrawables(icon, null, null, null);
            button.setCompoundDrawablePadding(dp(6));
        }
        return button;
    }

    private Button baseButton(int textSize) {
        Button button = new Button(context);
        button.setAllCaps(false);
        button.setTextSize(textSize);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setMinHeight(dp(44));
        button.setMinimumHeight(dp(44));
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setStateListAnimator(null);
        button.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                touchInteraction();
            }
            return false;
        });
        return button;
    }

    private void stylePrimary(Button button) {
        button.setTextColor(0xFFFFFFFF);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setBackground(pressable(accent(), 14, 0xB3));
        tintIcon(button);
    }

    private void styleGray(Button button, int inkColor) {
        button.setTextColor(inkColor);
        button.setTypeface(palette().text == inkColor ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        button.setBackground(pressable(palette().fill, 14, 0xA6));
        tintIcon(button);
    }

    /** 次按钮：强调色 13% 浅底 + 强调文字（IosButton Secondary）。 */
    private void styleSoft(Button button, int inkColor) {
        button.setTextColor(inkColor);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setBackground(pressable(palette().tonal, 14, 0xA6));
        tintIcon(button);
    }

    /** 危险按钮：红 13% 浅底 + 红字（IosButton Danger），必须配确认或明确反馈。 */
    private void styleDanger(Button button) {
        button.setTextColor(danger());
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setBackground(pressable((danger() & 0x00FFFFFF) | 0x21000000, 14, 0xA6));
        tintIcon(button);
    }

    /** 图标跟随文字色。 */
    private void tintIcon(Button button) {
        android.graphics.drawable.Drawable[] drawables = button.getCompoundDrawables();
        if (drawables[0] != null) {
            drawables[0].mutate().setTint(button.getCurrentTextColor());
            drawables[0].setBounds(0, 0, dp(18), dp(18));
            button.setCompoundDrawables(drawables[0], null, null, null);
        }
    }

    /** 状态头：小圆点 + 15sp SemiBold 标题。 */
    private LinearLayout statusHead(String title, int dotColor, boolean showDot) {
        LinearLayout head = row();
        if (showDot) {
            View dot = new View(context);
            dot.setBackground(circle(dotColor));
            head.addView(dot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        }
        TextView titleView = text(title, 15, ink(), true);
        titleView.setMaxLines(3);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        if (showDot) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            params.setMarginStart(dp(6));
            head.addView(titleView, params);
        } else {
            head.addView(titleView);
        }
        return head;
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

    private android.graphics.drawable.StateListDrawable pressable(int color, int radius,
                                                                   int pressedAlpha) {
        GradientDrawable normal = round(color, radius);
        GradientDrawable pressed = round(fade(color, pressedAlpha), radius);
        android.graphics.drawable.StateListDrawable states =
                new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed,
                android.R.attr.state_enabled}, pressed);
        states.addState(new int[]{android.R.attr.state_enabled}, normal);
        states.addState(new int[]{}, round(fade(color, 0x66), radius));
        return states;
    }

    private int fade(int color, int opaqueAlpha) {
        int baseAlpha = (color >>> 24) & 0xFF;
        if (baseAlpha == 0) {
            return color;
        }
        if (baseAlpha == 0xFF) {
            return (color & 0x00FFFFFF) | ((opaqueAlpha & 0xFF) << 24);
        }
        return (color & 0x00FFFFFF) | (Math.max(1, Math.round(baseAlpha * 0.65f)) << 24);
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

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private float dp(float value) {
        return value * context.getResources().getDisplayMetrics().density;
    }
}
