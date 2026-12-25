package com.jobmate.uiprobe;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次探查抓取到的完整无障碍节点树（含无文字布局容器）。
 * 只用于在内存中生成候选，不把树结构写入持久化数据。
 */
final class ProbeTree {
    final List<Node> roots = new ArrayList<>();
    final List<Node> nodes = new ArrayList<>();

    Node add(
            Node parent, int childIndex,
            String className, String resourceId, String text, String description,
            boolean editable
    ) {
        Node node = new Node(parent, childIndex, className, resourceId, text, description, editable);
        if (parent == null) {
            roots.add(node);
        } else {
            parent.children.add(node);
        }
        nodes.add(node);
        return node;
    }

    static final class Node {
        final Node parent;
        final int childIndex;
        final int depth;
        final String className;
        final String resourceId;
        final String text;
        final String description;
        final boolean editable;
        final List<Node> children = new ArrayList<>();

        Node(
                Node parent, int childIndex,
                String className, String resourceId, String text, String description,
                boolean editable
        ) {
            this.parent = parent;
            this.childIndex = childIndex;
            this.depth = parent == null ? 0 : parent.depth + 1;
            this.className = className == null ? "" : className;
            this.resourceId = resourceId == null ? "" : resourceId;
            this.text = text == null ? "" : text;
            this.description = description == null ? "" : description;
            this.editable = editable;
        }
    }
}
