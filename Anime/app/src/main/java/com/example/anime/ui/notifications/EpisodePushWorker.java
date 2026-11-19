package com.example.anime.ui.notifications;

import android.content.Context;
import android.os.Build;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.work.BackoffPolicy;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.OutOfQuotaPolicy;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import com.google.firebase.auth.FirebaseAuth;
import java.util.concurrent.TimeUnit;

/** Finishes a persisted push before announcing it, even if the FCM process is reclaimed. */
public final class EpisodePushWorker extends Worker {
    public EpisodePushWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    public static void schedule(Context app, String uid) { schedule(app, uid, false); }

    static void schedule(Context app, String uid, boolean newEvents) {
        OneTimeWorkRequest.Builder request = new OneTimeWorkRequest.Builder(EpisodePushWorker.class)
                .setInputData(new Data.Builder().putString("uid", uid).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST);
        }
        WorkManager.getInstance(app).enqueueUniqueWork("episode_push_apply_" + uid,
                newEvents ? ExistingWorkPolicy.APPEND_OR_REPLACE : ExistingWorkPolicy.KEEP, request.build());
    }

    @NonNull @Override public Result doWork() {
        String uid = getInputData().getString("uid");
        if (uid == null || !uid.equals(FirebaseAuth.getInstance().getUid())) return Result.success();
        try {
            return EpisodePushInbox.applyPending(getApplicationContext(), uid, true, this::isStopped)
                    ? Result.success() : Result.retry();
        } catch (RuntimeException error) {
            Log.w("EpisodePush", "Episode application remains pending", error);
            return Result.retry();
        }
    }
}
