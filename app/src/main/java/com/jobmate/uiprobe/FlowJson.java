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
    static final int FORMAT_VERSION = 2;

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
        appendString(out, "folderId", flow.folderId).append(',');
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
        out.append("\"candidates\":");
        appendCandidates(out, s.candidates);
        out.append(',');
        appendString(out, "anchorMode", s.anchorMode).append(',');
        appendString(out, "anchorValue", s.anchorValue).append(',');
        out.append("\"anchorXRatio\":").append(s.anchorXRatio).append(',');
        out.append("\"anchorYRatio\":").append(s.anchorYRatio).append(',');
        out.append("\"coordinateXRatio\":").append(s.coordinateXRatio).append(',');
        out.append("\"coordinateYRatio\":").append(s.coordinateYRatio).append(',');
        appendString(out, "coordinateSpace", s.coordinateSpace).append(',');
        appendString(out, "referenceOrientation", s.referenceOrientation).append(',');
        appendString(out, "validateMode", s.validateMode).append(',');
        appendString(out, "validateValue", s.validateValue).append(',');
        out.append("\"validateTimeoutMs\":").append(s.validateTimeoutMs).append(',');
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
        out.append("\"params\":");
        appendParams(out, s.params);
        out.append(',');
        out.append("\"enabled\":").append(s.enabled).append(',');
        out.append("\"needsLocator\":").append(s.needsLocator).append(',');
        out.append("\"createdAt\":").append(s.createdAt);
        out.append('}');
    }

    private static void appendCandidates(StringBuilder out,
                                         List<FlowStep.Candidate> candidates) {
        out.append('[');
        for (int i = 0; i < candidates.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            FlowStep.Candidate candidate = candidates.get(i);
            out.append('{');
            appendString(out, "mode", candidate.mode).append(',');
            appendString(out, "value", candidate.value);
            out.append('}');
        }
        out.append(']');
    }

    private static void appendParams(StringBuilder out, Map<String, String> params) {
        out.append('{');
        boolean first = true;
        if (params != null) {
            for (Map.Entry<String, String> entry : params.entrySet()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                appendString(out, entry.getKey(), entry.getValue());
            }
        }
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
        flow.folderId = string(map, "folderId");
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
        Object candidateList = map.get("candidates");
        if (candidateList instanceof List) {
            for (Object item : (List<?>) candidateList) {
                if (item instanceof Map) {
                    Map<?, ?> candidate = (Map<?, ?>) item;
                    s.addCandidate(string(candidate, "mode"), string(candidate, "value"));
                }
            }
        }
        if (!FlowStep.isLocatorUsable(s.locatorMode, s.locatorValue)
                && !s.candidates.isEmpty()) {
            FlowStep.Candidate first = s.candidates.get(0);
            s.locatorMode = first.mode;
            s.locatorValue = first.value;
        }
        s.anchorMode = string(map, "anchorMode");
        s.anchorValue = string(map, "anchorValue");
        s.anchorXRatio = floatNumber(map, "anchorXRatio", 0.5f);
        s.anchorYRatio = floatNumber(map, "anchorYRatio", 0.5f);
        s.coordinateXRatio = floatNumber(map, "coordinateXRatio", -1f);
        s.coordinateYRatio = floatNumber(map, "coordinateYRatio", -1f);
        s.coordinateSpace = string(map, "coordinateSpace");
        if (s.coordinateSpace.isEmpty()) {
            s.coordinateSpace = FlowStep.SPACE_APP_WINDOW;
        }
        s.referenceOrientation = string(map, "referenceOrientation");
        s.validateMode = string(map, "validateMode");
        s.validateValue = string(map, "validateValue");
        s.validateTimeoutMs = (int) number(map, "validateTimeoutMs");
        if (s.validateTimeoutMs <= 0) {
            s.validateTimeoutMs = 1500;
        }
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
        Object params = map.get("params");
        if (params instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) params).entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    continue;
                }
                String key = String.valueOf(entry.getKey());
                String paramValue = String.valueOf(entry.getValue());
                s.setParam(key, paramValue);
            }
        }
        s.enabled = !Boolean.FALSE.equals(map.get("enabled"));
        s.needsLocator = Boolean.TRUE.equals(map.get("needsLocator"));
        s.createdAt = number(map, "createdAt");
        // 旧版坐标点击是 action=click + bounds/比例；没有语义定位时升级为独立动作，
        // 编辑器只展示坐标字段。
        if (FlowStep.ACTION_CLICK.equals(s.action)
                && s.effectiveCandidates().isEmpty()
                && (s.hasCoordinateFallback() || s.hasBounds())) {
            s.action = FlowStep.ACTION_CLICK_COORD;
        }
        s.normalizeStableLocator();
        return s;
    }

    static String string(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value instanceof String ? (String) value : "";
    }

    static long number(Map<?, ?> map, String key) {
        return toLong(map.get(key));
    }

    static float floatNumber(Map<?, ?> map, String key, float fallback) {
        Object value = map.get(key);
        return value instanceof Number ? ((Number) value).floatValue() : fallback;
    }

    private static long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return 0L;
    }


    // ---------- 工作流 / 定时任务 / 回放记录（v2.1.0） ----------

    static String workflowsToJson(List<Workflow> workflows) {
        StringBuilder out = new StringBuilder();
        out.append("{\"version\":").append(FORMAT_VERSION).append(",\"workflows\":[");
        for (int i = 0; i < workflows.size(); i++) {
            if (i > 0) out.append(',');
            Workflow w = workflows.get(i);
            out.append('{');
            appendString(out, "id", w.id).append(',');
            appendString(out, "name", w.name).append(',');
            out.append("\"createdAt\":").append(w.createdAt).append(',');
            out.append("\"updatedAt\":").append(w.updatedAt).append(',');
            out.append("\"flowIds\":[");
            for (int j = 0; j < w.flowIds.size(); j++) {
                if (j > 0) out.append(',');
                appendQuoted(out, w.flowIds.get(j));
            }
            out.append("]}");
        }
        out.append("]}");
        return out.toString();
    }

    static List<Workflow> workflowsFromJson(String json) {
        ArrayList<Workflow> result = new ArrayList<>();
        Object root = new Parser(json).parseValue();
        if (root instanceof Map) {
            Object list = ((Map<?, ?>) root).get("workflows");
            if (list instanceof List) {
                for (Object item : (List<?>) list) {
                    if (!(item instanceof Map)) continue;
                    Map<?, ?> map = (Map<?, ?>) item;
                    Workflow w = new Workflow();
                    w.id = string(map, "id");
                    w.name = string(map, "name");
                    w.createdAt = number(map, "createdAt");
                    w.updatedAt = number(map, "updatedAt");
                    Object ids = map.get("flowIds");
                    if (ids instanceof List) {
                        for (Object id : (List<?>) ids) {
                            if (id instanceof String) w.flowIds.add((String) id);
                        }
                    }
                    result.add(w);
                }
            }
        }
        return result;
    }

    // ---------- 流程文件夹 ----------

    static String foldersToJson(List<FlowFolder> folders) {
        StringBuilder out = new StringBuilder();
        out.append("{\"version\":").append(FORMAT_VERSION).append(",\"folders\":[");
        for (int i = 0; i < folders.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            FlowFolder f = folders.get(i);
            out.append('{');
            appendString(out, "id", f.id).append(',');
            appendString(out, "name", f.name).append(',');
            out.append("\"createdAt\":").append(f.createdAt).append(',');
            out.append("\"updatedAt\":").append(f.updatedAt);
            out.append('}');
        }
        out.append("]}");
        return out.toString();
    }

    static List<FlowFolder> foldersFromJson(String json) {
        ArrayList<FlowFolder> result = new ArrayList<>();
        Object root = new Parser(json).parseValue();
        if (root instanceof Map) {
            Object list = ((Map<?, ?>) root).get("folders");
            if (list instanceof List) {
                for (Object item : (List<?>) list) {
                    if (!(item instanceof Map)) {
                        continue;
                    }
                    Map<?, ?> map = (Map<?, ?>) item;
                    FlowFolder folder = new FlowFolder();
                    folder.id = string(map, "id");
                    folder.name = string(map, "name");
                    folder.createdAt = number(map, "createdAt");
                    folder.updatedAt = number(map, "updatedAt");
                    if (!folder.id.isEmpty()) {
                        result.add(folder);
                    }
                }
            }
        }
        return result;
    }

    static String schedulesToJson(List<ScheduleTask> tasks) {
        StringBuilder out = new StringBuilder();
        out.append("{\"version\":").append(FORMAT_VERSION).append(",\"schedules\":[");
        for (int i = 0; i < tasks.size(); i++) {
            if (i > 0) out.append(',');
            ScheduleTask t = tasks.get(i);
            out.append('{');
            appendString(out, "id", t.id).append(',');
            appendString(out, "targetType", t.targetType).append(',');
            appendString(out, "targetId", t.targetId).append(',');
            appendString(out, "targetName", t.targetName).append(',');
            appendString(out, "mode", t.mode).append(',');
            out.append("\"triggerAt\":").append(t.triggerAt).append(',');
            out.append("\"hour\":").append(t.hour).append(',');
            out.append("\"minute\":").append(t.minute).append(',');
            out.append("\"intervalMinutes\":").append(t.intervalMinutes).append(',');
            out.append("\"enabled\":").append(t.enabled).append(',');
            out.append("\"createdAt\":").append(t.createdAt).append(',');
            out.append("\"lastRunAt\":").append(t.lastRunAt).append(',');
            appendString(out, "lastResult", t.lastResult);
            out.append('}');
        }
        out.append("]}");
        return out.toString();
    }

    static List<ScheduleTask> schedulesFromJson(String json) {
        ArrayList<ScheduleTask> result = new ArrayList<>();
        Object root = new Parser(json).parseValue();
        if (root instanceof Map) {
            Object list = ((Map<?, ?>) root).get("schedules");
            if (list instanceof List) {
                for (Object item : (List<?>) list) {
                    if (!(item instanceof Map)) continue;
                    Map<?, ?> map = (Map<?, ?>) item;
                    ScheduleTask t = new ScheduleTask();
                    t.id = string(map, "id");
                    t.targetType = string(map, "targetType");
                    t.targetId = string(map, "targetId");
                    t.targetName = string(map, "targetName");
                    t.mode = string(map, "mode");
                    if (t.mode.isEmpty()) t.mode = ScheduleTask.MODE_ONCE;
                    t.triggerAt = number(map, "triggerAt");
                    t.hour = (int) number(map, "hour");
                    t.minute = (int) number(map, "minute");
                    t.intervalMinutes = (int) number(map, "intervalMinutes");
                    if (t.intervalMinutes < 1) t.intervalMinutes = 60;
                    t.enabled = !Boolean.FALSE.equals(map.get("enabled"));
                    t.createdAt = number(map, "createdAt");
                    t.lastRunAt = number(map, "lastRunAt");
                    t.lastResult = string(map, "lastResult");
                    result.add(t);
                }
            }
        }
        return result;
    }

    static String variablesToJson(List<FlowVariable> variables) {
        StringBuilder out = new StringBuilder();
        out.append("{\"version\":").append(FORMAT_VERSION).append(",\"variables\":[");
        for (int i = 0; i < variables.size(); i++) {
            if (i > 0) out.append(',');
            FlowVariable v = variables.get(i);
            out.append('{');
            appendString(out, "id", v.id).append(',');
            appendString(out, "name", v.name).append(',');
            appendString(out, "value", v.value).append(',');
            out.append("\"createdAt\":").append(v.createdAt).append(',');
            out.append("\"updatedAt\":").append(v.updatedAt);
            out.append('}');
        }
        out.append("]}");
        return out.toString();
    }

    static List<FlowVariable> variablesFromJson(String json) {
        ArrayList<FlowVariable> result = new ArrayList<>();
        Object root = new Parser(json).parseValue();
        if (root instanceof Map) {
            Object list = ((Map<?, ?>) root).get("variables");
            if (list instanceof List) {
                for (Object item : (List<?>) list) {
                    if (!(item instanceof Map)) continue;
                    Map<?, ?> map = (Map<?, ?>) item;
                    FlowVariable v = new FlowVariable();
                    v.id = string(map, "id");
                    v.name = string(map, "name");
                    v.value = string(map, "value");
                    v.createdAt = number(map, "createdAt");
                    v.updatedAt = number(map, "updatedAt");
                    if (!v.name.isEmpty()) {
                        result.add(v);
                    }
                }
            }
        }
        return result;
    }

    /** 回放记录：标题 + 时间 + 每步结果行，只保留最近一份。 */
    static String replayRecordToJson(String title, long at, List<String> lines) {
        StringBuilder out = new StringBuilder();
        out.append('{');
        appendString(out, "title", title).append(',');
        out.append("\"at\":").append(at).append(',');
        out.append("\"lines\":[");
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) out.append(',');
            appendQuoted(out, lines.get(i));
        }
        out.append("]}");
        return out.toString();
    }

    /** 最小 JSON 解析器：对象 / 数组 / 字符串 / 数字 / 布尔 / null。 */
    static final class Parser {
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
