package com.jobmate.uiprobe;

import java.util.ArrayList;
import java.util.List;

/**
 * 流程中的一步。纯逻辑模型，不依赖 Android，可单元测试。
 *
 * 定位优先级：resource-id → Accessibility ID（content-desc）→ 文本类兜底；
 * XPath 只在代码导出时作为最后一级兜底，不抢原生定位。
 * 识别不到组件的点击记为坐标步（needsLocator=true），界面标「需补定位」。
 * 密码输入不记明文，inputText 存变量占位 {@link #PASSWORD_PLACEHOLDER}。
 */
final class FlowStep {
    static final String ACTION_CLICK = "click";
    static final String ACTION_LONG_CLICK = "long_click";
    static final String ACTION_SCROLL = "scroll";
    static final String ACTION_INPUT = "input";
    static final String ACTION_BACK = "back";
    static final String ACTION_LAUNCH = "launch";
    static final String ACTION_WAIT = "wait";
    static final String ACTION_SWIPE = "swipe";
    static final String ACTION_ASSERT = "assert";
    static final String ACTION_SCREENSHOT = "screenshot";
    static final String ACTION_IME_ENTER = "ime_enter";

    static final String LOC_TEXT = "text";
    static final String LOC_TEXT_STARTS = "text_starts_with";
    static final String LOC_TEXT_CONTAINS = "text_contains";
    static final String LOC_DESCRIPTION = "description";
    static final String LOC_RESOURCE_ID = "resource_id";
    static final String LOC_NONE = "none";
    static final String SPACE_APP_WINDOW = "app_window";
    static final String SPACE_DISPLAY = "display";

    /** 一条候选定位；顺序即尝试优先级，不去重时导出/回放都按此顺序走。 */
    static final class Candidate {
        String mode = LOC_NONE;
        String value = "";

        Candidate() {
        }

        Candidate(String mode, String value) {
            this.mode = mode == null ? LOC_NONE : mode;
            this.value = value == null ? "" : value;
        }

        Candidate copy() {
            return new Candidate(mode, value);
        }

        boolean usable() {
            return isLocatorUsable(mode, value);
        }
    }

    static final String PASSWORD_PLACEHOLDER = "${password}";
    /** 启动应用后，给“允许打开其他应用”等系统确认留出的默认等待。 */
    static final String LAUNCH_APPROVAL_WAIT_MS = "3000";
    static final String LAUNCH_APPROVAL_WAIT_NAME = "等待同意打开 APP";

    String id = "";
    String name = "";
    String action = ACTION_CLICK;
    String locatorMode = LOC_NONE;
    String locatorValue = "";
    /** 多候选定位（含首项）；旧流程为空时由 primary/resourceId/description 推导。 */
    ArrayList<Candidate> candidates = new ArrayList<>();
    /** 锚点兜底：点击锚点内部的比例位置。 */
    String anchorMode = LOC_NONE;
    String anchorValue = "";
    float anchorXRatio = 0.5f;
    float anchorYRatio = 0.5f;
    /** 应用窗口比例兜底；旧流程为 -1 时回退到 pixel bounds。 */
    float coordinateXRatio = -1f;
    float coordinateYRatio = -1f;
    String coordinateSpace = SPACE_APP_WINDOW;
    String referenceOrientation = "";
    /** 点击后等待此元素出现，用于确认动作真的打开了目标页面。 */
    String validateMode = LOC_NONE;
    String validateValue = "";
    int validateTimeoutMs = 1500;
    /** 录制时给出的默认定位，编辑弹窗里作「默认：…」提示。 */
    String defaultLocatorMode = LOC_NONE;
    String defaultLocatorValue = "";
    String componentName = "";
    String description = "";
    String resourceId = "";
    String className = "";
    String packageName = "";
    int left;
    int top;
    int right;
    int bottom;
    /** 输入内容；密码步为变量占位，永不存明文。滑动步存方向与距离说明。 */
    String inputText = "";
    String note = "";
    boolean enabled = true;
    boolean needsLocator;
    long createdAt;

    FlowStep copy() {
        FlowStep s = new FlowStep();
        s.id = id;
        s.name = name;
        s.action = action;
        s.locatorMode = locatorMode;
        s.locatorValue = locatorValue;
        s.candidates = new ArrayList<>();
        for (Candidate candidate : candidates) {
            s.candidates.add(candidate.copy());
        }
        s.anchorMode = anchorMode;
        s.anchorValue = anchorValue;
        s.anchorXRatio = anchorXRatio;
        s.anchorYRatio = anchorYRatio;
        s.coordinateXRatio = coordinateXRatio;
        s.coordinateYRatio = coordinateYRatio;
        s.coordinateSpace = coordinateSpace;
        s.referenceOrientation = referenceOrientation;
        s.validateMode = validateMode;
        s.validateValue = validateValue;
        s.validateTimeoutMs = validateTimeoutMs;
        s.defaultLocatorMode = defaultLocatorMode;
        s.defaultLocatorValue = defaultLocatorValue;
        s.componentName = componentName;
        s.description = description;
        s.resourceId = resourceId;
        s.className = className;
        s.packageName = packageName;
        s.left = left;
        s.top = top;
        s.right = right;
        s.bottom = bottom;
        s.inputText = inputText;
        s.note = note;
        s.enabled = enabled;
        s.needsLocator = needsLocator;
        s.createdAt = createdAt;
        return s;
    }

    String boundsText() {
        return "[" + left + "," + top + "][" + right + "," + bottom + "]";
    }

    boolean hasBounds() {
        return right > left && bottom > top;
    }

    static boolean isLocatorUsable(String mode, String value) {
        return mode != null && !mode.isEmpty() && !LOC_NONE.equals(mode)
                && value != null && !value.isEmpty();
    }

    /** 添加候选并去重；primary 仍保留用于旧界面/JSON 兼容。 */
    void addCandidate(String mode, String value) {
        if (!isLocatorUsable(mode, value)) {
            return;
        }
        for (Candidate candidate : candidates) {
            if (mode.equals(candidate.mode) && value.equals(candidate.value)) {
                return;
            }
        }
        candidates.add(new Candidate(mode, value));
    }

    /**
     * 当前应尝试的候选：优先多候选，再补旧字段（primary/resourceId/description）。
     * 旧流程不写 candidates 时也能得到资源 ID/描述/文本兜底。
     */
    List<Candidate> effectiveCandidates() {
        ArrayList<Candidate> result = new ArrayList<>();
        addUnique(result, locatorMode, locatorValue);
        for (Candidate candidate : candidates) {
            addUnique(result, candidate.mode, candidate.value);
        }
        addUnique(result, LOC_DESCRIPTION, description);
        addUnique(result, LOC_RESOURCE_ID, resourceId);
        result.sort((left, right) -> Integer.compare(
                candidatePriority(left.mode), candidatePriority(right.mode)));
        return result;
    }

    /**
     * 把已有流程统一提升到稳定定位：资源 ID > 无障碍描述 > 文本。
     * 录制的首选与旧 JSON 的加载都走这里，避免旧流程继续先试文本。
     */
    void normalizeStableLocator() {
        ArrayList<Candidate> ordered = new ArrayList<>(effectiveCandidates());
        candidates = ordered;
        if (!ordered.isEmpty()) {
            locatorMode = ordered.get(0).mode;
            locatorValue = ordered.get(0).value;
        }
    }

    static int candidatePriority(String mode) {
        if (LOC_RESOURCE_ID.equals(mode)) {
            return 0;
        }
        if (LOC_DESCRIPTION.equals(mode)) {
            return 1;
        }
        if (LOC_TEXT.equals(mode) || LOC_TEXT_STARTS.equals(mode)
                || LOC_TEXT_CONTAINS.equals(mode)) {
            return 2;
        }
        return 3;
    }

    private static void addUnique(List<Candidate> result, String mode, String value) {
        if (!isLocatorUsable(mode, value)) {
            return;
        }
        for (Candidate candidate : result) {
            if (mode.equals(candidate.mode) && value.equals(candidate.value)) {
                return;
            }
        }
        result.add(new Candidate(mode, value));
    }

    boolean hasAnchor() {
        return isLocatorUsable(anchorMode, anchorValue);
    }

    boolean hasCoordinateFallback() {
        return coordinateXRatio >= 0f && coordinateXRatio <= 1f
                && coordinateYRatio >= 0f && coordinateYRatio <= 1f;
    }

    boolean hasValidation() {
        return isLocatorUsable(validateMode, validateValue);
    }

    static String locatorModeLabel(String mode) {
        switch (mode == null ? "" : mode) {
            case LOC_TEXT:
                return "文本";
            case LOC_TEXT_STARTS:
                return "文本开头";
            case LOC_TEXT_CONTAINS:
                return "文本包含";
            case LOC_DESCRIPTION:
                return "描述";
            case LOC_RESOURCE_ID:
                return "资源 ID";
            default:
                return "无定位";
        }
    }

    static String actionLabel(String action) {
        switch (action == null ? "" : action) {
            case ACTION_CLICK:
                return "点击";
            case ACTION_LONG_CLICK:
                return "长按";
            case ACTION_SCROLL:
                return "滑动";
            case ACTION_INPUT:
                return "输入";
            case ACTION_BACK:
                return "返回";
            case ACTION_LAUNCH:
                return "启动应用";
            case ACTION_WAIT:
                return "等待";
            case ACTION_SWIPE:
                return "滑动";
            case ACTION_ASSERT:
                return "断言";
            case ACTION_SCREENSHOT:
                return "截图";
            case ACTION_IME_ENTER:
                return "回车";
            default:
                return action == null ? "" : action;
        }
    }

    /**
     * 默认定位规则：resource-id → Accessibility ID（content-desc）→ 文本兜底。
     * 文本带动态数字尾巴（如「全部 128」）时改用文本开头 + 去尾巴。
     *
     * @return {mode, value}
     */
    static String[] defaultLocator(String text, String description, String resourceId) {
        String t = text == null ? "" : text.trim();
        String d = description == null ? "" : description.trim();
        String r = resourceId == null ? "" : resourceId.trim();
        if (!r.isEmpty()) {
            return new String[]{LOC_RESOURCE_ID, r};
        }
        if (!d.isEmpty()) {
            return new String[]{LOC_DESCRIPTION, d};
        }
        if (!t.isEmpty()) {
            String head = stripDynamicTail(t);
            if (!head.equals(t) && !head.isEmpty()) {
                return new String[]{LOC_TEXT_STARTS, head};
            }
            return new String[]{LOC_TEXT, t};
        }
        return new String[]{LOC_NONE, ""};
    }

    /**
     * 输入框默认定位不使用当前输入值（录制时它正是刚输入的内容，回放时通常为空）。
     * 优先资源 ID，其次 Accessibility ID（content-desc）；都没有时保持 LOC_NONE。
     */
    static String[] defaultInputLocator(String description, String resourceId) {
        String d = description == null ? "" : description.trim();
        String r = resourceId == null ? "" : resourceId.trim();
        if (!r.isEmpty()) {
            return new String[]{LOC_RESOURCE_ID, r};
        }
        if (!d.isEmpty()) {
            return new String[]{LOC_DESCRIPTION, d};
        }
        return new String[]{LOC_NONE, ""};
    }

    /** 启动应用后自动追加的等待步，专门覆盖系统确认打开应用的几秒人工操作。 */
    static FlowStep launchApprovalWait(String packageName) {
        FlowStep wait = new FlowStep();
        wait.action = ACTION_WAIT;
        wait.name = LAUNCH_APPROVAL_WAIT_NAME;
        wait.packageName = packageName == null ? "" : packageName;
        wait.inputText = LAUNCH_APPROVAL_WAIT_MS;
        return wait;
    }

    /** 去掉文本尾部的动态数字与分隔符，如「全部 128」→「全部」、「消息(3)」→「消息」。 */
    static String stripDynamicTail(String text) {
        String s = text.trim();
        int end = s.length();
        while (end > 0) {
            char c = s.charAt(end - 1);
            if (Character.isDigit(c) || c == ' ' || c == '(' || c == ')' || c == '（' || c == '）'
                    || c == ':' || c == '：' || c == '·' || c == '-' || c == '+') {
                end--;
            } else {
                break;
            }
        }
        // 只有确实去掉了数字才算动态尾巴，避免把「全部」本身误判。
        boolean removedDigit = false;
        for (int i = end; i < s.length(); i++) {
            if (Character.isDigit(s.charAt(i))) {
                removedDigit = true;
                break;
            }
        }
        return removedDigit ? s.substring(0, end).trim() : s;
    }

    /** 输入步的记录内容：密码框只存变量占位，普通输入存原文。 */
    static String recordedInput(boolean password, String text) {
        if (password) {
            return PASSWORD_PLACEHOLDER;
        }
        return text == null ? "" : text;
    }

    /** 普通输入一键转变量：把当前内容换成 ${name} 占位。 */
    static String toVariable(String variableName) {
        String name = variableName == null ? "" : variableName.trim();
        if (name.isEmpty()) {
            name = "input";
        }
        return "${" + name + "}";
    }

    static boolean isVariable(String value) {
        return value != null && value.startsWith("${") && value.endsWith("}")
                && value.length() > 3;
    }
}
