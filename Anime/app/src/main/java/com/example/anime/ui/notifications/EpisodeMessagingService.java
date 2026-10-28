package com.example.anime.ui.notifications;

import android.util.Log;
import androidx.annotation.NonNull;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.LinkedHashSet;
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
            Set<String> keys = new LinkedHashSet<>();
            for (int i = 0; i < Math.min(events.length(), 10); i++) {
                JSONObject event = events.getJSONObject(i);
                String id = event.getString("id");
                int episode = event.getInt("episode");
                if (!id.isEmpty() && id.length() <= 180 && episode > 0 && episode <= 10000)
                    keys.add(id + "#ep_" + episode);
            }
            EpisodeNotificationStore.publish(this, keys);
            Log.i("EpisodePush", "Episode push processed; events=" + keys.size());
        } catch (Exception error) {
            Log.w("EpisodePush", "Invalid episode push payload");
        }
    }
}
