package com.jobmate.uiprobe;

/** 一个可见控件的名称、值和 Appium 定位信息。 */
final class UiNode {
    private static final int LABEL_LIMIT = 24;

    final String name;
    final String value;
    final String description;
    final String resourceId;
    final String className;
    final boolean editable;
    final boolean clickable;
    final int left;
    final int top;
    final int right;
    final int bottom;
    final String label;
    private UiLocator locator;

    private UiNode(
            String name, String value, String description, String resourceId, String className,
            boolean editable, boolean clickable, int left, int top, int right, int bottom, String label
    ) {
        this.name = name;
        this.value = value;
        this.description = description;
        this.resourceId = resourceId;
        this.className = className;
        this.editable = editable;
        this.clickable = clickable;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.label = label;
    }

    static UiNode from(
            CharSequence text, CharSequence description, CharSequence hint,
            String resourceId, String className,
            boolean editable, boolean clickable,
            int left, int top, int right, int bottom
    ) {
        String value = NameSet.clean(text);
        String desc = NameSet.clean(description);
        String tip = NameSet.clean(hint);
        String id = resourceId == null ? "" : resourceId.trim();
        String cls = className == null ? "" : className.trim();

        boolean hasLabel = !value.isEmpty() || !desc.isEmpty() || !tip.isEmpty() || editable;
        boolean hasSelector = clickable && !id.isEmpty();
        if (!hasLabel && !hasSelector) {
            return null;
        }

        String name;
        if (!desc.isEmpty()) {
            name = desc;
        } else if (editable && !tip.isEmpty()) {
            name = tip;
        } else if (!editable && !value.isEmpty()) {
            name = value;
        } else if (!tip.isEmpty()) {
            name = tip;
        } else if (!id.isEmpty()) {
            name = shortName(id);
        } else {
            name = shortClassName(cls);
        }

        String visual = value.isEmpty() ? name : value;
        return new UiNode(
                name, value, desc, id, cls, editable, clickable,
                left, top, right, bottom, truncate(visual, LABEL_LIMIT)
        );
    }

    String boundsText() {
        return "[" + left + "," + top + "][" + right + "," + bottom + "]";
    }

    String format() {
        return "name=" + name
                + " | value=" + value
                + " | desc=" + description
                + " | id=" + resourceId
                + " | class=" + className
                + " | bounds=" + boundsText()
                + " | clickable=" + clickable;
    }

    String key() {
        return format() + " | editable=" + editable;
    }

    /** 仅由服务在本次采集的节点树上附加；不参与 format/key，兼容旧流程数据。 */
    void attachLocator(UiLocator value) {
        locator = value;
    }

    UiLocator locator() {
        return locator;
    }

    private static String shortName(String value) {
        int slash = value.lastIndexOf('/');
        return slash >= 0 ? value.substring(slash + 1) : value;
    }

    private static String shortClassName(String value) {
        int dot = value.lastIndexOf('.');
        return dot >= 0 ? value.substring(dot + 1) : value;
    }

    private static String truncate(String value, int maxCodePoints) {
        if (value.codePointCount(0, value.length()) <= maxCodePoints) {
            return value;
        }
        int end = value.offsetByCodePoints(0, maxCodePoints - 1);
        return value.substring(0, end) + "…";
    }
}
