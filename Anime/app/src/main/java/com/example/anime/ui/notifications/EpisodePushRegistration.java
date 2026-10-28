package com.example.anime.ui.notifications;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import com.google.firebase.auth.FirebaseAuth;
import java.util.concurrent.TimeUnit;

/** Durable, debounced registration; retries network failures without blocking startup. */
public final class EpisodePushRegistration {
    static final String ENDPOINT = "https://xqschticrucpmzlydrbt.supabase.co/functions/v1/animerx-episode-push";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Runnable pending;
    private static boolean installed;
    private EpisodePushRegistration() { }

    public static synchronized void install(Context context) {
        if (installed) return;
        installed = true;
        Context app = context.getApplicationContext();
        FirebaseAuth.getInstance().addAuthStateListener(auth -> schedule(app));
    }

    public static synchronized void schedule(Context context) {
        Context app = context.getApplicationContext();
        if (pending != null) MAIN.removeCallbacks(pending);
        pending = () -> WorkManager.getInstance(app).enqueueUniqueWork("episode_push_registration",
                ExistingWorkPolicy.REPLACE, new OneTimeWorkRequest.Builder(EpisodePushRegistrationWorker.class)
                        .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                        .build());
        MAIN.postDelayed(pending, 1500);
    }
}
