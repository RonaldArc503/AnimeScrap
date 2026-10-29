package com.example.anime.feedback;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.remote.FirestoreService;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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
        int pad = (int) (activity.getResources().getDisplayMetrics().density * 20);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL); content.setPadding(pad, pad / 2, pad, pad / 2);
        TextView intro = new TextView(activity);
        intro.setText(first ? "Esta es tu primera valoración. Tu experiencia nos ayuda a mejorar. Puedes enviarla ahora o recordarla más tarde."
                : "Ya nos has ayudado antes. Valorar esta actualización es opcional.");
        content.addView(intro);
        RatingBar rating = new RatingBar(activity);
        rating.setNumStars(5); rating.setStepSize(1); rating.setRating(prefs.getFloat(draft + ":rating", 0));
        content.addView(rating, new LinearLayout.LayoutParams(-2, -2));
        String[] kinds = {"general", "suggestion", "bug", "playback", "login"};
        Spinner category = new Spinner(activity);
        category.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Opinión general", "Sugerencia de mejora", "Reportar un fallo", "Problema de reproducción", "Problema de inicio de sesión"}));
        category.setSelection(Math.max(0, Math.min(4, prefs.getInt(draft + ":category", 0)))); content.addView(category);
        EditText message = new EditText(activity);
        message.setHint("Comentario (opcional para opinión general, máximo 2000 caracteres)");
        message.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        message.setMinLines(3); message.setMaxLines(6); message.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2000)});
        message.setText(prefs.getString(draft + ":message", "")); content.addView(message);
        TextView status = new TextView(activity); status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status); ScrollView scroll = new ScrollView(activity); scroll.addView(content);
        Runnable saveDraft = () -> prefs.edit().putFloat(draft + ":rating", rating.getRating())
                .putInt(draft + ":category", category.getSelectedItemPosition())
                .putString(draft + ":message", message.getText().toString()).apply();
        Runnable snooze = () -> prefs.edit().putLong(key + "snooze:" + code,
                System.currentTimeMillis() + FeedbackPolicy.SNOOZE_MS).apply();
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
                .setTitle("Valora la versión " + version).setView(scroll).setPositiveButton("Enviar", null)
                .setNegativeButton("Más tarde", (d, w) -> snooze.run()).setOnCancelListener(d -> snooze.run());
        if (!first) builder.setNeutralButton("Omitir esta versión", (d, w) -> prefs.edit().putLong(key + "skipped", code).apply());
        final AlertDialog shown = builder.create(); dialog = shown;
        shown.setOnDismissListener(d -> { saveDraft.run(); if (dialog == shown) dialog = null; });
        shown.setOnShowListener(d -> shown.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!canShow(uid)) { shown.dismiss(); return; }
            String text = message.getText().toString().trim(); int selected = category.getSelectedItemPosition();
            if (rating.getRating() < 1) { status.setText("Selecciona de 1 a 5 estrellas."); return; }
            if (selected > 0 && text.length() < 8) { message.setError("Describe el problema o la mejora (mínimo 8 caracteres)"); return; }
            saveDraft.run(); v.setEnabled(false); status.setText("Enviando…");
            FirestoreService.getInstance().submitAppFeedback(uid, Math.round(rating.getRating()), kinds[selected], text,
                    version, code, user.getDisplayName(), user.getEmail()).addOnCompleteListener(result -> {
                if (result.isSuccessful()) {
                    prefs.edit().putLong(key + "answered", code).remove(draft + ":rating")
                            .remove(draft + ":category").remove(draft + ":message").apply();
                    shown.setOnDismissListener(dismissed -> { if (dialog == shown) dialog = null; }); shown.dismiss();
                    if (canShow(uid)) Toast.makeText(activity, "Gracias, recibimos tu comentario", Toast.LENGTH_SHORT).show();
                } else if (canShow(uid) && shown.isShowing()) {
                    v.setEnabled(true); status.setText("No se pudo enviar. Tu borrador está guardado. Comprueba tu conexión y reintenta; solo se admite una valoración por versión.");
                }
            });
        }));
        shown.show();
    }
}
