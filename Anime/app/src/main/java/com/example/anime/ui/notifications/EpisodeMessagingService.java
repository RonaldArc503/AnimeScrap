package com.example.anime.ui.notifications;

import android.util.Log;
import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import com.example.anime.data.sync.SyncWorker;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import org.json.JSONArray;
import java.util.Set;

/** High-priority, user-visible data messages can post without an Activity or network scrape. */
public final class EpisodeMessagingService extends FirebaseMessagingService {
    @Override public void onNewToken(@NonNull String token) {
        EpisodePushRegistration.schedule(this);
    }

    @Override public void onMessageReceived(@NonNull RemoteMessage message) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !user.getUid().equals(message.getData().get("uid"))
                || !"new_episodes".equals(message.getData().get("type"))) return;
        try {
            JSONArray events = new JSONArray(message.getData().getOrDefault("events", "[]"));
            Set<String> keys = EpisodePushInbox.record(this, user.getUid(), events);
            if (keys.isEmpty()) return;
            EpisodePushWorker.schedule(this, user.getUid(), true);
            EpisodePushInbox.applyPending(this, user.getUid(), false, () -> false);
            Log.i("EpisodePush", "Episode push processed; events=" + keys.size());
        } catch (Exception error) {
            Log.w("EpisodePush", "Invalid episode push payload");
        }
    }

    @Override public void onDeletedMessages() {
        WorkManager.getInstance(this).enqueueUniqueWork("episode_push_recovery", ExistingWorkPolicy.KEEP,
                new OneTimeWorkRequest.Builder(SyncWorker.class)
                        .setInputData(new Data.Builder().putBoolean(SyncWorker.INPUT_REFRESH_EPISODES, true).build())
                        .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .build());
    }
}
