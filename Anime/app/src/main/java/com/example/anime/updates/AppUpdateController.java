package com.example.anime.updates;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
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
    private final Runnable automatic = () -> check(false);
    private boolean checking;
    private boolean destroyed;
    private String lastMessage;
    private androidx.appcompat.app.AlertDialog dialog;

    public AppUpdateController(AppCompatActivity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
        repository = new UpdateRepository(activity);
        preferences = activity.getSharedPreferences("app_updates", 0);
    }

    public String installedLabel() { return "Versión " + repository.installedVersion() + " · compilación " + repository.installedCode(); }

    public void onResume(boolean autoCheck) {
        if (listener != null && lastMessage != null) listener.onState(checking, lastMessage);
        if (autoCheck && !destroyed) main.postDelayed(automatic, 2500);
    }

    public void onPause() {
        main.removeCallbacks(automatic);
        if (dialog != null) { dialog.dismiss(); dialog = null; }
    }

    public void destroy() {
        destroyed = true;
        main.removeCallbacksAndMessages(null);
        repository.cancel();
        executor.shutdownNow();
        if (dialog != null) dialog.dismiss();
    }

    private boolean canPresent() {
        return !destroyed && !activity.isFinishing() && !activity.isDestroyed()
                && activity.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)
                && !activity.getSupportFragmentManager().isStateSaved();
    }

    public void checkManually() { check(true); }

    private void check(boolean manual) {
        if (checking || destroyed) return;
        long now = System.currentTimeMillis();
        if (!manual && now >= preferences.getLong("last_auto_attempt", 0)
                && now - preferences.getLong("last_auto_attempt", 0) < 15 * 60 * 1000L) return;
        if (!manual && now >= preferences.getLong("last_success", 0)
                && now - preferences.getLong("last_success", 0) < 6 * 60 * 60 * 1000L) return;
        checking = true;
        if (!manual) preferences.edit().putLong("last_auto_attempt", now).apply();
        lastMessage = "Comprobando actualizaciones…";
        if (listener != null) listener.onState(true, lastMessage);
        executor.execute(() -> {
            try {
                UpdateRelease release = repository.fetchLatest();
                preferences.edit().putLong("last_success", System.currentTimeMillis()).apply();
                main.post(() -> {
                    checking = false;
                    lastMessage = release.isNewerThan(repository.installedCode())
                            ? "Hay una actualización disponible: " + release.version : "No hay actualizaciones disponibles.";
                    if (!canPresent()) return;
                    if (release.isNewerThan(repository.installedCode())) {
                        if (listener != null) listener.onState(false, "Hay una actualización disponible: " + release.version);
                        long dismissed = preferences.getLong("dismissed_at", 0);
                        boolean snoozed = release.versionCode == preferences.getLong("dismissed_code", 0)
                                && System.currentTimeMillis() >= dismissed
                                && System.currentTimeMillis() - dismissed < 24 * 60 * 60 * 1000L;
                        if (manual || !snoozed) showAvailable(release);
                    } else if (listener != null) listener.onState(false, "No hay actualizaciones disponibles.");
                });
            } catch (Exception failure) {
                Log.w("AppUpdate", "Version check failed: " + failure.getClass().getSimpleName());
                main.post(() -> {
                    checking = false;
                    lastMessage = "No se pudo comprobar. Revisa tu conexión e inténtalo de nuevo.";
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
                .setMessage("Otaku Verso " + release.version + " · compilación " + release.versionCode
                        + "\n\n" + release.releaseNotes + "\n\nLa actualización es opcional. Puedes seguir usando la app.")
                .setPositiveButton("Actualizar", (d, w) -> {
                    Intent intent = new Intent(activity, AppUpdateActivity.class);
                    intent.putExtra(AppUpdateActivity.EXTRA_RELEASE, release.toJson());
                    activity.startActivity(intent);
                })
                .setNegativeButton("Más tarde", (d, w) -> snooze(release))
                .setOnCancelListener(d -> snooze(release)).create();
        dialog.show();
    }

    private void snooze(UpdateRelease release) {
        preferences.edit().putLong("dismissed_code", release.versionCode).putLong("dismissed_at", System.currentTimeMillis()).apply();
    }
}
