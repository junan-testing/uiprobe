package com.jobmate.uiprobe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 流程 JSON 序列化 / 反序列化。无第三方库，手写最小 JSON 读写，
 * 纯逻辑可单元测试。格式带 version 字段，便于后续迁移。
 */
final class FlowJson {
    static final int FORMAT_VERSION = 1;

    private FlowJson() {
    }

    static String flowsToJson(List<Flow> flows) {
        StringBuilder out = new StringBuilder();
        out.append("{\"version\":").append(FORMAT_VERSION).append(",\"flows\":[");
        for (int i = 0; i < flows.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            appendFlow(out, flows.get(i));
        }
        out.append("]}");
        return out.toString();
    }

    static String flowToJson(Flow flow) {
        StringBuilder out = new StringBuilder();
        out.append("{\"version\":").append(FORMAT_VERSION).append(",\"flow\":");
        appendFlow(out, flow);
        out.append('}');
        return out.toString();
    }

    private static void appendFlow(StringBuilder out, Flow flow) {
        out.append('{');
        appendString(out, "id", flow.id).append(',');
        appendString(out, "name", flow.name).append(',');
        appendString(out, "targetPackage", flow.targetPackage).append(',');
        out.append("\"createdAt\":").append(flow.createdAt).append(',');
        out.append("\"updatedAt\":").append(flow.updatedAt).append(',');
        out.append("\"steps\":[");
        for (int i = 0; i < flow.steps.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            appendStep(out, flow.steps.get(i));
        }
        out.append("]}");
    }

    private static void appendStep(StringBuilder out, FlowStep s) {
        out.append('{');
        appendString(out, "id", s.id).append(',');
        appendString(out, "name", s.name).append(',');
        appendString(out, "action", s.action).append(',');
        appendString(out, "locatorMode", s.locatorMode).append(',');
        appendString(out, "locatorValue", s.locatorValue).append(',');
        appendString(out, "defaultLocatorMode", s.defaultLocatorMode).append(',');
        appendString(out, "defaultLocatorValue", s.defaultLocatorValue).append(',');
        appendString(out, "componentName", s.componentName).append(',');
        appendString(out, "description", s.description).append(',');
        appendString(out, "resourceId", s.resourceId).append(',');
        appendString(out, "className", s.className).append(',');
        appendString(out, "packageName", s.packageName).append(',');
        out.append("\"bounds\":[").append(s.left).append(',').append(s.top).append(',')
                .append(s.right).append(',').append(s.bottom).append("],");
        appendString(out, "inputText", s.inputText).append(',');
        appendString(out, "note", s.note).append(',');
        out.append("\"enabled\":").append(s.enabled).append(',');
        out.append("\"needsLocator\":").append(s.needsLocator).append(',');
        out.append("\"createdAt\":").append(s.createdAt);
        out.append('}');
    }

    private static StringBuilder appendString(StringBuilder out, String key, String value) {
        out.append('"').append(key).append("\":");
        appendQuoted(out, value == null ? "" : value);
        return out;
    }

    static void appendQuoted(StringBuilder out, String value) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    out.append("\\\"");
                    break;
                case '\\':
                    out.append("\\\\");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
            }
        }
        out.append('"');
    }

    // ---------- 解析 ----------

    static List<Flow> flowsFromJson(String json) {
        ArrayList<Flow> flows = new ArrayList<>();
        Object root = new Parser(json).parseValue();
        if (root instanceof Map) {
            Object list = ((Map<?, ?>) root).get("flows");
            if (list instanceof List) {
                for (Object item : (List<?>) list) {
                    Flow flow = flowFromMap(item);
                    if (flow != null) {
                        flows.add(flow);
                    }
                }
            }
        }
        return flows;
    }

    static Flow flowFromJson(String json) {
        Object root = new Parser(json).parseValue();
        if (root instanceof Map) {
            Object flow = ((Map<?, ?>) root).get("flow");
            if (flow != null) {
                return flowFromMap(flow);
            }
            return flowFromMap(root);
        }
        return null;
    }

    private static Flow flowFromMap(Object value) {
        if (!(value instanceof Map)) {
            return null;
        }
        Map<?, ?> map = (Map<?, ?>) value;
        Flow flow = new Flow();
        flow.id = string(map, "id");
        flow.name = string(map, "name");
        flow.targetPackage = string(map, "targetPackage");
        flow.createdAt = number(map, "createdAt");
        flow.updatedAt = number(map, "updatedAt");
        Object steps = map.get("steps");
        if (steps instanceof List) {
            for (Object item : (List<?>) steps) {
                FlowStep step = stepFromMap(item);
                if (step != null) {
                    flow.steps.add(step);
                }
            }
        }
        return flow;
    }

    private static FlowStep stepFromMap(Object value) {
        if (!(value instanceof Map)) {
            return null;
        }
        Map<?, ?> map = (Map<?, ?>) value;
        FlowStep s = new FlowStep();
        s.id = string(map, "id");
        s.name = string(map, "name");
        s.action = string(map, "action");
        if (s.action.isEmpty()) {
            s.action = FlowStep.ACTION_CLICK;
        }
        s.locatorMode = string(map, "locatorMode");
        s.locatorValue = string(map, "locatorValue");
        s.defaultLocatorMode = string(map, "defaultLocatorMode");
        s.defaultLocatorValue = string(map, "defaultLocatorValue");
        s.componentName = string(map, "componentName");
        s.description = string(map, "description");
        s.resourceId = string(map, "resourceId");
        s.className = string(map, "className");
        s.packageName = string(map, "packageName");
        Object bounds = map.get("bounds");
        if (bounds instanceof List) {
            List<?> list = (List<?>) bounds;
            if (list.size() == 4) {
                s.left = (int) toLong(list.get(0));
                s.top = (int) toLong(list.get(1));
                s.right = (int) toLong(list.get(2));
                s.bottom = (int) toLong(list.get(3));
            }
        }
        s.inputText = string(map, "inputText");
        s.note = string(map, "note");
        s.enabled = !Boolean.FALSE.equals(map.get("enabled"));
        s.needsLocator = Boolean.TRUE.equals(map.get("needsLocator"));
        s.createdAt = number(map, "createdAt");
        return s;
    }

    private static String string(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value instanceof String ? (String) value : "";
    }

    private static long number(Map<?, ?> map, String key) {
        return toLong(map.get(key));
    }

    private static long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return 0L;
    }

    /** 最小 JSON 解析器：对象 / 数组 / 字符串 / 数字 / 布尔 / null。 */
    private static final class Parser {
        private final String text;
        private int pos;

        Parser(String text) {
            this.text = text == null ? "" : text;
        }

        Object parseValue() {
            skipWhitespace();
            if (pos >= text.length()) {
                return null;
            }
            char c = text.charAt(pos);
            if (c == '{') {
                return parseObject();
            }
            if (c == '[') {
                return parseArray();
            }
            if (c == '"') {
                return parseString();
            }
            if (c == 't' || c == 'f') {
                return parseBoolean();
            }
            if (c == 'n') {
                pos += 4;
                return null;
            }
            return parseNumber();
        }

        private Map<String, Object> parseObject() {
            LinkedHashMap<String, Object> map = new LinkedHashMap<>();
            pos++;
            skipWhitespace();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (pos < text.length()) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                if (peek(':')) {
                    pos++;
                }
                map.put(key, parseValue());
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                    continue;
                }
                if (peek('}')) {
                    pos++;
                }
                break;
            }
            return map;
        }

        private List<Object> parseArray() {
            ArrayList<Object> list = new ArrayList<>();
            pos++;
            skipWhitespace();
            if (peek(']')) {
                pos++;
                return list;
            }
            while (pos < text.length()) {
                list.add(parseValue());
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                    continue;
                }
                if (peek(']')) {
                    pos++;
                }
                break;
            }
            return list;
        }

        private String parseString() {
            StringBuilder out = new StringBuilder();
            if (peek('"')) {
                pos++;
            }
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') {
                    break;
                }
                if (c == '\\' && pos < text.length()) {
                    char esc = text.charAt(pos++);
                    switch (esc) {
                        case 'n':
                            out.append('\n');
                            break;
                        case 'r':
                            out.append('\r');
                            break;
                        case 't':
                            out.append('\t');
                            break;
                        case 'u':
                            if (pos + 4 <= text.length()) {
                                try {
                                    out.append((char) Integer.parseInt(
                                            text.substring(pos, pos + 4), 16));
                                } catch (NumberFormatException ignored) {
                                    // 坏转义跳过，不让整份流程读不出来。
                                }
                                pos += 4;
                            }
                            break;
                        default:
                            out.append(esc);
                    }
                } else {
                    out.append(c);
                }
            }
            return out.toString();
        }

        private Boolean parseBoolean() {
            if (text.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            pos += 5;
            return Boolean.FALSE;
        }

        private Number parseNumber() {
            int start = pos;
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (Character.isDigit(c) || c == '-' || c == '+' || c == '.'
                        || c == 'e' || c == 'E') {
                    pos++;
                } else {
                    break;
                }
            }
            if (start == pos) {
                pos++;
                return 0L;
            }
            String raw = text.substring(start, pos);
            try {
                return Long.parseLong(raw);
            } catch (NumberFormatException e) {
                try {
                    return Double.parseDouble(raw);
                } catch (NumberFormatException ignored) {
                    return 0L;
                }
            }
        }

        private boolean peek(char c) {
            return pos < text.length() && text.charAt(pos) == c;
        }

        private void skipWhitespace() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
        }
    }
}
