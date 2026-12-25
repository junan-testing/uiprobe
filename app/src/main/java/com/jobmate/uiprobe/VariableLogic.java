package com.jobmate.uiprobe;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 变量名校验、输入引用预览和批量重命名，纯逻辑可单测。 */
final class VariableLogic {
    static final String BUILTIN_PASSWORD = "password";
    static final int MAX_NAME_LENGTH = 40;

    static final class Check {
        boolean hasReference;
        boolean valid;
        boolean error;
        boolean warning;
        String name = "";
        String message = "";
        int highlightStart;
        int highlightEnd;
    }

    private VariableLogic() {
    }

    static boolean isValidName(String name) {
        if (name == null || name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            return false;
        }
        char first = name.charAt(0);
        if (!(isAsciiLetter(first) || first == '_')) {
            return false;
        }
        for (int i = 1; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!(isAsciiLetter(c) || (c >= '0' && c <= '9') || c == '_')) {
                return false;
            }
        }
        return true;
    }

    static boolean isStorableName(String name) {
        return isValidName(name) && !isBuiltIn(name);
    }

    static boolean isBuiltIn(String name) {
        return BUILTIN_PASSWORD.equals(name);
    }

    static FlowVariable find(List<FlowVariable> variables, String name) {
        if (variables == null || name == null || name.isEmpty()) {
            return null;
        }
        for (FlowVariable variable : variables) {
            if (name.equals(variable.name)) {
                return variable;
            }
        }
        return null;
    }

    static FlowVariable findIgnoreCase(List<FlowVariable> variables, String name) {
        if (variables == null || name == null || name.isEmpty()) {
            return null;
        }
        for (FlowVariable variable : variables) {
            if (name.equalsIgnoreCase(variable.name)) {
                return variable;
            }
        }
        return null;
    }

    static Map<String, String> valueMap(List<FlowVariable> variables) {
        LinkedHashMap<String, String> map = new LinkedHashMap<>();
        if (variables != null) {
            for (FlowVariable variable : variables) {
                if (isStorableName(variable.name)) {
                    map.put(variable.name, variable.value == null ? "" : variable.value);
                }
            }
        }
        return map;
    }

    /** 检查输入框内容，返回预览与高亮范围。变量必须独占整段输入。 */
    static Check check(String input, List<FlowVariable> variables) {
        Check check = new Check();
        String text = input == null ? "" : input;
        int start = text.indexOf("${");
        if (start < 0) {
            check.message = "输入 ${变量名} 可引用变量；变量值在 设置 → 变量管理 维护。";
            return check;
        }
        check.hasReference = true;
        check.highlightStart = start;
        check.highlightEnd = text.length();
        if (!FlowStep.isVariable(text)) {
            check.error = true;
            check.message = "变量引用不完整；变量需要单独作为整段输入内容，例如 ${keyword}。";
            return check;
        }
        String name = text.substring(2, text.length() - 1);
        check.name = name;
        if (!name.equals(name.trim()) || !isValidName(name)) {
            check.error = true;
            check.message = "变量名只能使用英文字母、数字、下划线，且不能以数字开头。";
            return check;
        }
        if (isBuiltIn(name)) {
            check.valid = true;
            check.message = "预览：${password} = 回放时输入密码，不保存值。";
            return check;
        }
        FlowVariable variable = find(variables, name);
        if (variable == null) {
            check.error = true;
            check.message = "变量不存在：${" + name + "}。请到 设置 → 变量管理 创建。";
            return check;
        }
        check.valid = true;
        String value = variable.value == null ? "" : variable.value;
        if (value.isEmpty()) {
            check.warning = true;
            check.message = "预览：${" + name + "} = （空）";
        } else {
            check.message = "预览：${" + name + "} = " + value;
        }
        return check;
    }

    static int referenceCount(List<Flow> flows, String name) {
        int count = 0;
        if (flows == null || name == null || name.isEmpty()) {
            return 0;
        }
        for (Flow flow : flows) {
            for (FlowStep step : flow.steps) {
                if (FlowStep.ACTION_INPUT.equals(step.action)
                        && FlowStep.isVariable(step.inputText)
                        && name.equals(ReplayLogic.variableName(step.inputText))) {
                    count++;
                }
            }
        }
        return count;
    }

    static int renameReferences(List<Flow> flows, String oldName, String newName) {
        int count = 0;
        if (flows == null || oldName == null || newName == null || oldName.equals(newName)) {
            return 0;
        }
        for (Flow flow : flows) {
            boolean changed = false;
            for (FlowStep step : flow.steps) {
                if (FlowStep.ACTION_INPUT.equals(step.action)
                        && FlowStep.isVariable(step.inputText)
                        && oldName.equals(ReplayLogic.variableName(step.inputText))) {
                    step.inputText = FlowStep.toVariable(newName);
                    changed = true;
                    count++;
                }
            }
            if (changed) {
                flow.touch();
            }
        }
        return count;
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
    }
}
