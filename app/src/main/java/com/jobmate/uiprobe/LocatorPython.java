package com.jobmate.uiprobe;

/** 把当前定位候选写成 Appium Python Client 2.x 可直接粘贴的代码。 */
final class LocatorPython {
    static final String IMPORT_LINE =
            "from appium.webdriver.common.appiumby import AppiumBy";

    private LocatorPython() {
    }

    static String xpath(String xpath) {
        return find("XPATH", xpath);
    }

    static String resourceId(String resourceId) {
        return find("ID", resourceId);
    }

    static String accessibilityId(String description) {
        return find("ACCESSIBILITY_ID", description);
    }

    static String uiSelector(String selector) {
        return find("ANDROID_UIAUTOMATOR", selector);
    }

    private static String find(String by, String value) {
        return "driver.find_element(AppiumBy." + by + ", " + pythonString(value) + ")";
    }

    static String pythonString(String value) {
        StringBuilder out = new StringBuilder("\"");
        String text = value == null ? "" : value;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '\\':
                    out.append("\\\\");
                    break;
                case '"':
                    out.append("\\\"");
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
                    out.append(c);
                    break;
            }
        }
        return out.append('"').toString();
    }
}
