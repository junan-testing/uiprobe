package com.jobmate.uiprobe;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 定位与代码抽屉：最简 XPath / UiSelector、完整祖先层级、单属性复制和 Python 代码。
 * 数据来自 UiNode.attachLocator()；只在当前无障碍树内判断唯一性。
 */
final class LocatorSheet {
    private static String lastTab = "locator";

    private final MainActivity a;
    private final ArrayList<UiNode> nodes;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int index;
    private String tab = "locator";
    private Dialog dialog;
    private TextView subView;
    private TextView hierarchyView;
    private TextView countView;
    private Button prevButton;
    private Button nextButton;
    private Button locatorTab;
    private Button attrsTab;
    private Button pythonTab;
    private LinearLayout body;
    private MaxHeightScrollView bodyScroll;

    LocatorSheet(MainActivity activity, List<UiNode> source, int startIndex) {
        a = activity;
        nodes = new ArrayList<>(source);
        index = Math.max(0, Math.min(startIndex, Math.max(0, nodes.size() - 1)));
        tab = lastTab;
    }

    void show() {
        if (nodes.isEmpty()) {
            a.ui.toastLong("当前页没有控件");
            return;
        }
        buildDialog();
        render();
        dialog.show();
        applyWindowLayout();
        Window shownWindow = dialog.getWindow();
        if (shownWindow != null) {
            shownWindow.getDecorView().post(() -> {
                if (dialog != null && dialog.isShowing()) {
                    applyWindowLayout();
                }
            });
        }
    }

    private void buildDialog() {
        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0.30f;
            window.setAttributes(params);
        }

        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = new GradientDrawable();
        background.setColor(a.palette.bg);
        float radius = a.ui.dp(22);
        background.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        sheet.setBackground(background);

        View grab = new View(a);
        grab.setBackground(a.ui.round(a.palette.separator, 999));
        LinearLayout.LayoutParams grabParams = new LinearLayout.LayoutParams(
                a.ui.dp(38), a.ui.dp(5));
        grabParams.gravity = Gravity.CENTER_HORIZONTAL;
        grabParams.setMargins(0, a.ui.dp(6), 0, a.ui.dp(8));
        sheet.addView(grab, grabParams);

        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.TOP);
        header.setPadding(a.ui.dp(16), 0, a.ui.dp(16), a.ui.dp(4));
        LinearLayout titleBox = new LinearLayout(a);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = a.ui.text("定位与代码", 22, R.color.ui_text, a.WEIGHT_BOLD);
        title.setLetterSpacing(-0.01f);
        titleBox.addView(title);
        subView = a.ui.text("", 13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        subView.setLineSpacing(0, 1.08f);
        titleBox.addView(a.ui.withTop(subView, 2));
        hierarchyView = a.ui.text("", 11, R.color.ui_tertiary, a.WEIGHT_REGULAR);
        hierarchyView.setLineSpacing(0, 1.12f);
        titleBox.addView(a.ui.withTop(hierarchyView, 3));
        header.addView(titleBox, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button done = a.ui.makeButton();
        done.setText("完成");
        done.setTextSize(15);
        done.setMinWidth(0);
        done.setMinimumWidth(0);
        done.setPadding(a.ui.dp(12), 0, a.ui.dp(4), 0);
        a.ui.stylePlain(done);
        done.setOnClickListener(v -> dialog.dismiss());
        header.addView(done, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(44)));
        sheet.addView(header);

        LinearLayout nav = new LinearLayout(a);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(a.ui.dp(16), a.ui.dp(4), a.ui.dp(16), a.ui.dp(10));
        prevButton = navButton("上一项", R.drawable.ic_back, false);
        nextButton = navButton("下一项", R.drawable.ic_chevron, true);
        prevButton.setOnClickListener(v -> step(-1));
        nextButton.setOnClickListener(v -> step(1));
        nav.addView(prevButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(44)));
        countView = a.ui.text("", 13, R.color.ui_secondary, a.WEIGHT_REGULAR);
        countView.setGravity(Gravity.CENTER);
        nav.addView(countView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        nav.addView(nextButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, a.ui.dp(44)));
        sheet.addView(nav);

        LinearLayout tabBar = new LinearLayout(a);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackground(a.ui.round(a.palette.fill, 12));
        tabBar.setPadding(a.ui.dp(3), a.ui.dp(3), a.ui.dp(3), a.ui.dp(3));
        locatorTab = tabButton("定位器");
        attrsTab = tabButton("单属性");
        pythonTab = tabButton("Python");
        tabBar.addView(locatorTab, tabParams(0));
        tabBar.addView(attrsTab, tabParams(1));
        tabBar.addView(pythonTab, tabParams(2));
        locatorTab.setOnClickListener(v -> switchTab("locator"));
        attrsTab.setOnClickListener(v -> switchTab("attrs"));
        pythonTab.setOnClickListener(v -> switchTab("python"));
        LinearLayout.LayoutParams tabBarParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(44));
        tabBarParams.setMargins(a.ui.dp(16), 0, a.ui.dp(16), a.ui.dp(10));
        sheet.addView(tabBar, tabBarParams);

        bodyScroll = new MaxHeightScrollView(a);
        bodyScroll.setVerticalScrollBarEnabled(false);
        int screenHeight = a.getResources().getDisplayMetrics().heightPixels;
        bodyScroll.setMaxHeight(Math.max(a.ui.dp(220),
                Math.round(screenHeight * 0.82f) - a.ui.dp(250)));
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(a.ui.dp(16), 0, a.ui.dp(16), a.ui.dp(24));
        bodyScroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sheet.addView(bodyScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(sheet, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        applyWindowLayout();
    }

    /**
     * 必须在 setContentView / show 之后重新应用窗口尺寸。
     * 否则自定义 Dialog 会按默认浮窗主题收成一条很窄的竖条（v2.5.0 真机回归）。
     */
    private void applyWindowLayout() {
        Window window = dialog == null ? null : dialog.getWindow();
        if (window == null) {
            return;
        }
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        WindowManager.LayoutParams params = window.getAttributes();
        params.dimAmount = 0.30f;
        params.width = WindowManager.LayoutParams.MATCH_PARENT;
        params.height = WindowManager.LayoutParams.WRAP_CONTENT;
        params.gravity = Gravity.BOTTOM;
        window.setAttributes(params);
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT);
        window.setGravity(Gravity.BOTTOM);
    }

    private Button tabButton(String label) {
        Button button = a.ui.makeButton();
        button.setText(label);
        button.setTextSize(13);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(0, 0, 0, 0);
        return button;
    }

    private LinearLayout.LayoutParams tabParams(int order) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, a.ui.dp(38), 1f);
        if (order > 0) {
            params.setMarginStart(a.ui.dp(2));
        }
        return params;
    }

    private Button navButton(String label, int iconRes, boolean iconAfter) {
        Button button = a.ui.makeButton();
        button.setText(label);
        button.setTextSize(13);
        button.setMinHeight(a.ui.dp(44));
        button.setMinimumHeight(a.ui.dp(44));
        button.setPadding(a.ui.dp(8), 0, a.ui.dp(8), 0);
        button.setTextColor(a.palette.accentText);
        button.setBackground(a.ui.pressable(a.palette.fill, 12, 0xA6));
        Drawable icon = a.getResources().getDrawable(iconRes, a.getTheme()).mutate();
        icon.setTint(a.palette.accent);
        int size = a.ui.dp(17);
        icon.setBounds(0, 0, size, size);
        button.setCompoundDrawables(iconAfter ? null : icon, null,
                iconAfter ? icon : null, null);
        button.setCompoundDrawablePadding(a.ui.dp(3));
        return button;
    }

    private UiNode current() {
        return nodes.get(index);
    }

    private void step(int delta) {
        index = (index + delta + nodes.size()) % nodes.size();
        render();
    }

    private void switchTab(String next) {
        tab = next;
        lastTab = next;
        render();
    }

    private void render() {
        UiNode node = current();
        UiLocator locator = node.locator();
        String type = shortClass(node.className);
        subView.setText(node.name + (type.isEmpty() ? "" : " · " + type));
        hierarchyView.setText("层级："
                + (locator == null || locator.ancestorPath.isEmpty()
                ? "无" : locator.ancestorPath.replace(" > ", " › ")));
        countView.setText((index + 1) + " / " + nodes.size());
        a.ui.styleSegment(locatorTab, "locator".equals(tab));
        a.ui.styleSegment(attrsTab, "attrs".equals(tab));
        a.ui.styleSegment(pythonTab, "python".equals(tab));
        body.removeAllViews();
        if ("attrs".equals(tab)) {
            buildAttrs(node);
        } else if ("python".equals(tab)) {
            buildPython(node, locator);
        } else {
            buildLocator(node, locator);
        }
        bodyScroll.scrollTo(0, 0);
    }

    private String shortClass(String className) {
        if (className == null || className.isEmpty()) {
            return "";
        }
        int dot = className.lastIndexOf('.');
        return dot >= 0 ? className.substring(dot + 1) : className;
    }

    private void buildLocator(UiNode node, UiLocator locator) {
        if (locator == null || (!locator.hasXPath() && !locator.hasSelector())) {
            addMessage("当前控件还没有定位候选，请回到页面重新探查。");
            return;
        }
        if (locator.hasXPath()) {
            addCandidate("XPath", locator.xpath, locator.xpathStable, true, "复制 XPath");
        }
        if (locator.hasSelector()) {
            addCandidate("UiSelector", locator.uiSelector, locator.selectorStable,
                    false, "复制 UiSelector");
        }
        addNote("“当前页唯一”只按当前无障碍树计算，最终请在 Appium 的页面源中验证。"
                + "输入框当前值不用于生成候选。");
    }

    private void addCandidate(String type, String code, boolean stable,
                              boolean primary, String copyLabel) {
        LinearLayout card = a.ui.card();
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(a.ui.text(type, 15, R.color.ui_text, a.WEIGHT_BOLD),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(stateView(stable));
        card.addView(head);

        TextView valueView = codeView(code);
        card.addView(a.ui.withTop(valueView, 9));
        Button copy = copyButton(copyLabel, code, type, primary);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(50));
        copyParams.topMargin = a.ui.dp(10);
        card.addView(copy, copyParams);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = a.ui.dp(10);
        body.addView(card, cardParams);
    }

    private TextView codeView(String code) {
        TextView view = a.ui.text(code, 13, R.color.ui_text, a.WEIGHT_REGULAR);
        view.setTypeface(Typeface.MONOSPACE);
        view.setLineSpacing(0, 1.12f);
        view.setPadding(a.ui.dp(10), a.ui.dp(10), a.ui.dp(10), a.ui.dp(10));
        view.setBackground(a.ui.outlined(a.palette.fill, 10, a.palette.separator));
        return view;
    }

    private LinearLayout stateView(boolean stable) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int color = stable ? a.palette.green : a.palette.amber;
        View dot = new View(a);
        dot.setBackground(a.ui.circle(color));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(
                a.ui.dp(6), a.ui.dp(6));
        dotParams.setMarginEnd(a.ui.dp(5));
        row.addView(dot, dotParams);
        TextView text = a.ui.text(stable ? "最简 · 当前页唯一" : "最简 · 按位置，较脆弱",
                12, R.color.ui_text, a.WEIGHT_MEDIUM);
        text.setTextColor(color);
        row.addView(text);
        return row;
    }

    private Button copyButton(String label, String value, String toastLabel,
                              boolean primary) {
        Button button = a.ui.makeButton();
        button.setText(label);
        button.setTextSize(15);
        button.setMinHeight(a.ui.dp(50));
        button.setMinimumHeight(a.ui.dp(50));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        if (primary) {
            a.ui.stylePill(button, true);
        } else {
            a.ui.styleGray(button, a.palette.accentText);
        }
        setButtonIcon(button, R.drawable.ic_copy, 19);
        button.setOnClickListener(v -> copyButtonAction(button, label, value, toastLabel));
        return button;
    }

    private void copyButtonAction(Button button, String label, String value,
                                  String toastLabel) {
        copyToClipboard(toastLabel, value);
        button.setText("已复制");
        setButtonIcon(button, R.drawable.ic_check, 19);
        button.postDelayed(() -> {
            button.setText(label);
            setButtonIcon(button, R.drawable.ic_copy, 19);
        }, 1400);
    }

    private void setButtonIcon(Button button, int iconRes, int sizeDp) {
        Drawable icon = a.getResources().getDrawable(iconRes, a.getTheme()).mutate();
        icon.setTint(button.getCurrentTextColor());
        int size = a.ui.dp(sizeDp);
        icon.setBounds(0, 0, size, size);
        button.setCompoundDrawables(icon, null, null, null);
        button.setCompoundDrawablePadding(a.ui.dp(7));
    }

    private void buildAttrs(UiNode node) {
        addCaption("点按任意一行复制原始值，写自定义定位或断言时直接使用。");
        LinearLayout group = a.ui.group();
        String[] labels = {"资源 ID", "文本", "内容描述", "类名", "Bounds", "可点击", "可输入"};
        String[] values = {
                node.resourceId, node.value, node.description, node.className,
                node.boundsText(), node.clickable ? "true" : "false",
                node.editable ? "true" : "false"
        };
        for (int i = 0; i < labels.length; i++) {
            if (i > 0) {
                group.addView(a.ui.divider(14));
            }
            group.addView(attrRow(labels[i], values[i]));
        }
        LinearLayout.LayoutParams groupParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        groupParams.topMargin = a.ui.dp(10);
        body.addView(group, groupParams);
        addNote("空属性不可复制；可点击、可输入使用 Appium 常用的 true / false 写法。");
    }

    private LinearLayout attrRow(String labelText, String valueText) {
        boolean enabled = valueText != null && !valueText.isEmpty();
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setMinimumHeight(a.ui.dp(52));
        row.setPadding(a.ui.dp(14), a.ui.dp(12), a.ui.dp(14), a.ui.dp(12));
        row.setAlpha(enabled ? 1f : 0.45f);

        TextView label = a.ui.text(labelText, 12, R.color.ui_secondary, a.WEIGHT_REGULAR);
        row.addView(label, new LinearLayout.LayoutParams(a.ui.dp(78),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView value = a.ui.text(enabled ? valueText : "无", 13, R.color.ui_text,
                a.WEIGHT_REGULAR);
        value.setTypeface(Typeface.MONOSPACE);
        value.setLineSpacing(0, 1.1f);
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        valueParams.setMarginStart(a.ui.dp(10));
        row.addView(value, valueParams);
        ImageView copy = new ImageView(a);
        copy.setImageResource(R.drawable.ic_copy);
        copy.setColorFilter(a.palette.accent);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
                a.ui.dp(18), a.ui.dp(18));
        copyParams.setMarginStart(a.ui.dp(10));
        row.addView(copy, copyParams);
        if (enabled) {
            row.setOnClickListener(v -> copyToClipboard(labelText, valueText));
            row.setContentDescription("复制" + labelText);
        }
        return row;
    }

    private void buildPython(UiNode node, UiLocator locator) {
        addCaption("Appium Python Client 2.x 写法。复制前请确认依赖已安装。");
        addPythonCard("前置导入", LocatorPython.IMPORT_LINE, false,
                "复制导入语句", "导入语句");
        if (locator != null && locator.hasXPath()) {
            addPythonCard("XPath", LocatorPython.xpath(locator.xpath), true,
                    "复制 Python 代码", "Python 代码");
        }
        if (!node.resourceId.isEmpty()) {
            addPythonCard("resource-id", LocatorPython.resourceId(node.resourceId), false,
                    "复制 Python 代码", "Python 代码");
        }
        if (!node.description.isEmpty()) {
            addPythonCard("accessibility id",
                    LocatorPython.accessibilityId(node.description), false,
                    "复制 Python 代码", "Python 代码");
        }
        if (locator != null && locator.hasSelector()) {
            addPythonCard("UiSelector", LocatorPython.uiSelector(locator.uiSelector), false,
                    "复制 Python 代码", "Python 代码");
        }
        addNote("代码中的定位值来自当前快照；运行时仍需通过 Appium 的页面源验证。");
    }

    private void addPythonCard(String type, String code, boolean primary,
                               String copyLabel, String toastLabel) {
        LinearLayout card = a.ui.card();
        card.addView(a.ui.text(type, 15, R.color.ui_text, a.WEIGHT_BOLD));
        TextView codeView = codeView(code);
        card.addView(a.ui.withTop(codeView, 9));
        Button copy = copyButton(copyLabel, code, toastLabel, primary);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(50));
        copyParams.topMargin = a.ui.dp(10);
        card.addView(copy, copyParams);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = a.ui.dp(10);
        body.addView(card, cardParams);
    }

    private void addCaption(String text) {
        TextView caption = a.ui.text(text, 12, R.color.ui_tertiary, a.WEIGHT_REGULAR);
        caption.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = a.ui.dp(10);
        body.addView(caption, params);
    }

    private void addNote(String text) {
        View divider = new View(a);
        divider.setBackgroundColor(a.palette.separator);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, a.ui.dp(0.5f)));
        dividerParams.setMargins(0, a.ui.dp(2), 0, a.ui.dp(10));
        body.addView(divider, dividerParams);
        TextView note = a.ui.text(text, 12, R.color.ui_tertiary, a.WEIGHT_REGULAR);
        note.setLineSpacing(0, 1.12f);
        body.addView(note);
    }

    private void addMessage(String message) {
        TextView view = a.ui.text(message, 14, R.color.ui_secondary, a.WEIGHT_REGULAR);
        view.setGravity(Gravity.CENTER);
        view.setPadding(a.ui.dp(12), a.ui.dp(30), a.ui.dp(12), a.ui.dp(30));
        view.setBackground(a.ui.cardBackground());
        body.addView(view);
    }

    private void copyToClipboard(String label, String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) a.getSystemService(
                Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
        }
        a.ui.toast("已复制 · " + label);
    }
}
