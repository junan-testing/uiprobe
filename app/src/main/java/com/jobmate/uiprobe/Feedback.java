package com.jobmate.uiprobe;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/**
 * 全局反馈规范（易用性审计第 6 节）：每个操作都有明确提示。
 * 统一入口避免各处漏提示；保证在主线程弹 toast。
 */
final class Feedback {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Feedback() {
    }

    static void toast(Context context, String message) {
        if (context == null || message == null || message.isEmpty()) {
            return;
        }
        Context app = context.getApplicationContext();
        MAIN.post(() -> Toast.makeText(app, message, Toast.LENGTH_SHORT).show());
    }

    static void toastLong(Context context, String message) {
        if (context == null || message == null || message.isEmpty()) {
            return;
        }
        Context app = context.getApplicationContext();
        MAIN.post(() -> Toast.makeText(app, message, Toast.LENGTH_LONG).show());
    }
}
