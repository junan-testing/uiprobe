package com.jobmate.uiprobe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 步骤动作目录：动作名称、关键参数、默认值与输入类型。
 * 添加步骤列表、参数编辑、卡片摘要和导出都以这份清单为唯一来源。
 */
final class ActionCatalog {
    static final String TEXT = "text";
    static final String NUMBER = "number";
    static final String DECIMAL = "decimal";
    static final String MULTILINE = "multiline";
    static final String CHOICE = "choice";
    static final String LOCATOR = "locator";
    static final String LOCATOR2 = "locator2";
    static final String BOOL = "bool";

    static final class Param {
        final String key;
        final String label;
        final String type;
        final String hint;
        final String defaultValue;
        final String[] options;

        Param(String key, String label, String type, String hint,
              String defaultValue, String... options) {
            this.key = key;
            this.label = label;
            this.type = type;
            this.hint = hint == null ? "" : hint;
            this.defaultValue = defaultValue == null ? "" : defaultValue;
            this.options = options == null ? new String[0] : options;
        }
    }

    static final class Action {
        final String id;
        final String label;
        final List<Param> params;
        final boolean needsLocator;

        Action(String id, String label, boolean needsLocator, Param... params) {
            this.id = id;
            this.label = label;
            this.needsLocator = needsLocator;
            this.params = new ArrayList<>();
            for (Param param : params) {
                this.params.add(param);
            }
        }

        Param param(String key) {
            for (Param param : params) {
                if (param.key.equals(key)) {
                    return param;
                }
            }
            return null;
        }
    }

    private static final List<Action> ACTIONS = new ArrayList<>();
    private static final Map<String, Action> BY_ID = new LinkedHashMap<>();
    private static final Map<String, String> CATEGORY = new LinkedHashMap<>();
    static final String CAT_BASIC = "基础操作";
    static final String CAT_APP = "应用操作";
    static final String CAT_WAIT_ASSERT = "等待与断言";
    static final String CAT_VAR = "变量与数据";
    static final String CAT_DEVICE = "设备与交互";
    static final String CAT_FLOW = "流程控制";
    static final String[] CATEGORIES = {
            CAT_BASIC, CAT_APP, CAT_WAIT_ASSERT, CAT_VAR, CAT_DEVICE, CAT_FLOW
    };

    private static Param text(String key, String label) {
        return new Param(key, label, TEXT, "", "");
    }

    private static Param text(String key, String label, String defaultValue) {
        return new Param(key, label, TEXT, "", defaultValue);
    }

    private static Param number(String key, String label, String defaultValue) {
        return new Param(key, label, NUMBER, "", defaultValue);
    }

    private static Param decimal(String key, String label, String defaultValue) {
        return new Param(key, label, DECIMAL, "", defaultValue);
    }

    private static Param multiline(String key, String label, String defaultValue) {
        return new Param(key, label, MULTILINE, "", defaultValue);
    }

    private static Param choice(String key, String label, String defaultValue,
                                String... options) {
        return new Param(key, label, CHOICE, "", defaultValue, options);
    }

    private static Param locator(String label) {
        return new Param("locator", label, LOCATOR, "", "");
    }

    private static Param locator2(String label) {
        return new Param("locator2", label, LOCATOR2, "", "");
    }

    private static Param bool(String key, String label, boolean defaultValue) {
        return new Param(key, label, BOOL, "", defaultValue ? "1" : "0");
    }

    private static void add(Action action) {
        ACTIONS.add(action);
        BY_ID.put(action.id, action);
    }

    private static void category(String category, String... ids) {
        for (String id : ids) {
            CATEGORY.put(id, category);
        }
    }

    static {
        category(CAT_BASIC,
                FlowStep.ACTION_CLICK, FlowStep.ACTION_CLICK_COORD,
                FlowStep.ACTION_LONG_CLICK, FlowStep.ACTION_DOUBLE_CLICK,
                FlowStep.ACTION_INPUT, FlowStep.ACTION_CLEAR_INPUT,
                FlowStep.ACTION_IME_ENTER, FlowStep.ACTION_HIDE_KEYBOARD,
                FlowStep.ACTION_SWIPE, FlowStep.ACTION_SWIPE_FIND,
                FlowStep.ACTION_DRAG, FlowStep.ACTION_PINCH,
                FlowStep.ACTION_SCROLL_TO, FlowStep.ACTION_BACK, FlowStep.ACTION_KEY);
        category(CAT_APP,
                FlowStep.ACTION_LAUNCH, FlowStep.ACTION_CLOSE_APP,
                FlowStep.ACTION_RESTART_APP, FlowStep.ACTION_CLEAR_APP_DATA,
                FlowStep.ACTION_INSTALL_APP, FlowStep.ACTION_UNINSTALL_APP);
        category(CAT_WAIT_ASSERT,
                FlowStep.ACTION_WAIT, FlowStep.ACTION_WAIT_APPEAR,
                FlowStep.ACTION_WAIT_DISAPPEAR, FlowStep.ACTION_WAIT_CLICKABLE,
                FlowStep.ACTION_ASSERT_TEXT_CONTAINS, FlowStep.ACTION_ASSERT_TEXT_EQUALS,
                FlowStep.ACTION_ASSERT_EXISTS, FlowStep.ACTION_ASSERT_VISIBLE,
                FlowStep.ACTION_ASSERT_ATTRIBUTE, FlowStep.ACTION_ASSERT_TOAST,
                FlowStep.ACTION_ASSERT_ACTIVITY, FlowStep.ACTION_ASSERT_SCREENSHOT);
        category(CAT_VAR,
                FlowStep.ACTION_GET_TEXT, FlowStep.ACTION_GET_ATTRIBUTE,
                FlowStep.ACTION_GET_COORD, FlowStep.ACTION_SET_VAR);
        category(CAT_DEVICE,
                FlowStep.ACTION_SWITCH_CONTEXT, FlowStep.ACTION_SWITCH_WINDOW,
                FlowStep.ACTION_ROTATE, FlowStep.ACTION_NETWORK,
                FlowStep.ACTION_MOCK_LOCATION, FlowStep.ACTION_PICK_IMAGE,
                FlowStep.ACTION_UPLOAD_FILE, FlowStep.ACTION_TAKE_PHOTO,
                FlowStep.ACTION_SAVE_SCREENSHOT, FlowStep.ACTION_RECORD_SCREEN,
                FlowStep.ACTION_CLOSE_DIALOG, FlowStep.ACTION_PERMISSION,
                FlowStep.ACTION_NOTIFICATION);
        category(CAT_FLOW,
                FlowStep.ACTION_SCRIPT, FlowStep.ACTION_IF, FlowStep.ACTION_LOOP,
                FlowStep.ACTION_FOREACH, FlowStep.ACTION_SUBFLOW,
                FlowStep.ACTION_FAILURE_POLICY, FlowStep.ACTION_AUTO_SCREENSHOT,
                FlowStep.ACTION_SAVE_PAGE_SOURCE, FlowStep.ACTION_COMMENT);
        add(new Action(FlowStep.ACTION_CLICK, "点击", true, locator("定位器")));
        add(new Action(FlowStep.ACTION_CLICK_COORD, "点击（坐标）", false,
                decimal("x", "X（0–100）", "50"),
                decimal("y", "Y（0–100）", "50")));
        add(new Action(FlowStep.ACTION_LONG_CLICK, "长按", true,
                locator("定位器"), number("duration", "时长（毫秒）", "600")));
        add(new Action(FlowStep.ACTION_DOUBLE_CLICK, "双击", true, locator("定位器")));
        add(new Action(FlowStep.ACTION_INPUT, "输入", true,
                locator("定位器"), text("text", "文本")));
        add(new Action(FlowStep.ACTION_CLEAR_INPUT, "清除输入框", true, locator("定位器")));
        add(new Action(FlowStep.ACTION_IME_ENTER, "回车", false));
        add(new Action(FlowStep.ACTION_HIDE_KEYBOARD, "收起键盘", false));
        add(new Action(FlowStep.ACTION_SWIPE, "滑动", false,
                decimal("startX", "起点 X（0–100）", "50"),
                decimal("startY", "起点 Y（0–100）", "80"),
                decimal("endX", "终点 X（0–100）", "50"),
                decimal("endY", "终点 Y（0–100）", "20"),
                number("duration", "时长（毫秒）", "300")));
        add(new Action(FlowStep.ACTION_SWIPE_FIND, "滑动查找元素", true,
                locator("定位器"),
                choice("direction", "方向", "向上", "向上", "向下", "向左", "向右"),
                number("maxCount", "最大次数", "5")));
        add(new Action(FlowStep.ACTION_DRAG, "拖拽", true,
                locator("起点定位器"), locator2("终点定位器")));
        add(new Action(FlowStep.ACTION_PINCH, "双指缩放", false,
                decimal("centerX", "中心 X（0–100）", "50"),
                decimal("centerY", "中心 Y（0–100）", "50"),
                decimal("scale", "缩放比例", "2.0")));
        add(new Action(FlowStep.ACTION_SCROLL_TO, "滚动到元素", true,
                locator("定位器"),
                choice("direction", "方向", "向上", "向上", "向下", "向左", "向右")));
        add(new Action(FlowStep.ACTION_BACK, "返回", false));
        add(new Action(FlowStep.ACTION_KEY, "物理按键", false,
                choice("key", "按键", "Home", "Home", "音量+", "音量-", "电源", "最近任务")));
        add(new Action(FlowStep.ACTION_LAUNCH, "启动应用", false,
                text("package", "包名"), text("activity", "Activity（可选）")));
        add(new Action(FlowStep.ACTION_CLOSE_APP, "关闭应用", false,
                text("package", "包名")));
        add(new Action(FlowStep.ACTION_RESTART_APP, "重启应用", false,
                text("package", "包名"),
                choice("mode", "方式", "软复位", "软复位", "杀进程")));
        add(new Action(FlowStep.ACTION_CLEAR_APP_DATA, "清除应用数据", false,
                text("package", "包名")));
        add(new Action(FlowStep.ACTION_INSTALL_APP, "安装应用", false,
                text("path", "包路径")));
        add(new Action(FlowStep.ACTION_UNINSTALL_APP, "卸载应用", false,
                text("package", "包名")));
        add(new Action(FlowStep.ACTION_WAIT, "等待（固定）", false,
                number("ms", "毫秒", "1000")));
        add(new Action(FlowStep.ACTION_WAIT_APPEAR, "等待元素出现", true,
                locator("定位器"), number("timeout", "超时（毫秒）", "5000")));
        add(new Action(FlowStep.ACTION_WAIT_DISAPPEAR, "等待元素消失", true,
                locator("定位器"), number("timeout", "超时（毫秒）", "5000")));
        add(new Action(FlowStep.ACTION_WAIT_CLICKABLE, "等待元素可点击", true,
                locator("定位器"), number("timeout", "超时（毫秒）", "5000")));
        add(new Action(FlowStep.ACTION_ASSERT_TEXT_CONTAINS, "断言：文本包含", true,
                locator("定位器"), text("expected", "期望文本")));
        add(new Action(FlowStep.ACTION_ASSERT_TEXT_EQUALS, "断言：文本相等", true,
                locator("定位器"), text("expected", "期望文本")));
        add(new Action(FlowStep.ACTION_ASSERT_EXISTS, "断言：元素存在", true,
                locator("定位器"), bool("negate", "取反", false)));
        add(new Action(FlowStep.ACTION_ASSERT_VISIBLE, "断言：元素可见", true,
                locator("定位器"), bool("negate", "取反", false)));
        add(new Action(FlowStep.ACTION_ASSERT_ATTRIBUTE, "断言：元素属性", true,
                locator("定位器"), text("attrName", "属性名"),
                text("expected", "期望值")));
        add(new Action(FlowStep.ACTION_ASSERT_TOAST, "断言：Toast", false,
                text("text", "文本"), number("timeout", "超时（毫秒）", "3000")));
        add(new Action(FlowStep.ACTION_ASSERT_ACTIVITY, "断言：当前页面/Activity", false,
                text("expected", "期望值")));
        add(new Action(FlowStep.ACTION_ASSERT_SCREENSHOT, "断言：截图对比", false,
                text("baseline", "基准图"), decimal("similarity", "相似度阈值", "0.90")));
        add(new Action(FlowStep.ACTION_GET_TEXT, "获取文本存变量", true,
                locator("定位器"), text("varName", "变量名")));
        add(new Action(FlowStep.ACTION_GET_ATTRIBUTE, "获取属性存变量", true,
                locator("定位器"), text("attrName", "属性名"), text("varName", "变量名")));
        add(new Action(FlowStep.ACTION_GET_COORD, "获取坐标存变量", true,
                locator("定位器"), text("varName", "变量名")));
        add(new Action(FlowStep.ACTION_SET_VAR, "设置变量", false,
                text("varName", "变量名"), text("value", "值")));
        add(new Action(FlowStep.ACTION_CLOSE_DIALOG, "关闭弹窗", false,
                text("keywords", "关键词列表（逗号分隔）", "允许,取消,关闭,知道了")));
        add(new Action(FlowStep.ACTION_PERMISSION, "权限处理", false,
                choice("decision", "处理方式", "授权", "授权", "拒绝")));
        add(new Action(FlowStep.ACTION_NOTIFICATION, "通知栏操作", false,
                choice("operation", "操作", "下拉", "下拉", "点击通知", "清除"),
                text("text", "通知文字（可选）")));
        add(new Action(FlowStep.ACTION_SWITCH_CONTEXT, "切换上下文", false,
                choice("context", "上下文", "NATIVE", "NATIVE", "WEBVIEW")));
        add(new Action(FlowStep.ACTION_SWITCH_WINDOW, "切换窗口", false,
                text("handle", "窗口句柄")));
        add(new Action(FlowStep.ACTION_ROTATE, "屏幕旋转", false,
                choice("orientation", "方向", "横屏", "横屏", "竖屏")));
        add(new Action(FlowStep.ACTION_NETWORK, "网络切换", false,
                choice("network", "网络", "恢复", "断网", "飞行模式", "恢复")));
        add(new Action(FlowStep.ACTION_MOCK_LOCATION, "定位模拟", false,
                decimal("lat", "纬度", ""), decimal("lng", "经度", "")));
        add(new Action(FlowStep.ACTION_PICK_IMAGE, "相册选图", false,
                number("index", "图片序号", "1")));
        add(new Action(FlowStep.ACTION_UPLOAD_FILE, "上传文件", false,
                text("path", "文件路径")));
        add(new Action(FlowStep.ACTION_TAKE_PHOTO, "拍照", false,
                text("savePath", "保存路径")));
        add(new Action(FlowStep.ACTION_SAVE_SCREENSHOT, "截图", false,
                text("savePath", "保存路径")));
        add(new Action(FlowStep.ACTION_RECORD_SCREEN, "录屏", false,
                choice("toggle", "开关", "开", "开", "关"),
                text("savePath", "保存路径")));
        add(new Action(FlowStep.ACTION_SCRIPT, "执行自定义脚本", false,
                choice("lang", "类型", "JS", "JS", "代码片段"),
                multiline("code", "代码", "")));
        add(new Action(FlowStep.ACTION_IF, "条件执行 if", false,
                text("condition", "条件"), multiline("substeps", "子步骤", "")));
        add(new Action(FlowStep.ACTION_LOOP, "循环", false,
                number("count", "次数", "3"), multiline("substeps", "子步骤", "")));
        add(new Action(FlowStep.ACTION_FOREACH, "遍历数据", false,
                text("dataSource", "数据源"), multiline("substeps", "子步骤", "")));
        add(new Action(FlowStep.ACTION_SUBFLOW, "子流程引用", false,
                text("flowId", "流程 ID")));
        add(new Action(FlowStep.ACTION_FAILURE_POLICY, "失败策略", false,
                choice("policy", "策略", "停止", "停止", "继续", "重试N次"),
                number("retryCount", "重试次数", "1")));
        add(new Action(FlowStep.ACTION_AUTO_SCREENSHOT, "失败自动截图", false,
                bool("enabled", "开关", false)));
        add(new Action(FlowStep.ACTION_SAVE_PAGE_SOURCE, "保存页面源", false,
                bool("enabled", "开关", false)));
        add(new Action(FlowStep.ACTION_COMMENT, "注释/说明", false,
                multiline("text", "文本", "")));
    }

    private ActionCatalog() {
    }

    static List<Action> all() {
        return ACTIONS;
    }

    static Action find(String id) {
        return BY_ID.get(id == null ? "" : id);
    }

    static String label(String action) {
        Action def = find(action);
        if (def != null) {
            return def.label;
        }
        return action == null ? "" : action;
    }

    static String category(String action) {
        String category = CATEGORY.get(action == null ? "" : action);
        return category == null ? CAT_FLOW : category;
    }

    static List<Action> actionsIn(String category) {
        ArrayList<Action> result = new ArrayList<>();
        for (Action action : ACTIONS) {
            if (category.equals(category(action.id))) {
                result.add(action);
            }
        }
        return result;
    }
}
