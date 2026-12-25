package com.jobmate.uiprobe;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 把一条 UiProbe 流程转换成 appium-po-framework 可用的页面对象、pytest 用例和配置说明。
 * 纯 Java、无 Android 依赖，便于单元测试。只转换能确定的动作，其他动作显式列入待补全。
 */
final class PageObjectExporter {
    private static final String FRAMEWORK = "appium-po-framework";

    static final class Bundle {
        final String slug;
        final String className;
        final String pageFileName;
        final String testFileName;
        final String pageCode;
        final String testCode;
        final String configSnippet;
        final String guide;
        final List<String> warnings;

        Bundle(String slug, String className, String pageFileName, String testFileName,
               String pageCode, String testCode, String configSnippet, String guide,
               List<String> warnings) {
            this.slug = slug;
            this.className = className;
            this.pageFileName = pageFileName;
            this.testFileName = testFileName;
            this.pageCode = pageCode;
            this.testCode = testCode;
            this.configSnippet = configSnippet;
            this.guide = guide;
            this.warnings = warnings;
        }

        String pagePath() {
            return "pages/" + pageFileName;
        }

        String testPath() {
            return "testcases/" + testFileName;
        }

        String allText() {
            StringBuilder out = new StringBuilder();
            out.append("===== ").append(pagePath()).append(" =====\n")
                    .append(pageCode).append("\n\n");
            out.append("===== ").append(testPath()).append(" =====\n")
                    .append(testCode).append("\n\n");
            out.append("===== 配置改动（config/environment.ini） =====\n")
                    .append(configSnippet).append("\n\n");
            out.append("===== ").append(FRAMEWORK).append(" 使用说明 =====\n")
                    .append(guide).append('\n');
            if (!warnings.isEmpty()) {
                out.append("\n===== 待补全 =====\n");
                for (String warning : warnings) {
                    out.append("- ").append(warning).append('\n');
                }
            }
            return out.toString();
        }
    }

    private PageObjectExporter() {
    }

    static Bundle export(Flow flow, String appActivity) {
        return export(flow, appActivity, 0, 0);
    }

    static Bundle export(Flow flow, String appActivity, int screenWidth, int screenHeight) {
        String slug = slug(flow);
        String className = className(slug);
        String pageFileName = slug + "_page.py";
        String testFileName = "test_" + slug + ".py";
        ArrayList<String> locators = new ArrayList<>();
        ArrayList<String> methods = new ArrayList<>();
        ArrayList<String> testLines = new ArrayList<>();
        ArrayList<String> warnings = new ArrayList<>();
        boolean usesOs = false;
        boolean firstEnabled = true;

        for (int i = 0; i < flow.steps.size(); i++) {
            FlowStep step = flow.steps.get(i);
            if (!step.enabled) {
                firstEnabled = false;
                continue;
            }
            int number = i + 1;
            String action = step.action == null ? "" : step.action;
            if (FlowStep.ACTION_WAIT.equals(action)) {
                if (!FlowStep.LAUNCH_APPROVAL_WAIT_NAME.equals(step.name)) {
                    warnings.add("第 " + number + " 步「" + displayName(step)
                            + "」固定等待未生成：页面对象使用显式等待");
                    testLines.add("    # 第 " + number + " 步固定等待未生成，请按需补充显式等待");
                }
                firstEnabled = false;
                continue;
            }
            if (FlowStep.ACTION_LAUNCH.equals(action)) {
                String packageName = launchPackage(step);
                boolean initialTargetLaunch = firstEnabled && firstEnabledLaunch(flow, packageName);
                boolean imeLaunch = packageName.contains("inputmethod");
                if (initialTargetLaunch) {
                    testLines.add("    # 第 " + number
                            + " 步启动应用由 Appium 会话的 APP_PACKAGE / APP_ACTIVITY 处理");
                } else if (imeLaunch) {
                    warnings.add("第 " + number + " 步「" + displayName(step)
                            + "」疑似输入法假启动，未生成");
                    testLines.add("    # 第 " + number + " 步疑似输入法假启动，已跳过");
                } else if (packageName.isEmpty()) {
                    warnings.add("第 " + number + " 步「" + displayName(step)
                            + "」启动应用缺少包名");
                } else {
                    String method = "launch_" + number;
                    methods.add("    @allure.step(" + LocatorPython.pythonString(
                            "启动应用：" + packageName) + ")\n"
                            + "    def " + method + "(self) -> \"" + className + "\":\n"
                            + "        self.driver.activate_app("
                            + LocatorPython.pythonString(packageName) + ")\n"
                            + "        return self");
                    testLines.add("    page." + method + "()");
                }
                firstEnabled = false;
                continue;
            }
            firstEnabled = false;

            if (FlowStep.ACTION_SCROLL.equals(action)
                    || FlowStep.ACTION_SWIPE.equals(action)) {
                if (ReplayLogic.isZeroDistanceNote(step.inputText)) {
                    testLines.add("    # 第 " + number + " 步 0px 滚动伪影，已跳过");
                    continue;
                }
                String direction = swipeDirection(step.inputText);
                    String method = "swipe_" + number;
                    methods.add("    @allure.step(" + LocatorPython.pythonString(
                            stepTitle(step)) + ")\n"
                        + "    def " + method + "(self) -> \"" + className + "\":\n"
                        + "        self.swipe(" + LocatorPython.pythonString(direction)
                        + ", percent=0.5)\n"
                        + "        return self");
                testLines.add("    page." + method + "()");
                continue;
            }
            if (FlowStep.ACTION_BACK.equals(action)) {
                String method = "back_" + number;
                methods.add("    @allure.step(\"返回上一页\")\n"
                        + "    def " + method + "(self) -> \"" + className + "\":\n"
                        + "        self.driver.press_keycode(4)\n"
                        + "        return self");
                testLines.add("    page." + method + "()");
                continue;
            }
            if (FlowStep.ACTION_SCREENSHOT.equals(action)) {
                String method = "screenshot_" + number;
                String path = "screenshot/" + slug + "_" + number + ".png";
                methods.add("    @allure.step(\"保存步骤截图\")\n"
                        + "    def " + method + "(self, path: str = "
                        + LocatorPython.pythonString(path) + ") -> \"" + className + "\":\n"
                        + "        self.save_screenshot(path)\n"
                        + "        return self");
                testLines.add("    page." + method + "()");
                continue;
            }
            if (FlowStep.ACTION_LONG_CLICK.equals(action)) {
                warnings.add("第 " + number + " 步「" + displayName(step)
                        + "」长按动作未自动生成：框架 BasePage 暂无长按方法");
                testLines.add("    # 第 " + number + " 步长按需补框架辅助方法或手工转换");
                continue;
            }

            String[] locator = locatorOf(step, flow.targetPackage);
            if (locator == null) {
                if (FlowStep.ACTION_CLICK.equals(action) && step.hasBounds()) {
                    int cx = (step.left + step.right) / 2;
                    int cy = (step.top + step.bottom) / 2;
                    String method = "tap_" + number;
                    String body;
                    if (screenWidth > 0 && screenHeight > 0) {
                        double rx = cx / (double) screenWidth;
                        double ry = cy / (double) screenHeight;
                        body = "        size = self.driver.get_window_size()\n"
                                + "        x = int(size[\"width\"] * "
                                + String.format(Locale.US, "%.6f", rx) + ")\n"
                                + "        y = int(size[\"height\"] * "
                                + String.format(Locale.US, "%.6f", ry) + ")\n";
                        warnings.add("第 " + number + " 步「" + displayName(step)
                                + "」使用坐标兜底；换分辨率或横竖屏后需复核比例");
                    } else {
                        body = "        x, y = " + cx + ", " + cy + "\n";
                        warnings.add("第 " + number + " 步「" + displayName(step)
                                + "」使用录制设备像素坐标，换设备需调整");
                    }
                    methods.add("    @allure.step(" + LocatorPython.pythonString(
                                    stepTitle(step)) + ")\n"
                            + "    def " + method + "(self) -> \"" + className + "\":\n"
                            + body
                            + "        self.driver.execute_script("
                            + LocatorPython.pythonString("mobile: clickGesture")
                            + ", {\"x\": x, \"y\": y})\n"
                            + "        return self");
                    testLines.add("    page." + method + "()");
                    continue;
                }
                warnings.add("第 " + number + " 步「" + displayName(step)
                        + "」没有可用的稳定定位");
                testLines.add("    # 第 " + number + " 步缺少稳定定位，待补全");
                continue;
            }
            String location = "LOC_" + number;
            locators.add("    " + location + " = "
                    + locatorExpression(locator[0], locator[1], flow.targetPackage));

            if (FlowStep.ACTION_INPUT.equals(action)) {
                String method = "enter_" + number;
                boolean variable = FlowStep.isVariable(step.inputText);
                String valueExpr;
                if (variable) {
                    usesOs = true;
                    valueExpr = "os.getenv(" + LocatorPython.pythonString(
                            envName(step.inputText, number)) + ", \"\")";
                } else {
                    valueExpr = LocatorPython.pythonString(step.inputText);
                }
                methods.add("    @allure.step(" + LocatorPython.pythonString(
                        stepTitle(step)) + ")\n"
                        + "    def " + method + "(self, value: str) -> \""
                        + className + "\":\n"
                        + "        self.type_text(self." + location + ", value)\n"
                        + "        return self");
                testLines.add("    page." + method + "(" + valueExpr + ")");
            } else if (FlowStep.ACTION_ASSERT.equals(action)) {
                String method = "is_visible_" + number;
                methods.add("    @allure.step(" + LocatorPython.pythonString(
                        "检查：" + stepTitle(step)) + ")\n"
                        + "    def " + method + "(self) -> bool:\n"
                        + "        return self.is_visible(self." + location + ")");
                testLines.add("    assert page." + method + "()");
            } else {
                String method = "tap_" + number;
                methods.add("    @allure.step(" + LocatorPython.pythonString(
                        stepTitle(step)) + ")\n"
                        + "    def " + method + "(self) -> \"" + className + "\":\n"
                        + "        self.click(self." + location + ")\n"
                        + "        return self");
                testLines.add("    page." + method + "()");
            }
        }

        StringBuilder page = new StringBuilder();
        page.append("#!/usr/bin/env python3\n")
                .append("# -*- coding: utf-8 -*-\n")
                .append(LocatorPython.pythonString("由 UiProbe 导出的 Page Object：" + flow.name + "。"))
                .append("\n\n")
                .append("from __future__ import annotations\n\n")
                .append("import allure\n")
                .append("from appium.webdriver.common.appiumby import AppiumBy\n\n")
                .append("from core.base_page import BasePage\n\n\n")
                .append("class ").append(className).append("(BasePage):\n")
                .append("    ").append(LocatorPython.pythonString("UiProbe 流程「" + flow.name + "」"))
                .append("\n\n");
        if (locators.isEmpty() && methods.isEmpty()) {
            page.append("    pass\n");
        } else {
            for (String locator : locators) {
                page.append(locator).append('\n');
            }
            if (!locators.isEmpty()) {
                page.append('\n');
            }
            for (String method : methods) {
                page.append(method).append("\n\n");
            }
            if (!methods.isEmpty()) {
                page.setLength(page.length() - 1);
            }
        }

        StringBuilder test = new StringBuilder();
        test.append("#!/usr/bin/env python3\n")
                .append("# -*- coding: utf-8 -*-\n")
                .append(LocatorPython.pythonString("UiProbe 导出的设备用例：" + flow.name))
                .append("\n\n")
                .append("from __future__ import annotations\n\n");
        if (usesOs) {
            test.append("import os\n");
        }
        test.append("import pytest\n\n")
                .append("from pages.").append(slug).append("_page import ")
                .append(className).append("\n\n\n")
                .append("pytestmark = [pytest.mark.device, pytest.mark.regression]\n\n\n")
                .append("def test_").append(slug).append("(driver_handler, page_timeout) -> None:\n")
                .append("    page = ").append(className)
                .append("(driver_handler, timeout=page_timeout)\n");
        if (testLines.isEmpty()) {
            test.append("    pass\n");
        } else {
            for (String line : testLines) {
                test.append(line).append('\n');
            }
        }

        String activity = appActivity == null || appActivity.trim().isEmpty()
                ? "<填写启动 Activity>" : appActivity.trim();
        String pkg = flow.targetPackage == null || flow.targetPackage.trim().isEmpty()
                ? "<填写目标包名>" : flow.targetPackage.trim();
        String config = "[appium]\n"
                + "SERVER_URL = http://127.0.0.1:4723\n"
                + "PLATFORM = Android\n"
                + "AUTOMATION_NAME = UiAutomator2\n"
                + "DEVICE_NAME = <填写设备名>\n"
                + "UDID = <填写设备序列号>\n"
                + "APP =\n"
                + "APP_PACKAGE = " + pkg + "\n"
                + "APP_ACTIVITY = " + activity + "\n"
                + "NO_RESET = false\n"
                + "FULL_RESET = true\n";
        String guide = "1. 将 " + pageFileName + " 放到 " + FRAMEWORK + "/pages/。\n"
                + "2. 将 " + testFileName + " 放到 " + FRAMEWORK + "/testcases/。\n"
                + "3. 修改 " + FRAMEWORK + "/config/environment.ini 的 [appium] 段，"
                + "至少确认 APP_PACKAGE、APP_ACTIVITY、DEVICE_NAME、UDID、APP。\n"
                + "4. FULL_RESET=true 且 APP 为空时，Appium 会清掉旧包后无处重装；"
                + "保留 FULL_RESET=true 时请填 APP 的绝对路径，或把 FULL_RESET 设为 false。\n"
                + "5. 运行：python -m pytest testcases/" + testFileName + " --run-device；"
                + "框架 run.py device 默认只收集 test_session.py。\n";
        return new Bundle(slug, className, pageFileName, testFileName,
                page.toString(), test.toString(), config, guide, warnings);
    }

    /** flow-1225-1916 / 登录流程 → 可用于 Python 文件名的唯一小写后缀。 */
    static String slug(Flow flow) {
        String name = flow == null || flow.name == null ? "" : flow.name;
        String raw = name.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (raw.isEmpty()) {
            String id = flow == null || flow.id == null ? "flow" : flow.id;
            raw = "flow_" + id.replaceAll("[^a-z0-9]", "");
            if (raw.length() > 13) {
                raw = raw.substring(0, 13);
            }
        }
        if (Character.isDigit(raw.charAt(0))) {
            raw = "flow_" + raw;
        }
        return raw;
    }

    static String className(String slug) {
        StringBuilder out = new StringBuilder("Flow");
        String[] parts = slug.split("_");
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (i == 0 && "flow".equals(part)) {
                continue;
            }
            if (part.isEmpty()) {
                continue;
            }
            out.append(Character.toUpperCase(part.charAt(0)))
                    .append(part.substring(1));
        }
        return out.append("Page").toString();
    }

    private static boolean firstEnabledLaunch(Flow flow, String packageName) {
        if (flow == null || flow.steps.isEmpty()) {
            return false;
        }
        // 只把最前面的启动步骤交给 Appium 会话；后续显式启动仍会导出。
        for (FlowStep step : flow.steps) {
            if (!step.enabled) {
                continue;
            }
            return FlowStep.ACTION_LAUNCH.equals(step.action)
                    && !packageName.isEmpty()
                    && packageName.equals(flow.targetPackage);
        }
        return false;
    }

    private static String launchPackage(FlowStep step) {
        if (step.inputText != null && !step.inputText.trim().isEmpty()) {
            return step.inputText.trim();
        }
        return step.packageName == null ? "" : step.packageName.trim();
    }

    private static String displayName(FlowStep step) {
        if (step.name != null && !step.name.trim().isEmpty()) {
            return step.name.trim();
        }
        return step.componentName == null || step.componentName.trim().isEmpty()
                ? FlowStep.actionLabel(step.action) : step.componentName.trim();
    }

    private static String stepTitle(FlowStep step) {
        String name = displayName(step);
        String label = FlowStep.actionLabel(step.action);
        if (label.isEmpty()) {
            return name;
        }
        if (name.equals(label)) {
            return label;
        }
        if (name.startsWith(label)) {
            String rest = name.substring(label.length());
            while (rest.startsWith(" ") || rest.startsWith("：") || rest.startsWith(":")) {
                rest = rest.substring(1);
            }
            if (!rest.isEmpty()) {
                if (rest.startsWith("（") || rest.startsWith("(")) {
                    return label + rest;
                }
                return label + "：" + rest;
            }
        }
        return label + "：" + name;
    }

    /** 输入框/可编辑控件的点击也优先使用录制时保存的 resource-id。 */
    private static String[] locatorOf(FlowStep step, String targetPackage) {
        String mode = step.locatorMode == null ? "" : step.locatorMode;
        String value = step.locatorValue == null ? "" : step.locatorValue.trim();
        if (mode.isEmpty() || FlowStep.LOC_NONE.equals(mode) || value.isEmpty()) {
            if (step.resourceId != null && !step.resourceId.trim().isEmpty()) {
                mode = FlowStep.LOC_RESOURCE_ID;
                value = step.resourceId.trim();
            } else if (step.description != null && !step.description.trim().isEmpty()) {
                mode = FlowStep.LOC_DESCRIPTION;
                value = step.description.trim();
            } else {
                return null;
            }
        }
        boolean editable = step.className != null
                && (step.className.contains("EditText")
                || step.className.contains("AutoCompleteTextView"));
        if ((FlowStep.ACTION_INPUT.equals(step.action)
                || (editable && FlowStep.ACTION_CLICK.equals(step.action)))
                && step.resourceId != null && !step.resourceId.trim().isEmpty()
                && (FlowStep.LOC_TEXT.equals(mode)
                || FlowStep.LOC_TEXT_STARTS.equals(mode)
                || FlowStep.LOC_TEXT_CONTAINS.equals(mode))) {
            mode = FlowStep.LOC_RESOURCE_ID;
            value = step.resourceId.trim();
        }
        if (FlowStep.LOC_TEXT.equals(mode) || FlowStep.LOC_TEXT_STARTS.equals(mode)
                || FlowStep.LOC_TEXT_CONTAINS.equals(mode)
                || FlowStep.LOC_DESCRIPTION.equals(mode)
                || FlowStep.LOC_RESOURCE_ID.equals(mode)) {
            return new String[]{mode, value};
        }
        return null;
    }

    private static String locatorExpression(String mode, String value, String targetPackage) {
        if (FlowStep.LOC_RESOURCE_ID.equals(mode)) {
            String id = value;
            if (targetPackage != null && !targetPackage.isEmpty()
                    && !id.contains(":id/") && !id.startsWith("//")) {
                id = targetPackage + ":id/" + id;
            }
            return "(" + "AppiumBy.ID, " + LocatorPython.pythonString(id) + ")";
        }
        if (FlowStep.LOC_DESCRIPTION.equals(mode)) {
            return "(AppiumBy.ACCESSIBILITY_ID, "
                    + LocatorPython.pythonString(value) + ")";
        }
        String xpath;
        String literal = LocatorBuilder.xpathLiteral(value);
        if (FlowStep.LOC_TEXT.equals(mode)) {
            xpath = "//*[@text=" + literal + "]";
        } else if (FlowStep.LOC_TEXT_STARTS.equals(mode)) {
            xpath = "//*[starts-with(@text, " + literal + ")]";
        } else {
            xpath = "//*[contains(@text, " + literal + ")]";
        }
        return "(AppiumBy.XPATH, " + LocatorPython.pythonString(xpath) + ")";
    }

    private static String swipeDirection(String note) {
        String value = note == null ? "" : note;
        if (value.contains("下") || value.toLowerCase(Locale.ROOT).contains("down")) {
            return "down";
        }
        if (value.contains("左") || value.toLowerCase(Locale.ROOT).contains("left")) {
            return "left";
        }
        if (value.contains("右") || value.toLowerCase(Locale.ROOT).contains("right")) {
            return "right";
        }
        return "up";
    }

    private static String envName(String inputText, int number) {
        String name = ReplayLogic.variableName(inputText);
        String cleaned = name.toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (cleaned.isEmpty()) {
            cleaned = "VALUE_" + number;
        }
        return "UIPROBE_" + cleaned;
    }
}
