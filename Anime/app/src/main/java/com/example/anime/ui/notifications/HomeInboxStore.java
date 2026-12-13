package com.example.anime.ui.notifications;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.example.anime.models.AnimeItem;
import com.example.anime.player.EpisodeUrlHelper;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class HomeInboxStore {
    static final long REPLY_LIMIT = 40;
    private static final int LOCAL_LIMIT = 100;
    private static final String EPISODES = "episodes";
    private static final String READ = "read";
    private static final Pattern EPISODE_URL = Pattern.compile(
            "https://(?:animeav1\\.com/media/[a-zA-Z0-9_-]+/|jkanime\\.net/[a-zA-Z0-9_-]+/"
                    + "|animev1\\.com/ver/[a-zA-Z0-9_-]+-|latinoyt\\.com/anime/[a-zA-Z0-9_-]+-(?:capitulo|episodio)-)"
                    + "[0-9]{1,10}/?");

    private HomeInboxStore() {}

    public static CollectionReference replyInbox(FirebaseFirestore db, String uid) {
        return db.collection("episodeReplyNotifications").document(uid).collection("items");
    }

    public static String replyId(String episode, String thread, String reply) {
        return episode + "|" + thread + "|" + reply;
    }

    public static String safeEpisodeUrl(String url, int number) {
        if (url == null) return "";
        String clean = url.trim().split("[?#]", 2)[0];
        return clean.length() <= 520 && EPISODE_URL.matcher(clean).matches()
                && EpisodeUrlHelper.parseEpisodeUrl(clean).episodeNumber == number ? clean : "";
    }

    public static AnimeItem episodeItem(String title, String label, String image, String url) {
        AnimeItem item = new AnimeItem(title, label, image, url, 0);
        if (url.contains("animeav1.com")) item.setFuente("animeav1");
        else if (url.contains("animev1.com")) item.setFuente("animev1");
        else if (url.contains("latinoyt.com")) item.setFuente("latinoyt");
        return item;
    }

    static SharedPreferences preferences(Context context, String uid) {
        return context.getSharedPreferences("home_inbox_" + Uri.encode(uid), Context.MODE_PRIVATE);
    }

    static synchronized void recordEpisodes(Context context, String uid, Map<String, AnimeItem> items) {
        SharedPreferences preferences = preferences(context, uid);
        Map<String, Entry> entries = new LinkedHashMap<>();
        for (Entry entry : episodes(context, uid)) entries.put(entry.id, entry);
        long now = System.currentTimeMillis();
        for (Map.Entry<String, AnimeItem> item : items.entrySet()) {
            if (entries.containsKey(item.getKey())) continue;
            AnimeItem anime = item.getValue();
            int number = EpisodeUrlHelper.parseEpisodeUrl(anime.getDetailUrl()).episodeNumber;
            String url = safeEpisodeUrl(anime.getDetailUrl(), number);
            if (number < 0 || url.isEmpty()) continue;
            entries.put(item.getKey(), new Entry(item.getKey(), anime.getTitulo(), number, url,
                    anime.getImagenUrl(), now, null, null, null, null, null, null, false));
        }
        List<Entry> ordered = new ArrayList<>(entries.values());
        ordered.sort(Comparator.comparingLong((Entry e) -> e.at).reversed());
        JSONArray data = new JSONArray();
        for (int i = 0; i < Math.min(LOCAL_LIMIT, ordered.size()); i++) {
            Entry e = ordered.get(i);
            JSONObject row = new JSONObject();
            try {
                row.put("id", e.id).put("title", e.title).put("number", e.number).put("url", e.url)
                        .put("image", e.image).put("at", e.at);
                data.put(row);
            } catch (org.json.JSONException ignored) { }
        }
        String serialized = data.toString();
        if (!serialized.equals(preferences.getString(EPISODES, "[]"))) preferences.edit().putString(EPISODES, serialized).apply();
    }

    static List<Entry> episodes(Context context, String uid) {
        List<Entry> result = new ArrayList<>();
        try {
            JSONArray data = new JSONArray(preferences(context, uid).getString(EPISODES, "[]"));
            for (int i = 0; i < data.length(); i++) {
                JSONObject row = data.optJSONObject(i);
                if (row == null) continue;
                result.add(new Entry(row.getString("id"), row.optString("title"), row.getInt("number"),
                        row.getString("url"), row.optString("image"), row.getLong("at"),
                        null, null, null, null, null, null, false));
            }
        } catch (org.json.JSONException ignored) { }
        return result;
    }

    static boolean isUnread(Context context, String uid, Entry entry) {
        return !preferences(context, uid).getStringSet(READ, java.util.Collections.emptySet()).contains(entry.key());
    }

    static synchronized void markRead(Context context, String uid, List<Entry> entries) {
        SharedPreferences prefs = preferences(context, uid);
        Set<String> read = new LinkedHashSet<>(prefs.getStringSet(READ, java.util.Collections.emptySet()));
        for (Entry entry : entries) read.add(entry.key());
        prefs.edit().putStringSet(READ, read).apply();
    }

    static final class Entry {
        final String id;
        final String title;
        final int number;
        final String url;
        final String image;
        final long at;
        @Nullable final String actor;
        @Nullable final String avatar;
        @Nullable final String episodeKey;
        @Nullable final String thread;
        @Nullable final String reply;
        @Nullable final String preview;
        final boolean spoiler;

        Entry(String id, String title, int number, String url, String image, long at, @Nullable String actor,
                @Nullable String avatar, @Nullable String episodeKey, @Nullable String thread,
                @Nullable String reply, @Nullable String preview, boolean spoiler) {
            this.id = id;
            this.title = title == null ? "" : title;
            this.number = number;
            this.url = url;
            this.image = image;
            this.at = at;
            this.actor = actor;
            this.avatar = avatar;
            this.episodeKey = episodeKey;
            this.thread = thread;
            this.reply = reply;
            this.preview = preview;
            this.spoiler = spoiler;
        }

        boolean isReply() { return thread != null; }

        String key() { return (isReply() ? "reply:" : "episode:") + id; }

        static Entry fromReply(DocumentSnapshot doc) {
            Long number = doc.getLong("number");
            int episode = number == null ? -1 : number.intValue();
            Timestamp time = doc.getTimestamp("createdAt");
            String title = doc.getString("title");
            String url = safeEpisodeUrl(doc.getString("url"), episode);
            String anime = CanonicalAnimeUtil.getCanonicalAnimeId(title, url);
            String episodeKey = episode == 0 && !anime.isEmpty() ? anime + "#ep_0"
                    : CanonicalAnimeUtil.getCanonicalEpisodeKey(anime, episode);
            String notifiedEpisode = doc.getString("episode");
            if (!episodeKey.equals(notifiedEpisode)) url = "";
            return new Entry(doc.getId(), title, episode, url,
                    "", time == null ? 0 : time.toDate().getTime(), doc.getString("authorName"),
                    doc.getString("authorAvatarUrl"), notifiedEpisode, doc.getString("thread"),
                    doc.getString("reply"), doc.getString("preview"), Boolean.TRUE.equals(doc.getBoolean("spoiler")));
        }
    }
}
