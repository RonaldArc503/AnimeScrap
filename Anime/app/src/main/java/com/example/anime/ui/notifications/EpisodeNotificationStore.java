package com.example.anime.ui.notifications;

import android.content.Context;
import android.content.SharedPreferences;
import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.tracking.WatchTrackingRepository;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** Serializes local and push publication. Failed posts remain pending across process death. */
public final class EpisodeNotificationStore {
    private EpisodeNotificationStore() { }

    public static void publishItems(Context context, Collection<AnimeItem> items) {
        Set<String> keys = new LinkedHashSet<>();
        for (AnimeItem item : items) {
            String id = WatchTrackingRepository.get(context).identity(item.getTitulo(), item.getDetailUrl());
            int episode = WatchedManager.extractEpisodeNumber(item.getDetailUrl());
            if (!id.isEmpty() && episode > 0) keys.add(id + "#ep_" + episode);
        }
        publish(context, keys);
    }

    public static synchronized boolean publish(Context context, Collection<String> keys) {
        SharedPreferences prefs = context.getSharedPreferences("watch_tracking_scheduler", Context.MODE_PRIVATE);
        Set<String> pending = new LinkedHashSet<>(prefs.getStringSet("pending_notifications", new LinkedHashSet<>()));
        pending.addAll(keys);
        pending.removeIf(key -> prefs.getBoolean("notified_" + key, false));
        // A pending record must reach disk before returning control to FirebaseMessagingService.
        if (!prefs.edit().putStringSet("pending_notifications", pending).commit()) return false;
        if (pending.isEmpty()) return true;
        if (!SyncNotificationHelper.getInstance(context).notifyNewEpisodes(pending.size())) return false;
        SharedPreferences.Editor edit = prefs.edit().remove("pending_notifications");
        for (String key : pending) edit.putBoolean("notified_" + key, true);
        return edit.commit();
    }
}
