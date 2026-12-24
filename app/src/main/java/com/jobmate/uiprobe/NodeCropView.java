package com.jobmate.uiprobe;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

/** 从共享整屏截图中裁出控件及周边，不在每行复制 Bitmap。 */
final class NodeCropView extends View {
    private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint backgroundPaint = new Paint();
    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final Rect source = new Rect();
    private final RectF destination = new RectF();
    private final float[] crop = new float[4];
    private final float density;
    private final float radius;
    private final float borderRadius;
    private final float borderWidth;

    private Bitmap screenshot;
    private int screenWidth;
    private int screenHeight;
    private int left;
    private int top;
    private int right;
    private int bottom;

    NodeCropView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        radius = 10f * density;
        borderRadius = 4f * density;
        borderWidth = 1.5f * density;
        backgroundPaint.setColor(AppSettings.load(context).palette(context).fill);
        dimPaint.setColor(AppSettings.load(context).palette(context).dark ? 0x4D000000 : 0x26000000);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(borderWidth);
        borderPaint.setColor(AppSettings.load(context).accent());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setData(Bitmap shot, int width, int height, UiNode node) {
        screenshot = shot;
        screenWidth = width;
        screenHeight = height;
        left = node.left;
        top = node.top;
        right = node.right;
        bottom = node.bottom;
        invalidate();
    }

    void clear() {
        screenshot = null;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float viewWidth = getWidth();
        float viewHeight = getHeight();
        if (screenshot == null || screenWidth <= 0 || screenHeight <= 0
                || viewWidth <= 0 || viewHeight <= 0
                || right <= left || bottom <= top) {
            return;
        }

        float nodeWidth = right - left;
        float nodeHeight = bottom - top;
        float padding = Math.max(22f * density, 0.28f * Math.max(nodeWidth, nodeHeight));
        CropMath.crop(crop, screenWidth, screenHeight, left, top, right, bottom,
                padding, viewWidth / viewHeight);
        float cropWidth = crop[2] - crop[0];
        float cropHeight = crop[3] - crop[1];
        if (cropWidth <= 0 || cropHeight <= 0) {
            return;
        }

        clipPath.reset();
        clipPath.addRoundRect(0f, 0f, viewWidth, viewHeight, radius, radius, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clipPath);
        canvas.drawRect(0f, 0f, viewWidth, viewHeight, backgroundPaint);

        float scale = Math.min(viewWidth / cropWidth, viewHeight / cropHeight);
        float destWidth = cropWidth * scale;
        float destHeight = cropHeight * scale;
        float destLeft = (viewWidth - destWidth) / 2f;
        float destTop = (viewHeight - destHeight) / 2f;
        destination.set(destLeft, destTop, destLeft + destWidth, destTop + destHeight);

        float bitmapScaleX = screenshot.getWidth() / (float) screenWidth;
        float bitmapScaleY = screenshot.getHeight() / (float) screenHeight;
        source.set(
                Math.max(0, (int) Math.floor(crop[0] * bitmapScaleX)),
                Math.max(0, (int) Math.floor(crop[1] * bitmapScaleY)),
                Math.min(screenshot.getWidth(), (int) Math.ceil(crop[2] * bitmapScaleX)),
                Math.min(screenshot.getHeight(), (int) Math.ceil(crop[3] * bitmapScaleY))
        );
        canvas.drawBitmap(screenshot, source, destination, imagePaint);

        float targetLeft = destLeft + (left - crop[0]) * scale;
        float targetTop = destTop + (top - crop[1]) * scale;
        float targetRight = destLeft + (right - crop[0]) * scale;
        float targetBottom = destTop + (bottom - crop[1]) * scale;
        targetLeft = Math.max(destLeft, targetLeft);
        targetTop = Math.max(destTop, targetTop);
        targetRight = Math.min(destLeft + destWidth, targetRight);
        targetBottom = Math.min(destTop + destHeight, targetBottom);
        if (targetRight <= targetLeft || targetBottom <= targetTop) {
            canvas.restoreToCount(save);
            return;
        }

        if (targetTop > destTop) {
            canvas.drawRect(destLeft, destTop, destLeft + destWidth, targetTop, dimPaint);
        }
        if (targetBottom < destTop + destHeight) {
            canvas.drawRect(destLeft, targetBottom, destLeft + destWidth,
                    destTop + destHeight, dimPaint);
        }
        if (targetLeft > destLeft) {
            canvas.drawRect(destLeft, targetTop, targetLeft, targetBottom, dimPaint);
        }
        if (targetRight < destLeft + destWidth) {
            canvas.drawRect(targetRight, targetTop, destLeft + destWidth,
                    targetBottom, dimPaint);
        }
        canvas.drawRoundRect(targetLeft, targetTop, targetRight, targetBottom,
                borderRadius, borderRadius, borderPaint);
        canvas.restoreToCount(save);
    }
}
