package com.jobmate.uiprobe;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 在一次捕获的无障碍节点树内生成 XPath / UiSelector 候选。
 * “当前页唯一”只表示在本次无障碍树内唯一，仍应在 Appium 的页面源中验证。
 */
final class LocatorBuilder {
    private static final int ID = 1;
    private static final int DESC = 1 << 1;
    private static final int TEXT = 1 << 2;
    private static final int CLASS = 1 << 3;
    private static final int[] CHOICE_ORDER = {
            ID, ID | DESC, ID | TEXT, ID | CLASS,
            DESC, DESC | TEXT, DESC | CLASS,
            TEXT, TEXT | CLASS,
            CLASS,
            ID | DESC | TEXT, DESC | TEXT | CLASS,
            ID | DESC | CLASS, ID | TEXT | CLASS, ID | DESC | TEXT | CLASS
    };

    private final List<ProbeTree.Node> all = new ArrayList<>();
    private final Map<String, Integer> countCache = new HashMap<>();
    private final Map<ProbeTree.Node, Cond> uniqueCache = new IdentityHashMap<>();

    LocatorBuilder(ProbeTree tree) {
        for (ProbeTree.Node root : tree.roots) {
            collect(root);
        }
    }

    UiLocator build(ProbeTree.Node target) {
        if (target == null) {
            return null;
        }
        Cond base = base(target);
        List<Cond> choices = choices(target);
        Cond unique = bestUnique(choices);

        String xpath = "";
        boolean xpathStable = false;
        if (unique != null) {
            xpath = "//*[" + predicate(unique) + "]";
            xpathStable = true;
        } else if (base != null) {
            Anchored anchored = findAnchor(target, choices, base);
            if (anchored != null) {
                xpath = anchored.xpath;
                xpathStable = anchored.stable;
            } else {
                int ordinal = ordinal(base, target, null);
                if (ordinal > 0) {
                    xpath = "(//*[" + predicate(base) + "])[" + ordinal + "]";
                }
            }
        }

        String selector = "";
        boolean selectorStable = false;
        if (unique != null) {
            selector = uiSelector(unique, -1);
            selectorStable = true;
        } else if (base != null) {
            int ordinal = ordinal(base, target, null);
            if (ordinal > 0) {
                selector = uiSelector(base, ordinal - 1);
            }
        }

        if (xpath.isEmpty() && selector.isEmpty()) {
            return null;
        }
        return new UiLocator(xpath, selector, ancestorPath(target), xpathStable, selectorStable);
    }

    private void collect(ProbeTree.Node node) {
        all.add(node);
        for (ProbeTree.Node child : node.children) {
            collect(child);
        }
    }

    private List<Cond> choices(ProbeTree.Node node) {
        int available = available(node);
        List<Cond> result = new ArrayList<>();
        for (int mask : CHOICE_ORDER) {
            if ((available & mask) == mask) {
                result.add(new Cond(node, mask));
            }
        }
        return result;
    }

    private int available(ProbeTree.Node node) {
        int mask = 0;
        if (!node.resourceId.isEmpty()) {
            mask |= ID;
        }
        if (!node.description.isEmpty()) {
            mask |= DESC;
        }
        if (!node.text.isEmpty() && !node.editable) {
            mask |= TEXT;
        }
        if (!node.className.isEmpty()) {
            mask |= CLASS;
        }
        return mask;
    }

    private Cond base(ProbeTree.Node node) {
        int available = available(node);
        int mask = (available & ID) != 0 ? ID
                : (available & DESC) != 0 ? DESC
                : (available & TEXT) != 0 ? TEXT
                : (available & CLASS) != 0 ? CLASS : 0;
        return mask == 0 ? null : new Cond(node, mask);
    }

    private Cond bestUnique(List<Cond> choices) {
        Cond best = null;
        int bestRank = Integer.MAX_VALUE;
        for (Cond condition : choices) {
            if (count(condition) == 1) {
                int rank = rank(condition.mask);
                if (rank < bestRank) {
                    best = condition;
                    bestRank = rank;
                }
            }
        }
        return best;
    }

    /**
     * 最简优先：先比条件数量，再比字段优先级。
     * ID > content-desc > text > class，避免为了少几个字符改用更脆弱的字段。
     */
    private static int rank(int mask) {
        return (Integer.bitCount(mask) << 4)
                + ((mask & ID) == 0 ? 8 : 0)
                + ((mask & DESC) == 0 ? 4 : 0)
                + ((mask & TEXT) == 0 ? 2 : 0)
                + ((mask & CLASS) == 0 ? 1 : 0);
    }

    private Cond uniqueFor(ProbeTree.Node node) {
        if (uniqueCache.containsKey(node)) {
            return uniqueCache.get(node);
        }
        Cond result = bestUnique(choices(node));
        uniqueCache.put(node, result);
        return result;
    }

    private Anchored findAnchor(ProbeTree.Node target, List<Cond> targetChoices, Cond base) {
        Anchored fallback = null;
        for (ProbeTree.Node parent = target.parent; parent != null; parent = parent.parent) {
            Cond anchor = uniqueFor(parent);
            if (anchor == null) {
                continue;
            }
            if (fallback == null) {
                int baseCount = countDescendants(parent, base);
                int ordinal = ordinal(base, target, parent);
                if (baseCount > 0 && ordinal > 0) {
                    fallback = new Anchored(
                            "(//*[" + predicate(anchor) + "]//*[" + predicate(base) + "])[" + ordinal + "]",
                            false
                    );
                }
            }
            Cond bestChoice = null;
            int bestRank = Integer.MAX_VALUE;
            for (Cond choice : targetChoices) {
                if (countDescendants(parent, choice) == 1) {
                    int rank = rank(choice.mask);
                    if (rank < bestRank) {
                        bestChoice = choice;
                        bestRank = rank;
                    }
                }
            }
            if (bestChoice != null) {
                return new Anchored(
                        "//*[" + predicate(anchor) + "]//*[" + predicate(bestChoice) + "]",
                        true
                );
            }
        }
        return fallback;
    }

    private int ordinal(Cond condition, ProbeTree.Node target, ProbeTree.Node ancestor) {
        int ordinal = 0;
        for (ProbeTree.Node node : all) {
            if (ancestor != null && !isDescendant(node, ancestor)) {
                continue;
            }
            if (!matches(condition, node)) {
                continue;
            }
            ordinal++;
            if (node == target) {
                return ordinal;
            }
        }
        return 0;
    }

    private int countDescendants(ProbeTree.Node ancestor, Cond condition) {
        int count = 0;
        for (ProbeTree.Node node : all) {
            if (isDescendant(node, ancestor) && matches(condition, node)) {
                count++;
            }
        }
        return count;
    }

    private static boolean isDescendant(ProbeTree.Node node, ProbeTree.Node ancestor) {
        for (ProbeTree.Node parent = node.parent; parent != null; parent = parent.parent) {
            if (parent == ancestor) {
                return true;
            }
        }
        return false;
    }

    private int count(Cond condition) {
        String key = condition.key();
        Integer cached = countCache.get(key);
        if (cached != null) {
            return cached;
        }
        int count = 0;
        for (ProbeTree.Node node : all) {
            if (matches(condition, node)) {
                count++;
            }
        }
        countCache.put(key, count);
        return count;
    }

    private boolean matches(Cond condition, ProbeTree.Node node) {
        int mask = condition.mask;
        ProbeTree.Node owner = condition.owner;
        if ((mask & ID) != 0 && !owner.resourceId.equals(node.resourceId)) {
            return false;
        }
        if ((mask & DESC) != 0 && !owner.description.equals(node.description)) {
            return false;
        }
        if ((mask & TEXT) != 0 && !owner.text.equals(node.text)) {
            return false;
        }
        return (mask & CLASS) == 0 || owner.className.equals(node.className);
    }

    private String predicate(Cond condition) {
        StringBuilder out = new StringBuilder();
        appendPredicate(out, condition, ID, "resource-id", condition.owner.resourceId);
        appendPredicate(out, condition, DESC, "content-desc", condition.owner.description);
        appendPredicate(out, condition, TEXT, "text", condition.owner.text);
        appendPredicate(out, condition, CLASS, "class", condition.owner.className);
        return out.toString();
    }

    private void appendPredicate(
            StringBuilder out, Cond condition, int bit, String attribute, String value
    ) {
        if ((condition.mask & bit) == 0) {
            return;
        }
        if (out.length() > 0) {
            out.append(" and ");
        }
        out.append('@').append(attribute).append('=').append(xpathLiteral(value));
    }

    private String uiSelector(Cond condition, int instance) {
        StringBuilder out = new StringBuilder("new UiSelector()");
        appendMethod(out, condition, ID, "resourceId", condition.owner.resourceId);
        appendMethod(out, condition, DESC, "description", condition.owner.description);
        appendMethod(out, condition, TEXT, "text", condition.owner.text);
        appendMethod(out, condition, CLASS, "className", condition.owner.className);
        if (instance >= 0) {
            out.append(".instance(").append(instance).append(')');
        }
        return out.toString();
    }

    private void appendMethod(
            StringBuilder out, Cond condition, int bit, String method, String value
    ) {
        if ((condition.mask & bit) == 0) {
            return;
        }
        out.append('.').append(method).append('(').append(javaLiteral(value)).append(')');
    }

    private String ancestorPath(ProbeTree.Node target) {
        List<String> names = new ArrayList<>();
        for (ProbeTree.Node parent = target.parent; parent != null; parent = parent.parent) {
            String simple = simpleClassName(parent.className);
            if (!simple.isEmpty()) {
                names.add(0, simple);
            }
        }
        return String.join(" > ", names);
    }

    private static String simpleClassName(String value) {
        int dot = value.lastIndexOf('.');
        return dot < 0 ? value : value.substring(dot + 1);
    }

    private static String javaLiteral(String value) {
        return "\"" + value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r") + "\"";
    }

    /** 生成 XPath 字符串字面量；导出 Page Object 时复用同一转义规则。 */
    static String xpathLiteral(String value) {
        if (!value.contains("'")) {
            return "'" + value + "'";
        }
        if (!value.contains("\"")) {
            return "\"" + value + "\"";
        }
        List<String> tokens = new ArrayList<>();
        String[] parts = value.split("'", -1);
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].isEmpty()) {
                tokens.add("'" + parts[i] + "'");
            }
            if (i < parts.length - 1) {
                tokens.add("\"'\"");
            }
        }
        if (tokens.size() == 1) {
            return tokens.get(0);
        }
        return "concat(" + String.join(", ", tokens) + ")";
    }

    private static final class Cond {
        final ProbeTree.Node owner;
        final int mask;

        Cond(ProbeTree.Node owner, int mask) {
            this.owner = owner;
            this.mask = mask;
        }

        String key() {
            StringBuilder out = new StringBuilder().append(mask);
            if ((mask & ID) != 0) {
                out.append('\u0001').append('i').append(owner.resourceId);
            }
            if ((mask & DESC) != 0) {
                out.append('\u0001').append('d').append(owner.description);
            }
            if ((mask & TEXT) != 0) {
                out.append('\u0001').append('t').append(owner.text);
            }
            if ((mask & CLASS) != 0) {
                out.append('\u0001').append('c').append(owner.className);
            }
            return out.toString();
        }
    }

    private static final class Anchored {
        final String xpath;
        final boolean stable;

        Anchored(String xpath, boolean stable) {
            this.xpath = xpath;
            this.stable = stable;
        }
    }
}
