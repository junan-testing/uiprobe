package com.jobmate.uiprobe;

import android.annotation.SuppressLint;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

/**
 * 冷启动 3 秒呼吸光环动画（v2.8 C 方案）。
 * 背景跟随当前浅/深色主题；任意位置点击立即跳过；后台切回不重播。
 */
@SuppressLint("ViewConstructor")
final class SplashView extends View {
    interface Listener {
        void onFinished();
    }

    private static final long DURATION_MS = 3000;
    private static final int PINK = 0xFFF2A1BE;

    private final AppSettings.Palette palette;
    private final Listener listener;
    private final String title;
    private final String subtitle;
    private final String skipText;
    private final Bitmap logo;
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pinkGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbitTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbitArcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint logoPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subtitlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint skipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF orbitRect = new RectF();
    private final RectF logoRect = new RectF();
    private final RectF barRect = new RectF();
    private final RectF barFillRect = new RectF();
    private ValueAnimator animator;
    private float progress;
    private boolean started;
    private boolean finished;
    private float centerX;
    private float centerY;
    private float barLeft;
    private float barTop;
    private float barWidth;
    private float barHeight;

    SplashView(Context context, AppSettings.Palette palette, Listener listener) {
        super(context);
        this.palette = palette;
        this.listener = listener;
        this.title = context.getString(R.string.app_name);
        this.subtitle = context.getString(R.string.splash_tagline);
        this.skipText = context.getString(R.string.splash_skip);
        this.logo = BitmapFactory.decodeResource(getResources(), R.drawable.ic_brand_logo);

        setClickable(true);
        setFocusable(true);
        setBackgroundColor(palette.bg);
        setContentDescription(skipText);
        setOnClickListener(v -> skip());
        setUpPaint();
        post(this::startAnimation);
    }

    private void setUpPaint() {
        orbitTrackPaint.setStyle(Paint.Style.STROKE);
        orbitTrackPaint.setStrokeWidth(dp(1));
        orbitArcPaint.setStyle(Paint.Style.STROKE);
        orbitArcPaint.setStrokeWidth(dp(2));
        orbitArcPaint.setStrokeCap(Paint.Cap.ROUND);

        titlePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titlePaint.setTextAlign(Paint.Align.CENTER);
        titlePaint.setLetterSpacing(0.01f);
        titlePaint.setTextSize(sp(22));
        titlePaint.setColor(palette.text);

        subtitlePaint.setTextAlign(Paint.Align.CENTER);
        subtitlePaint.setTextSize(sp(12));
        subtitlePaint.setColor(palette.secondary);

        skipPaint.setTextAlign(Paint.Align.CENTER);
        skipPaint.setTextSize(sp(11));
        skipPaint.setColor(palette.tertiary);

        trackPaint.setColor(palette.fill);
        barPaint.setStyle(Paint.Style.FILL);
    }

    private void startAnimation() {
        if (started || finished) {
            return;
        }
        started = true;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(DURATION_MS);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(animation -> {
            progress = (float) animation.getAnimatedValue();
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!finished) {
                    finish();
                }
            }
        });
        animator.start();
    }

    /** 任意位置点击或系统返回时调用；先取消动画，再淡出。 */
    void skip() {
        finish();
    }

    private void finish() {
        if (finished) {
            return;
        }
        finished = true;
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        animate().alpha(0f).scaleX(1.035f).scaleY(1.035f)
                .setDuration(280)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> {
                    ViewParent parent = getParent();
                    if (parent instanceof ViewGroup) {
                        ((ViewGroup) parent).removeView(SplashView.this);
                    }
                    if (listener != null) {
                        listener.onFinished();
                    }
                })
                .start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.removeAllListeners();
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        centerX = w / 2f;
        centerY = h * 0.43f;
        float orbitRadius = dp(93);
        orbitRect.set(centerX - orbitRadius, centerY - orbitRadius,
                centerX + orbitRadius, centerY + orbitRadius);
        int glowAlpha = palette.dark ? 0x42 : 0x22;
        glowPaint.setShader(new RadialGradient(centerX, centerY, Math.max(w, h) * 0.58f,
                new int[]{alpha(palette.blue, glowAlpha), alpha(palette.blue, 0)},
                null, Shader.TileMode.CLAMP));
        pinkGlowPaint.setShader(new RadialGradient(w * 0.78f, h * 0.68f, w * 0.42f,
                new int[]{alpha(PINK, palette.dark ? 0x1D : 0x18), alpha(PINK, 0)},
                null, Shader.TileMode.CLAMP));
        barWidth = dp(112);
        barHeight = Math.max(dp(2), dp(3));
        barLeft = centerX - barWidth / 2f;
        barTop = h - dp(60);
        barRect.set(barLeft, barTop, barLeft + barWidth, barTop + barHeight);
        barPaint.setShader(new LinearGradient(barLeft, 0, barLeft + barWidth, 0,
                new int[]{0xFF8CC4FF, palette.blue, PINK}, null, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        canvas.drawRect(0, 0, w, h, glowPaint);
        canvas.drawRect(0, 0, w, h, pinkGlowPaint);

        float ringAlpha = reveal(progress, 0.02f, 0.2f);
        orbitTrackPaint.setColor(alpha(palette.blue,
                (int) (ringAlpha * (palette.dark ? 0x32 : 0x24))));
        canvas.drawCircle(centerX, centerY, dp(93), orbitTrackPaint);
        float orbitStart = -90f + 305f * clamp(progress / 0.95f);
        orbitArcPaint.setColor(alpha(palette.blue,
                (int) (ringAlpha * (palette.dark ? 0xAA : 0x88))));
        canvas.drawArc(orbitRect, orbitStart, 70f, false, orbitArcPaint);

        if (logo != null) {
            float in = reveal(progress, 0.02f, 0.25f);
            float eased = easeOutCubic(in);
            float size = dp(124) * (0.86f + 0.14f * eased);
            float top = centerY - size / 2f + (1f - eased) * dp(11);
            logoRect.set(centerX - size / 2f, top, centerX + size / 2f, top + size);
            logoPaint.setAlpha((int) (in * 255f));
            canvas.drawBitmap(logo, null, logoRect, logoPaint);
        }

        float titleTop = centerY + dp(62) + dp(20);
        float titleIn = reveal(progress, 0.1f, 0.26f);
        titleTop += (1f - easeOutCubic(titleIn)) * dp(8);
        float titleBottom = drawCentered(canvas, title, titlePaint, centerX, titleTop, titleIn);

        float subtitleTop = titleBottom + dp(5)
                + (1f - easeOutCubic(reveal(progress, 0.16f, 0.31f))) * dp(8);
        drawCentered(canvas, subtitle, subtitlePaint, centerX, subtitleTop,
                reveal(progress, 0.16f, 0.31f));

        float bottomIn = reveal(progress, 0.05f, 0.16f);
        trackPaint.setAlpha((int) (bottomIn * 255f));
        canvas.drawRoundRect(barRect, barHeight / 2f, barHeight / 2f, trackPaint);
        float fill = clamp((progress - 0.07f) / 0.823f);
        if (fill > 0f) {
            barPaint.setAlpha((int) (bottomIn * 255f));
            float right = barLeft + Math.max(barHeight, barWidth * fill);
            barFillRect.set(barLeft, barTop, right, barTop + barHeight);
            canvas.drawRoundRect(barFillRect,
                    barHeight / 2f, barHeight / 2f, barPaint);
        }

        float hintIn = reveal(progress, 0.2f, 0.34f);
        drawCentered(canvas, skipText, skipPaint, centerX, h - dp(37), hintIn);
    }

    private float drawCentered(Canvas canvas, String text, Paint paint,
                               float centerX, float top, float alpha) {
        Paint.FontMetrics metrics = paint.getFontMetrics();
        paint.setAlpha((int) (Math.max(0f, Math.min(1f, alpha)) * 255f));
        float baseline = top - metrics.ascent;
        canvas.drawText(text, centerX, baseline, paint);
        return top + (metrics.descent - metrics.ascent);
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                getResources().getDisplayMetrics());
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private static int alpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((Math.max(0, Math.min(255, alpha)) & 0xFF) << 24);
    }

    private static float reveal(float value, float start, float end) {
        if (end <= start) {
            return value >= end ? 1f : 0f;
        }
        return clamp((value - start) / (end - start));
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private static float easeOutCubic(float value) {
        float inv = 1f - value;
        return 1f - inv * inv * inv;
    }
}
