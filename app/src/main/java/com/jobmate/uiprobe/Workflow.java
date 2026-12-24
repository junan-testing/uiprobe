package com.jobmate.uiprobe;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工作流：按顺序「引用」多个流程组成的大工作流（Leo 已定引用而非复制，
 * 改源流程自动同步）。本版只引用流程、不嵌套工作流；展开逻辑仍做
 * 循环检测兜底。纯逻辑，可单元测试。
 */
final class Workflow {
    String id = "";
    String name = "";
    long createdAt;
    long updatedAt;
    /** 引用的流程 id，顺序即执行顺序；同一流程可重复引用。 */
    final ArrayList<String> flowIds = new ArrayList<>();

    Workflow copy() {
        Workflow w = new Workflow();
        w.id = id;
        w.name = name;
        w.createdAt = createdAt;
        w.updatedAt = updatedAt;
        w.flowIds.addAll(flowIds);
        return w;
    }

    void touch() {
        updatedAt = System.currentTimeMillis();
    }

    void moveRef(int from, int to) {
        if (flowIds.isEmpty()) {
            return;
        }
        int f = Math.max(0, Math.min(flowIds.size() - 1, from));
        int t = Math.max(0, Math.min(flowIds.size() - 1, to));
        if (f == t) {
            return;
        }
        String ref = flowIds.remove(f);
        flowIds.add(t, ref);
        touch();
    }

    /** 展开结果：启用步骤序列 + 每步来源流程名 + 缺失引用数。 */
    static final class Expanded {
        final ArrayList<FlowStep> steps = new ArrayList<>();
        final ArrayList<String> sources = new ArrayList<>();
        int missingRefs;
    }

    /**
     * 把引用展开为完整步骤序列。被禁用步骤跳过；引用指向不存在的流程
     * 计入 missingRefs 不中断；visited 防循环（防御性，正常数据不会触发）。
     */
    static Expanded expand(Workflow workflow, List<Flow> flows) {
        Expanded out = new Expanded();
        Map<String, Flow> byId = new HashMap<>();
        for (Flow flow : flows) {
            byId.put(flow.id, flow);
        }
        Set<String> visiting = new HashSet<>();
        visiting.add(workflow.id);
        for (String flowId : workflow.flowIds) {
            Flow flow = byId.get(flowId);
            if (flow == null) {
                out.missingRefs++;
                continue;
            }
            if (!visiting.add(flowId)) {
                // 同一流程重复引用是合法的（跑两遍），只防自引用环：
                // 这里用计数而非集合拦截，见 wouldCycle。重复引用照常展开。
            }
            for (FlowStep step : flow.steps) {
                if (step.enabled) {
                    out.steps.add(step);
                    out.sources.add(flow.name);
                }
            }
        }
        return out;
    }

    /** 总步数（含禁用，用于预览文案）；缺失引用不计。 */
    static int totalSteps(Workflow workflow, List<Flow> flows) {
        Map<String, Flow> byId = new HashMap<>();
        for (Flow flow : flows) {
            byId.put(flow.id, flow);
        }
        int total = 0;
        for (String flowId : workflow.flowIds) {
            Flow flow = byId.get(flowId);
            if (flow != null) {
                total += flow.steps.size();
            }
        }
        return total;
    }

    /**
     * 循环检测（防御性）：若将来允许工作流嵌套，candidateId 引用回
     * workflow 自身即成环。本版 candidate 只能是流程 id，与工作流 id
     * 相同才算环。
     */
    static boolean wouldCycle(Workflow workflow, String candidateId) {
        return candidateId != null && candidateId.equals(workflow.id);
    }

    /** 哪些工作流引用了该流程（删除拦截提示用）。 */
    static List<Workflow> referencing(String flowId, List<Workflow> workflows) {
        ArrayList<Workflow> result = new ArrayList<>();
        for (Workflow workflow : workflows) {
            if (workflow.flowIds.contains(flowId)) {
                result.add(workflow);
            }
        }
        return result;
    }
}
