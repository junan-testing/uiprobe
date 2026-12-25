package com.jobmate.uiprobe;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PageObjectExporterTest {

    @Test
    public void exportsPageObjectAndPytestForRecordedFlow() {
        Flow flow = new Flow();
        flow.id = "5ce4455a-2d6e-4118-aad8-39ea6baaec76";
        flow.name = "流程-1225-1916";
        flow.targetPackage = "com.hpbr.bosszhipin";

        FlowStep launch = new FlowStep();
        launch.action = FlowStep.ACTION_LAUNCH;
        launch.name = "启动 com.hpbr.bosszhipin";
        launch.inputText = "com.hpbr.bosszhipin";
        flow.steps.add(launch);

        FlowStep wait = FlowStep.launchApprovalWait("com.hpbr.bosszhipin");
        flow.steps.add(wait);

        FlowStep input = new FlowStep();
        input.action = FlowStep.ACTION_INPUT;
        input.name = "输入 医药软件";
        input.locatorMode = FlowStep.LOC_RESOURCE_ID;
        input.locatorValue = "com.hpbr.bosszhipin:id/et_search";
        input.inputText = "医药软件";
        flow.steps.add(input);

        PageObjectExporter.Bundle bundle =
                PageObjectExporter.export(flow, ".MainActivity");

        assertTrue(bundle.pageFileName.equals("flow_1225_1916_page.py"));
        assertTrue(bundle.testFileName.equals("test_flow_1225_1916.py"));
        assertTrue(bundle.pageCode.contains("class Flow12251916Page(BasePage):"));
        assertTrue(bundle.pageCode.contains("LOC_3_1 = (AppiumBy.ID, "));
        assertTrue(bundle.pageCode.contains("def enter_3(self, value: str)"));
        assertTrue(bundle.testCode.contains("from pages.flow_1225_1916_page import"));
        assertTrue(bundle.testCode.contains("page.enter_3(\"医药软件\")"));
        assertTrue(bundle.testCode.contains("pytest.mark.device"));
        assertTrue(bundle.configSnippet.contains("APP_PACKAGE = com.hpbr.bosszhipin"));
        assertTrue(bundle.guide.contains("testcases/test_flow_1225_1916.py --run-device"));
    }

    @Test
    public void variablesUseEnvironmentAndUnsupportedStepsAreListed() {
        Flow flow = new Flow();
        flow.name = "登录";
        flow.targetPackage = "com.demo.app";

        FlowStep input = new FlowStep();
        input.action = FlowStep.ACTION_INPUT;
        input.name = "输入密码";
        input.locatorMode = FlowStep.LOC_RESOURCE_ID;
        input.locatorValue = "com.demo.app:id/password";
        input.inputText = "${password}";
        flow.steps.add(input);

        FlowStep emptyClick = new FlowStep();
        emptyClick.action = FlowStep.ACTION_CLICK;
        emptyClick.name = "空点击";
        emptyClick.locatorMode = FlowStep.LOC_NONE;
        flow.steps.add(emptyClick);

        PageObjectExporter.Bundle bundle = PageObjectExporter.export(flow, "");

        assertTrue(bundle.testCode.contains("import os"));
        assertTrue(bundle.testCode.contains("os.getenv(\"UIPROBE_PASSWORD\", \"\")"));
        assertTrue(bundle.warnings.size() == 1);
        assertTrue(bundle.warnings.get(0).contains("空点击"));
        assertTrue(bundle.testCode.contains("缺少稳定定位"));
        assertTrue(bundle.configSnippet.contains("APP_ACTIVITY = <填写启动 Activity>"));
    }

    @Test
    public void slugIsSafeForChineseNameAndDigits() {
        Flow chinese = new Flow();
        chinese.name = "登录流程";
        chinese.id = "abcdef123456";
        String slug = PageObjectExporter.slug(chinese);
        assertTrue(slug.equals("login_flow"));
        assertTrue(slug.matches("[a-z][a-z0-9_]*"));
        assertTrue(PageObjectExporter.className(slug).matches("[A-Z][A-Za-z0-9]*"));

        Flow words = new Flow();
        words.name = "搜索商品页面";
        words.id = "ignored";
        assertTrue(PageObjectExporter.slug(words).equals("search_product_page"));

        Flow sync = new Flow();
        sync.name = "同步流程";
        sync.id = "ignored";
        assertTrue(PageObjectExporter.slug(sync).equals("sync_flow"));

        Flow module = new Flow();
        module.name = "登录模块";
        module.id = "ignored";
        assertTrue(PageObjectExporter.slug(module).equals("login_module"));

        Flow brand = new Flow();
        brand.name = "Boss直聘";
        brand.id = "ignored";
        assertTrue(PageObjectExporter.slug(brand).equals("boss_zhipin"));

        Flow numbered = new Flow();
        numbered.name = "流程-1225-1916";
        numbered.id = "ignored";
        assertTrue(PageObjectExporter.slug(numbered).equals("flow_1225_1916"));
        assertTrue(PageObjectExporter.className("flow_1225_1916")
                .equals("Flow12251916Page"));
    }

    @Test
    public void exportWithForcedSlugUsesEnglishNameForBatch() {
        Flow flow = new Flow();
        flow.name = "登录流程";
        flow.id = "x";
        PageObjectExporter.Bundle bundle =
                PageObjectExporter.exportWithSlug(flow, ".MainActivity", 0, 0, "login_flow_2");
        assertTrue(bundle.slug.equals("login_flow_2"));
        assertTrue(bundle.pageFileName.equals("login_flow_2_page.py"));
        assertTrue(bundle.testFileName.equals("test_login_flow_2.py"));
        assertTrue(bundle.className.equals("FlowLoginFlow2Page"));
    }

    @Test
    public void coordinateFallbackExportsAsScreenRatioTap() {
        Flow flow = new Flow();
        flow.name = "Boss直聘";
        flow.targetPackage = "com.hpbr.bosszhipin";
        FlowStep click = new FlowStep();
        click.action = FlowStep.ACTION_CLICK;
        click.name = "点击（坐标兜底）";
        click.left = 964;
        click.top = 184;
        click.right = 1024;
        click.bottom = 244;
        flow.steps.add(click);

        PageObjectExporter.Bundle bundle =
                PageObjectExporter.export(flow, ".MainActivity", 1080, 2400);

        assertTrue(bundle.pageCode.contains("self.driver.get_window_size()"));
        assertTrue(bundle.pageCode.contains("0.920370"));
        assertTrue(bundle.pageCode.contains("0.089167"));
        assertTrue(bundle.pageCode.contains("\"mobile: clickGesture\""));
        assertTrue(bundle.warnings.get(0).contains("坐标兜底"));
    }

    @Test
    public void multipleCandidatesExportInPriorityOrder() {
        Flow flow = new Flow();
        flow.name = "多候选";
        flow.targetPackage = "com.demo.app";
        FlowStep input = new FlowStep();
        input.action = FlowStep.ACTION_INPUT;
        input.name = "输入关键词";
        input.locatorMode = FlowStep.LOC_RESOURCE_ID;
        input.locatorValue = "com.demo.app:id/search";
        input.addCandidate(FlowStep.LOC_RESOURCE_ID, "com.demo.app:id/search");
        input.addCandidate(FlowStep.LOC_DESCRIPTION, "搜索框");
        input.inputText = "abc";
        flow.steps.add(input);

        PageObjectExporter.Bundle bundle = PageObjectExporter.export(flow, ".MainActivity");

        assertTrue(bundle.pageCode.contains("LOC_1_1 = (AppiumBy.ID,"));
        assertTrue(bundle.pageCode.contains("LOC_1_2 = (AppiumBy.ACCESSIBILITY_ID,"));
        assertTrue(bundle.pageCode.contains(
                "self._first_visible(self.LOC_1_1, self.LOC_1_2)"));
    }

    @Test
    public void locatorPriorityEndsWithUiSelectorThenXPathFallback() {
        Flow flow = new Flow();
        flow.name = "保存按钮";
        flow.targetPackage = "com.demo.app";
        FlowStep click = new FlowStep();
        click.action = FlowStep.ACTION_CLICK;
        click.name = "点击保存";
        click.locatorMode = FlowStep.LOC_DESCRIPTION;
        click.locatorValue = "保存按钮";
        click.addCandidate(FlowStep.LOC_DESCRIPTION, "保存按钮");
        click.addCandidate(FlowStep.LOC_RESOURCE_ID, "com.demo.app:id/save");
        click.addCandidate(FlowStep.LOC_TEXT, "保存");
        flow.steps.add(click);

        PageObjectExporter.Bundle bundle = PageObjectExporter.export(flow, ".MainActivity");
        String code = bundle.pageCode;

        int id = code.indexOf("LOC_1_1 = (AppiumBy.ID,");
        int desc = code.indexOf("LOC_1_2 = (AppiumBy.ACCESSIBILITY_ID,");
        int uiSelector = code.indexOf("LOC_1_3 = (AppiumBy.ANDROID_UIAUTOMATOR,");
        int xpath = code.indexOf("LOC_1_3_XPATH = (AppiumBy.XPATH,");
        assertTrue(id >= 0 && id < desc && desc < uiSelector && uiSelector < xpath);
        assertTrue(code.contains("new UiSelector().text("));
        assertTrue(code.contains(
                "self._first_visible(self.LOC_1_1, self.LOC_1_2, "
                        + "self.LOC_1_3, self.LOC_1_3_XPATH)"));
    }

    @Test
    public void imeEnterStepExportsEnterKeyCode() {
        Flow flow = new Flow();
        flow.name = "搜索回车";
        flow.targetPackage = "com.demo.app";
        FlowStep enter = new FlowStep();
        enter.action = FlowStep.ACTION_IME_ENTER;
        enter.name = "回车";
        flow.steps.add(enter);

        PageObjectExporter.Bundle bundle = PageObjectExporter.export(flow, ".MainActivity");

        assertTrue(bundle.pageCode.contains("def press_enter_1(self)"));
        assertTrue(bundle.pageCode.contains("self.driver.press_keycode(66)"));
    }

    @Test
    public void anchorFallbackAndClickValidationAreExported() {
        Flow flow = new Flow();
        flow.name = "图标兜底";
        flow.targetPackage = "com.demo.app";
        FlowStep click = new FlowStep();
        click.action = FlowStep.ACTION_CLICK;
        click.name = "点击搜索";
        click.locatorMode = FlowStep.LOC_NONE;
        click.anchorMode = FlowStep.LOC_RESOURCE_ID;
        click.anchorValue = "com.demo.app:id/toolbar";
        click.anchorXRatio = 0.9f;
        click.anchorYRatio = 0.5f;
        click.coordinateXRatio = 0.9f;
        click.coordinateYRatio = 0.08f;
        click.referenceOrientation = "portrait";
        click.validateMode = FlowStep.LOC_RESOURCE_ID;
        click.validateValue = "com.demo.app:id/search";
        click.validateTimeoutMs = 1500;
        flow.steps.add(click);

        PageObjectExporter.Bundle bundle =
                PageObjectExporter.export(flow, ".MainActivity", 1080, 2400);

        assertTrue(bundle.pageCode.contains("ANCHOR_1 = (AppiumBy.ID,"));
        assertTrue(bundle.pageCode.contains("VALIDATE_1 = (AppiumBy.ID,"));
        assertTrue(bundle.pageCode.contains(
                "self._tap_fallback(anchor_locator=self.ANCHOR_1"));
        assertTrue(bundle.pageCode.contains(
                "expected_orientation=\"portrait\""));
        assertTrue(bundle.pageCode.contains(
                "self.wait_visible(self.VALIDATE_1, timeout=1.50)"));
    }
}
