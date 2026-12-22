package com.jobmate.uiprobe;

/** 计算围绕控件的局部裁剪区域，纯数学逻辑便于单测。 */
final class CropMath {
    private CropMath() {
    }

    static void crop(
            float[] out,
            float screenWidth,
            float screenHeight,
            float left,
            float top,
            float right,
            float bottom,
            float padding,
            float aspect
    ) {
        if (out.length < 4) {
            throw new IllegalArgumentException("out 至少需要 4 个元素");
        }
        if (screenWidth <= 0 || screenHeight <= 0 || right <= left || bottom <= top) {
            out[0] = out[1] = out[2] = out[3] = 0;
            return;
        }
        if (aspect <= 0) {
            aspect = screenWidth / screenHeight;
        }

        float requiredWidth = (right - left) + padding * 2f;
        float requiredHeight = (bottom - top) + padding * 2f;
        float width = requiredWidth;
        float height = requiredHeight;
        if (width / height < aspect) {
            width = height * aspect;
        } else {
            height = width / aspect;
        }
        if (width > screenWidth) {
            width = screenWidth;
            height = Math.max(requiredHeight, width / aspect);
        }
        if (height > screenHeight) {
            height = screenHeight;
            width = Math.max(requiredWidth, height * aspect);
        }
        width = Math.min(width, screenWidth);
        height = Math.min(height, screenHeight);

        float centerX = (left + right) / 2f;
        float centerY = (top + bottom) / 2f;
        float x = Math.max(0f, Math.min(centerX - width / 2f, screenWidth - width));
        float y = Math.max(0f, Math.min(centerY - height / 2f, screenHeight - height));
        out[0] = x;
        out[1] = y;
        out[2] = x + width;
        out[3] = y + height;
    }
}
