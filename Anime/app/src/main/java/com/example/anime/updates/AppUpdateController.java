package com.example.anime.updates;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;
import com.example.anime.R;
import com.example.anime.ui.VersionDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Activity-scoped check; only MainActivity triggers automatic checks, never a player. */
public final class AppUpdateController {
    public interface Listener { void onState(boolean checking, String message); }
    private final AppCompatActivity activity;
    private final UpdateRepository repository;
    private final SharedPreferences preferences;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private final UpdateCheckState state;
    private final Runnable automatic = this::runAutomatic;
    private boolean resumed;
    private boolean autoCheck;
    private boolean allowPrompt;
    private boolean destroyed;
    private String lastMessage;
    private AlertDialog dialog;
    private java.util.function.BooleanSupplier promptBlocked = () -> false;
    public void setPromptBlocked(java.util.function.BooleanSupplier blocked) { promptBlocked = blocked; }
    public boolean isPresentingOrChecking() { return state.isChecking() || (dialog != null && dialog.isShowing()); }

    public AppUpdateController(AppCompatActivity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
        repository = new UpdateRepository(activity);
        preferences = activity.getSharedPreferences("app_updates", 0);
        state = new UpdateCheckState(repository.installedCode());
    }

    public String installedLabel() { return "Versión " + repository.installedVersion() + " · compilación " + repository.installedCode(); }

    public void onResume(boolean autoCheck) {
        if (destroyed) return;
        resumed = true;
        this.autoCheck = autoCheck;
        if (autoCheck) {
            allowPrompt = true;
            state.startVisit();
            // Also picks up releases found manually in Settings or by a previous Activity.
            String cached = preferences.getString("latest_release", null);
            if (cached != null) {
                try { state.setLatest(UpdateRelease.fromJson(cached)); }
                catch (RuntimeException invalid) { preferences.edit().remove("latest_release").apply(); }
            }
        }
        if (listener != null && lastMessage != null) listener.onState(state.isChecking(), lastMessage);
        main.removeCallbacks(automatic);
        // Activity.onResume runs before Lifecycle reaches RESUMED; present on the next tick.
        main.postDelayed(automatic, 500);
    }

    public void onPause() {
        resumed = false;
        main.removeCallbacks(automatic);
        if (dialog != null) { dialog.dismiss(); dialog = null; }
    }

    public void destroy() {
        destroyed = true;
        resumed = false;
        main.removeCallbacksAndMessages(null);
        repository.cancel();
        executor.shutdownNow();
        if (dialog != null) dialog.dismiss();
    }

    private boolean canPresent() {
        return resumed && !destroyed && !activity.isFinishing() && !activity.isDestroyed()
                && activity.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)
                && !activity.getSupportFragmentManager().isStateSaved();
    }

    public void checkManually() {
        allowPrompt = true;
        state.startVisit();
        check(true);
    }

    private void runAutomatic() {
        if (!resumed || destroyed) return;
        presentPending();
        if (autoCheck) check(false);
    }

    private void presentPending() {
        UpdateRelease release = state.pendingRelease();
        if (allowPrompt && release != null && canPresent() && !promptBlocked.getAsBoolean()) showAvailable(release);
    }

    private void scheduleNextCheck() {
        main.removeCallbacks(automatic);
        if (resumed && autoCheck && !destroyed && !state.isChecking()) {
            main.postDelayed(automatic, Math.max(500, state.nextCheckDelay(SystemClock.elapsedRealtime())));
        }
    }

    private void check(boolean manual) {
        if (destroyed || (!manual && !resumed)) return;
        if (!state.beginCheck(manual, SystemClock.elapsedRealtime())) {
            scheduleNextCheck();
            return;
        }
        main.removeCallbacks(automatic);
        lastMessage = "Comprobando actualizaciones…";
        if (listener != null) listener.onState(true, lastMessage);
        executor.execute(() -> {
            try {
                UpdateRelease release = repository.fetchLatest();
                main.post(() -> {
                    if (destroyed) return;
                    state.succeed(release);
                    preferences.edit().putString("latest_release", release.toJson()).apply();
                    lastMessage = release.isNewerThan(repository.installedCode())
                            ? "Hay una actualización disponible: " + release.version : "No hay actualizaciones disponibles.";
                    if (canPresent() && listener != null) listener.onState(false, lastMessage);
                    presentPending();
                    scheduleNextCheck();
                });
            } catch (Exception failure) {
                Log.w("AppUpdate", "Version check failed: " + failure.getClass().getSimpleName());
                main.post(() -> {
                    if (destroyed) return;
                    state.fail();
                    lastMessage = "No se pudo comprobar. Revisa tu conexión e inténtalo de nuevo.";
                    scheduleNextCheck();
                    if (!canPresent()) return;
                    if (listener != null) listener.onState(false, "No se pudo comprobar. Revisa tu conexión e inténtalo de nuevo.");
                    if (manual && listener == null) new MaterialAlertDialogBuilder(activity)
                            .setTitle("No se pudo comprobar")
                            .setMessage("Puedes volver a intentarlo o consultar la descarga oficial.")
                            .setPositiveButton("Abrir web", (d, w) -> activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://anime-rc.web.app/#descargar"))))
                            .setNegativeButton("Cerrar", null).show();
                });
            }
        });
    }

    private void showAvailable(UpdateRelease release) {
        if (dialog != null && dialog.isShowing()) return;
        VersionDialog design = new VersionDialog(activity, R.drawable.ic_version_update,
                "Nueva versión disponible", "Versión " + release.version + " · compilación " + release.versionCode);
        if (!release.releaseNotes.trim().isEmpty()) {
            LinearLayout notesPanel = design.insetPanel();
            TextView heading = design.text("Qué hay de nuevo", 14, VersionDialog.ACCENT);
            heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            heading.setAccessibilityHeading(true);
            design.add(notesPanel, heading, 0);
            TextView notes = design.text(UpdateNotes.render(activity, release.releaseNotes), 14, VersionDialog.TEXT);
            notes.setLineSpacing(design.dp(2), 1);
            design.add(notesPanel, notes, 6);
            design.add(design.body(), notesPanel, 0);
        }
        TextView optional = design.text("Puedes actualizar ahora o seguir usando la app.", 13, VersionDialog.MUTED);
        optional.setGravity(Gravity.CENTER);
        design.add(design.body(), optional, 8);
        MaterialButton update = design.primaryAction("Actualizar");
        AlertDialog shown = design.create();
        update.setOnClickListener(view -> {
            state.dismiss(release);
            shown.dismiss();
            Intent intent = new Intent(activity, AppUpdateActivity.class);
            intent.putExtra(AppUpdateActivity.EXTRA_RELEASE, release.toJson());
            activity.startActivity(intent);
        });
        design.secondaryAction("Más tarde", () -> {
            snooze(release);
            shown.dismiss();
        });
        shown.setOnCancelListener(d -> snooze(release));
        shown.setOnDismissListener(d -> { if (dialog == shown) dialog = null; });
        dialog = shown;
        design.show(shown);
    }

    private void snooze(UpdateRelease release) {
        state.dismiss(release);
    }
}
