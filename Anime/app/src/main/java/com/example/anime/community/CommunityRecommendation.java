package com.example.anime.community;

import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.R;
import com.example.anime.ui.VersionDialog;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public final class CommunityRecommendation {
    private CommunityRecommendation() {}

    public static void show(AppCompatActivity activity, String title, String url, String poster) {
        FirebaseAuth auth = FirebaseAuth.getInstance();
        FirebaseUser user = auth.getCurrentUser();
        if (user == null || user.isAnonymous()) {
            Toast.makeText(activity, R.string.community_signed_out, Toast.LENGTH_SHORT).show();
            return;
        }
        if (CommunityRepository.detailUrl(url).isEmpty()) {
            Toast.makeText(activity, R.string.community_unsupported_anime, Toast.LENGTH_SHORT).show();
            return;
        }

        VersionDialog design = new VersionDialog(activity, R.drawable.ic_community,
                activity.getString(R.string.community_recommend), title);
        EditText reason = new EditText(activity);
        reason.setHint(R.string.community_comment_hint);
        reason.setTextSize(15);
        reason.setTextColor(VersionDialog.TEXT);
        reason.setHintTextColor(VersionDialog.MUTED);
        reason.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        reason.setGravity(Gravity.TOP | Gravity.START);
        reason.setMinLines(3);
        reason.setMaxLines(5);
        reason.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
        design.add(design.body(), reason, 0);
        TextView error = design.text("", 13, VersionDialog.MUTED);
        error.setVisibility(View.GONE);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        design.add(design.body(), error, 6);

        MaterialButton publish = design.primaryAction(activity.getString(R.string.community_publish));
        AlertDialog dialog = design.create();
        design.secondaryAction(activity.getString(R.string.community_cancel), dialog::dismiss);
        publish.setOnClickListener(view -> {
            FirebaseUser current = auth.getCurrentUser();
            if (current == null || !current.getUid().equals(user.getUid())) {
                dialog.dismiss();
                return;
            }
            publish.setEnabled(false);
            reason.setEnabled(false);
            dialog.setCancelable(false);
            dialog.setCanceledOnTouchOutside(false);
            publish.setText(R.string.community_publishing);
            error.setVisibility(View.GONE);
            new CommunityRepository(activity).publish(user, title, url, poster,
                    reason.getText().toString().trim()).addOnCompleteListener(result -> {
                if (!dialog.isShowing() || activity.isFinishing() || activity.isDestroyed()) return;
                FirebaseUser currentUser = auth.getCurrentUser();
                if (currentUser == null || !currentUser.getUid().equals(user.getUid())) {
                    dialog.dismiss();
                    return;
                }
                if (result.isSuccessful()) {
                    dialog.dismiss();
                    Toast.makeText(activity, Boolean.TRUE.equals(result.getResult()) ? R.string.community_published
                            : R.string.community_already_recommended, Toast.LENGTH_SHORT).show();
                    CommunitySheet.show(activity.getSupportFragmentManager(), true);
                } else {
                    publish.setEnabled(true);
                    reason.setEnabled(true);
                    dialog.setCancelable(true);
                    dialog.setCanceledOnTouchOutside(true);
                    publish.setText(R.string.community_publish);
                    error.setText(R.string.community_publish_error);
                    error.setVisibility(View.VISIBLE);
                }
            });
        });
        design.show(dialog);
    }
}
