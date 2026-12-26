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
        return exportWithSlug(flow, appActivity, screenWidth, screenHeight, null);
    }

    static Bundle exportWithSlug(Flow flow, String appActivity, int screenWidth,
                                 int screenHeight, String forcedSlug) {
        String slug = forcedSlug == null || forcedSlug.isEmpty() ? slug(flow) : forcedSlug;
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
                    String activity = step.param("activity");
                    String launchCommand = activity.isEmpty()
                            ? "self.driver.activate_app(" + LocatorPython.pythonString(packageName) + ")"
                            : "self.driver.start_activity("
                            + LocatorPython.pythonString(packageName) + ", "
                            + LocatorPython.pythonString(activity) + ")";
                    methods.add("    @allure.step(" + LocatorPython.pythonString(
                            "启动应用：" + packageName) + ")\n"
                            + "    def " + method + "(self) -> \"" + className + "\":\n"
                            + "        " + launchCommand + "\n"
                            + "        return self");
                    testLines.add("    page." + method + "()");
                }
                firstEnabled = false;
                continue;
            }
            firstEnabled = false;

            if (exportExtendedAction(flow, step, number, action, locators, methods,
                    testLines, warnings, className, slug)) {
                continue;
            }

            if (FlowStep.ACTION_SCROLL.equals(action)
                    || FlowStep.ACTION_SWIPE.equals(action)) {
                if (ReplayLogic.isZeroDistanceNote(step.inputText)) {
                    testLines.add("    # 第 " + number + " 步 0px 滚动伪影，已跳过");
                    continue;
                }
                String method = "swipe_" + number;
                StringBuilder body = new StringBuilder();
                if (!step.param("startX").isEmpty() && !step.param("endX").isEmpty()) {
                    body.append("        size = self.driver.get_window_size()\n")
                            .append("        self.driver.execute_script(\n")
                            .append("            ")
                            .append(LocatorPython.pythonString("mobile: dragGesture"))
                            .append(",\n")
                            .append("            {\n")
                            .append("                \"startX\": int(size[\"width\"] * ")
                            .append(String.format(Locale.US, "%.4f",
                                    numberParam(step, "startX", 50d) / 100d))
                            .append("),\n")
                            .append("                \"startY\": int(size[\"height\"] * ")
                            .append(String.format(Locale.US, "%.4f",
                                    numberParam(step, "startY", 50d) / 100d))
                            .append("),\n")
                            .append("                \"endX\": int(size[\"width\"] * ")
                            .append(String.format(Locale.US, "%.4f",
                                    numberParam(step, "endX", 50d) / 100d))
                            .append("),\n")
                            .append("                \"endY\": int(size[\"height\"] * ")
                            .append(String.format(Locale.US, "%.4f",
                                    numberParam(step, "endY", 50d) / 100d))
                            .append("),\n")
                            .append("                \"duration\": ")
                            .append((int) numberParam(step, "duration", 300d))
                            .append(",\n")
                            .append("            },\n")
                            .append("        )\n");
                } else {
                    String direction = swipeDirection(step.inputText);
                    body.append("        self.swipe(")
                            .append(LocatorPython.pythonString(direction))
                            .append(", percent=0.5)\n");
                }
                body.append("        return self");
                methods.add("    @allure.step(" + LocatorPython.pythonString(
                        stepTitle(step)) + ")\n"
                        + "    def " + method + "(self) -> \"" + className + "\":\n"
                        + body);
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
            if (FlowStep.ACTION_IME_ENTER.equals(action)) {
                String method = "press_enter_" + number;
                methods.add("    @allure.step(\"回车\")\n"
                        + "    def " + method + "(self) -> \"" + className + "\":\n"
                        + "        self.driver.press_keycode(66)\n"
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

            ArrayList<FlowStep.Candidate> candidates = locatorCandidates(step);
            boolean coordinateFallback = false;
            double xRatio = -1d;
            double yRatio = -1d;
            if (FlowStep.ACTION_CLICK.equals(action)) {
                if (step.hasCoordinateFallback()) {
                    xRatio = step.coordinateXRatio;
                    yRatio = step.coordinateYRatio;
                    coordinateFallback = true;
                } else if (step.hasBounds() && screenWidth > 0 && screenHeight > 0) {
                    int cx = (step.left + step.right) / 2;
                    int cy = (step.top + step.bottom) / 2;
                    xRatio = cx / (double) screenWidth;
                    yRatio = cy / (double) screenHeight;
                    coordinateFallback = true;
                }
            }
            if (candidates.isEmpty() && !coordinateFallback && !step.hasAnchor()) {
                warnings.add("第 " + number + " 步「" + displayName(step)
                        + "」没有可用的稳定定位");
                testLines.add("    # 第 " + number + " 步缺少稳定定位，待补全");
                continue;
            }

            ArrayList<String> candidateConsts = new ArrayList<>();
            ArrayList<String> xpathConsts = new ArrayList<>();
            ArrayList<String> textConsts = new ArrayList<>();
            for (int j = 0; j < candidates.size(); j++) {
                FlowStep.Candidate candidate = candidates.get(j);
                String name = "LOC_" + number + "_" + (j + 1);
                locators.add("    " + name + " = "
                        + locatorExpression(candidate.mode, candidate.value,
                        flow.targetPackage));
                if (isTextMode(candidate.mode)) {
                    textConsts.add(name);
                    String xpathName = name + "_XPATH";
                    locators.add("    " + xpathName + " = "
                            + xpathLocatorExpression(candidate.mode, candidate.value));
                    xpathConsts.add(xpathName);
                } else {
                    candidateConsts.add(name);
                }
            }
            // 文本定位继续降级：XPath 排在文本 UiSelector 之前，
            // 资源 ID / 无障碍描述失败后先走 XPath，最后才按文本查。
            candidateConsts.addAll(xpathConsts);
            candidateConsts.addAll(textConsts);
            String anchorConst = null;
            if (step.hasAnchor()) {
                anchorConst = "ANCHOR_" + number;
                locators.add("    " + anchorConst + " = "
                        + locatorExpression(step.anchorMode, step.anchorValue,
                        flow.targetPackage));
            }
            String validateConst = null;
            if (step.hasValidation()) {
                validateConst = "VALIDATE_" + number;
                locators.add("    " + validateConst + " = "
                        + locatorExpression(step.validateMode, step.validateValue,
                        flow.targetPackage));
            }
            boolean hasFallback = anchorConst != null || coordinateFallback;

            if (FlowStep.ACTION_INPUT.equals(action)) {
                if (candidateConsts.isEmpty()) {
                    warnings.add("第 " + number + " 步「" + displayName(step)
                            + "」没有可用的输入框定位");
                    testLines.add("    # 第 " + number + " 步输入缺少候选定位，待补全");
                    continue;
                }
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
                        + "        locator = self._first_visible("
                        + constants(candidateConsts) + ")\n"
                        + "        self.type_text(locator, value)\n"
                        + "        return self");
                testLines.add("    page." + method + "(" + valueExpr + ")");
            } else if (FlowStep.ACTION_ASSERT.equals(action)) {
                if (candidateConsts.isEmpty()) {
                    warnings.add("第 " + number + " 步「" + displayName(step)
                            + "」没有可用的断言定位");
                    testLines.add("    # 第 " + number + " 步断言缺少候选定位，待补全");
                    continue;
                }
                String method = "is_visible_" + number;
                methods.add("    @allure.step(" + LocatorPython.pythonString(
                        "检查：" + stepTitle(step)) + ")\n"
                        + "    def " + method + "(self) -> bool:\n"
                        + "        return self._any_visible("
                        + constants(candidateConsts) + ")");
                testLines.add("    assert page." + method + "()");
            } else {
                String method = "tap_" + number;
                StringBuilder body = new StringBuilder();
                if (!candidateConsts.isEmpty()) {
                    if (hasFallback) {
                        body.append("        try:\n")
                                .append("            self.click(self._first_visible(")
                                .append(constants(candidateConsts)).append("))\n")
                                .append("        except AssertionError:\n")
                                .append("            ").append(fallbackCall(
                                        step, anchorConst, coordinateFallback,
                                        xRatio, yRatio)).append("\n");
                    } else {
                        body.append("        self.click(self._first_visible(")
                                .append(constants(candidateConsts)).append("))\n");
                    }
                } else {
                    body.append("        ").append(fallbackCall(
                            step, anchorConst, coordinateFallback, xRatio, yRatio))
                            .append("\n");
                }
                if (validateConst != null) {
                    body.append("        self.wait_visible(self.").append(validateConst)
                            .append(", timeout=")
                            .append(String.format(Locale.US, "%.2f",
                                    step.validateTimeoutMs / 1000f))
                            .append(")\n");
                }
                body.append("        return self");
                if (candidates.isEmpty()) {
                    warnings.add("第 " + number + " 步「" + displayName(step)
                            + "」没有稳定语义定位，使用"
                            + (anchorConst != null ? "锚点/坐标兜底" : "坐标兜底")
                            + "；换机型后需复核");
                }
                methods.add("    @allure.step(" + LocatorPython.pythonString(
                        stepTitle(step)) + ")\n"
                        + "    def " + method + "(self) -> \"" + className + "\":\n"
                        + body);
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
            page.append(helperCode());
            page.append('\n');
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

    /**
     * 新增动作的导出：能映射到 Appium 的生成方法，需要系统权限或框架未提供的能力
     * 输出待补全警告与注释，不再误走普通点击分支。
     */
    private static boolean exportExtendedAction(Flow flow, FlowStep step, int number,
                                                String action, ArrayList<String> locators,
                                                ArrayList<String> methods,
                                                ArrayList<String> testLines,
                                                ArrayList<String> warnings,
                                                String className, String slug) {
        String method = "step_" + number;
        String loc = singleLocatorConst(step, number, locators, flow.targetPackage, "A");
        String loc2 = null;
        if (FlowStep.ACTION_DRAG.equals(action)) {
            FlowStep second = new FlowStep();
            second.locatorMode = step.param("locator2Mode");
            second.locatorValue = step.param("locator2Value");
            if (!FlowStep.isLocatorUsable(second.locatorMode, second.locatorValue)) {
                FlowStep.Candidate candidate = FlowStep.locatorFromText(step.param("locator2"));
                second.locatorMode = candidate.mode;
                second.locatorValue = candidate.value;
            }
            loc2 = singleLocatorConst(second, number, locators, flow.targetPackage, "B");
        }
        if (FlowStep.ACTION_COMMENT.equals(action)) {
            String text = step.param("text").replace("\n", " ").trim();
            testLines.add("    # 说明：" + (text.isEmpty() ? step.name : text));
            return true;
        }
        if (FlowStep.ACTION_LONG_CLICK.equals(action)) {
            if (loc == null) {
                missingLocator(warnings, testLines, number, step);
                return true;
            }
            int duration = Math.max(100, (int) numberParam(step, "duration", 600d));
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> \"" + className + "\":\n"
                    + "        element = self.wait_visible(self." + loc + ", timeout=1.0)\n"
                    + "        self.driver.execute_script("
                    + LocatorPython.pythonString("mobile: longClickGesture")
                    + ", {\"elementId\": element.id, \"duration\": "
                    + duration + "})\n"
                    + "        return self");
            testLines.add("    page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_CLICK_COORD.equals(action)) {
            double xRatio = coordinateRatio(step, true);
            double yRatio = coordinateRatio(step, false);
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> \"" + className + "\":\n"
                    + "        self._tap_fallback(x_ratio="
                    + String.format(Locale.US, "%.6f", xRatio)
                    + ", y_ratio=" + String.format(Locale.US, "%.6f", yRatio) + ")\n"
                    + "        return self");
            testLines.add("    page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_DOUBLE_CLICK.equals(action)) {
            if (loc == null) {
                missingLocator(warnings, testLines, number, step);
                return true;
            }
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> \"" + className + "\":\n"
                    + "        element = self.wait_visible(self." + loc + ", timeout=1.0)\n"
                    + "        self.driver.execute_script("
                    + LocatorPython.pythonString("mobile: doubleClickGesture")
                    + ", {\"elementId\": element.id})\n"
                    + "        return self");
            testLines.add("    page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_CLEAR_INPUT.equals(action)) {
            if (loc == null) {
                missingLocator(warnings, testLines, number, step);
                return true;
            }
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> \"" + className + "\":\n"
                    + "        self.wait_visible(self." + loc + ", timeout=1.0).clear()\n"
                    + "        return self");
            testLines.add("    page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_HIDE_KEYBOARD.equals(action)) {
            methods.add("    @allure.step(\"收起键盘\")\n"
                    + "    def " + method + "(self) -> \"" + className + "\":\n"
                    + "        try:\n"
                    + "            self.driver.hide_keyboard()\n"
                    + "        except Exception:\n"
                    + "            pass\n"
                    + "        return self");
            testLines.add("    page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_SWIPE_FIND.equals(action)
                || FlowStep.ACTION_SCROLL_TO.equals(action)) {
            if (loc == null) {
                missingLocator(warnings, testLines, number, step);
                return true;
            }
            int max = FlowStep.ACTION_SWIPE_FIND.equals(action)
                    ? Math.max(1, intParam(step, "maxCount", 5)) : 10;
            String direction = swipeDirection(step.param("direction"));
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> \"" + className + "\":\n"
                    + "        self.scroll_to(self." + loc + ", direction="
                    + LocatorPython.pythonString(direction)
                    + ", max_swipes=" + max + ")\n"
                    + "        return self");
            testLines.add("    page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_DRAG.equals(action)) {
            if (loc == null || loc2 == null) {
                missingLocator(warnings, testLines, number, step);
                return true;
            }
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> \"" + className + "\":\n"
                    + "        start = self.wait_visible(self." + loc + ", timeout=1.0)\n"
                    + "        end = self.wait_visible(self." + loc2 + ", timeout=1.0)\n"
                    + "        box = end.rect\n"
                    + "        self.driver.execute_script("
                    + LocatorPython.pythonString("mobile: dragGesture")
                    + ", {\"elementId\": start.id,\n"
                    + "            \"endX\": int(box[\"x\"] + box[\"width\"] / 2),\n"
                    + "            \"endY\": int(box[\"y\"] + box[\"height\"] / 2),\n"
                    + "            \"speed\": 2500})\n"
                    + "        return self");
            testLines.add("    page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_PINCH.equals(action)) {
            double cx = FlowStep.ACTION_PINCH.equals(action)
                    ? numberParam(step, "centerX", 50d) / 100d : 0.5d;
            double cy = numberParam(step, "centerY", 50d) / 100d;
            double scale = Math.abs(numberParam(step, "scale", 2d));
            double percent = Math.max(0.1d, Math.min(0.9d, Math.abs(scale - 1d) / 2d));
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> \"" + className + "\":\n"
                    + "        size = self.driver.get_window_size()\n"
                    + "        left = int(size[\"width\"] * "
                    + String.format(Locale.US, "%.4f", Math.max(0d, cx - 0.2d)) + ")\n"
                    + "        top = int(size[\"height\"] * "
                    + String.format(Locale.US, "%.4f", Math.max(0d, cy - 0.2d)) + ")\n"
                    + "        self.driver.execute_script("
                    + LocatorPython.pythonString(scale >= 1d
                    ? "mobile: pinchOpenGesture" : "mobile: pinchCloseGesture")
                    + ", {\"left\": left, \"top\": top,\n"
                    + "            \"width\": int(size[\"width\"] * 0.4),\n"
                    + "            \"height\": int(size[\"height\"] * 0.4),\n"
                    + "            \"percent\": " + String.format(Locale.US, "%.3f", percent)
                    + "})\n"
                    + "        return self");
            testLines.add("    page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_KEY.equals(action)) {
            int keyCode = keyCode(step.param("key"));
            if (keyCode <= 0) {
                warnings.add("第 " + number + " 步「" + displayName(step)
                        + "」物理按键未生成");
                testLines.add("    # 第 " + number + " 步物理按键需手工补充");
            } else {
                methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                        + "    def " + method + "(self) -> \"" + className + "\":\n"
                        + "        self.driver.press_keycode(" + keyCode + ")\n"
                        + "        return self");
                testLines.add("    page." + method + "()");
            }
            return true;
        }
        if (FlowStep.ACTION_WAIT_APPEAR.equals(action)
                || FlowStep.ACTION_WAIT_CLICKABLE.equals(action)) {
            if (loc == null) {
                missingLocator(warnings, testLines, number, step);
                return true;
            }
            String waitMethod = FlowStep.ACTION_WAIT_CLICKABLE.equals(action)
                    ? "wait_clickable" : "wait_visible";
            double timeout = Math.max(0.2d,
                    numberParam(step, "timeout", 5000d) / 1000d);
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> \"" + className + "\":\n"
                    + "        self." + waitMethod + "(self." + loc + ", timeout="
                    + String.format(Locale.US, "%.2f", timeout) + ")\n"
                    + "        return self");
            testLines.add("    page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_ASSERT_TEXT_CONTAINS.equals(action)
                || FlowStep.ACTION_ASSERT_TEXT_EQUALS.equals(action)) {
            if (loc == null) {
                missingLocator(warnings, testLines, number, step);
                return true;
            }
            String expected = LocatorPython.pythonString(step.param("expected"));
            String check = FlowStep.ACTION_ASSERT_TEXT_CONTAINS.equals(action)
                    ? expected + " in self.get_text(self." + loc + ")"
                    : "self.get_text(self." + loc + ") == " + expected;
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> bool:\n"
                    + "        return " + check);
            testLines.add("    assert page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_ASSERT_EXISTS.equals(action)
                || FlowStep.ACTION_ASSERT_VISIBLE.equals(action)) {
            if (loc == null) {
                missingLocator(warnings, testLines, number, step);
                return true;
            }
            String check = FlowStep.ACTION_ASSERT_VISIBLE.equals(action)
                    ? "self.is_visible(self." + loc + ")" : "self.is_present(self." + loc + ")";
            if (step.flag("negate")) {
                check = "not " + check;
            }
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> bool:\n"
                    + "        return " + check);
            testLines.add("    assert page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_ASSERT_ATTRIBUTE.equals(action)) {
            if (loc == null) {
                missingLocator(warnings, testLines, number, step);
                return true;
            }
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> bool:\n"
                    + "        actual = self.get_attribute(self." + loc + ", "
                    + LocatorPython.pythonString(step.param("attrName")) + ")\n"
                    + "        return str(actual) == "
                    + LocatorPython.pythonString(step.param("expected")));
            testLines.add("    assert page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_ASSERT_ACTIVITY.equals(action)) {
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> bool:\n"
                    + "        return " + LocatorPython.pythonString(step.param("expected"))
                    + " in (self.driver.current_activity or \"\")");
            testLines.add("    assert page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_INSTALL_APP.equals(action)
                || FlowStep.ACTION_UNINSTALL_APP.equals(action)
                || FlowStep.ACTION_RESTART_APP.equals(action)
                || FlowStep.ACTION_CLOSE_APP.equals(action)) {
            String command;
            if (FlowStep.ACTION_INSTALL_APP.equals(action)) {
                command = "self.driver.install_app("
                        + LocatorPython.pythonString(step.param("path")) + ")";
            } else if (FlowStep.ACTION_UNINSTALL_APP.equals(action)) {
                command = "self.driver.remove_app("
                        + LocatorPython.pythonString(step.param("package")) + ")";
            } else if (FlowStep.ACTION_CLOSE_APP.equals(action)) {
                command = "self.driver.terminate_app("
                        + LocatorPython.pythonString(step.param("package")) + ")";
            } else {
                String pkg = LocatorPython.pythonString(step.param("package"));
                command = "杀进程".equals(step.param("mode"))
                        ? "self.driver.terminate_app(" + pkg + ")\\n"
                        + "        self.driver.activate_app(" + pkg + ")"
                        : "self.driver.activate_app(" + pkg + ")";
            }
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> \"" + className + "\":\n"
                    + "        " + command + "\n"
                    + "        return self");
            testLines.add("    page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_CLEAR_APP_DATA.equals(action)) {
            methods.add("    @allure.step(" + LocatorPython.pythonString(stepTitle(step)) + ")\n"
                    + "    def " + method + "(self) -> \"" + className + "\":\n"
                    + "        self.driver.execute_script("
                    + LocatorPython.pythonString("mobile: clearApp")
                    + ", {\"appId\": "
                    + LocatorPython.pythonString(step.param("package")) + "})\n"
                    + "        return self");
            testLines.add("    page." + method + "()");
            return true;
        }
        if (FlowStep.ACTION_WAIT_DISAPPEAR.equals(action)
                || FlowStep.ACTION_ASSERT_TOAST.equals(action)
                || FlowStep.ACTION_ASSERT_SCREENSHOT.equals(action)
                || FlowStep.ACTION_GET_TEXT.equals(action)
                || FlowStep.ACTION_GET_ATTRIBUTE.equals(action)
                || FlowStep.ACTION_GET_COORD.equals(action)
                || FlowStep.ACTION_SET_VAR.equals(action)
                || FlowStep.ACTION_CLOSE_DIALOG.equals(action)
                || FlowStep.ACTION_PERMISSION.equals(action)
                || FlowStep.ACTION_NOTIFICATION.equals(action)
                || FlowStep.ACTION_SWITCH_CONTEXT.equals(action)
                || FlowStep.ACTION_SWITCH_WINDOW.equals(action)
                || FlowStep.ACTION_ROTATE.equals(action)
                || FlowStep.ACTION_NETWORK.equals(action)
                || FlowStep.ACTION_MOCK_LOCATION.equals(action)
                || FlowStep.ACTION_PICK_IMAGE.equals(action)
                || FlowStep.ACTION_UPLOAD_FILE.equals(action)
                || FlowStep.ACTION_TAKE_PHOTO.equals(action)
                || FlowStep.ACTION_SAVE_SCREENSHOT.equals(action)
                || FlowStep.ACTION_RECORD_SCREEN.equals(action)
                || FlowStep.ACTION_SCRIPT.equals(action)
                || FlowStep.ACTION_IF.equals(action)
                || FlowStep.ACTION_LOOP.equals(action)
                || FlowStep.ACTION_FOREACH.equals(action)
                || FlowStep.ACTION_SUBFLOW.equals(action)
                || FlowStep.ACTION_FAILURE_POLICY.equals(action)
                || FlowStep.ACTION_AUTO_SCREENSHOT.equals(action)
                || FlowStep.ACTION_SAVE_PAGE_SOURCE.equals(action)) {
            warnings.add("第 " + number + " 步「" + displayName(step)
                    + "」" + FlowStep.actionLabel(action)
                    + " 未自动生成：需要框架扩展或人工补全");
            testLines.add("    # 第 " + number + " 步 " + FlowStep.actionLabel(action)
                    + " 待补全");
            return true;
        }
        return false;
    }

    private static void missingLocator(ArrayList<String> warnings,
                                       ArrayList<String> testLines,
                                       int number, FlowStep step) {
        warnings.add("第 " + number + " 步「" + displayName(step) + "」缺少稳定定位");
        testLines.add("    # 第 " + number + " 步缺少稳定定位，待补全");
    }

    private static String singleLocatorConst(FlowStep step, int number,
                                             ArrayList<String> locators,
                                             String targetPackage, String suffix) {
        String mode = "";
        String value = "";
        for (FlowStep.Candidate candidate : step.effectiveCandidates()) {
            if (candidate.usable()) {
                mode = candidate.mode;
                value = candidate.value;
                break;
            }
        }
        if (mode.isEmpty()) {
            String[] locator = locatorOf(step, targetPackage);
            if (locator != null) {
                mode = locator[0];
                value = locator[1];
            }
        }
        if (!FlowStep.isLocatorUsable(mode, value)) {
            return null;
        }
        String name = "LOCX_" + number + "_" + suffix;
        locators.add("    " + name + " = "
                + locatorExpression(mode, value, targetPackage));
        return name;
    }

    private static double coordinateRatio(FlowStep step, boolean x) {
        if (step.hasCoordinateFallback()) {
            return x ? step.coordinateXRatio : step.coordinateYRatio;
        }
        double value = numberParam(step, x ? "x" : "y", 50d);
        return value / 100d;
    }

    private static double numberParam(FlowStep step, String key, double fallback) {
        try {
            return Double.parseDouble(step.param(key).trim());
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static int intParam(FlowStep step, String key, int fallback) {
        return (int) numberParam(step, key, fallback);
    }

    private static int keyCode(String key) {
        if ("Home".equalsIgnoreCase(key)) {
            return 3;
        }
        if ("最近任务".equals(key)) {
            return 187;
        }
        if ("音量+".equals(key)) {
            return 24;
        }
        if ("音量-".equals(key)) {
            return 25;
        }
        if ("电源".equals(key)) {
            return 26;
        }
        return -1;
    }

    /** flow-1225-1916 / 登录流程 → 可用于 Python 文件名的唯一小写后缀。 */
    static String slug(Flow flow) {
        String name = flow == null || flow.name == null ? "" : flow.name;
        String id = flow == null || flow.id == null ? "" : flow.id;
        return EnglishName.slug(name, id);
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

    /** 兼容旧调用：稳定定位统一优先 resource-id，再到无障碍描述。 */
    private static ArrayList<FlowStep.Candidate> locatorCandidates(FlowStep step) {
        ArrayList<FlowStep.Candidate> list = new ArrayList<>(step.effectiveCandidates());
        list.sort((left, right) -> Integer.compare(
                candidatePriority(left.mode), candidatePriority(right.mode)));
        return list;
    }

    private static int candidatePriority(String mode) {
        if (FlowStep.LOC_RESOURCE_ID.equals(mode)) {
            return 0;
        }
        if (FlowStep.LOC_DESCRIPTION.equals(mode)) {
            return 1;
        }
        return 2;
    }

    private static String constants(ArrayList<String> names) {
        StringBuilder out = new StringBuilder();
        for (String name : names) {
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append("self.").append(name);
        }
        return out.toString();
    }

    private static String fallbackCall(FlowStep step, String anchorConst,
                                       boolean coordinateFallback,
                                       double xRatio, double yRatio) {
        StringBuilder out = new StringBuilder("self._tap_fallback(");
        if (anchorConst != null) {
            out.append("anchor_locator=self.").append(anchorConst).append(", ")
                    .append("anchor_x=")
                    .append(String.format(Locale.US, "%.6f", step.anchorXRatio))
                    .append(", ")
                    .append("anchor_y=")
                    .append(String.format(Locale.US, "%.6f", step.anchorYRatio));
            if (coordinateFallback) {
                out.append(", ");
            }
        }
        if (coordinateFallback) {
            out.append("x_ratio=")
                    .append(String.format(Locale.US, "%.6f", xRatio))
                    .append(", ")
                    .append("y_ratio=")
                    .append(String.format(Locale.US, "%.6f", yRatio));
        }
        if (step.referenceOrientation != null && !step.referenceOrientation.isEmpty()) {
            if (anchorConst != null || coordinateFallback) {
                out.append(", ");
            }
            out.append("expected_orientation=")
                    .append(LocatorPython.pythonString(step.referenceOrientation));
        }
        out.append(")");
        return out.toString();
    }

    private static String helperCode() {
        return "    def _first_visible(self, *locators):\n"
                + "        for locator in locators:\n"
                + "            if self.is_visible(locator, timeout=0.5):\n"
                + "                return locator\n"
                + "        raise AssertionError(\"候选定位全部未命中\")\n\n"
                + "    def _any_visible(self, *locators):\n"
                + "        for locator in locators:\n"
                + "            if self.is_visible(locator, timeout=0.5):\n"
                + "                return True\n"
                + "        return False\n\n"
                + "    def _tap_fallback(self, anchor_locator=None, anchor_x=0.5,\n"
                + "                      anchor_y=0.5, x_ratio=None, y_ratio=None,\n"
                + "                      expected_orientation=None):\n"
                + "        if anchor_locator is not None:\n"
                + "            try:\n"
                + "                box = self.wait_visible(anchor_locator, timeout=1.0).rect\n"
                + "                self.driver.execute_script(\n"
                + "                    " + LocatorPython.pythonString("mobile: clickGesture") + ",\n"
                + "                    {\"x\": int(box[\"x\"] + box[\"width\"] * anchor_x),\n"
                + "                     \"y\": int(box[\"y\"] + box[\"height\"] * anchor_y)},\n"
                + "                )\n"
                + "                return\n"
                + "            except Exception:\n"
                + "                pass\n"
                + "        if x_ratio is None or y_ratio is None:\n"
                + "            raise AssertionError(\"没有可用的兜底坐标\")\n"
                + "        if expected_orientation:\n"
                + "            actual = str(getattr(self.driver, \"orientation\", \"\") or \"\").lower()\n"
                + "            if actual and actual != expected_orientation.lower():\n"
                + "                raise AssertionError(\"屏幕方向与坐标参考不一致，请重新校准坐标\")\n"
                + "        size = self.driver.get_window_size()\n"
                + "        self.driver.execute_script(\n"
                + "            " + LocatorPython.pythonString("mobile: clickGesture") + ",\n"
                + "            {\"x\": int(size[\"width\"] * x_ratio),\n"
                + "             \"y\": int(size[\"height\"] * y_ratio)},\n"
                + "        )\n";
    }

    /** 兼容旧流程：主定位缺失时按 resource-id → 无障碍描述补全。 */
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
        if (FlowStep.LOC_TEXT.equals(mode)) {
            return androidUiSelectorExpression("text", value);
        }
        if (FlowStep.LOC_TEXT_STARTS.equals(mode)) {
            return androidUiSelectorExpression("textStartsWith", value);
        }
        if (FlowStep.LOC_TEXT_CONTAINS.equals(mode)) {
            return androidUiSelectorExpression("textContains", value);
        }
        return null;
    }

    private static boolean isTextMode(String mode) {
        return FlowStep.LOC_TEXT.equals(mode)
                || FlowStep.LOC_TEXT_STARTS.equals(mode)
                || FlowStep.LOC_TEXT_CONTAINS.equals(mode);
    }

    private static String xpathLocatorExpression(String mode, String value) {
        String literal = LocatorBuilder.xpathLiteral(value);
        if (FlowStep.LOC_TEXT.equals(mode)) {
            return "(AppiumBy.XPATH, "
                    + LocatorPython.pythonString("//*[@text=" + literal + "]") + ")";
        }
        if (FlowStep.LOC_TEXT_STARTS.equals(mode)) {
            return "(AppiumBy.XPATH, "
                    + LocatorPython.pythonString("//*[starts-with(@text, "
                    + literal + ")]") + ")";
        }
        return "(AppiumBy.XPATH, "
                + LocatorPython.pythonString("//*[contains(@text, "
                + literal + ")]") + ")";
    }

    private static String androidUiSelectorExpression(String method, String value) {
        String escaped = value == null ? "" : value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
        return "(AppiumBy.ANDROID_UIAUTOMATOR, "
                + LocatorPython.pythonString("new UiSelector()." + method
                + "(\"" + escaped + "\")") + ")";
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
