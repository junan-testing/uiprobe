package com.jobmate.uiprobe;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 弹窗（v2.5.0）：24 圆角左对齐 Alert（正文可滚动最大 420dp、48 高圆角按钮、
 * 主按钮填充、取消中性、危险红底红字）与底部操作表（18 圆角分组、56 高行、
 * 左对齐 15.5 文字 + 34 图标盒、危险项独立分组、取消独立居中）。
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
                new int[]{BTN_NORMAL, danger ? BTN_DESTRUCTIVE : BTN_BOLD},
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
            lp.dimAmount = 0.38f;
            window.setAttributes(lp);
            window.setGravity(Gravity.CENTER);
        }
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = a.ui.round(palette.card, 24);
        card.setBackground(bg);
        card.setElevation(a.ui.dp(16));

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(a.ui.dp(22), a.ui.dp(22), a.ui.dp(22), a.ui.dp(16));
        if (title != null && !title.isEmpty()) {
            TextView titleView = a.ui.text(title, 19, R.color.ui_text, a.WEIGHT_BOLD);
            titleView.setGravity(Gravity.START);
            titleView.setLetterSpacing(-0.01f);
            body.addView(titleView);
        }
        if (message != null && !message.isEmpty()) {
            TextView messageView = a.ui.text(message, 14, R.color.ui_secondary, a.WEIGHT_REGULAR);
            messageView.setGravity(Gravity.START);
            messageView.setLineSpacing(0, 1.15f);
            body.addView(a.ui.withTop(messageView, 6));
        }
        if (customBody != null) {
            body.addView(a.ui.withTop(customBody, 16));
        }
        MaxHeightScrollView bodyScroll = new MaxHeightScrollView(a);
        bodyScroll.setMaxHeight(a.ui.dp(420));
        bodyScroll.setVerticalScrollBarEnabled(false);
        bodyScroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(bodyScroll);

        boolean stacked = labels.length > 2;
        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        actions.setPadding(a.ui.dp(22), 0, a.ui.dp(22), a.ui.dp(22));
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            Button action = button(a, labels[i], styles[i]);
            action.setOnClickListener(v -> {
                dialog.dismiss();
                if (onPick != null) {
                    onPick.onPick(index);
                }
            });
            if (stacked) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48));
                if (i > 0) {
                    params.topMargin = a.ui.dp(8);
                }
                actions.addView(action, params);
            } else {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        0, a.ui.dp(48), 1f);
                if (i > 0) {
                    params.setMarginStart(a.ui.dp(8));
                }
                actions.addView(action, params);
            }
        }
        card.addView(actions);

        dialog.setContentView(card);
        Window showWindow = dialog.getWindow();
        if (showWindow != null) {
            int screenWidth = a.getResources().getDisplayMetrics().widthPixels;
            int width = Math.min(a.ui.dp(300), screenWidth - a.ui.dp(40));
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

    private static Button button(MainActivity a, String label, int style) {
        Button button = new Button(a);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(16);
        button.setMinHeight(a.ui.dp(48));
        button.setMinimumHeight(a.ui.dp(48));
        button.setIncludeFontPadding(false);
        button.setGravity(Gravity.CENTER);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setStateListAnimator(null);
        button.setPadding(a.ui.dp(12), 0, a.ui.dp(12), 0);
        int ink;
        int background;
        if (style == BTN_BOLD) {
            ink = 0xFFFFFFFF;
            background = a.palette.accent;
        } else if (style == BTN_DESTRUCTIVE) {
            ink = a.palette.red;
            background = a.ui.withAlpha(a.palette.red, 0x21);
        } else {
            ink = a.palette.text;
            background = a.palette.fill;
        }
        button.setTextColor(ink);
        button.setTypeface(style == BTN_NORMAL ? a.MEDIUM_TYPEFACE : Typeface.DEFAULT_BOLD);
        button.setContentDescription(label);
        button.setBackground(a.ui.pressable(background, 14, 0xB3));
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
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(48)));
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
            lp.dimAmount = 0.38f;
            window.setAttributes(lp);
            window.setGravity(Gravity.BOTTOM);
        }
        LinearLayout container = new LinearLayout(a);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(a.ui.dp(12), a.ui.dp(10), a.ui.dp(12), a.ui.dp(12));
        View grab = new View(a);
        grab.setBackground(a.ui.round(palette.separator, 999));
        LinearLayout.LayoutParams grabParams = new LinearLayout.LayoutParams(
                a.ui.dp(38), a.ui.dp(4));
        grabParams.gravity = Gravity.CENTER_HORIZONTAL;
        grabParams.bottomMargin = a.ui.dp(8);
        container.addView(grab, grabParams);

        MaxHeightScrollView scroll = new MaxHeightScrollView(a);
        // 操作表尽量一次展示全部动作；屏幕较矮或动作很多时仍由 MaxHeightScrollView 滚动兜底。
        scroll.setMaxHeight((int) (a.getResources().getDisplayMetrics().heightPixels * 0.88f));
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout inner = new LinearLayout(a);
        inner.setOrientation(LinearLayout.VERTICAL);

        LinearLayout group = sheetGroup(a);

        if ((title != null && !title.isEmpty()) || (subtitle != null && !subtitle.isEmpty())) {
            LinearLayout hint = new LinearLayout(a);
            hint.setOrientation(LinearLayout.VERTICAL);
            hint.setPadding(a.ui.dp(16), a.ui.dp(14), a.ui.dp(16), a.ui.dp(12));
            if (title != null && !title.isEmpty()) {
                TextView titleView = a.ui.text(title, 16, R.color.ui_text, a.WEIGHT_BOLD);
                titleView.setGravity(Gravity.START);
                titleView.setSingleLine(true);
                titleView.setEllipsize(TextUtils.TruncateAt.END);
                hint.addView(titleView);
            }
            if (subtitle != null && !subtitle.isEmpty()) {
                TextView subView = a.ui.text(subtitle, 12.5f, R.color.ui_secondary,
                        a.WEIGHT_REGULAR);
                subView.setGravity(Gravity.START);
                subView.setSingleLine(true);
                subView.setEllipsize(TextUtils.TruncateAt.END);
                hint.addView(a.ui.withTop(subView, 3));
            }
            group.addView(hint);
        }
        int safeDanger = dangerIndex >= 0 && dangerIndex < labels.length ? dangerIndex : -1;
        for (int i = 0; i < labels.length; i++) {
            if (i == safeDanger) {
                continue;
            }
            if (group.getChildCount() > 0) {
                group.addView(hairline(a));
            }
            int iconRes = icons != null && i < icons.length ? icons[i] : 0;
            group.addView(sheetRow(a, labels[i], iconRes, false, dialog, i, onPick),
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(56)));
        }
        if (group.getChildCount() > 0) {
            inner.addView(group);
        }
        if (safeDanger >= 0) {
            LinearLayout dangerGroup = sheetGroup(a);
            int iconRes = icons != null && safeDanger < icons.length
                    ? icons[safeDanger] : 0;
            dangerGroup.addView(sheetRow(a, labels[safeDanger], iconRes, true,
                            dialog, safeDanger, onPick),
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(56)));
            LinearLayout.LayoutParams dangerParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dangerParams.topMargin = a.ui.dp(8);
            inner.addView(dangerGroup, dangerParams);
        }
        scroll.addView(inner, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addView(scroll);

        // 取消独立分组
        TextView cancel = new TextView(a);
        cancel.setText("取消");
        cancel.setTextSize(16);
        cancel.setTypeface(Typeface.DEFAULT_BOLD);
        cancel.setTextColor(palette.accent);
        cancel.setGravity(Gravity.CENTER);
        cancel.setSingleLine(true);
        cancel.setContentDescription("取消");
        GradientDrawable cancelBg = a.ui.round(palette.card, 18);
        cancelBg.setStroke(Math.max(1, a.ui.dp(0.5f)), palette.separator);
        cancel.setBackground(a.ui.pressable(palette.card, 18, 0xD9));
        cancel.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, a.ui.dp(54));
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

    private static LinearLayout sheetGroup(MainActivity a) {
        LinearLayout group = new LinearLayout(a);
        group.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = a.ui.round(a.palette.card, 18);
        background.setStroke(Math.max(1, a.ui.dp(0.5f)), a.palette.separator);
        group.setBackground(background);
        group.setClipToOutline(true);
        return group;
    }

    private static LinearLayout sheetRow(MainActivity a, String labelText, int iconRes,
                                         boolean danger, Dialog dialog, int index, Pick onPick) {
        AppSettings.Palette palette = a.palette;
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(a.ui.dp(56));
        row.setPadding(a.ui.dp(16), 0, a.ui.dp(16), 0);
        StateListDrawable pressed = new StateListDrawable();
        pressed.addState(new int[]{android.R.attr.state_pressed,
                android.R.attr.state_enabled}, a.ui.round(palette.fill, 0));
        pressed.addState(new int[]{}, a.ui.round(0x00000000, 0));
        row.setBackground(pressed);

        if (iconRes != 0) {
            FrameLayout iconBox = new FrameLayout(a);
            iconBox.setBackground(a.ui.round(danger
                    ? a.ui.withAlpha(palette.red, 0x21) : palette.tonal, 10));
            ImageView icon = new ImageView(a);
            icon.setImageResource(iconRes);
            icon.setColorFilter(danger ? palette.red : palette.accent);
            iconBox.addView(icon, new FrameLayout.LayoutParams(
                    a.ui.dp(19), a.ui.dp(19), Gravity.CENTER));
            row.addView(iconBox, new LinearLayout.LayoutParams(
                    a.ui.dp(34), a.ui.dp(34)));
        }

        TextView label = a.ui.text(labelText, 15.5f, R.color.ui_text, a.WEIGHT_MEDIUM);
        label.setTextColor(danger ? palette.red : palette.text);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (iconRes != 0) {
            labelParams.setMarginStart(a.ui.dp(12));
        }
        row.addView(label, labelParams);
        row.setContentDescription(labelText);
        row.setOnClickListener(v -> {
            dialog.dismiss();
            if (onPick != null) {
                onPick.onPick(index);
            }
        });
        return row;
    }

    /** 轻量 Dialog 包装，避免直接依赖 android.app.Dialog 的默认主题边框。 */
    private static final class Dialog extends android.app.Dialog {
        Dialog(Context context) {
            super(context);
        }
    }
}
