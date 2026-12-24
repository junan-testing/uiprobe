package com.jobmate.uiprobe;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 弹窗（v2.4.0，《海投助手设计规范》v2.17.0 §6.11）：居中卡片 Alert（圆角 22、
 * 左右外边距 26dp、正文可滚动最大 420dp、44dp 行为区、破坏性红色）与底部操作表
 * （56 高行、17 文字、取消独立分组）。全部使用 Palette 跟随浅色 / 深色。
 */
final class AppleDialog {
    static final int BTN_NORMAL = 0;
    static final int BTN_BOLD = 1;
    static final int BTN_DESTRUCTIVE = 2;

    interface Pick {
        void onPick(int index);
    }

    interface Submit {
        void onSubmit(String value);
    }

    private AppleDialog() {
    }

    /** 信息弹窗：单按钮「知道了」。 */
    static void message(MainActivity a, String title, String message) {
        alert(a, title, message, null,
                new String[]{"知道了"}, new int[]{BTN_BOLD}, null);
    }

    /** 确认弹窗：取消（加粗）+ 确认（可设破坏性红色）。 */
    static void confirm(MainActivity a, String title, String message,
                        String cancelLabel, String okLabel, boolean danger, Runnable onOk) {
        alert(a, title, message, null,
                new String[]{cancelLabel, okLabel},
                new int[]{BTN_BOLD, danger ? BTN_DESTRUCTIVE : BTN_BOLD},
                index -> {
                    if (index == 1 && onOk != null) {
                        onOk.run();
                    }
                });
    }

    /** 输入弹窗：标题 + 说明 + 输入框 + 取消/保存。 */
    static void input(MainActivity a, String title, String message, String initial,
                      String hint, boolean password, Submit onSubmit) {
        EditText input = editText(a, initial, hint, password);
        input.setSelectAllOnFocus(true);
        alert(a, title, message, wrapInput(a, input),
                new String[]{"取消", "保存"}, new int[]{BTN_NORMAL, BTN_BOLD},
                index -> {
                    if (index == 1) {
                        onSubmit.onSubmit(input.getText().toString().trim());
                    }
                });
    }

    /** 提示输入（无说明行），兼容原 promptText 行为。 */
    static void prompt(MainActivity a, String title, String initial, Submit onSubmit) {
        input(a, title, null, initial, null, false, onSubmit);
    }

    /** 通用居中弹窗：customBody 可为 null；按钮 ≤2 横排、>2 竖排。 */
    static void alert(MainActivity a, String title, String message, View customBody,
                      String[] labels, int[] styles, Pick onPick) {
        AppSettings.Palette palette = a.palette;
        int dp = a.ui.dp(1);
        Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.dimAmount = 0.34f;
            window.setAttributes(lp);
            window.setGravity(Gravity.CENTER);
        }
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = a.ui.round(palette.card, 22);
        card.setBackground(bg);
        card.setElevation(a.ui.dp(16));

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(a.ui.dp(18), a.ui.dp(18), a.ui.dp(18), a.ui.dp(16));
        if (title != null && !title.isEmpty()) {
            TextView titleView = a.ui.text(title, 17, R.color.ui_text, a.WEIGHT_BOLD);
            titleView.setGravity(Gravity.CENTER);
            titleView.setLetterSpacing(-0.01f);
            body.addView(titleView);
        }
        if (message != null && !message.isEmpty()) {
            TextView messageView = a.ui.text(message, 14, R.color.ui_secondary, a.WEIGHT_REGULAR);
            messageView.setGravity(Gravity.CENTER);
            messageView.setLineSpacing(0, 1.22f);
            body.addView(a.ui.withTop(messageView, 4));
        }
        if (customBody != null) {
            body.addView(a.ui.withTop(customBody, 12));
        }
        MaxHeightScrollView bodyScroll = new MaxHeightScrollView(a);
        bodyScroll.setMaxHeight(a.ui.dp(420));
        bodyScroll.setVerticalScrollBarEnabled(false);
        bodyScroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(bodyScroll);

        View topDivider = new View(a);
        topDivider.setBackgroundColor(palette.separator);
        card.addView(topDivider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, a.ui.dp(0.5f))));

        boolean vertical = labels.length > 2;
        if (vertical) {
            for (int i = 0; i < labels.length; i++) {
                final int index = i;
                Button button = button(a, labels[i], styles[i], vertical);
                button.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (onPick != null) {
                        onPick.onPick(index);
                    }
                });
                card.addView(button);
                if (i < labels.length - 1) {
                    card.addView(hairline(a));
                }
            }
        } else {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < labels.length; i++) {
                final int index = i;
                Button button = button(a, labels[i], styles[i], false);
                button.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (onPick != null) {
                        onPick.onPick(index);
                    }
                });
                row.addView(button, new LinearLayout.LayoutParams(0, a.ui.dp(44), 1f));
                if (i < labels.length - 1) {
                    View divider = new View(a);
                    divider.setBackgroundColor(palette.separator);
                    LinearLayout.LayoutParams dividerParams =
                            new LinearLayout.LayoutParams(Math.max(1, a.ui.dp(0.5f)),
                                    ViewGroup.LayoutParams.MATCH_PARENT);
                    row.addView(divider, dividerParams);
                }
            }
            card.addView(row);
        }

        dialog.setContentView(card);
        Window showWindow = dialog.getWindow();
        if (showWindow != null) {
            int screenWidth = a.getResources().getDisplayMetrics().widthPixels;
            int width = Math.min(a.ui.dp(320), screenWidth - a.ui.dp(52));
            WindowManager.LayoutParams lp = showWindow.getAttributes();
            lp.width = width;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.CENTER;
            showWindow.setAttributes(lp);
        }
        dialog.show();
    }

    private static View hairline(MainActivity a) {
        View divider = new View(a);
        divider.setBackgroundColor(a.palette.separator);
        divider.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, a.ui.dp(0.5f))));
        return divider;
    }

    private static Button button(MainActivity a, String label, int style, boolean vertical) {
        Button button = new Button(a);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(17);
        button.setIncludeFontPadding(false);
        button.setGravity(Gravity.CENTER);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setStateListAnimator(null);
        button.setPadding(a.ui.dp(8), 0, a.ui.dp(8), 0);
        int ink = style == BTN_DESTRUCTIVE ? a.palette.red : a.palette.accent;
        button.setTextColor(ink);
        button.setTypeface(style == BTN_NORMAL ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
        button.setContentDescription(label);
        button.setBackground(a.ui.pressable(a.palette.fill, 0, 0x66));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(44));
        button.setLayoutParams(params);
        return button;
    }

    /** IosField：输入文字 16sp，圆角 12，背景 inputBackground + 1dp separator 边框，内边距 14/12。 */
    static EditText editText(MainActivity a, String initial, String hint, boolean password) {
        EditText input = new EditText(a);
        input.setText(initial == null ? "" : initial);
        if (hint != null && !hint.isEmpty()) {
            input.setHint(hint);
        }
        input.setTextSize(16);
        input.setTextColor(a.palette.text);
        input.setHintTextColor(a.palette.placeholder);
        input.setSingleLine(true);
        input.setPadding(a.ui.dp(14), a.ui.dp(12), a.ui.dp(14), a.ui.dp(12));
        input.setBackground(a.ui.outlined(a.palette.inputBg, 12, a.palette.separator));
        input.setContentDescription(hint != null ? hint : "输入内容");
        if (password) {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        return input;
    }

    static LinearLayout wrapInput(MainActivity a, View input) {
        LinearLayout wrapper = new LinearLayout(a);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(50)));
        return wrapper;
    }

    /**
     * 底部操作表：可选标题/副标题 + 图标行（56 高、17 文字、破坏性红色）+ 独立「取消」分组。
     * icons 可为 null；dangerIndex < 0 表示无破坏项。
     */
    static void sheet(MainActivity a, String title, String subtitle,
                      String[] labels, int[] icons, int dangerIndex, Pick onPick) {
        AppSettings.Palette palette = a.palette;
        Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.dimAmount = 0.34f;
            window.setAttributes(lp);
            window.setGravity(Gravity.BOTTOM);
        }
        LinearLayout container = new LinearLayout(a);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(a.ui.dp(8), a.ui.dp(8), a.ui.dp(8), a.ui.dp(8));

        MaxHeightScrollView scroll = new MaxHeightScrollView(a);
        scroll.setMaxHeight((int) (a.getResources().getDisplayMetrics().heightPixels * 0.62f));
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout inner = new LinearLayout(a);
        inner.setOrientation(LinearLayout.VERTICAL);

        LinearLayout group = new LinearLayout(a);
        group.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable groupBg = a.ui.round(palette.glass, 14);
        groupBg.setStroke(Math.max(1, a.ui.dp(0.5f)), palette.glassBorder);
        group.setBackground(groupBg);
        group.setClipToOutline(true);

        if ((title != null && !title.isEmpty()) || (subtitle != null && !subtitle.isEmpty())) {
            LinearLayout hint = new LinearLayout(a);
            hint.setOrientation(LinearLayout.VERTICAL);
            hint.setPadding(a.ui.dp(14), a.ui.dp(12), a.ui.dp(14), a.ui.dp(12));
            if (title != null && !title.isEmpty()) {
                TextView titleView = a.ui.text(title, 13, R.color.ui_text, a.WEIGHT_MEDIUM);
                titleView.setGravity(Gravity.CENTER);
                titleView.setSingleLine(true);
                titleView.setEllipsize(TextUtils.TruncateAt.END);
                hint.addView(titleView);
            }
            if (subtitle != null && !subtitle.isEmpty()) {
                TextView subView = a.ui.text(subtitle, 12, R.color.ui_secondary, a.WEIGHT_REGULAR);
                subView.setGravity(Gravity.CENTER);
                subView.setSingleLine(true);
                subView.setEllipsize(TextUtils.TruncateAt.END);
                hint.addView(a.ui.withTop(subView, 2));
            }
            group.addView(hint);
        }
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            if (group.getChildCount() > 0) {
                group.addView(hairline(a));
            }
            boolean danger = index == dangerIndex;
            int ink = danger ? palette.red : palette.accent;
            LinearLayout itemRow = new LinearLayout(a);
            itemRow.setOrientation(LinearLayout.HORIZONTAL);
            itemRow.setGravity(Gravity.CENTER);
            itemRow.setMinimumHeight(a.ui.dp(56));
            itemRow.setPadding(a.ui.dp(12), 0, a.ui.dp(12), 0);
            itemRow.setBackground(a.ui.pressable(palette.fill, 0, 0x66));
            if (icons != null && index < icons.length && icons[index] != 0) {
                ImageView icon = new ImageView(a);
                icon.setImageResource(icons[index]);
                icon.setColorFilter(ink);
                itemRow.addView(icon, new LinearLayout.LayoutParams(a.ui.dp(20), a.ui.dp(20)));
            }
            TextView label = a.ui.text(labels[i], 17, R.color.ui_text, a.WEIGHT_REGULAR);
            label.setTextColor(ink);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            if (icons != null && index < icons.length && icons[index] != 0) {
                LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                labelParams.setMarginStart(a.ui.dp(8));
                itemRow.addView(label, labelParams);
            } else {
                itemRow.addView(label, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            itemRow.setContentDescription(labels[i]);
            itemRow.setOnClickListener(v -> {
                dialog.dismiss();
                if (onPick != null) {
                    onPick.onPick(index);
                }
            });
            group.addView(itemRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(56)));
        }
        inner.addView(group);
        scroll.addView(inner, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addView(scroll);

        // 取消独立分组
        TextView cancel = new TextView(a);
        cancel.setText("取消");
        cancel.setTextSize(17);
        cancel.setTypeface(Typeface.DEFAULT_BOLD);
        cancel.setTextColor(palette.accent);
        cancel.setGravity(Gravity.CENTER);
        cancel.setSingleLine(true);
        cancel.setContentDescription("取消");
        GradientDrawable cancelBg = a.ui.round(palette.glass, 14);
        cancelBg.setStroke(Math.max(1, a.ui.dp(0.5f)), palette.glassBorder);
        cancel.setBackground(a.ui.pressable(palette.glass, 14, 0xD9));
        cancel.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(56)));
        cancel.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(56));
        cancelParams.topMargin = a.ui.dp(8);
        container.addView(cancel, cancelParams);

        dialog.setContentView(container);
        Window showWindow = dialog.getWindow();
        if (showWindow != null) {
            WindowManager.LayoutParams lp = showWindow.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.BOTTOM;
            showWindow.setAttributes(lp);
        }
        dialog.show();
    }

    /** 轻量 Dialog 包装，避免直接依赖 android.app.Dialog 的默认主题边框。 */
    private static final class Dialog extends android.app.Dialog {
        Dialog(Context context) {
            super(context);
        }
    }
}
