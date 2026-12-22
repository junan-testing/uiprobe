package com.jobmate.uiprobe;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.accessibility.AccessibilityManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public final class MainActivity extends Activity {
    private static final int WEIGHT_REGULAR = 0;
    private static final int WEIGHT_MEDIUM = 1;
    private static final int WEIGHT_BOLD = 2;
    private static final Typeface MEDIUM_TYPEFACE =
            Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private final ArrayList<UiNode> rows = new ArrayList<>();
    private ArrayAdapter<UiNode> adapter;
    private UiSnapshot.State currentState;
    private TextView statusView;
    private TextView packageView;
    private TextView countView;
    private TextView emptyView;
    private View statusDot;
    private Button settingsButton;
    private Button packageCopyButton;
    private Button copyAllButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureWindow();
        setContentView(buildContent());
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiSnapshot.attach(this);
        updateServiceStatus();
        render(UiSnapshot.state());
    }

    @Override
    protected void onPause() {
        UiSnapshot.detach(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        UiSnapshot.detach(this);
        super.onDestroy();
    }

    void onSnapshotChanged() {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) {
                render(UiSnapshot.state());
            }
        });
    }

    private void configureWindow() {
        Window window = getWindow();
        window.setStatusBarColor(getColor(R.color.ui_bg));
        window.setNavigationBarColor(getColor(R.color.ui_bg));
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int flags = night ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        window.getDecorView().setSystemUiVisibility(flags);
    }

    private View buildContent() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.ui_bg));
        root.setPadding(dp(16), dp(12), dp(16), dp(10));

        TextView title = text(getString(R.string.screen_title), 30, R.color.ui_text, WEIGHT_BOLD);
        title.setLetterSpacing(-0.02f);
        root.addView(title);

        TextView subtitle = text(
                getString(R.string.screen_subtitle), 14, R.color.ui_secondary, WEIGHT_REGULAR);
        subtitle.setLineSpacing(0, 1.15f);
        root.addView(withTop(subtitle, 4));

        LinearLayout infoCard = card();
        LinearLayout statusRow = row();
        statusDot = new View(this);
        statusDot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        statusDot.setBackground(circle(getColor(R.color.ui_tertiary)));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(8), dp(8));
        dotParams.setMarginEnd(dp(9));
        statusRow.addView(statusDot, dotParams);

        statusView = text("", 15, R.color.ui_text, WEIGHT_MEDIUM);
        statusRow.addView(statusView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        settingsButton = makeButton();
        settingsButton.setText(R.string.open_accessibility);
        settingsButton.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        stylePill(settingsButton, true);
        statusRow.addView(settingsButton);
        infoCard.addView(statusRow);

        View divider = new View(this);
        divider.setBackgroundColor(getColor(R.color.ui_separator));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dividerParams.topMargin = dp(12);
        dividerParams.bottomMargin = dp(12);
        infoCard.addView(divider, dividerParams);

        LinearLayout packageRow = row();
        LinearLayout packageColumn = new LinearLayout(this);
        packageColumn.setOrientation(LinearLayout.VERTICAL);
        packageColumn.addView(text(
                getString(R.string.package_label), 13, R.color.ui_secondary, WEIGHT_REGULAR));

        packageView = text("", 14, R.color.ui_text, WEIGHT_REGULAR);
        packageView.setTypeface(Typeface.MONOSPACE);
        packageView.setTextIsSelectable(true);
        packageView.setMaxLines(2);
        packageView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams packageParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        packageParams.topMargin = dp(3);
        packageColumn.addView(packageView, packageParams);
        packageRow.addView(packageColumn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        packageCopyButton = makeButton();
        packageCopyButton.setText(R.string.copy);
        packageCopyButton.setOnClickListener(v -> copy(
                getString(R.string.clipboard_package),
                UiSnapshot.state().packageName
        ));
        stylePill(packageCopyButton, false);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        copyParams.setMarginStart(dp(12));
        packageRow.addView(packageCopyButton, copyParams);
        infoCard.addView(packageRow);
        root.addView(withTop(infoCard, 14));

        LinearLayout namesHeader = row();
        namesHeader.addView(text(
                getString(R.string.names_title), 17, R.color.ui_text, WEIGHT_MEDIUM));
        countView = text("", 13, R.color.ui_secondary, WEIGHT_REGULAR);
        namesHeader.addView(withStart(countView, 8));
        namesHeader.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        copyAllButton = makeButton();
        copyAllButton.setText(R.string.copy_all);
        copyAllButton.setOnClickListener(v -> copyAll());
        stylePill(copyAllButton, true);
        namesHeader.addView(copyAllButton);
        root.addView(withTop(namesHeader, 14));

        FrameLayout listFrame = new FrameLayout(this);
        ListView listView = new ListView(this);
        listView.setBackground(round(getColor(R.color.ui_card), 16));
        listView.setClipToOutline(true);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setPadding(0, dp(2), 0, dp(2));
        listView.setClipToPadding(false);
        listView.setSelector(R.drawable.row_selector);
        listView.setCacheColorHint(Color.TRANSPARENT);
        listView.setVerticalScrollBarEnabled(false);
        adapter = new NodeAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < rows.size()) {
                copy(getString(R.string.clipboard_name), rows.get(position).format());
            }
        });

        emptyView = text(
                getString(R.string.empty_names), 14, R.color.ui_secondary, WEIGHT_REGULAR);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setLineSpacing(0, 1.15f);
        emptyView.setPadding(dp(24), dp(24), dp(24), dp(24));
        emptyView.setBackground(round(getColor(R.color.ui_card), 16));
        listView.setEmptyView(emptyView);
        listFrame.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        listFrame.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        listParams.topMargin = dp(8);
        root.addView(listFrame, listParams);

        TextView footer = text(
                getString(R.string.footer), 12, R.color.ui_tertiary, WEIGHT_REGULAR);
        footer.setGravity(Gravity.CENTER);
        footer.setLineSpacing(0, 1.1f);
        root.addView(withTop(footer, 8));
        return root;
    }

    private void updateServiceStatus() {
        boolean enabled = isServiceEnabled();
        statusView.setText(enabled ? R.string.service_on : R.string.service_off);
        statusDot.setBackground(circle(getColor(
                enabled ? R.color.ui_green : R.color.ui_tertiary)));
        settingsButton.setText(enabled ? R.string.manage_accessibility : R.string.open_accessibility);
        stylePill(settingsButton, !enabled);
    }

    private boolean isServiceEnabled() {
        AccessibilityManager manager =
                (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        List<AccessibilityServiceInfo> services =
                manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        for (AccessibilityServiceInfo service : services) {
            ResolveInfo info = service.getResolveInfo();
            if (info != null && info.serviceInfo != null
                    && getPackageName().equals(info.serviceInfo.packageName)
                    && UiProbeService.class.getName().equals(info.serviceInfo.name)) {
                return true;
            }
        }
        return false;
    }

    private void render(UiSnapshot.State state) {
        currentState = state;
        boolean hasPackage = !state.packageName.isEmpty();
        packageView.setText(hasPackage ? state.packageName : getString(R.string.package_empty));
        packageView.setTextColor(getColor(hasPackage ? R.color.ui_text : R.color.ui_secondary));
        packageCopyButton.setEnabled(hasPackage);
        packageCopyButton.setAlpha(hasPackage ? 1f : 0.35f);

        rows.clear();
        rows.addAll(state.nodes);
        adapter.notifyDataSetChanged();
        countView.setText(getString(R.string.names_count, state.nodes.size()));
        copyAllButton.setEnabled(!state.nodes.isEmpty());
        copyAllButton.setAlpha(state.nodes.isEmpty() ? 0.35f : 1f);
        emptyView.setText(hasPackage ? R.string.empty_page : R.string.empty_names);
    }

    private void copyAll() {
        if (currentState == null || currentState.nodes.isEmpty()) {
            return;
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < currentState.nodes.size(); i++) {
            if (i > 0) {
                builder.append("\n\n");
            }
            builder.append(currentState.nodes.get(i).format());
        }
        copy(getString(R.string.clipboard_name), builder.toString());
    }

    private void copy(String label, String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
    }

    private boolean showCrop(UiSnapshot.State state, UiNode node) {
        if (state == null || state.screenshot == null
                || state.screenWidth <= 0 || state.screenHeight <= 0) {
            return false;
        }
        long width = node.right - node.left;
        long height = node.bottom - node.top;
        if (width <= 0 || height <= 0) {
            return false;
        }
        long area = width * height;
        long screenArea = (long) state.screenWidth * state.screenHeight;
        return area * 100L < screenArea * 55L;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(round(getColor(R.color.ui_card), 16));
        return card;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private Button makeButton() {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(MEDIUM_TYPEFACE);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setMinHeight(dp(44));
        button.setMinimumHeight(dp(44));
        button.setMinWidth(dp(64));
        button.setMinimumWidth(dp(64));
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setStateListAnimator(null);
        return button;
    }

    private void stylePill(Button button, boolean primary) {
        int background = getColor(primary ? R.color.ui_accent_fill : R.color.ui_fill);
        int ink = getColor(primary ? R.color.ui_on_accent : R.color.ui_accent_text);
        int ripple = getColor(
                primary ? R.color.ui_ripple_primary : R.color.ui_ripple_secondary);
        button.setTextColor(ink);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(ripple), round(background, 22), null));
    }

    private TextView text(CharSequence value, float size, int color, int weight) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(getColor(color));
        Typeface typeface = weight == WEIGHT_BOLD ? Typeface.DEFAULT_BOLD
                : weight == WEIGHT_MEDIUM ? MEDIUM_TYPEFACE : Typeface.DEFAULT;
        text.setTypeface(typeface);
        return text;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    private <T extends View> T withTop(T view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(top);
        view.setLayoutParams(params);
        return view;
    }

    private <T extends View> T withStart(T view, int start) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(dp(start));
        view.setLayoutParams(params);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class NodeAdapter extends ArrayAdapter<UiNode> {
        NodeAdapter() {
            super(MainActivity.this, 0, rows);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            RowHolder holder;
            if (convertView == null) {
                LinearLayout item = new LinearLayout(MainActivity.this);
                item.setOrientation(LinearLayout.VERTICAL);

                LinearLayout content = new LinearLayout(MainActivity.this);
                content.setOrientation(LinearLayout.VERTICAL);
                content.setPadding(dp(14), dp(12), dp(14), dp(12));

                NodeCropView crop = new NodeCropView(MainActivity.this);
                content.addView(crop, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));

                TextView title = text("", 15, R.color.ui_text, WEIGHT_MEDIUM);
                title.setMaxLines(2);
                title.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                titleParams.topMargin = dp(9);
                content.addView(title, titleParams);

                TextView value = text("", 13, R.color.ui_secondary, WEIGHT_REGULAR);
                value.setMaxLines(2);
                value.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                valueParams.topMargin = dp(3);
                content.addView(value, valueParams);

                TextView meta = text("", 11, R.color.ui_tertiary, WEIGHT_REGULAR);
                meta.setMaxLines(2);
                meta.setEllipsize(TextUtils.TruncateAt.END);
                meta.setLineSpacing(0, 1.1f);
                LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                metaParams.topMargin = dp(3);
                content.addView(meta, metaParams);
                item.addView(content);

                View separator = new View(MainActivity.this);
                separator.setBackgroundColor(getColor(R.color.ui_separator));
                LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
                separatorParams.setMarginStart(dp(14));
                separatorParams.setMarginEnd(dp(14));
                item.addView(separator, separatorParams);

                holder = new RowHolder(crop, title, value, meta);
                item.setTag(holder);
                convertView = item;
            } else {
                holder = (RowHolder) convertView.getTag();
            }

            UiNode node = getItem(position);
            if (node == null) {
                return convertView;
            }

            UiSnapshot.State state = currentState;
            boolean cropVisible = showCrop(state, node);
            holder.crop.setVisibility(cropVisible ? View.VISIBLE : View.GONE);
            if (cropVisible) {
                holder.crop.setData(state.screenshot, state.screenWidth, state.screenHeight, node);
            } else {
                holder.crop.clear();
            }

            String title = !node.name.isEmpty() ? node.name
                    : !node.label.isEmpty() ? node.label : node.value;
            holder.title.setText(title);
            String value = node.value.isEmpty()
                    ? getString(R.string.value_empty) : node.value;
            holder.value.setText(getString(R.string.value_line, value));
            String id = node.resourceId.isEmpty()
                    ? getString(R.string.id_empty) : node.resourceId;
            holder.meta.setText(getString(R.string.node_meta, id, node.boundsText()));
            return convertView;
        }
    }

    private static final class RowHolder {
        final NodeCropView crop;
        final TextView title;
        final TextView value;
        final TextView meta;

        RowHolder(NodeCropView crop, TextView title, TextView value, TextView meta) {
            this.crop = crop;
            this.title = title;
            this.value = value;
            this.meta = meta;
        }
    }
}
