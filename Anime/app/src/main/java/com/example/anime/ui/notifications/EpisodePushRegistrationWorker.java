package com.example.anime.ui.notifications;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationManagerCompat;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import com.example.anime.ContinueWatchingTracker;
import com.example.anime.WatchedManager;
import com.example.anime.tracking.WatchTrackingRepository;
import com.example.anime.tracking.WatchTrackingState;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.messaging.FirebaseMessaging;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;

public final class EpisodePushRegistrationWorker extends Worker {
    public EpisodePushRegistrationWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    @NonNull @Override public Result doWork() {
        Context app = getApplicationContext();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return Result.success();
        SharedPreferences settings = app.getSharedPreferences("anime_settings", Context.MODE_PRIVATE);
        SharedPreferences state = app.getSharedPreferences("episode_push", Context.MODE_PRIVATE);
        boolean enabled = settings.getBoolean(SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES, false)
                && NotificationManagerCompat.from(app).areNotificationsEnabled();
        android.app.NotificationManager manager = app.getSystemService(android.app.NotificationManager.class);
        android.app.NotificationChannel channel = manager == null ? null : manager.getNotificationChannel(SyncNotificationHelper.CHANNEL_ID_NEW_EPISODES);
        if (channel != null && channel.getImportance() == android.app.NotificationManager.IMPORTANCE_NONE) enabled = false;
        if (!enabled && !state.contains("registered_uid")) return Result.success();
        Runnable registerAfterPlayback = () -> EpisodePushRegistration.schedule(app);
        if (enabled && ContinueWatchingTracker.deferDuringPlayback("push.registration", registerAfterPlayback)) {
            return Result.retry();
        }
        HttpURLConnection connection = null;
        try {
            String token = Tasks.await(FirebaseMessaging.getInstance().getToken(), 25, TimeUnit.SECONDS);
            JSONArray followed = new JSONArray();
            WatchTrackingRepository repository = WatchTrackingRepository.get(app);
            if (enabled) {
                java.util.List<ContinueWatchingTracker.FollowedAnime> candidates =
                        ContinueWatchingTracker.getFollowedAnimes(app, this::isStopped);
                if (candidates == null) {
                    if (isStopped()) return Result.success();
                    ContinueWatchingTracker.deferDuringPlayback("push.registration", registerAfterPlayback);
                    return Result.retry();
                }
                for (ContinueWatchingTracker.FollowedAnime anime : candidates) {
                    if (isStopped()) return Result.success();
                    if (ContinueWatchingTracker.deferDuringPlayback("push.registration", registerAfterPlayback)) {
                        return Result.retry();
                    }
                    WatchTrackingState tracking = repository.state(anime.animeId);
                    JSONArray sources = new JSONArray();
                    for (String source : new java.util.TreeSet<>(tracking.sources.values())) sources.put(source);
                    if (sources.length() == 0) sources.put(WatchedManager.getAnimeBaseUrl(anime.detailUrl));
                    followed.put(new JSONObject().put("id", anime.animeId).put("sources", sources)
                            .put("baseline", Math.max(anime.maxWatchedEpisode, Math.max(tracking.maxAvailable(),
                                    WatchedManager.getLastKnownEpisodeCount(app, anime.detailUrl)))));
                    if (followed.length() >= 150) break;
                }
            }
            JSONObject body = new JSONObject().put("token", token).put("enabled", enabled).put("followed", followed);
            String fingerprint = user.getUid() + ":" + hex(MessageDigest.getInstance("SHA-256")
                    .digest(body.toString().getBytes(StandardCharsets.UTF_8)));
            long now = System.currentTimeMillis();
            if (fingerprint.equals(state.getString("fingerprint", ""))
                    && now - state.getLong("registered_at", 0) < TimeUnit.HOURS.toMillis(12)) return Result.success();
            String auth = Tasks.await(user.getIdToken(false), 15, TimeUnit.SECONDS).getToken();
            FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
            if (current == null || !current.getUid().equals(user.getUid()) || isStopped()) return Result.success();
            connection = (HttpURLConnection) new URL(EpisodePushRegistration.ENDPOINT).openConnection();
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(20000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("Authorization", "Bearer " + auth);
            connection.setDoOutput(true);
            try (java.io.OutputStream output = connection.getOutputStream()) {
                output.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = connection.getResponseCode();
            if (code != 200) {
                Log.w("EpisodePush", "Registration HTTP " + code);
                return code == 400 ? Result.failure() : Result.retry();
            }
            state.edit().putString("registered_uid", user.getUid()).putString("fingerprint", fingerprint)
                    .putLong("registered_at", now).apply();
            Log.i("EpisodePush", "Push registration updated; followed=" + followed.length());
            return Result.success();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Result.retry();
        } catch (Exception error) {
            Log.w("EpisodePush", "Push registration pending: " + error.getClass().getSimpleName());
            return Result.retry();
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte value : bytes) out.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
        return out.toString();
    }
}
