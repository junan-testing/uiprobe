package com.jobmate.uiprobe;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

/**
 * 使用说明中的循环动画示例。不依赖图片或第三方库，按当前主题色实时绘制。
 */
final class GuideAnimationView extends View {
    static final int MODE_PERMISSION = 0;
    static final int MODE_PROBE = 1;
    static final int MODE_RECORD = 2;
    static final int MODE_EDIT = 3;
    static final int MODE_FOLDER = 4;
    static final int MODE_REPLAY = 5;
    static final int MODE_EXPORT = 6;

    private static final float W = 360f;
    private static final float H = 150f;

    private final int mode;
    private final AppSettings.Palette palette;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator animator;
    private float phase;

    GuideAnimationView(Context context, int mode, AppSettings.Palette palette) {
        super(context);
        this.mode = mode;
        this.palette = palette;
        setContentDescription("使用说明动画：" + title(mode));
        GradientDrawable background = new GradientDrawable();
        background.setColor(palette.fill);
        background.setCornerRadius(dp(16));
        setBackground(background);
    }

    static String title(int mode) {
        switch (mode) {
            case MODE_PERMISSION:
                return "权限准备";
            case MODE_PROBE:
                return "探查与冻结";
            case MODE_RECORD:
                return "录制流程";
            case MODE_EDIT:
                return "简单编辑";
            case MODE_FOLDER:
                return "整理文件夹";
            case MODE_REPLAY:
                return "悬浮窗回放";
            default:
                return "导出代码";
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(4800L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setRepeatMode(ValueAnimator.RESTART);
            animator.addUpdateListener(animation -> {
                phase = (float) animation.getAnimatedValue();
                invalidate();
            });
        }
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        float scale = Math.min(getWidth() / W, getHeight() / H);
        float dx = (getWidth() - W * scale) / 2f;
        float dy = (getHeight() - H * scale) / 2f;
        canvas.save();
        canvas.translate(dx, dy);
        canvas.scale(scale, scale);
        drawScreen(canvas);
        switch (mode) {
            case MODE_PERMISSION:
                drawPermission(canvas);
                break;
            case MODE_PROBE:
                drawProbe(canvas);
                break;
            case MODE_RECORD:
                drawRecord(canvas);
                break;
            case MODE_EDIT:
                drawEdit(canvas);
                break;
            case MODE_FOLDER:
                drawFolder(canvas);
                break;
            case MODE_REPLAY:
                drawReplay(canvas);
                break;
            default:
                drawExport(canvas);
                break;
        }
        canvas.restore();
    }

    private void drawScreen(Canvas canvas) {
        rr(canvas, palette.card, 18, 6, 342, 144, 18);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(palette.separator);
        canvas.drawRoundRect(18, 6, 342, 144, 18, 18, paint);
        paint.setStyle(Paint.Style.FILL);
        rr(canvas, palette.fill, 178, 12, 190, 15, 1.5f);
    }

    private void drawPermission(Canvas canvas) {
        header(canvas, "开启权限");
        boolean first = phase > 0.24f;
        boolean second = phase > 0.56f;
        drawPermissionRow(canvas, 48, 42, 312, 66, "无障碍服务", first);
        drawPermissionRow(canvas, 48, 74, 312, 98, "悬浮窗", second);
        if (phase >= 0.06f && phase <= 0.24f) {
            touch(canvas, 63, 55, 0.7f);
        } else if (phase >= 0.38f && phase <= 0.56f) {
            touch(canvas, 63, 87, 0.7f);
        }
        text(canvas, first && second ? "两个权限已开启" : "点一下即可开启",
                180, 123, 12f, first && second ? palette.green : palette.secondary,
                true, Paint.Align.CENTER);
    }

    private void drawPermissionRow(Canvas canvas, float l, float t, float r, float b,
                                   String label, boolean ready) {
        rr(canvas, palette.bg, l, t, r, b, 12);
        int state = ready ? palette.green : palette.amber;
        circle(canvas, state, l + 15, (t + b) / 2f, 6.5f);
        text(canvas, label, l + 30, (t + b) / 2f + 4.2f, 13f, palette.text, true,
                Paint.Align.LEFT);
        text(canvas, ready ? "已开启" : "待开启", r - 12, (t + b) / 2f + 4f, 11.5f,
                ready ? palette.green : palette.amber, false, Paint.Align.RIGHT);
    }

    private void drawProbe(Canvas canvas) {
        header(canvas, "探查当前页面");
        float scroll = phase < 0.45f ? (phase / 0.45f) * 18f : 0f;
        for (int i = 0; i < 4; i++) {
            float y = 48 + i * 17 - scroll;
            if (y < 41 || y > 105) {
                continue;
            }
            rr(canvas, palette.fill, 42, y - 5, 236 + (i % 2) * 20, y + 5, 5);
            rr(canvas, palette.separator, 50, y - 1, 166 + (i % 2) * 20, y + 1, 1);
        }
        float glow = 20 + 3 * (float) Math.abs(Math.sin(phase * Math.PI * 4));
        circleAlpha(canvas, palette.accent, 304, 78, glow, 0.14f);
        circle(canvas, palette.accent, 304, 78, 16);
        circle(canvas, 0xFFFFFFFF, 304, 78, 5);
        if (phase >= 0.10f && phase <= 0.42f) {
            touch(canvas, 304, 78, 0.95f);
        }
        if (phase > 0.56f) {
            rr(canvas, palette.tonal, 42, 110, 120, 132, 10);
            text(canvas, "已冻结", 81, 126, 12f, palette.accentText, true,
                    Paint.Align.CENTER);
        } else {
            text(canvas, "点悬浮球 · 冻结这一页", 180, 127, 11.5f,
                    palette.secondary, false, Paint.Align.CENTER);
        }
    }

    private void drawRecord(Canvas canvas) {
        header(canvas, "录制流程");
        boolean recording = phase > 0.24f && phase < 0.78f;
        float pulse = 17 + 3 * (float) Math.abs(Math.sin(phase * Math.PI * 5));
        circleAlpha(canvas, recording ? palette.red : palette.secondary, 304, 66,
                pulse, 0.14f);
        circle(canvas, recording ? palette.red : palette.separator, 304, 66, 15);
        circle(canvas, 0xFFFFFFFF, 304, 66, 4.5f);
        int steps = phase < 0.24f ? 0 : phase < 0.78f ? 1 + (int) (phase * 4) : 4;
        String state = phase < 0.24f ? "点悬浮球开始录制"
                : phase < 0.78f ? "录制中 · " + Math.min(steps, 4) + " 步"
                : "已停止 · 保存并选文件夹";
        rr(canvas, phase < 0.78f ? palette.tonal : palette.fill, 42, 44, 268, 70, 12);
        text(canvas, state, 155, 62, 12f,
                phase < 0.78f ? palette.accentText : palette.text, true,
                Paint.Align.CENTER);
        rr(canvas, palette.fill, 42, 88, 318, 120, 12);
        String[] tabs = {"探查", "录制", "回放"};
        for (int i = 0; i < tabs.length; i++) {
            if (i == 1) {
                rr(canvas, palette.segmentOn, 52 + i * 88, 93, 140 + i * 88, 115, 9);
            }
            text(canvas, tabs[i], 96 + i * 88, 109, 11.5f,
                    i == 1 ? palette.text : palette.secondary, i == 1, Paint.Align.CENTER);
        }
        if (phase > 0.78f) {
            touch(canvas, 180, 136, 0.55f);
            text(canvas, "命名 → 选文件夹 → 保存", 180, 129, 10.5f, palette.secondary,
                    false, Paint.Align.CENTER);
        } else {
            text(canvas, "操作目标 App，完成后再点停止", 180, 136, 10.5f,
                    palette.secondary, false, Paint.Align.CENTER);
        }
    }

    private void drawEdit(Canvas canvas) {
        header(canvas, "编辑步骤");
        drawEditField(canvas, 42, 38, 318, 62, "控件文字", "搜索",
                phase >= 0.08f && phase < 0.36f);
        drawEditField(canvas, 42, 70, 318, 94, "控件 ID", "id/search",
                phase >= 0.36f && phase < 0.64f);
        drawEditField(canvas, 42, 102, 318, 126, "输入内容", "测试",
                phase >= 0.64f && phase < 0.92f);
        float cy = phase < 0.36f ? 50 : phase < 0.64f ? 82 : 114;
        touch(canvas, 292, cy, 0.5f);
    }

    private void drawEditField(Canvas canvas, float l, float t, float r, float b,
                               String label, String value, boolean active) {
        rr(canvas, palette.bg, l, t, r, b, 10);
        if (active) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f);
            paint.setColor(palette.accent);
            canvas.drawRoundRect(l, t, r, b, 10, 10, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        text(canvas, label, l + 10, t + 16, 10.5f,
                active ? palette.accentText : palette.secondary, true, Paint.Align.LEFT);
        text(canvas, value, l + 10, b - 7, 11.5f, palette.text, false, Paint.Align.LEFT);
    }

    private void drawFolder(Canvas canvas) {
        header(canvas, "流程整理");
        boolean dropped = phase > 0.72f;
        drawFolderCard(canvas, 42, 38, 170, 72, "登录模块", dropped);
        drawFolderCard(canvas, 190, 38, 318, 72, "搜索模块", false);
        float u = clamp((phase - 0.12f) / 0.55f);
        float x = 206 - u * 92;
        float y = 106 - u * 44;
        rr(canvas, dropped ? palette.tonal : palette.card, x, y, x + 122, y + 25, 9);
        text(canvas, "同步流程", x + 12, y + 16, 11f, palette.text, true, Paint.Align.LEFT);
        if (phase >= 0.08f && phase <= 0.76f) {
            touch(canvas, x + 122, y + 12, 0.55f);
        }
        text(canvas, "拖到文件夹，或更多操作里选「移动到」", 180, 136, 10.5f,
                palette.secondary, false, Paint.Align.CENTER);
    }

    private void drawFolderCard(Canvas canvas, float l, float t, float r, float b,
                                String name, boolean active) {
        rr(canvas, active ? palette.tonal : palette.fill, l, t, r, b, 10);
        rr(canvas, active ? palette.accent : palette.secondary, l + 10, t + 11,
                l + 25, t + 23, 3);
        text(canvas, name, l + 31, t + 20, 11f, palette.text, true, Paint.Align.LEFT);
    }

    private void drawReplay(Canvas canvas) {
        header(canvas, "悬浮窗回放");
        rr(canvas, palette.fill, 50, 36, 310, 68, 10);
        String[] tabs = {"探查", "录制", "回放"};
        for (int i = 0; i < tabs.length; i++) {
            if (i == 2) {
                rr(canvas, palette.segmentOn, 216, 39, 304, 65, 8);
            }
            text(canvas, tabs[i], 96 + i * 86, 57, 11.5f,
                    i == 2 ? palette.text : palette.secondary, i == 2, Paint.Align.CENTER);
        }
        boolean picked = phase > 0.28f;
        rr(canvas, picked ? palette.tonal : palette.bg, 54, 76, 306, 98, 10);
        text(canvas, "同步流程", 66, 91, 11.5f, picked ? palette.accentText : palette.text,
                true, Paint.Align.LEFT);
        text(canvas, picked ? "已选择" : "点击选择", 298, 91, 10.5f,
                picked ? palette.accentText : palette.secondary, false, Paint.Align.RIGHT);
        rr(canvas, phase > 0.62f ? palette.accent : palette.fill, 54, 104, 306, 128, 12);
        text(canvas, "开始回放", 180, 120, 12f,
                phase > 0.62f ? 0xFFFFFFFF : palette.secondary, true, Paint.Align.CENTER);
        if (phase >= 0.14f && phase <= 0.28f) {
            touch(canvas, 280, 87, 0.6f);
        } else if (phase >= 0.47f && phase <= 0.62f) {
            touch(canvas, 180, 116, 0.6f);
        }
    }

    private void drawExport(Canvas canvas) {
        header(canvas, "导出自动化代码");
        drawFile(canvas, 60, 38, "login_flow_page.py");
        drawFile(canvas, 188, 38, "test_login_flow.py");
        rr(canvas, phase > 0.35f ? palette.accent : palette.fill, 108, 80, 252, 104, 12);
        text(canvas, "下载全部", 180, 96, 12f,
                phase > 0.35f ? 0xFFFFFFFF : palette.secondary, true, Paint.Align.CENTER);
        boolean done = phase > 0.70f;
        rr(canvas, done ? palette.tonal : palette.bg, 54, 114, 306, 135, 10);
        text(canvas, done ? "查看导出文件" : "Download/UiProbe/…", 180, 129, 11f,
                done ? palette.accentText : palette.secondary, done, Paint.Align.CENTER);
        if (phase >= 0.12f && phase <= 0.35f) {
            touch(canvas, 180, 93, 0.6f);
        }
    }

    private void drawFile(Canvas canvas, float x, float y, String name) {
        rr(canvas, palette.bg, x, y, x + 114, y + 30, 9);
        rr(canvas, palette.accent, x + 10, y + 8, x + 19, y + 22, 2);
        text(canvas, name.length() > 12 ? name.substring(0, 12) + "…" : name,
                x + 25, y + 20, 9.5f, palette.text, false, Paint.Align.LEFT);
    }

    private void header(Canvas canvas, String label) {
        text(canvas, label, 180, 27, 12.5f, palette.text, true, Paint.Align.CENTER);
    }

    private void text(Canvas canvas, String value, float x, float y, float size,
                      int color, boolean bold, Paint.Align align) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(size);
        paint.setColor(color);
        paint.setTextAlign(align);
        paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        canvas.drawText(value, x, y, paint);
    }

    private void rr(Canvas canvas, int color, float l, float t, float r, float b, float radius) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawRoundRect(l, t, r, b, radius, radius, paint);
    }

    private void circle(Canvas canvas, int color, float cx, float cy, float radius) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawCircle(cx, cy, radius, paint);
    }

    private void circleAlpha(Canvas canvas, int color, float cx, float cy,
                             float radius, float alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor((color & 0x00FFFFFF) | ((int) (alpha * 255f) << 24));
        canvas.drawCircle(cx, cy, radius, paint);
    }

    private void touch(Canvas canvas, float x, float y, float strength) {
        circleAlpha(canvas, palette.accent, x, y, 19, 0.2f * strength);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.6f);
        paint.setColor((palette.accent & 0x00FFFFFF) | 0x88000000);
        canvas.drawCircle(x, y, 10, paint);
        circle(canvas, palette.accent, x, y, 4.2f);
        paint.setStyle(Paint.Style.FILL);
    }

    private float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
