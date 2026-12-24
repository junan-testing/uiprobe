package com.jobmate.uiprobe;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ScrollView;

/**
 * 限高滚动容器（v2.4.0）：悬浮窗面板最多约占屏高 60%，操作表最多 62%，
 * 内容超出时内部滚动，不遮挡目标应用页面。
 */
final class MaxHeightScrollView extends ScrollView {
    private int maxHeight;

    MaxHeightScrollView(Context context) {
        super(context);
    }

    MaxHeightScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    void setMaxHeight(int heightPx) {
        this.maxHeight = heightPx;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (maxHeight > 0) {
            int size = MeasureSpec.getSize(heightMeasureSpec);
            int mode = MeasureSpec.getMode(heightMeasureSpec);
            if (mode == MeasureSpec.UNSPECIFIED || size > maxHeight) {
                heightMeasureSpec = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST);
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}
