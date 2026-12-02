package com.example.anime.ui.notifications;

import android.content.Context;
import android.content.SharedPreferences;
import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.home.HomeRecentsRepository;
import com.example.anime.utils.LocalJsonCacheManager;
import com.google.firebase.auth.FirebaseAuth;
import java.util.ArrayList;
import com.example.anime.tracking.WatchTrackingRepository;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** Serializes local and push publication. Failed posts remain pending across process death. */
public final class EpisodeNotificationStore {
    private EpisodeNotificationStore() { }

    public static boolean publishItems(Context context, Collection<AnimeItem> items) {
        if (items.isEmpty()) return publish(context, java.util.Collections.emptySet());
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return false;
        java.util.Map<String, AnimeItem> entries = new java.util.LinkedHashMap<>();
        for (AnimeItem item : items) {
            String id = WatchTrackingRepository.get(context).identity(item.getTitulo(), item.getDetailUrl());
            int episode = WatchedManager.extractEpisodeNumber(item.getDetailUrl());
            if (!id.isEmpty() && episode > 0) entries.put(id + "#ep_" + episode, item);
        }
        if (!uid.equals(FirebaseAuth.getInstance().getUid())) return false;
        if (!new HomeRecentsRepository(context, LocalJsonCacheManager.getInstance(context))
                .addPublished(new ArrayList<>(items), System.currentTimeMillis())) return false;
        if (!uid.equals(FirebaseAuth.getInstance().getUid())) return false;
        HomeInboxStore.recordEpisodes(context, uid, entries);
        return publish(context, entries.keySet());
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
