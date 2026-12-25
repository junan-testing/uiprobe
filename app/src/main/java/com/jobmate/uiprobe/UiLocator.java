package com.jobmate.uiprobe;

/** 当前无障碍节点树内计算出的定位候选，不代表 Appium 已实机验证。 */
final class UiLocator {
    final String xpath;
    final String uiSelector;
    final String ancestorPath;
    final boolean xpathStable;
    final boolean selectorStable;

    UiLocator(
            String xpath, String uiSelector, String ancestorPath,
            boolean xpathStable, boolean selectorStable
    ) {
        this.xpath = xpath == null ? "" : xpath;
        this.uiSelector = uiSelector == null ? "" : uiSelector;
        this.ancestorPath = ancestorPath == null ? "" : ancestorPath;
        this.xpathStable = xpathStable;
        this.selectorStable = selectorStable;
    }

    boolean hasXPath() {
        return !xpath.isEmpty();
    }

    boolean hasSelector() {
        return !uiSelector.isEmpty();
    }
}
