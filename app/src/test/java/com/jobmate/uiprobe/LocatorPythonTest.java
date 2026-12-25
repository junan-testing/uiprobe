package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LocatorPythonTest {
    @Test
    public void buildsXPathAndUiSelectorOneLiners() {
        assertEquals(
                "driver.find_element(AppiumBy.XPATH, \"//*[@text='登录']\")",
                LocatorPython.xpath("//*[@text='登录']"));
        assertEquals(
                "driver.find_element(AppiumBy.ANDROID_UIAUTOMATOR, "
                        + "\"new UiSelector().text(\\\"登录\\\")\")",
                LocatorPython.uiSelector("new UiSelector().text(\"登录\")"));
    }

    @Test
    public void buildsSingleFieldLocators() {
        assertEquals(
                "driver.find_element(AppiumBy.ID, \"com.demo/id/search\")",
                LocatorPython.resourceId("com.demo/id/search"));
        assertEquals(
                "driver.find_element(AppiumBy.ACCESSIBILITY_ID, \"搜索商品\")",
                LocatorPython.accessibilityId("搜索商品"));
        assertEquals(
                "from appium.webdriver.common.appiumby import AppiumBy",
                LocatorPython.IMPORT_LINE);
    }

    @Test
    public void escapesPythonStringCharacters() {
        assertEquals("\"a\\\\b\\\"c\\nd\\te\"",
                LocatorPython.pythonString("a\\b\"c\nd\te"));
        assertEquals("\"\"", LocatorPython.pythonString(null));
    }
}
