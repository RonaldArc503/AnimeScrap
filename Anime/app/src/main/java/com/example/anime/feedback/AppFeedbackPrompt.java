package com.example.anime.feedback;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.remote.FirestoreService;
import com.example.anime.R;
import com.example.anime.ui.VersionDialog;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import java.util.function.BooleanSupplier;

/** Activity-owned prompt; disk reads run on the persistence executor. */
public final class AppFeedbackPrompt {
    private final AppCompatActivity activity;
    private final SharedPreferences prefs;
    private final BooleanSupplier updateBusy;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable evaluate = this::evaluate;
    private final long code;
    private final String version;
    private boolean resumed, destroyed, loading;
    private int generation;
    private long nextCheck;
    private AlertDialog dialog;

    public AppFeedbackPrompt(AppCompatActivity activity, BooleanSupplier updateBusy) {
        this.activity = activity; this.updateBusy = updateBusy;
        prefs = activity.getSharedPreferences("app_feedback_v2", Context.MODE_PRIVATE);
        long installed = 0; String label = "";
        try {
            PackageInfo info = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            installed = android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            label = info.versionName == null ? "" : info.versionName;
            long previous = prefs.getLong("installed", 0);
            SharedPreferences.Editor edit = prefs.edit().putLong("installed", installed);
            if (FeedbackPolicy.isUpdate(previous, installed, info.firstInstallTime, info.lastUpdateTime))
                edit.putLong("pending", installed);
            edit.apply();
        } catch (Exception ignored) { }
        code = installed; version = label;
    }
    public void onResume() { resumed = true; main.removeCallbacks(evaluate); main.postDelayed(evaluate, 1500); }
    public void onPause() {
        resumed = false; generation++; loading = false; main.removeCallbacks(evaluate);
        if (dialog != null) { dialog.dismiss(); dialog = null; }
    }
    public void destroy() { destroyed = true; onPause(); main.removeCallbacksAndMessages(null); }
    public boolean isShowing() { return dialog != null && dialog.isShowing(); }
    private boolean canShow(String uid) {
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
        return resumed && !destroyed && !activity.isFinishing() && !activity.isDestroyed()
                && current != null && uid.equals(current.getUid())
                && activity.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)
                && !activity.getSupportFragmentManager().isStateSaved();
    }
    private void evaluate() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !canShow(user.getUid()) || loading || isShowing() || code == 0) return;
        String uid = user.getUid(), key = uid + ":";
        long created = user.getMetadata() == null ? 0 : user.getMetadata().getCreationTimestamp();
        long now = System.currentTimeMillis();
        if (!FeedbackPolicy.eligible(now, created, true, prefs.getLong("pending", 0), code,
                prefs.getLong(key + "answered", 0), prefs.getLong(key + "skipped", 0),
                prefs.getLong(key + "snooze:" + code, 0))) return;
        if (updateBusy.getAsBoolean()) { main.postDelayed(evaluate, 3000); return; }
        if (now < nextCheck) { main.postDelayed(evaluate, nextCheck - now); return; }
        nextCheck = now + 60_000; loading = true;
        int request = ++generation;
        FirebaseFirestore.getInstance().collection("appFeedbackState").document(uid).get(Source.SERVER)
                .addOnCompleteListener(task -> {
                    if (request != generation) return;
                    if (!canShow(uid) || !task.isSuccessful()) {
                        loading = false;
                        if (canShow(uid)) main.postDelayed(evaluate, 60_000);
                        return;
                    }
                    Long answered = task.getResult().getLong("lastVersionCode");
                    if (answered != null) prefs.edit().putLong(key + "answered", answered).apply();
                    if (answered != null && answered >= code) { loading = false; return; }
                    boolean first = !task.getResult().exists();
                    LocalPersistenceManager local = LocalPersistenceManager.getInstance(activity);
                    local.executeAsync(() -> {
                        boolean active = !local.getWatchHistory().isEmpty() || !local.getFavorites().isEmpty()
                                || !local.getWatchedEpisodes().isEmpty() || !local.getEpisodeHistory().isEmpty();
                        main.post(() -> {
                            if (request != generation) return;
                            loading = false;
                            if (active && canShow(uid)) {
                                if (updateBusy.getAsBoolean()) { nextCheck = 0; main.postDelayed(evaluate, 3000); }
                                else show(user, first);
                            } else if (canShow(uid)) main.postDelayed(evaluate, 60_000);
                        });
                    });
                });
    }
    private void show(FirebaseUser user, boolean first) {
        String uid = user.getUid(), key = uid + ":", draft = key + "draft:" + code;
        VersionDialog design = new VersionDialog(activity, R.drawable.ic_version_star,
                "Valora la versión " + version,
                first ? "Cuéntanos cómo te ha ido con esta versión. Tu opinión nos ayuda a mejorar."
                        : "¿Cómo te ha ido con esta actualización? Tu valoración es opcional.");
        MaterialButton send = design.primaryAction("Enviar valoración");
        String[] kinds = {"general", "suggestion", "bug", "playback", "login"};
        TextView status = design.text("", 13, VersionDialog.MUTED);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setVisibility(View.GONE);
        FeedbackForm form = new FeedbackForm(activity, design, Math.round(prefs.getFloat(draft + ":rating", 0)),
                prefs.getInt(draft + ":category", 0), prefs.getString(draft + ":message", ""),
                () -> send.setEnabled(true));
        design.add(design.body(), status, 8);
        send.setEnabled(form.rating() > 0);

        Runnable saveDraft = () -> prefs.edit().putFloat(draft + ":rating", form.rating())
                .putInt(draft + ":category", form.topic()).putString(draft + ":message", form.comment()).apply();
        Runnable snooze = () -> prefs.edit().putLong(key + "snooze:" + code,
                System.currentTimeMillis() + FeedbackPolicy.SNOOZE_MS).apply();
        AlertDialog shown = design.create();
        design.secondaryAction("Más tarde", () -> {
            snooze.run();
            shown.dismiss();
        });
        if (!first) design.secondaryAction("Omitir esta versión", () -> {
            prefs.edit().putLong(key + "skipped", code).apply();
            shown.dismiss();
        });

        dialog = shown;
        shown.setOnCancelListener(d -> snooze.run());
        shown.setOnDismissListener(d -> { saveDraft.run(); if (dialog == shown) dialog = null; });
        send.setOnClickListener(view -> {
            if (!canShow(uid)) { shown.dismiss(); return; }
            if (!form.validateComment()) return;
            saveDraft.run();
            send.setEnabled(false);
            form.setRatingEnabled(false);
            send.setText("Enviando…");
            status.setVisibility(View.GONE);
            FirestoreService.getInstance().submitAppFeedback(uid, form.rating(), kinds[form.topic()],
                    form.comment().trim(), version, code, user.getDisplayName(), user.getEmail())
                    .addOnCompleteListener(result -> {
                        if (result.isSuccessful()) {
                            prefs.edit().putLong(key + "answered", code).remove(draft + ":rating")
                                    .remove(draft + ":category").remove(draft + ":message").apply();
                            shown.setOnDismissListener(d -> { if (dialog == shown) dialog = null; });
                            shown.dismiss();
                            if (canShow(uid)) Toast.makeText(activity, "Gracias, recibimos tu comentario", Toast.LENGTH_SHORT).show();
                        } else if (canShow(uid) && shown.isShowing()) {
                            send.setText("Enviar valoración");
                            send.setEnabled(true);
                            form.setRatingEnabled(true);
                            status.setText("No pudimos enviar tu valoración. Tu borrador está guardado. Revisa tu conexión y vuelve a intentarlo.");
                            status.setVisibility(View.VISIBLE);
                        }
                    });
        });
        design.show(shown);
    }
}
