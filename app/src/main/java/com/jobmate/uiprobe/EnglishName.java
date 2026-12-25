package com.jobmate.uiprobe;

import java.lang.reflect.Method;
import java.util.Locale;

/**
 * 流程/文件夹英文代码名：常见中文词优先映射为英文，剩余中文用 Android ICU 转写。
 * 结果统一为 ASCII snake_case，可直接用于 Python 文件名和类名。
 */
final class EnglishName {
    private static final String[][] GLOSSARY = {
            {"自动投递", "auto_apply"}, {"定时任务", "scheduled_task"},
            {"同步流程", "sync_flow"}, {"搜索流程", "search_flow"},
            {"消息列表", "message_list"},
            {"个人中心", "profile"}, {"购物车", "cart"}, {"搜索商品", "search_product"},
            {"登录流程", "login_flow"}, {"支付流程", "payment_flow"}, {"下单流程", "checkout_flow"},
            {"工作流", "workflow"}, {"编排", "orchestration"}, {"商品", "product"},
            {"订单", "order"}, {"登录", "login"}, {"搜索", "search"}, {"页面", "page"},
            {"流程", "flow"}, {"首页", "home"}, {"设置", "settings"}, {"我的", "profile"},
            {"消息", "message"}, {"支付", "pay"}, {"详情", "detail"}, {"列表", "list"},
            {"编辑", "edit"}, {"发布", "publish"}, {"评论", "comment"}, {"注册", "register"},
            {"退出", "logout"}, {"新增", "add"}, {"删除", "delete"}, {"保存", "save"},
            {"确认", "confirm"}, {"返回", "back"}, {"帮助", "help"}, {"关于", "about"},
            {"同步", "sync"}, {"海投", "bulk_apply"}, {"投递", "apply"}, {"自动", "auto"},
            {"刷新", "refresh"}, {"发送", "send"}, {"选择", "select"}, {"等待", "wait"},
            {"点击", "click"}, {"输入", "input"}, {"滑动", "swipe"}, {"回车", "enter"},
            {"录制", "record"}, {"回放", "replay"}, {"定时", "schedule"}, {"任务", "task"},
            {"应用", "app"}, {"程序", "app"}, {"权限", "permission"}, {"冻结", "freeze"},
            {"探查", "probe"}, {"悬浮窗", "overlay"}, {"气泡", "bubble"}, {"直聘", "zhipin"},
            {"模块", "module"}, {"文件夹", "folder"}, {"验证码", "captcha"},
            {"密码", "password"}, {"手机号", "phone"}, {"短信", "sms"}, {"账号", "account"},
            {"简历", "resume"}, {"职位", "job"}, {"公司", "company"}, {"招聘", "recruit"},
            {"求职", "job_seek"}, {"附件", "attachment"}, {"图片", "image"}, {"文件", "file"},
            {"筛选", "filter"}, {"分享", "share"}, {"收藏", "favorite"}, {"下载", "download"},
            {"上传", "upload"}, {"清理", "clear"}
    };

    private EnglishName() {
    }

    static String slug(String name, String fallbackId) {
        String source = name == null ? "" : name;
        source = translateKnownWords(source);
        source = transliterateRemainingHan(source);
        String raw = toSnake(source);
        if (raw.isEmpty()) {
            String id = fallbackId == null ? "" : fallbackId.replaceAll("[^a-z0-9]", "").toLowerCase(Locale.ROOT);
            raw = id.isEmpty() ? "flow" : "flow_" + id.substring(0, Math.min(id.length(), 8));
        }
        if (Character.isDigit(raw.charAt(0))) {
            raw = "flow_" + raw;
        }
        if (raw.length() > 64) {
            raw = raw.substring(0, 64);
            int cut = raw.lastIndexOf('_');
            if (cut > 12) {
                raw = raw.substring(0, cut);
            }
        }
        raw = raw.replaceAll("_+", "_").replaceAll("^_+|_+$", "");
        return raw.isEmpty() ? "flow" : raw;
    }

    private static String translateKnownWords(String source) {
        String translated = source;
        for (String[] pair : GLOSSARY) {
            translated = translated.replace(pair[0], " " + pair[1] + " ");
        }
        return translated;
    }

    private static String transliterateRemainingHan(String source) {
        boolean hasHan = false;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                hasHan = true;
                break;
            }
        }
        if (!hasHan) {
            return source;
        }
        try {
            Class<?> cls = Class.forName("android.icu.text.Transliterator");
            Method getInstance = cls.getMethod("getInstance", String.class);
            Object transliterator = getInstance.invoke(null, "Han-Latin; Latin-ASCII");
            if (transliterator == null) {
                return source;
            }
            Method transliterate = cls.getMethod("transliterate", String.class);
            Object result = transliterate.invoke(transliterator, source);
            return result == null ? source : result.toString();
        } catch (Exception | LinkageError ignored) {
            // Android 8/9 无 android.icu.text.Transliterator；已翻译的常用词仍可用。
            return source;
        }
    }

    private static String toSnake(String source) {
        return source.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
    }
}
