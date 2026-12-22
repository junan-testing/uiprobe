package com.jobmate.uiprobe;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** 控件名称的轻量规范化与去重，不落盘。 */
final class NameSet {
    private final LinkedHashSet<String> values = new LinkedHashSet<>();

    void add(CharSequence raw) {
        String name = clean(raw);
        if (!name.isEmpty()) {
            values.add(name);
        }
    }

    List<String> list() {
        return new ArrayList<>(values);
    }

    int size() {
        return values.size();
    }

    static String clean(CharSequence raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length());
        boolean pendingSpace = false;
        for (int i = 0; i < raw.length(); ) {
            int cp = Character.codePointAt(raw, i);
            i += Character.charCount(cp);
            if (cp == 0xFFFC || cp == 0x200B || cp == 0xFEFF) {
                continue;
            }
            if (Character.isWhitespace(cp)) {
                pendingSpace = out.length() > 0;
                continue;
            }
            if (Character.isISOControl(cp)) {
                continue;
            }
            if (pendingSpace) {
                out.append(' ');
                pendingSpace = false;
            }
            out.appendCodePoint(cp);
        }
        return out.toString();
    }
}
