package com.jobmate.uiprobe;

import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Date;
import java.util.Locale;

/**
 * 流程 / 文件夹 / 工作流的名称规范：去掉首尾空白与零宽字符，同级同类名称忽略大小写唯一；
 * 默认名称为「类型-HHmmss」，同一秒内重复时追加 -2、-3，保证自动生成的名字不撞车。
 */
final class NameLogic {
    private NameLogic() {
    }

    static String normalize(String raw) {
        return NameSet.clean(raw);
    }

    static boolean isBlank(String raw) {
        return normalize(raw).isEmpty();
    }

    /** 名称集合中是否已有同名项（忽略首尾空白与大小写）。 */
    static boolean contains(Collection<String> existing, String name) {
        String target = normalize(name);
        if (target.isEmpty() || existing == null) {
            return false;
        }
        for (String item : existing) {
            if (target.equalsIgnoreCase(normalize(item))) {
                return true;
            }
        }
        return false;
    }

    /** 名称已存在时追加 -2、-3…，用于自动默认名与复制流程。 */
    static String unique(String base, Collection<String> existing) {
        String candidate = normalize(base);
        if (candidate.isEmpty()) {
            candidate = "未命名";
        }
        if (!contains(existing, candidate)) {
            return candidate;
        }
        for (int suffix = 2; ; suffix++) {
            String next = candidate + "-" + suffix;
            if (!contains(existing, next)) {
                return next;
            }
        }
    }

    /** 默认名称：类型名 + 时间戳（HHmmss），并保证在现有名称中唯一。 */
    static String defaultName(String type, Collection<String> existing, long nowMillis) {
        String prefix = normalize(type);
        if (prefix.isEmpty()) {
            prefix = "未命名";
        }
        String stamp = new SimpleDateFormat("HHmmss", Locale.CHINA)
                .format(new Date(nowMillis));
        return unique(prefix + "-" + stamp, existing);
    }

    /** 中文按拼音、英文忽略大小写的名称排序；空名排最后。 */
    static int compareNames(String left, String right) {
        String a = normalize(left);
        String b = normalize(right);
        if (a.isEmpty() || b.isEmpty()) {
            return a.isEmpty() ? (b.isEmpty() ? 0 : 1) : -1;
        }
        return java.text.Collator.getInstance(Locale.CHINA).compare(a, b);
    }
}
