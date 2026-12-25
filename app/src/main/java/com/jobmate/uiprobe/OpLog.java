package com.jobmate.uiprobe;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 操作日志（v2.2.0）：分优先级（错误/警告/信息/调试），本地持久化，
 * 上限裁剪防膨胀，可按级筛选与关键词查找。纯逻辑可单测。
 * 记录关键操作：录制启停/保存、回放结果、定时执行、权限变化、冻结/清除、导出等。
 * 绝不记录密码等敏感内容。
 */
final class OpLog {
    static final int ERROR = 0;
    static final int WARN = 1;
    static final int INFO = 2;
    static final int DEBUG = 3;
    static final String[] LEVEL_LABELS = {"ERROR", "WARN", "INFO", "DEBUG"};
    static final int MAX_ENTRIES = 500;
    private static final String FILE_NAME = "oplog.txt";
    private static final int MAX_FILE_BYTES = 4 * 1024 * 1024;

    static final class Entry {
        final int level;
        final long time;
        final String message;

        Entry(int level, long time, String message) {
            this.level = clampLevel(level);
            this.time = time;
            this.message = message == null ? "" : message;
        }
    }

    private OpLog() {
    }

    static int clampLevel(int level) {
        return Math.max(ERROR, Math.min(DEBUG, level));
    }

    static String levelLabel(int level) {
        return LEVEL_LABELS[clampLevel(level)];
    }

    // ---------- 纯逻辑：序列化 / 裁剪 / 过滤查找 ----------

    static String serialize(List<Entry> entries) {
        StringBuilder builder = new StringBuilder();
        for (Entry entry : entries) {
            builder.append(entry.level).append('\t').append(entry.time).append('\t')
                    .append(escape(entry.message)).append('\n');
        }
        return builder.toString();
    }

    static List<Entry> deserialize(String raw) {
        ArrayList<Entry> entries = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return entries;
        }
        for (String line : raw.split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            String[] parts = line.split("\t", 3);
            if (parts.length < 3) {
                continue;
            }
            try {
                entries.add(new Entry(Integer.parseInt(parts[0]),
                        Long.parseLong(parts[1]), unescape(parts[2])));
            } catch (NumberFormatException ignored) {
                // 跳过损坏行，不让一条坏数据毁掉整个日志
            }
        }
        return entries;
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n");
    }

    private static String unescape(String value) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '\\' && i + 1 < value.length()) {
                char next = value.charAt(++i);
                builder.append(next == 't' ? '\t' : next == 'n' ? '\n' : next);
            } else {
                builder.append(ch);
            }
        }
        return builder.toString();
    }

    /** 超过上限裁掉最旧的，保留最近 MAX_ENTRIES 条。 */
    static List<Entry> trim(List<Entry> entries, int max) {
        if (entries.size() <= max) {
            return entries;
        }
        return new ArrayList<>(entries.subList(entries.size() - max, entries.size()));
    }

    /**
     * 按级筛选 + 关键词查找，结果按时间倒序（最新在前）。
     * levelFilter 为 -1 表示全部级别。
     */
    static List<Entry> filter(List<Entry> entries, int levelFilter, String keyword) {
        String query = keyword == null ? "" : keyword.trim().toLowerCase();
        ArrayList<Entry> result = new ArrayList<>();
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry entry = entries.get(i);
            if (levelFilter >= 0 && entry.level != levelFilter) {
                continue;
            }
            if (!query.isEmpty() && !entry.message.toLowerCase().contains(query)
                    && !levelLabel(entry.level).contains(query)) {
                continue;
            }
            result.add(entry);
        }
        return result;
    }

    static int countLevel(List<Entry> entries, int level) {
        int count = 0;
        for (Entry entry : entries) {
            if (entry.level == level) {
                count++;
            }
        }
        return count;
    }

    // ---------- 文件持久化 ----------

    private static File file(Context context) {
        return new File(context.getFilesDir(), FILE_NAME);
    }

    static synchronized List<Entry> readAll(Context context) {
        File file = file(context);
        if (!file.exists()) {
            return new ArrayList<>();
        }
        // readAllBytes() 需要 API 33，而 minSdk 26：手动分块读取并限制 4MB，避免旧设备崩溃与大文件 OOM
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int total = 0;
            int n;
            while ((n = in.read(buffer)) != -1) {
                total += n;
                if (total > MAX_FILE_BYTES) {
                    return new ArrayList<>();
                }
                out.write(buffer, 0, n);
            }
            return deserialize(new String(out.toByteArray(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    static synchronized void append(Context context, int level, String message) {
        if (context == null || message == null || message.isEmpty()) {
            return;
        }
        List<Entry> entries = readAll(context);
        entries.add(new Entry(level, System.currentTimeMillis(), message));
        writeAll(context, trim(entries, MAX_ENTRIES));
    }

    static synchronized void clear(Context context) {
        writeAll(context, new ArrayList<>());
    }

    private static void writeAll(Context context, List<Entry> entries) {
        try (FileOutputStream out = new FileOutputStream(file(context))) {
            out.write(serialize(entries).getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // 日志写失败不能影响主功能
        }
    }

    static void error(Context context, String message) {
        append(context, ERROR, message);
    }

    static void warn(Context context, String message) {
        append(context, WARN, message);
    }

    static void info(Context context, String message) {
        append(context, INFO, message);
    }

    static void debug(Context context, String message) {
        append(context, DEBUG, message);
    }
}
