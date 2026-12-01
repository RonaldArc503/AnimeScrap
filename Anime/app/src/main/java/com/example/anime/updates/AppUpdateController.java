package com.example.anime.updates;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;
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
    private androidx.appcompat.app.AlertDialog dialog;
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
        dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle("Nueva actualización disponible")
                .setMessage(TextUtils.concat(
                        "Otaku Verso " + release.version + " · compilación " + release.versionCode + "\n\n",
                        UpdateNotes.render(activity, release.releaseNotes),
                        "\n\nLa actualización es opcional. Puedes seguir usando la app."))
                .setPositiveButton("Actualizar", (d, w) -> {
                    state.dismiss(release);
                    Intent intent = new Intent(activity, AppUpdateActivity.class);
                    intent.putExtra(AppUpdateActivity.EXTRA_RELEASE, release.toJson());
                    activity.startActivity(intent);
                })
                .setNegativeButton("Más tarde", (d, w) -> snooze(release))
                .setOnCancelListener(d -> snooze(release)).create();
        dialog.show();
    }

    private void snooze(UpdateRelease release) {
        state.dismiss(release);
    }
}
