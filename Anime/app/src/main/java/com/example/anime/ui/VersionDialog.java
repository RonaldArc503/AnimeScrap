package com.example.anime.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Shared presentation for the review and available-update prompts. */
public final class VersionDialog {
    public static final int TEXT = 0xfff5f2ff;
    public static final int MUTED = 0xffc7bfda;
    public static final int ACCENT = 0xffd7c5ff;
    public static final int BORDER = 0xff534668;
    private static final int SURFACE = 0xff211a31;
    private static final int INSET = 0xff181324;

    private final Context context;
    private final ScrollView scroll;
    private final LinearLayout content;
    private final LinearLayout body;
    private final LinearLayout actions;

    public VersionDialog(Context context, int icon, String title, CharSequence subtitle) {
        this.context = context;
        scroll = new ScrollView(context);
        scroll.setBackground(shape(SURFACE, BORDER, 28));
        scroll.setClipToOutline(true);
        scroll.setVerticalScrollBarEnabled(false);

        content = column();
        content.setPadding(dp(20), dp(20), dp(20), dp(12));
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setFocusableInTouchMode(true);
        scroll.addView(content);

        ImageView symbol = new ImageView(context);
        symbol.setImageResource(icon);
        symbol.setColorFilter(ACCENT);
        symbol.setBackground(shape(0xff3b2a55, 0xff654d83, 17));
        int iconPadding = dp(12);
        symbol.setPadding(iconPadding, iconPadding, iconPadding, iconPadding);
        symbol.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        content.addView(symbol, new LinearLayout.LayoutParams(dp(52), dp(52)));

        TextView heading = text(title, 24, TEXT);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setGravity(Gravity.CENTER);
        heading.setAccessibilityHeading(true);
        add(content, heading, 12);

        TextView description = text(subtitle, 14, MUTED);
        description.setGravity(Gravity.CENTER);
        add(content, description, 6);

        body = column();
        add(content, body, 16);
        actions = new LinearLayout(context);
        actions.setGravity(Gravity.CENTER);
    }

    public LinearLayout body() {
        return body;
    }

    public LinearLayout insetPanel() {
        LinearLayout panel = column();
        panel.setBackground(shape(INSET, BORDER, 16));
        int padding = dp(12);
        panel.setPadding(padding, padding, padding, padding);
        return panel;
    }

    public MaterialButton primaryAction(String label) {
        MaterialButton button = actionButton(label);
        int[][] states = {{-android.R.attr.state_enabled}, {}};
        button.setBackgroundTintList(new ColorStateList(states, new int[]{0xff3d334f, ACCENT}));
        button.setTextColor(new ColorStateList(states, new int[]{0xffb8adca, 0xff251735}));
        button.setCornerRadius(dp(16));
        add(content, button, 12);
        return button;
    }

    public void secondaryAction(String label, Runnable action) {
        if (actions.getParent() == null) add(content, actions, 2);
        MaterialButton button = actionButton(label);
        button.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        button.setStateListAnimator(null);
        button.setTextColor(ACCENT);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        actions.addView(button, params);
        button.setOnClickListener(view -> action.run());
    }

    private MaterialButton actionButton(String label) {
        MaterialButton button = new MaterialButton(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setPadding(dp(8), dp(8), dp(8), dp(8));
        return button;
    }

    public AlertDialog create() {
        return new MaterialAlertDialogBuilder(context)
                .setBackground(new ColorDrawable(Color.TRANSPARENT))
                .setBackgroundInsetStart(0)
                .setBackgroundInsetEnd(0)
                .setBackgroundInsetTop(0)
                .setBackgroundInsetBottom(0)
                .setView(scroll)
                .create();
    }

    public void show(AlertDialog dialog) {
        Window window = dialog.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            window.setDimAmount(0.74f);
        }
        dialog.show();
        if (window != null) {
            int screenWidth = context.getResources().getConfiguration().screenWidthDp;
            int margin = screenWidth < 360 ? 16 : 32;
            window.setLayout(dp(Math.min(432, screenWidth - margin)), WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    public TextView text(CharSequence value, int size, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    public void add(LinearLayout parent, View child, int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(topDp);
        parent.addView(child, params);
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1), stroke);
        return shape;
    }

    public int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
