package com.jobmate.uiprobe;

import java.util.List;

/**
 * 录制事件合并的纯逻辑：输入按输入框合并、滚动节流合并、重复点击去重。
 * 不依赖 Android，可单元测试；无障碍服务只负责把事件喂进来。
 */
final class RecorderLogic {
    /** 同一组件在此间隔内的重复点击事件视为一次（无障碍常重复派发）。 */
    static final long CLICK_DEDUPE_MS = 350;
    /** 连续滚动在此间隔内合并为一步，累加距离。 */
    static final long SCROLL_MERGE_MS = 900;

    private RecorderLogic() {
    }

    /** 录制候选统一按 resource-id → Accessibility ID → 文本兜底排序；导出的 XPath 插在文本之前。 */
    static void addRecordedCandidates(FlowStep step, String text, boolean input) {
        step.addCandidate(FlowStep.LOC_RESOURCE_ID, step.resourceId);
        step.addCandidate(FlowStep.LOC_DESCRIPTION, step.description);
        if (input || text == null || text.trim().isEmpty()) {
            return;
        }
        String trimmed = text.trim();
        step.addCandidate(FlowStep.LOC_TEXT, trimmed);
        String head = FlowStep.stripDynamicTail(trimmed);
        if (!head.isEmpty() && !head.equals(trimmed)) {
            step.addCandidate(FlowStep.LOC_TEXT_STARTS, head);
        }
    }

    /**
     * 追加一步，带合并规则：
     * - 输入步：上一步是同一输入框的输入步时，更新其内容为最终值，不新增。
     * - 滚动步：上一步是同包名滚动步且间隔短时，合并距离说明，不新增。
     * - 点击步：与上一步同组件同 bounds 且间隔极短时丢弃（重复事件）。
     *
     * @return true 表示步骤数增加了（新增一步），false 表示合并或丢弃。
     */
    static boolean append(List<FlowStep> steps, FlowStep next, long nowMs) {
        if (next.createdAt == 0) {
            next.createdAt = nowMs;
        }
        if (!steps.isEmpty()) {
            FlowStep last = steps.get(steps.size() - 1);
            if (FlowStep.ACTION_INPUT.equals(next.action)
                    && FlowStep.ACTION_INPUT.equals(last.action)
                    && sameComponent(last, next)) {
                last.inputText = next.inputText;
                last.createdAt = nowMs;
                return false;
            }
            if (FlowStep.ACTION_SCROLL.equals(next.action)
                    && FlowStep.ACTION_SCROLL.equals(last.action)
                    && last.packageName.equals(next.packageName)
                    && nowMs - last.createdAt <= SCROLL_MERGE_MS) {
                last.inputText = mergeScrollNote(last.inputText, next.inputText);
                last.createdAt = nowMs;
                return false;
            }
            if (FlowStep.ACTION_CLICK.equals(next.action)
                    && FlowStep.ACTION_CLICK.equals(last.action)
                    && sameComponent(last, next)
                    && nowMs - last.createdAt <= CLICK_DEDUPE_MS) {
                return false;
            }
            if (FlowStep.ACTION_IME_ENTER.equals(next.action)
                    && FlowStep.ACTION_IME_ENTER.equals(last.action)
                    && nowMs - last.createdAt <= CLICK_DEDUPE_MS) {
                return false;
            }
        }
        steps.add(next);
        return true;
    }

    static boolean sameComponent(FlowStep a, FlowStep b) {
        if (!a.packageName.equals(b.packageName)) {
            return false;
        }
        if (!a.resourceId.isEmpty() && a.resourceId.equals(b.resourceId)) {
            return true;
        }
        return a.left == b.left && a.top == b.top && a.right == b.right && a.bottom == b.bottom
                && a.hasBounds();
    }

    /** 没有定位也没有 bounds 的点击，回放时没有任何可用目标，不记录这种空事件。 */
    static boolean isUnusableClick(FlowStep step) {
        if (step == null
                || (!FlowStep.ACTION_CLICK.equals(step.action)
                && !FlowStep.ACTION_LONG_CLICK.equals(step.action))) {
            return false;
        }
        boolean noLocator = step.locatorMode == null
                || step.locatorMode.isEmpty()
                || FlowStep.LOC_NONE.equals(step.locatorMode)
                || step.locatorValue == null
                || step.locatorValue.isEmpty();
        return noLocator && !step.hasBounds();
    }

    /**
     * 录制时只丢弃滚动结束后紧随其后的空点击伪影。
     * 其他无定位点击（例如 BOSS 右上角只有图标的搜索）必须保留，
     * 让用户可以在流程里补坐标兜底，而不是悄悄丢失整步。
     */
    static boolean shouldDropClick(FlowStep step, long nowMs, long lastScrollEventAt) {
        if (!isUnusableClick(step)) {
            return false;
        }
        return lastScrollEventAt > 0
                && nowMs - lastScrollEventAt <= SCROLL_MERGE_MS;
    }

    /**
     * 图标-only 控件（例如 BOSS 职位页右上角搜索）可能不给无障碍源码节点。
     * 用悬浮窗外触摸下来的真实坐标补一个可回放的坐标 bounds，保证点击步骤不被过滤。
     */
    /** 把屏幕百分比坐标转换为点击 bounds；输入不合法时返回 false。 */
    static boolean applyPercentBounds(FlowStep step, float xPercent, float yPercent,
                                      int screenWidth, int screenHeight, int halfPx) {
        if (step == null || !Float.isFinite(xPercent) || !Float.isFinite(yPercent)
                || xPercent < 0f || xPercent > 100f
                || yPercent < 0f || yPercent > 100f) {
            return false;
        }
        int width = Math.max(1, screenWidth);
        int height = Math.max(1, screenHeight);
        int x = Math.round(width * xPercent / 100f);
        int y = Math.round(height * yPercent / 100f);
        int half = Math.max(1, halfPx);
        step.left = Math.max(0, Math.min(width - 1, x - half));
        step.top = Math.max(0, Math.min(height - 1, y - half));
        step.right = Math.min(width, Math.max(step.left + 1, x + half));
        step.bottom = Math.min(height, Math.max(step.top + 1, y + half));
        return true;
    }

    /** 滚动说明形如「向下滑动约 600px」，合并时累加像素数。 */
    static String mergeScrollNote(String previous, String next) {
        int prevPx = extractPixels(previous);
        int nextPx = extractPixels(next);
        String direction = directionOf(next);
        if (direction.isEmpty()) {
            direction = directionOf(previous);
        }
        if (prevPx > 0 && nextPx > 0 && !direction.isEmpty()) {
            return direction + "滑动约 " + (prevPx + nextPx) + "px";
        }
        return next == null || next.isEmpty() ? previous : next;
    }

    static String scrollNote(int deltaX, int deltaY) {
        // 无障碍滚动增量：内容上移（deltaY>0）对应手指上滑、页面向下滚动。
        if (Math.abs(deltaY) >= Math.abs(deltaX)) {
            String direction = deltaY >= 0 ? "向上" : "向下";
            return direction + "滑动约 " + Math.abs(deltaY) + "px";
        }
        String direction = deltaX >= 0 ? "向左" : "向右";
        return direction + "滑动约 " + Math.abs(deltaX) + "px";
    }

    private static int extractPixels(String note) {
        if (note == null) {
            return 0;
        }
        int value = 0;
        boolean seen = false;
        for (int i = 0; i < note.length(); i++) {
            char c = note.charAt(i);
            if (Character.isDigit(c)) {
                value = value * 10 + (c - '0');
                seen = true;
            } else if (seen) {
                break;
            }
        }
        return seen ? value : 0;
    }

    private static String directionOf(String note) {
        if (note == null) {
            return "";
        }
        String[] directions = {"向上", "向下", "向左", "向右"};
        for (String direction : directions) {
            if (note.startsWith(direction)) {
                return direction;
            }
        }
        return "";
    }
}
