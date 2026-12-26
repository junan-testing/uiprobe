package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class ActionCatalogTest {

    @Test
    public void catalogContainsEveryActionFromTheComponentList() {
        String[] required = {
                "点击", "点击（坐标）", "长按", "双击", "输入", "清除输入框",
                "回车", "收起键盘", "滑动", "滑动查找元素", "拖拽", "双指缩放",
                "滚动到元素", "返回", "物理按键", "启动应用", "关闭应用", "重启应用",
                "清除应用数据", "安装应用", "卸载应用", "等待（固定）",
                "等待元素出现", "等待元素消失", "等待元素可点击",
                "断言：文本包含", "断言：文本相等", "断言：元素存在", "断言：元素可见",
                "断言：元素属性", "断言：Toast", "断言：当前页面/Activity",
                "断言：截图对比", "获取文本存变量", "获取属性存变量", "获取坐标存变量",
                "设置变量", "关闭弹窗", "权限处理", "通知栏操作", "切换上下文",
                "切换窗口", "屏幕旋转", "网络切换", "定位模拟", "相册选图", "上传文件",
                "拍照", "截图", "录屏", "执行自定义脚本", "条件执行 if", "循环",
                "遍历数据", "子流程引用", "失败策略", "失败自动截图", "保存页面源",
                "注释/说明"
        };
        Set<String> labels = new HashSet<>();
        for (ActionCatalog.Action action : ActionCatalog.all()) {
            labels.add(action.label);
        }
        for (String label : required) {
            assertTrue("缺少动作：" + label, labels.contains(label));
        }
    }

    @Test
    public void actionIdsAndParamKeysAreUnique() {
        Set<String> ids = new HashSet<>();
        for (ActionCatalog.Action action : ActionCatalog.all()) {
            assertTrue("动作 id 重复：" + action.id, ids.add(action.id));
            Set<String> keys = new HashSet<>();
            for (ActionCatalog.Param param : action.params) {
                assertTrue(action.label + " 参数键重复：" + param.key,
                        keys.add(param.key));
            }
        }
    }

    @Test
    public void keyActionsExposeTheRequiredParameters() {
        ActionCatalog.Action click = ActionCatalog.find(FlowStep.ACTION_CLICK_COORD);
        assertNotNull(click);
        assertNotNull(click.param("x"));
        assertNotNull(click.param("y"));

        ActionCatalog.Action longClick = ActionCatalog.find(FlowStep.ACTION_LONG_CLICK);
        assertNotNull(longClick.param("locator"));
        assertNotNull(longClick.param("duration"));

        ActionCatalog.Action swipe = ActionCatalog.find(FlowStep.ACTION_SWIPE);
        assertNotNull(swipe.param("startX"));
        assertNotNull(swipe.param("startY"));
        assertNotNull(swipe.param("endX"));
        assertNotNull(swipe.param("endY"));
        assertNotNull(swipe.param("duration"));

        ActionCatalog.Action drag = ActionCatalog.find(FlowStep.ACTION_DRAG);
        assertNotNull(drag.param("locator"));
        assertNotNull(drag.param("locator2"));
    }

    @Test
    public void unknownActionKeepsItsIdAsLabel() {
        assertEquals("unknown_action", ActionCatalog.label("unknown_action"));
        assertFalse(ActionCatalog.all().isEmpty());
    }

    @Test
    public void everyActionBelongsToOneOfTheSixCategories() {
        Set<String> categories = new HashSet<>();
        for (String category : ActionCatalog.CATEGORIES) {
            categories.add(category);
        }
        assertEquals(6, categories.size());
        for (ActionCatalog.Action action : ActionCatalog.all()) {
            assertTrue("动作没有分类：" + action.label,
                    categories.contains(ActionCatalog.category(action.id)));
        }
        assertEquals(15, ActionCatalog.actionsIn(ActionCatalog.CAT_BASIC).size());
        assertTrue(ActionCatalog.actionsIn(ActionCatalog.CAT_FLOW).size() >= 9);
    }
}
