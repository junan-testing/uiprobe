package com.jobmate.uiprobe;

/** 流程文件夹：流程可以归入一个文件夹，删除文件夹只解除归属。 */
final class FlowFolder {
    String id = "";
    String name = "";
    long createdAt;
    long updatedAt;

    FlowFolder copy() {
        FlowFolder f = new FlowFolder();
        f.id = id;
        f.name = name;
        f.createdAt = createdAt;
        f.updatedAt = updatedAt;
        return f;
    }

    void touch() {
        updatedAt = System.currentTimeMillis();
    }
}
