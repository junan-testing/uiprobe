package com.jobmate.uiprobe;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 全局反馈规范（易用性审计第 6 节）：每个操作都有明确提示。
 * 统一入口避免各处漏提示；保证在主线程弹 toast。
 */
final class Feedback {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WindowManager windowManager;
    private static View promptView;
    private static Runnable dismissPrompt;

    private Feedback() {
    }

    static void toast(Context context, String message) {
        show(context, message, Toast.LENGTH_SHORT);
    }

    static void toastLong(Context context, String message) {
        show(context, message, Toast.LENGTH_LONG);
    }

    private static void show(Context context, String message, int duration) {
        if (context == null || message == null || message.isEmpty()) {
            return;
        }
        Context app = context.getApplicationContext();
        MAIN.post(() -> {
            if (showPrompt(app, message, duration)) {
                return;
            }
            showSystemToast(app, message, duration);
        });
    }

    /**
     * 提示条不带 logo。已授权悬浮窗时直接使用无图标悬浮提示条，
     * 这样前台、后台和目标应用上方都保持一致；未授权时回退到系统 Toast，
     * 并尽力隐藏系统自带的 App 图标。
     */
    private static boolean showPrompt(Context app, String message, int duration) {
        if (!Settings.canDrawOverlays(app)) {
            return false;
        }
        try {
            if (windowManager == null) {
                windowManager = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
            }
            if (windowManager == null) {
                return false;
            }
            dismissPromptView();
            TextView view = new TextView(app);
            view.setText(message);
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            view.setTextColor(0xFFFFFFFF);
            view.setGravity(Gravity.CENTER);
            view.setLineSpacing(0, 1.15f);
            view.setPadding(dp(app, 16), dp(app, 10), dp(app, 16), dp(app, 10));
            view.setMaxWidth(dp(app, 320));
            view.setElevation(dp(app, 8));
            GradientDrawable background = new GradientDrawable();
            background.setColor(0xE6212121);
            background.setCornerRadius(dp(app, 14));
            view.setBackground(background);
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            params.y = dp(app, 64);
            params.windowAnimations = android.R.style.Animation_Toast;
            windowManager.addView(view, params);
            promptView = view;
            final View current = view;
            dismissPrompt = () -> {
                if (promptView == current) {
                    dismissPromptView();
                }
            };
            MAIN.postDelayed(dismissPrompt, duration == Toast.LENGTH_LONG ? 3600L : 2200L);
            return true;
        } catch (RuntimeException ignored) {
            dismissPromptView();
            return false;
        }
    }

    private static void dismissPromptView() {
        if (dismissPrompt != null) {
            MAIN.removeCallbacks(dismissPrompt);
        }
        dismissPrompt = null;
        if (promptView != null && windowManager != null) {
            try {
                windowManager.removeViewImmediate(promptView);
            } catch (RuntimeException ignored) {
                // 窗口已被系统移除时忽略。
            }
        }
        promptView = null;
    }

    private static void showSystemToast(Context app, String message, int duration) {
        Toast toast = Toast.makeText(app, message, duration);
        try {
            View view = toast.getView();
            if (view != null) {
                hideToastImages(view);
            }
        } catch (RuntimeException ignored) {
            // 系统 Toast 已收走后，getView 可能不可用。
        }
        toast.show();
    }

    private static void hideToastImages(View view) {
        if (view instanceof ImageView) {
            view.setVisibility(View.GONE);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                hideToastImages(group.getChildAt(i));
            }
        }
    }

    private static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }
}
