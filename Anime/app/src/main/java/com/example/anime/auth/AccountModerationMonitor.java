package com.example.anime.auth;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.ProcessLifecycleOwner;

import com.example.anime.activities.AccountRestrictedActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;
import com.google.firebase.firestore.Source;

import java.lang.ref.WeakReference;
import java.util.Objects;

/** One private moderation subscription for the signed-in account, across every screen. */
public final class AccountModerationMonitor implements Application.ActivityLifecycleCallbacks {
    private static final String TAG = "AccountModeration";
    private static final String PREFS = "account_moderation";
    private static AccountModerationMonitor instance;
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final SharedPreferences prefs;
    private WeakReference<Activity> activity = new WeakReference<>(null);
    private ListenerRegistration subscription;
    private String observedUid;
    private String observedEmail;
    private boolean foreground;
    private boolean expectedSignOut;
    private boolean checking;
    private boolean redirecting;
    private boolean checkingDeleted;

    public static void install(Application app) {
        if (instance == null) instance = new AccountModerationMonitor(app);
    }

    public static void beforeSignOut() {
        if (instance != null) {
            instance.expectedSignOut = true;
            instance.prefs.edit().remove("last_uid").apply();
        }
    }

    public static SharedPreferences notice(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void onSelfDeleted(Context context, String uid) {
        if (instance == null) return;
        FirebaseUser current = instance.auth.getCurrentUser();
        if (canCleanDeletedAccount(uid, current == null ? null : current.getUid(),
                instance.prefs.getString("uid", ""), instance.prefs.getString("last_uid", "")))
            instance.restrict(uid, "Has eliminado tu cuenta. Se limpiarán los datos de esta instalación.", true);
    }

    static boolean canCleanDeletedAccount(String deletedUid, String signedInUid, String noticeUid, String lastUid) {
        if (deletedUid == null || deletedUid.isEmpty()) return false;
        if (signedInUid != null) return deletedUid.equals(signedInUid);
        if (noticeUid != null && !noticeUid.isEmpty()) return deletedUid.equals(noticeUid);
        return deletedUid.equals(lastUid);
    }

    public static void onNetworkAvailable() {
        if (instance != null && instance.foreground) {
            instance.startListening();
            instance.checkAccount();
            instance.checkDeletedNotice();
        }
    }

    public static String signInError(Context context, Exception error, String email) {
        if (error instanceof FirebaseAuthException
                && "ERROR_USER_DISABLED".equals(((FirebaseAuthException) error).getErrorCode())) {
            SharedPreferences saved = notice(context);
            String reason = email != null && email.equalsIgnoreCase(saved.getString("email", ""))
                    ? saved.getString("reason", "") : "";
            return "Tu cuenta está baneada." + (reason.isEmpty()
                    ? " Contacta con el administrador." : "\nMotivo: " + reason);
        }
        return error != null && error.getMessage() != null ? error.getMessage() : "No se pudo iniciar sesión.";
    }

    private AccountModerationMonitor(Application app) {
        prefs = notice(app);
        app.registerActivityLifecycleCallbacks(this);
        auth.addAuthStateListener(firebaseAuth -> {
            FirebaseUser user = firebaseAuth.getCurrentUser();
            String uid = user != null ? user.getUid() : null;
            if (!Objects.equals(uid, observedUid)) {
                String previous = observedUid;
                stopListening();
                observedUid = uid;
                observedEmail = user != null ? user.getEmail() : observedEmail;
                if (uid != null) {
                    prefs.edit().putString("last_uid", uid).apply();
                    // Never discard an unfinished deletion of this same account after a process restart.
                    if (!uid.equals(prefs.getString("uid", "")))
                        prefs.edit().remove("pending").remove("deleted").remove("deleting").remove("uid").apply();
                    redirecting = false;
                } else if (previous != null && !expectedSignOut && !prefs.getBoolean("pending", false)) {
                    prefs.edit().putString("uid", previous).putBoolean("deleted", false).apply();
                    saveNotice("Sesión finalizada", "Tu sesión dejó de ser válida. Inicia sesión de nuevo.");
                }
            }
            expectedSignOut = false;
            if (foreground && user != null) startListening();
            checkDeletedNotice();
            showNotice();
        });
        ProcessLifecycleOwner.get().getLifecycle().addObserver((LifecycleEventObserver) (owner, event) -> {
            if (event == Lifecycle.Event.ON_START) {
                foreground = true;
                startListening();
                checkAccount();
                checkDeletedNotice();
            } else if (event == Lifecycle.Event.ON_STOP) {
                foreground = false;
                stopListening();
            }
        });
    }

    private boolean isCurrent(String uid) {
        FirebaseUser user = auth.getCurrentUser();
        return user != null && user.getUid().equals(uid);
    }

    private void startListening() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null || subscription != null) return;
        String uid = user.getUid();
        subscription = db.collection("adminModeration").document(uid)
                .addSnapshotListener(MetadataChanges.INCLUDE, (snapshot, error) -> {
                    if (!isCurrent(uid)) return;
                    if (error != null) {
                        stopListening();
                        Log.w(TAG, "Moderation listener unavailable: " + error.getCode());
                        checkAccount();
                        return;
                    }
                    // A cached ban may predate an unban. Only the server decides a new restriction.
                    if (snapshot != null && !snapshot.getMetadata().isFromCache()
                            && Boolean.TRUE.equals(snapshot.getBoolean("banned"))) {
                        restrict(uid, snapshot.getString("reason"), Boolean.TRUE.equals(snapshot.getBoolean("deleted")),
                                Boolean.TRUE.equals(snapshot.getBoolean("deleting")));
                    }
                });
    }

    private void checkAccount() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null || checking || !foreground) return;
        checking = true;
        String uid = user.getUid();
        // Read the reason before reload(), which can invalidate a disabled user's local session.
        db.collection("adminModeration").document(uid).get(Source.SERVER).addOnCompleteListener(task -> {
            if (!isCurrent(uid)) { checking = false; return; }
            if (task.isSuccessful() && task.getResult() != null
                    && Boolean.TRUE.equals(task.getResult().getBoolean("banned"))) {
                checking = false;
                restrict(uid, task.getResult().getString("reason"),
                        Boolean.TRUE.equals(task.getResult().getBoolean("deleted")),
                        Boolean.TRUE.equals(task.getResult().getBoolean("deleting")));
                return;
            }
            user.reload().addOnCompleteListener(reloaded -> {
                checking = false;
                Exception error = reloaded.getException();
                if (error instanceof FirebaseAuthException) {
                    String code = ((FirebaseAuthException) error).getErrorCode();
                    if ("ERROR_USER_DISABLED".equals(code) || "ERROR_USER_NOT_FOUND".equals(code)) {
                        // reload may already have signed out. Never restrict a different signed-in account.
                        if (auth.getCurrentUser() == null || isCurrent(uid))
                            restrict(uid, null, "ERROR_USER_NOT_FOUND".equals(code));
                    }
                }
                // Network/permission failures alone are not evidence of a ban.
            });
        });
    }

    private void restrict(String uid, String reason, boolean deleted) {
        restrict(uid, reason, deleted, false);
    }

    private void restrict(String uid, String reason, boolean deleted, boolean deleting) {
        String title = deleted ? "Cuenta eliminada" : deleting ? "Eliminando cuenta" : "Cuenta baneada";
        if (prefs.getBoolean("pending", false) && uid.equals(prefs.getString("uid", ""))
                && title.equals(prefs.getString("title", ""))) return;
        prefs.edit().putString("uid", uid).putBoolean("deleted", deleted).putBoolean("deleting", deleting && !deleted).apply();
        saveNotice(title,
                reason != null && !reason.trim().isEmpty() ? reason.trim()
                        : deleted ? "Esta cuenta ha sido eliminada por el administrador."
                        : "El administrador ha suspendido el acceso de esta cuenta.");
        stopListening();
        expectedSignOut = true;
        auth.signOut();
        Activity current = activity.get();
        if (current instanceof AccountRestrictedActivity) current.recreate();
        else showNotice();
    }

    private void checkDeletedNotice() {
        if (!foreground || auth.getCurrentUser() != null || checkingDeleted || prefs.getBoolean("deleted", false)) return;
        String uid = prefs.getString("last_uid", "");
        if (uid.isEmpty()) return;
        checkingDeleted = true;
        db.collection("adminModeration").document(uid).get(Source.SERVER).addOnCompleteListener(task -> {
            checkingDeleted = false;
            if (auth.getCurrentUser() != null || !uid.equals(prefs.getString("last_uid", ""))) return;
            if (task.isSuccessful() && task.getResult() != null
                    && (Boolean.TRUE.equals(task.getResult().getBoolean("deleted"))
                    || Boolean.TRUE.equals(task.getResult().getBoolean("deleting")))) {
                // This public tombstone contains no email, profile, or private ban reason.
                redirecting = false;
                restrict(uid, task.getResult().getString("reason"), Boolean.TRUE.equals(task.getResult().getBoolean("deleted")),
                        Boolean.TRUE.equals(task.getResult().getBoolean("deleting")));
            }
        });
    }

    private void saveNotice(String title, String reason) {
        prefs.edit().putBoolean("pending", true).putString("title", title)
                .putString("reason", reason).putString("email", observedEmail == null ? "" : observedEmail).apply();
    }

    private void stopListening() {
        if (subscription != null) { subscription.remove(); subscription = null; }
    }

    private void showNotice() {
        Activity current = activity.get();
        if (!prefs.getBoolean("pending", false) || current == null || current.isFinishing()
                || current.isDestroyed() || current instanceof AccountRestrictedActivity || redirecting) return;
        redirecting = true;
        current.startActivity(new Intent(current, AccountRestrictedActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }

    @Override public void onActivityResumed(@NonNull Activity current) {
        activity = new WeakReference<>(current);
        if (current instanceof AccountRestrictedActivity) redirecting = false;
        showNotice();
    }
    @Override public void onActivityPaused(@NonNull Activity current) {
        if (activity.get() == current) activity.clear();
    }
    @Override public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {}
    @Override public void onActivityStarted(@NonNull Activity activity) {}
    @Override public void onActivityStopped(@NonNull Activity activity) {}
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {}
    @Override public void onActivityDestroyed(@NonNull Activity activity) {}
}
