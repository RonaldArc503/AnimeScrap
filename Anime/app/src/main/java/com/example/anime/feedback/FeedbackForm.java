package com.example.anime.feedback;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.example.anime.R;
import com.example.anime.ui.VersionDialog;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

final class FeedbackForm {
    private static final int MAX_COMMENT_LENGTH = 2000;
    private static final String[] TOPICS = {
            "Opinión general", "Sugerencia de mejora", "Reportar un fallo",
            "Problema de reproducción", "Problema de inicio de sesión"
    };

    private final ImageButton[] stars = new ImageButton[5];
    private final TextView ratingLabel;
    private final TextInputLayout commentField;
    private final TextInputEditText comment;
    private int rating;
    private int topic;

    FeedbackForm(Context context, VersionDialog design, int rating, int topic,
                 String text, Runnable onRatingChanged) {
        LinearLayout panel = design.insetPanel();
        panel.setPadding(design.dp(4), 0, design.dp(4), design.dp(8));
        LinearLayout row = new LinearLayout(context);
        for (int i = 0; i < stars.length; i++) {
            int value = i + 1;
            ImageButton star = new ImageButton(context);
            TypedValue ripple = new TypedValue();
            context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            star.setBackgroundResource(ripple.resourceId);
            star.setScaleType(android.widget.ImageView.ScaleType.CENTER);
            star.setContentDescription(value == 1 ? "1 estrella" : value + " estrellas");
            star.setOnClickListener(view -> {
                selectRating(value);
                onRatingChanged.run();
            });
            row.addView(star, new LinearLayout.LayoutParams(0, design.dp(48), 1));
            stars[i] = star;
        }
        design.add(panel, row, 0);

        ratingLabel = design.text("", 13, VersionDialog.ACCENT);
        ratingLabel.setGravity(Gravity.CENTER);
        ratingLabel.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        ratingLabel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        design.add(panel, ratingLabel, 0);
        design.add(design.body(), panel, 0);
        selectRating(Math.max(0, Math.min(stars.length, rating)));

        this.topic = Math.max(0, Math.min(TOPICS.length - 1, topic));
        TextInputLayout topicField = field(context, design);
        topicField.setHint("Tema");
        topicField.setEndIconMode(TextInputLayout.END_ICON_DROPDOWN_MENU);
        topicField.setEndIconTintList(ColorStateList.valueOf(VersionDialog.ACCENT));
        MaterialAutoCompleteTextView dropdown = new MaterialAutoCompleteTextView(topicField.getContext());
        dropdown.setInputType(InputType.TYPE_NULL);
        dropdown.setKeyListener(null);
        dropdown.setTextColor(VersionDialog.TEXT);
        dropdown.setTextSize(16);
        dropdown.setMinHeight(design.dp(48));
        dropdown.setPaddingRelative(design.dp(16), design.dp(10), design.dp(16), design.dp(10));
        dropdown.setSimpleItemSelectedColor(0xff3b2a55);
        dropdown.setAdapter(new ArrayAdapter<>(dropdown.getContext(),
                com.google.android.material.R.layout.mtrl_auto_complete_simple_item, TOPICS));
        topicField.addView(dropdown);
        dropdown.setText(TOPICS[this.topic], false);
        design.add(design.body(), topicField, 12);

        commentField = field(context, design);
        commentField.setHint("Comentario (opcional)");
        commentField.setPlaceholderText("¿Qué te gustó o qué mejorarías?");
        commentField.setPlaceholderTextColor(ColorStateList.valueOf(VersionDialog.MUTED));
        commentField.setCounterEnabled(true);
        commentField.setCounterMaxLength(MAX_COMMENT_LENGTH);
        commentField.setCounterTextColor(ColorStateList.valueOf(VersionDialog.MUTED));
        comment = new TextInputEditText(commentField.getContext());
        comment.setTextColor(VersionDialog.TEXT);
        comment.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        comment.setGravity(Gravity.TOP | Gravity.START);
        comment.setMinLines(2);
        comment.setMaxLines(4);
        comment.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_COMMENT_LENGTH)});
        commentField.addView(comment);
        comment.setText(text);
        design.add(design.body(), commentField, 8);

        dropdown.setOnItemClickListener((parent, view, position, id) -> {
            this.topic = position;
            commentField.setHint(position == 0 ? "Comentario (opcional)" : "Comentario");
            commentField.setError(null);
        });
        if (this.topic != 0) commentField.setHint("Comentario");
        comment.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                commentField.setError(null);
            }
            @Override public void afterTextChanged(Editable value) {}
        });
    }

    private TextInputLayout field(Context context, VersionDialog design) {
        TextInputLayout field = new TextInputLayout(context);
        field.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        int radius = design.dp(14);
        field.setBoxCornerRadii(radius, radius, radius, radius);
        field.setBoxBackgroundColor(0xff181324);
        int[][] states = {{android.R.attr.state_focused}, {android.R.attr.state_hovered},
                {-android.R.attr.state_enabled}, {}};
        field.setBoxStrokeColorStateList(new ColorStateList(states,
                new int[]{VersionDialog.ACCENT, VersionDialog.ACCENT, VersionDialog.BORDER, VersionDialog.BORDER}));
        field.setDefaultHintTextColor(ColorStateList.valueOf(VersionDialog.MUTED));
        field.setHintTextColor(ColorStateList.valueOf(VersionDialog.ACCENT));
        return field;
    }

    private void selectRating(int value) {
        rating = value;
        for (int i = 0; i < stars.length; i++) {
            boolean filled = i < rating;
            stars[i].setImageResource(filled ? R.drawable.ic_version_star : R.drawable.ic_version_star_outline);
            stars[i].setColorFilter(filled ? VersionDialog.ACCENT : VersionDialog.MUTED);
            stars[i].setSelected(i + 1 == rating);
        }
        ratingLabel.setText(rating == 0 ? "Toca una estrella para calificar" : rating + " de 5 estrellas");
    }

    int rating() { return rating; }
    int topic() { return topic; }
    String comment() { return comment.getText().toString(); }

    void setRatingEnabled(boolean enabled) {
        for (ImageButton star : stars) star.setEnabled(enabled);
    }

    boolean validateComment() {
        if (topic == 0 || comment().trim().length() >= 8) return true;
        comment.requestFocus();
        commentField.setError("Escribe al menos 8 caracteres.");
        return false;
    }
}
