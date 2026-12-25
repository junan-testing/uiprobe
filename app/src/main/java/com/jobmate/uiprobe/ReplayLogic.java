package com.jobmate.uiprobe;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 回放纯逻辑：定位匹配、变量解析、滑动/等待参数解析。可单元测试，
 * 不依赖 Android。节点查找与手势执行在 ReplayEngine。
 */
final class ReplayLogic {
    private ReplayLogic() {
    }

    /**
     * 五种定位方式匹配一个节点的文本/描述/资源 ID。
     * 文本类先 trim 再比；资源 ID 支持只写短名（btn_login 匹配
     * com.demo:id/btn_login）。
     */
    static boolean matches(String mode, String value, String text,
                           String description, String resourceId) {
        String expected = value == null ? "" : value.trim();
        if (expected.isEmpty() || mode == null) {
            return false;
        }
        String nodeText = text == null ? "" : text.trim();
        String nodeDesc = description == null ? "" : description.trim();
        String nodeId = resourceId == null ? "" : resourceId.trim();
        switch (mode) {
            case FlowStep.LOC_TEXT:
                return nodeText.equals(expected);
            case FlowStep.LOC_TEXT_STARTS:
                return nodeText.startsWith(expected);
            case FlowStep.LOC_TEXT_CONTAINS:
                return nodeText.contains(expected);
            case FlowStep.LOC_DESCRIPTION:
                return nodeDesc.equals(expected);
            case FlowStep.LOC_RESOURCE_ID:
                return nodeId.equals(expected) || nodeId.endsWith("/" + expected)
                        || nodeId.endsWith(":id/" + expected);
            default:
                return false;
        }
    }

    /** 变量占位 ${name} 的变量名；不是变量返回空串。 */
    static String variableName(String value) {
        if (!FlowStep.isVariable(value)) {
            return "";
        }
        return value.substring(2, value.length() - 1).trim();
    }

    /** 步骤序列里需要回放前收集的变量名（去重、保序）。 */
    static List<String> neededVariables(List<FlowStep> steps) {
        Set<String> names = new LinkedHashSet<>();
        for (FlowStep step : steps) {
            if (step.enabled && FlowStep.ACTION_INPUT.equals(step.action)) {
                String name = variableName(step.inputText);
                if (!name.isEmpty()) {
                    names.add(name);
                }
            }
        }
        return new ArrayList<>(names);
    }

    /**
     * 回放前补齐启动应用后的确认等待。
     * 新录制的流程已经带有等待步；旧流程在这里补一条临时等待，不修改已保存的流程数据。
     */
    static List<FlowStep> withLaunchWaits(List<FlowStep> source) {
        ArrayList<FlowStep> result = new ArrayList<>();
        if (source == null) {
            return result;
        }
        for (int i = 0; i < source.size(); i++) {
            FlowStep step = source.get(i);
            result.add(step);
            if (!FlowStep.ACTION_LAUNCH.equals(step.action)) {
                continue;
            }
            FlowStep next = i + 1 < source.size() ? source.get(i + 1) : null;
            if (next != null && FlowStep.ACTION_WAIT.equals(next.action)) {
                continue;
            }
            String packageName = !step.inputText.isEmpty() ? step.inputText : step.packageName;
            result.add(FlowStep.launchApprovalWait(packageName));
        }
        return result;
    }

    /** 解析输入内容：变量从 values 取，缺失返回 null（调用方需提示输入）。 */
    static String resolveInput(String inputText, Map<String, String> values) {
        String name = variableName(inputText);
        if (name.isEmpty()) {
            return inputText == null ? "" : inputText;
        }
        return values == null ? null : values.get(name);
    }

    static boolean isPasswordVariable(String inputText) {
        return "password".equals(variableName(inputText));
    }

    /** 等待步时长：inputText 存毫秒数字，解析失败默认 1000，上限 60 秒。 */
    static long waitMs(FlowStep step) {
        try {
            long ms = Long.parseLong(step.inputText.trim());
            return Math.max(0, Math.min(60_000, ms));
        } catch (RuntimeException e) {
            return 1000;
        }
    }

    /** 每步找元素的默认超时（毫秒）。 */
    static final long STEP_TIMEOUT_MS = 8000;

    /**
     * 滑动参数：从录制说明（如「向上滑动约 600px」）解析方向与距离。
     * @return {dx, dy} 手指移动向量；解析不出方向默认向上滑 600。
     */
    static int[] swipeVector(String note) {
        String s = note == null ? "" : note;
        int distance = 600;
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isDigit(c)) {
                digits.append(c);
            } else if (digits.length() > 0) {
                break;
            }
        }
        if (digits.length() > 0) {
            try {
                distance = Math.max(100, Math.min(2000, Integer.parseInt(digits.toString())));
            } catch (NumberFormatException ignored) {
                // 用默认值。
            }
        }
        if (s.contains("向下") || s.contains("下")) {
            return new int[]{0, distance};
        }
        if (s.contains("向左") || s.contains("左")) {
            return new int[]{-distance, 0};
        }
        if (s.contains("向右") || s.contains("右")) {
            return new int[]{distance, 0};
        }
        return new int[]{0, -distance};
    }

    /** 回放结果一行文案：✓/✗ + 步名 + 说明。 */
    static String resultLine(int index, FlowStep step, boolean ok, String detail) {
        StringBuilder line = new StringBuilder();
        line.append(ok ? "✓ " : "✗ ").append(index + 1).append(". ")
                .append(FlowStep.actionLabel(step.action)).append(" · ").append(step.name);
        if (detail != null && !detail.isEmpty()) {
            line.append("（").append(detail).append("）");
        }
        return line.toString();
    }
}
