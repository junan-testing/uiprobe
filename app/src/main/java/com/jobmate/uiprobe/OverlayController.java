package com.jobmate.uiprobe;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * 录制悬浮窗：收起为贴边胶囊（录制点+时长+步数），展开为控制面板
 * （暂停/继续、撤销上一步、停止）。可拖动，松手吸附左右边缘，
 * 尽量不挡目标 App 主要区域。v2.0.0 修订 v1.2.0「不画悬浮窗」约束。
 */
final class OverlayController implements RecordingSession.Listener {
    interface Callback {
        void onStopRecording();
    }

    private final Context context;
    private final WindowManager windowManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Callback callback;

    private View root;
    private WindowManager.LayoutParams params;
    private TextView summaryView;
    private TextView metaView;
    private Button pauseButton;
    private boolean expanded;
    private boolean attached;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 500);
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
        if (attached || !canDrawOverlays(context)) {
            return;
        }
        root = buildView();
        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        int width = context.getResources().getDisplayMetrics().widthPixels;
        params.x = Math.max(0, width - dp(180));
        params.y = dp(120);
        try {
            windowManager.addView(root, params);
            attached = true;
        } catch (RuntimeException e) {
            attached = false;
            return;
        }
        RecordingSession.setListener(this);
        handler.post(ticker);
        refresh();
    }

    void hide() {
        handler.removeCallbacks(ticker);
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

    @Override
    public void onRecordingChanged() {
        handler.post(this::refresh);
    }

    private View buildView() {
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(14), dp(10), dp(14), dp(10));
        container.setBackground(round(0xF2FFFFFF, 20));
        container.setElevation(dp(6));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        View dot = new View(context);
        dot.setBackground(circle(0xFFD70015));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotParams.setMarginEnd(dp(8));
        header.addView(dot, dotParams);

        metaView = text("00:00 · 0 步", 14, 0xFF111827, true);
        metaView.setTypeface(Typeface.MONOSPACE);
        header.addView(metaView);

        TextView toggle = text("展开", 13, 0xFF0062CE, false);
        toggle.setPadding(dp(12), dp(6), dp(2), dp(6));
        toggle.setOnClickListener(v -> {
            expanded = !expanded;
            toggle.setText(expanded ? "收起" : "展开");
            refresh();
        });
        header.addView(toggle);
        container.addView(header);
        makeDraggable(container, header);

        summaryView = text("等待操作…", 13, 0xFF5F6B7A, false);
        summaryView.setMaxLines(1);
        LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(
                dp(240), LinearLayout.LayoutParams.WRAP_CONTENT);
        summaryParams.topMargin = dp(6);
        container.addView(summaryView, summaryParams);

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actionsParams.topMargin = dp(8);

        pauseButton = pillButton("暂停", false);
        pauseButton.setOnClickListener(v -> {
            if (RecordingSession.isPaused()) {
                RecordingSession.resume();
            } else {
                RecordingSession.pause();
            }
            refresh();
        });
        actions.addView(pauseButton);

        Button undoButton = pillButton("撤销", false);
        undoButton.setOnClickListener(v -> RecordingSession.undoLastStep());
        LinearLayout.LayoutParams undoParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        undoParams.setMarginStart(dp(8));
        actions.addView(undoButton, undoParams);

        Button stopButton = pillButton("停止", true);
        stopButton.setMinHeight(dp(56));
        stopButton.setMinimumHeight(dp(56));
        stopButton.setOnClickListener(v -> callback.onStopRecording());
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stopParams.setMarginStart(dp(8));
        actions.addView(stopButton, stopParams);
        container.addView(actions, actionsParams);
        container.setTag(new View[]{summaryView, actions});
        return container;
    }

    private void refresh() {
        if (!attached || root == null) {
            return;
        }
        long elapsed = RecordingSession.elapsedMs() / 1000;
        metaView.setText(String.format(Locale.US, "%02d:%02d · %d 步%s",
                elapsed / 60, elapsed % 60, RecordingSession.stepCount(),
                RecordingSession.isPaused() ? " · 已暂停" : ""));
        summaryView.setText(RecordingSession.lastStepSummary());
        pauseButton.setText(RecordingSession.isPaused() ? "继续" : "暂停");
        View[] parts = (View[]) root.getTag();
        int visibility = expanded ? View.VISIBLE : View.GONE;
        parts[0].setVisibility(visibility);
        parts[1].setVisibility(visibility);
    }

    /** 拖动标题栏移动悬浮窗，松手吸附到最近的左右边缘。 */
    private void makeDraggable(View container, View handle) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private int startX;
            private int startY;
            private float touchX;
            private float touchY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = params.x;
                        startY = params.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - touchX);
                        int dy = Math.round(event.getRawY() - touchY);
                        if (Math.abs(dx) > dp(4) || Math.abs(dy) > dp(4)) {
                            moved = true;
                        }
                        params.x = startX + dx;
                        params.y = Math.max(0, startY + dy);
                        updateLayout();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (moved) {
                            snapToEdge(container);
                        }
                        return moved;
                    default:
                        return false;
                }
            }
        });
    }

    private void snapToEdge(View container) {
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int viewWidth = container.getWidth() > 0 ? container.getWidth() : dp(180);
        params.x = params.x + viewWidth / 2 < screenWidth / 2
                ? dp(8) : Math.max(dp(8), screenWidth - viewWidth - dp(8));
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

    private Button pillButton(String label, boolean danger) {
        Button button = new Button(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setMinWidth(dp(72));
        button.setMinimumWidth(dp(72));
        button.setPadding(dp(14), 0, dp(14), 0);
        button.setStateListAnimator(null);
        int background = danger ? 0xFFD70015 : 0xFFEEF3FA;
        int ink = danger ? Color.WHITE : 0xFF0062CE;
        button.setTextColor(ink);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x22000000), round(background, 22), null));
        return button;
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

    private GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
