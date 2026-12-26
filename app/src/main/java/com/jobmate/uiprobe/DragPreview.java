package com.jobmate.uiprobe;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * 拖动排序的放位预览：拖动开始时在卡片原位置同高的虚线占位覆盖层显示目标槽位，
 * 附近卡片用 translationY 让位（不改布局、页面总高度不变），松手后由调用方提交排序。
 *
 * 只在覆盖层 FrameLayout 内增删一个占位 View，不动列表结构与 ScrollView，
 * 因此不会在触摸事件分发中移除正在接收事件的视图。
 */
final class DragPreview {
    private final MainActivity a;
    private final View card;
    private final ViewGroup box;
    private final int sourceIndex;
    private final int slotHeight;
    private final int topMargin;
    private final FrameLayout overlay;
    private final View placeholder;
    private int targetIndex;
    private float pendingDy;
    private boolean attached;
    private boolean dismissed;

    DragPreview(MainActivity a, View card, int sourceIndex) {
        this.a = a;
        this.card = card;
        this.box = (ViewGroup) card.getParent();
        this.sourceIndex = sourceIndex;
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) card.getLayoutParams();
        this.topMargin = params == null ? 0 : params.topMargin;
        this.slotHeight = card.getHeight() + topMargin
                + (params == null ? 0 : params.bottomMargin);
        this.targetIndex = sourceIndex;

        overlay = new FrameLayout(a);
        overlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlay.setFocusable(false);
        overlay.setClickable(false);
        placeholder = new View(a);
        placeholder.setBackground(placeholderDrawable());
        placeholder.setAlpha(0.95f);
        placeholder.setContentDescription("松开后放在这里");
        overlay.addView(placeholder, new FrameLayout.LayoutParams(
                Math.max(1, card.getWidth()), Math.max(1, card.getHeight()),
                Gravity.TOP | Gravity.START));

        // 当前手势仍在分发，覆盖层延后挂到 contentFrame，避免在回调内改动父视图。
        a.contentFrame.post(() -> {
            if (dismissed || a.contentFrame == null) {
                return;
            }
            if (overlay.getParent() == null) {
                a.contentFrame.addView(overlay);
            }
            attached = true;
            update(pendingDy);
        });
    }

    private GradientDrawable placeholderDrawable() {
        GradientDrawable drawable = new GradientDrawable();
        int accent = a.palette.accent;
        drawable.setColor(a.ui.withAlpha(accent, 0x12));
        drawable.setCornerRadius(a.ui.dp(a.palette.cardRadius));
        drawable.setStroke(Math.max(1, a.ui.dp(1.5f)), accent, a.ui.dp(5), a.ui.dp(4));
        return drawable;
    }

    /** 手指移动时更新目标槽位与周围卡片让位。 */
    void update(float dy) {
        pendingDy = dy;
        if (box == null || box.getChildCount() == 0) {
            return;
        }
        int floatingCenter = card.getTop() + card.getHeight() / 2 + Math.round(dy);
        int[] centers = new int[box.getChildCount()];
        for (int i = 0; i < box.getChildCount(); i++) {
            View child = box.getChildAt(i);
            centers[i] = child.getTop() + child.getHeight() / 2;
        }
        int best = nearestIndex(centers, floatingCenter, sourceIndex);
        if (best != targetIndex) {
            targetIndex = best;
            applyShifts();
        }
        if (attached) {
            placePlaceholder();
        }
    }

    /** 离拖动中心最近的槽位即目标位置；空列表时返回原位置。 */
    static int nearestIndex(int[] centers, int floatingCenter, int fallback) {
        if (centers == null || centers.length == 0) {
            return fallback;
        }
        int best = 0;
        int bestDistance = Integer.MAX_VALUE;
        for (int i = 0; i < centers.length; i++) {
            int distance = Math.abs(centers[i] - floatingCenter);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }

    /** 某个槽位在目标 index 下需要让位的位移（0 表示不动）。 */
    static float shiftFor(int childIndex, int sourceIndex, int targetIndex, int slotHeight) {
        if (targetIndex > sourceIndex && childIndex > sourceIndex && childIndex <= targetIndex) {
            return -slotHeight;
        }
        if (targetIndex < sourceIndex && childIndex >= targetIndex && childIndex < sourceIndex) {
            return slotHeight;
        }
        return 0f;
    }

    /** 附近卡片让位：向上拖时中间的卡片上移，向下拖时中间卡片下移。 */
    private void applyShifts() {
        for (int i = 0; i < box.getChildCount(); i++) {
            if (i == sourceIndex) {
                continue;
            }
            float want = shiftFor(i, sourceIndex, targetIndex, slotHeight);
            View child = box.getChildAt(i);
            if (Math.abs(child.getTranslationY() - want) > 0.5f) {
                child.animate().translationY(want).setDuration(120).start();
            }
        }
    }

    private void placePlaceholder() {
        int insertionTop;
        if (targetIndex == sourceIndex) {
            insertionTop = card.getTop();
        } else if (targetIndex < sourceIndex) {
            insertionTop = box.getChildAt(targetIndex).getTop();
        } else {
            View target = box.getChildAt(targetIndex);
            insertionTop = target.getTop() + target.getHeight() + topMargin - slotHeight;
        }
        int[] boxLocation = new int[2];
        int[] overlayLocation = new int[2];
        box.getLocationOnScreen(boxLocation);
        overlay.getLocationOnScreen(overlayLocation);
        placeholder.setX(card.getLeft() + boxLocation[0] - overlayLocation[0]);
        placeholder.setY(insertionTop + boxLocation[1] - overlayLocation[1]);
    }

    int targetIndex() {
        return targetIndex;
    }

    /** 结束预览：移除覆盖层并还原让位位移；排序提交由调用方延后执行。 */
    void dismiss() {
        dismiss(true);
    }

    /**
     * @param resetShifts 松手即重建时可保留位移到下一帧，避免列表先跳回原位再重排的闪烁。
     */
    void dismiss(boolean resetShifts) {
        if (dismissed) {
            return;
        }
        dismissed = true;
        if (resetShifts && box != null) {
            for (int i = 0; i < box.getChildCount(); i++) {
                if (i == sourceIndex) {
                    continue;
                }
                View child = box.getChildAt(i);
                child.animate().cancel();
                child.setTranslationY(0f);
            }
        }
        overlay.post(() -> {
            if (overlay.getParent() != null) {
                ((ViewGroup) overlay.getParent()).removeView(overlay);
            }
        });
    }
}
