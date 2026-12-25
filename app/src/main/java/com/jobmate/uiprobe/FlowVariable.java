package com.jobmate.uiprobe;

/** 全局变量：流程输入中的 ${name} 可引用这里的值。 */
final class FlowVariable {
    String id = "";
    String name = "";
    String value = "";
    long createdAt;
    long updatedAt;

    FlowVariable copy() {
        FlowVariable v = new FlowVariable();
        v.id = id;
        v.name = name;
        v.value = value;
        v.createdAt = createdAt;
        v.updatedAt = updatedAt;
        return v;
    }

    void touch() {
        updatedAt = System.currentTimeMillis();
    }
}
