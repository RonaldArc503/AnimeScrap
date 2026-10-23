package com.example.anime.maintenance;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.example.anime.activities.AccountRestrictedActivity;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;

import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArraySet;

/** Global maintenance gate. Foreground checks run silently using the last known status. */
public final class MaintenanceMonitor implements Application.ActivityLifecycleCallbacks {
    private static MaintenanceMonitor instance;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArraySet<Runnable> observers = new CopyOnWriteArraySet<>();
    private WeakReference<Activity> current = new WeakReference<>(null);
    private ListenerRegistration subscription;
    private final MaintenanceWatchPolicy watch = new MaintenanceWatchPolicy();
    private final Runnable disconnect = this::disconnectAfterGrace;
    private final Runnable automaticRetry = () -> ensureListening(false);
    private Runnable timeout;
    private int started;
    private boolean redirecting;

    public static void install(Application app) {
        if (instance == null) instance = new MaintenanceMonitor(app);
    }
    public static MaintenanceMonitor get() { return instance; }
    private MaintenanceMonitor(Application app) {
        prefs = app.getSharedPreferences("maintenance_status", Context.MODE_PRIVATE);
        app.registerActivityLifecycleCallbacks(this);
    }
    public boolean enabled() { return prefs.getBoolean("enabled", false); }
    // A pending refresh must not replace the user's screen or clear their navigation.
    // Keep a known active maintenance blocked until the server explicitly disables it.
    public boolean mayEnter() { return !enabled(); }
    public boolean failed() { return watch.failed(); }
    public String title() { return prefs.getString("title", "Estamos en mantenimiento"); }
    public String message() { return prefs.getString("message", "Estamos revisando nuestras fuentes. Vuelve a intentarlo más tarde."); }
    public void observe(Runnable observer) { observers.add(observer); observer.run(); }
    public void removeObserver(Runnable observer) { observers.remove(observer); }

    public static boolean guard(Activity activity) {
        if (instance == null || instance.mayEnter() || activity instanceof MaintenanceActivity
                || activity instanceof AccountRestrictedActivity) return false;
        instance.openGate(activity);
        return true;
    }
    private void openGate(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed() || redirecting) return;
        redirecting = true;
        // Cover the old screen immediately, including during the activity transition.
        android.view.View cover = new android.view.View(activity);
        cover.setBackgroundColor(activity.getColor(com.example.anime.R.color.background_dark));
        cover.setClickable(true);
        cover.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        cover.setContentDescription(activity.getString(com.example.anime.R.string.maintenance_checking));
        activity.addContentView(cover, new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        activity.startActivity(new Intent(activity, MaintenanceActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        activity.finish();
    }
    public void retry() {
        ensureListening(true);
    }
    private void ensureListening(boolean manual) {
        boolean wasFailed = watch.failed();
        int request = watch.begin(SystemClock.elapsedRealtime(), manual);
        if (request == 0) { scheduleRetry(); return; }
        handler.removeCallbacks(automaticRetry);
        cancelTimeout();
        if (subscription != null) subscription.remove();
        subscription = null;
        if (wasFailed) publish();
        subscription = FirebaseFirestore.getInstance().document("adminConfig/maintenance")
                .addSnapshotListener(MetadataChanges.INCLUDE, (snapshot, error) -> {
                    if (!watch.isCurrent(request)) return;
                    if (error != null) {
                        boolean changed = !watch.failed();
                        watch.terminated(request, SystemClock.elapsedRealtime());
                        if (subscription != null) subscription.remove();
                        subscription = null;
                        cancelTimeout();
                        if (changed) publish();
                        scheduleRetry();
                        return;
                    }
                    if (snapshot == null || snapshot.getMetadata().isFromCache()) return;
                    // Missing configuration means maintenance has never been enabled.
                    // Malformed configuration preserves the last known maintenance status.
                    if (snapshot.exists() && !(snapshot.get("enabled") instanceof Boolean)) {
                        if (watch.invalidStatus(request)) publish();
                        return;
                    }
                    boolean active = snapshot.exists() && Boolean.TRUE.equals(snapshot.get("enabled"));
                    Object title = snapshot.get("title");
                    Object message = snapshot.get("message");
                    String nextTitle = title instanceof String && !((String) title).trim().isEmpty() ? (String) title : title();
                    String nextMessage = message instanceof String && !((String) message).trim().isEmpty() ? (String) message : message();
                    boolean changed = active != enabled() || !Objects.equals(nextTitle, title())
                            || !Objects.equals(nextMessage, message());
                    boolean recovered = watch.failed();
                    if (changed) prefs.edit().putBoolean("enabled", active).putString("title", nextTitle)
                            .putString("message", nextMessage).apply();
                    watch.verified(request);
                    cancelTimeout();
                    if (changed || recovered) publish();
                });
        timeout = () -> { if (watch.timeout(request)) publish(); };
        handler.postDelayed(timeout, 10_000L);
    }
    private void cancelTimeout() {
        if (timeout != null) handler.removeCallbacks(timeout);
        timeout = null;
    }
    private void scheduleRetry() {
        handler.removeCallbacks(automaticRetry);
        long delay = watch.retryDelay(SystemClock.elapsedRealtime());
        if (delay >= 0) handler.postDelayed(automaticRetry, delay);
    }
    private void disconnectAfterGrace() {
        if (!watch.disconnectIfDue(SystemClock.elapsedRealtime())) return;
        cancelTimeout();
        handler.removeCallbacks(automaticRetry);
        if (subscription != null) subscription.remove();
        subscription = null;
    }
    private void publish() {
        Activity activity = current.get();
        if (!mayEnter() && activity != null && !(activity instanceof MaintenanceActivity)
                && !(activity instanceof AccountRestrictedActivity)) openGate(activity);
        for (Runnable observer : observers) observer.run();
    }
    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {
        if (activity instanceof MaintenanceActivity) redirecting = false;
        current = new WeakReference<>(activity);
        if (started++ == 0) {
            handler.removeCallbacks(disconnect);
            watch.foreground();
            ensureListening(false);
        }
        guard(activity);
    }
    @Override public void onActivityResumed(Activity activity) {
        current = new WeakReference<>(activity);
        if (activity instanceof MaintenanceActivity) redirecting = false;
        guard(activity);
    }
    @Override public void onActivityPaused(Activity activity) {
        if (current.get() == activity) current.clear();
    }
    @Override public void onActivityStopped(Activity activity) {
        started = Math.max(0, started - 1);
        if (started == 0) {
            watch.background(SystemClock.elapsedRealtime());
            handler.removeCallbacks(automaticRetry);
            handler.removeCallbacks(disconnect);
            handler.postDelayed(disconnect, MaintenanceWatchPolicy.BACKGROUND_GRACE_MS);
        }
    }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
