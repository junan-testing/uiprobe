package com.jobmate.uiprobe;

import java.util.ArrayList;
import java.util.List;

/** 一条保存的操作流程。纯逻辑模型，不依赖 Android。 */
final class Flow {
    String id = "";
    String name = "";
    String targetPackage = "";
    String folderId = "";
    long createdAt;
    long updatedAt;
    final ArrayList<FlowStep> steps = new ArrayList<>();

    Flow copy() {
        Flow f = new Flow();
        f.id = id;
        f.name = name;
        f.targetPackage = targetPackage;
        f.folderId = folderId;
        f.createdAt = createdAt;
        f.updatedAt = updatedAt;
        for (FlowStep step : steps) {
            f.steps.add(step.copy());
        }
        return f;
    }

    /** 把 from 位置的步骤移到 to 位置（拖拽排序）。下标越界时钳制到合法范围。 */
    void moveStep(int from, int to) {
        if (steps.isEmpty()) {
            return;
        }
        int f = clamp(from, steps.size());
        int t = clamp(to, steps.size());
        if (f == t) {
            return;
        }
        FlowStep step = steps.remove(f);
        steps.add(t, step);
        touch();
    }

    FlowStep removeStep(int index) {
        if (index < 0 || index >= steps.size()) {
            return null;
        }
        FlowStep removed = steps.remove(index);
        touch();
        return removed;
    }

    void touch() {
        updatedAt = System.currentTimeMillis();
    }

    /** 在列表里按 id 找回当前对象；重建后回调不能继续引用旧对象。 */
    static Flow findById(List<Flow> flows, String id) {
        if (flows == null || id == null || id.isEmpty()) {
            return null;
        }
        for (Flow flow : flows) {
            if (id.equals(flow.id)) {
                return flow;
            }
        }
        return null;
    }

    private static int clamp(int value, int size) {
        return Math.max(0, Math.min(size - 1, value));
    }

    /**
     * 步骤列表撤销栈：每次变更前压入深拷贝快照，撤销时恢复。
     * 纯逻辑，供拖拽排序 / 删除步骤的「撤销」使用。
     */
    static final class History {
        private final ArrayList<List<FlowStep>> stack = new ArrayList<>();
        private static final int MAX = 20;

        void push(List<FlowStep> current) {
            ArrayList<FlowStep> snapshot = new ArrayList<>();
            for (FlowStep step : current) {
                snapshot.add(step.copy());
            }
            stack.add(snapshot);
            while (stack.size() > MAX) {
                stack.remove(0);
            }
        }

        /** 恢复到上一个快照；没有可撤销内容时返回 false。 */
        boolean undoInto(Flow flow) {
            if (stack.isEmpty()) {
                return false;
            }
            List<FlowStep> snapshot = stack.remove(stack.size() - 1);
            flow.steps.clear();
            flow.steps.addAll(snapshot);
            flow.touch();
            return true;
        }

        boolean canUndo() {
            return !stack.isEmpty();
        }

        void clear() {
            stack.clear();
        }
    }
}
