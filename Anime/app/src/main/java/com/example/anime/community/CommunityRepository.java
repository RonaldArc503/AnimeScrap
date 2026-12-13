package com.example.anime.community;

import android.content.Context;

import com.example.anime.auth.SupabaseRegistrationGateway;
import com.example.anime.ui.notifications.HomeInboxStore;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.EpisodeImageUrls;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.TaskCompletionSource;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.Source;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class CommunityRepository {
    private static final int PAGE_SIZE = 20;
    private static final String DETAIL_URL = "https://(?:animeav1\\.com/media/|jkanime\\.net/|"
            + "animev1\\.com/(?:anime/)?|latinoyt\\.com/anime/)[a-zA-Z0-9_-]+/?";
    private static final String POSTER_URL = "https://(?:animeav1\\.com|cdn\\.animeav1\\.com|jkanime\\.net|"
            + "cdn\\.jkanime\\.net|cdn\\.jkdesa\\.com|animev1\\.com|cdn\\.pandrama\\.online|latinoyt\\.com|"
            + "s4\\.anilist\\.co|cdn\\.myanimelist\\.net|media\\.kitsu\\.app)/[^?#]+";

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final CollectionReference recommendations = db.collection("communityRecommendations");
    private final SupabaseRegistrationGateway gateway;

    CommunityRepository(Context context) {
        gateway = new SupabaseRegistrationGateway(context);
    }

    Task<Page<String>> comments(FirebaseUser user, String after) {
        return user.getIdToken(false).onSuccessTask(token -> {
            if (token.getToken() == null) return Tasks.forException(new IOException("Missing session"));
            TaskCompletionSource<Page<String>> request = new TaskCompletionSource<>();
            gateway.loadCommunityComments(token.getToken(), after, new SupabaseRegistrationGateway.JsonResult() {
                @Override public void onReady(JSONObject data) {
                    JSONArray entries = data.optJSONArray("entries");
                    if (entries == null) {
                        onError("Invalid community page");
                        return;
                    }
                    List<Post> posts = new ArrayList<>();
                    for (int i = 0; i < entries.length(); i++) {
                        JSONObject entry = entries.optJSONObject(i);
                        if (entry == null) continue;
                        int number = entry.optInt("number", -1);
                        String episode = entry.optString("episode");
                        String thread = entry.optString("thread");
                        if (number < 0 || !episode.matches("canon_[a-z0-9_]{1,100}#ep_" + number)
                                || !thread.matches("[a-zA-Z0-9_-]{1,128}")) continue;
                        posts.add(new Post(thread, null, entry.optString("author", "Usuario"),
                                entry.optString("text"), entry.optLong("createdAt"), entry.optString("title"),
                                HomeInboxStore.safeEpisodeUrl(entry.optString("url"), number), "", episode,
                                number, entry.optBoolean("spoiler"), entry.optLong("likes")));
                    }
                    request.setResult(new Page<>(posts, data.isNull("next") ? null : data.optString("next", null)));
                }
                @Override public void onError(String message) {
                    request.setException(new IOException(message));
                }
            });
            return request.getTask();
        });
    }

    Task<Page<DocumentSnapshot>> recommendations(DocumentSnapshot after) {
        Query query = recommendations.orderBy("createdAt", Query.Direction.DESCENDING);
        if (after != null) query = query.startAfter(after);
        return query.limit(PAGE_SIZE + 1).get(Source.SERVER).continueWith(task -> {
            List<DocumentSnapshot> docs = task.getResult().getDocuments();
            List<Post> posts = new ArrayList<>();
            int size = Math.min(docs.size(), PAGE_SIZE);
            for (int i = 0; i < size; i++) {
                DocumentSnapshot doc = docs.get(i);
                Date created = doc.getDate("createdAt");
                String url = detailUrl(doc.getString("url"));
                if (created == null || url.isEmpty()) continue;
                posts.add(new Post(doc.getId(), doc.getString("authorId"), doc.getString("authorName"),
                        doc.getString("text"), created.getTime(), doc.getString("title"), url,
                        posterUrl(doc.getString("poster")), null, 0, false, 0));
            }
            return new Page<>(posts, docs.size() > PAGE_SIZE ? docs.get(size - 1) : null);
        });
    }

    Task<Boolean> publish(FirebaseUser user, String title, String url, String poster, String text) {
        String animeId = CanonicalAnimeUtil.getCanonicalAnimeId(title, url);
        String safeUrl = detailUrl(url);
        if (safeUrl.isEmpty() || !animeId.matches("canon_[a-z0-9_]{1,200}")) {
            return Tasks.forException(new IllegalArgumentException("Unsupported anime"));
        }
        DocumentReference target = recommendations.document(user.getUid() + "~" + animeId);
        return db.runTransaction(transaction -> {
            if (transaction.get(target).exists()) return false;
            DocumentSnapshot profile = transaction.get(db.collection("users").document(user.getUid()));
            String username = profile.getString("username");
            Map<String, Object> post = new HashMap<>();
            post.put("animeId", animeId);
            post.put("authorId", user.getUid());
            post.put("authorName", username == null || username.isEmpty() ? "Usuario" : username);
            post.put("title", title.substring(0, Math.min(title.length(), 200)));
            post.put("url", safeUrl);
            post.put("poster", posterUrl(EpisodeImageUrls.normalize(poster, safeUrl)));
            post.put("text", text);
            post.put("createdAt", FieldValue.serverTimestamp());
            transaction.set(target, post);
            return true;
        });
    }

    Task<Void> remove(String id) {
        return recommendations.document(id).delete();
    }

    static String detailUrl(String raw) {
        if (raw == null) return "";
        String url = raw.trim().split("[?#]", 2)[0].replaceFirst("^https?://(?:www\\.)?", "https://");
        return url.length() <= 512 && url.matches(DETAIL_URL) ? url : "";
    }

    private static String posterUrl(String raw) {
        if (raw == null) return "";
        String url = raw.trim().split("[?#]", 2)[0];
        return url.length() <= 512 && url.matches(POSTER_URL) ? url : "";
    }

    static final class Page<C> {
        final List<Post> posts;
        final C next;

        Page(List<Post> posts, C next) {
            this.posts = posts;
            this.next = next;
        }
    }

    static final class Post {
        final String id, owner, author, text, title, url, poster, episode;
        final long time, likes;
        final int number;
        final boolean spoiler;

        Post(String id, String owner, String author, String text, long time, String title,
             String url, String poster, String episode, int number, boolean spoiler, long likes) {
            this.id = id;
            this.owner = owner;
            this.author = author == null || author.trim().isEmpty() ? "Usuario" : author;
            this.text = text == null ? "" : text;
            this.time = time;
            this.title = title == null ? "" : title;
            this.url = url;
            this.poster = poster;
            this.episode = episode;
            this.number = number;
            this.spoiler = spoiler;
            this.likes = likes;
        }
    }
}
