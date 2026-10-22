package com.example.anime.calendar;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.anime.database.entities.CachedSchedule;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.models.AnimeScheduleWeek;
import com.example.anime.network.AniListScheduleClient;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.BroadcastScheduleResolver;
import com.example.anime.utils.GsonInstance;
import com.google.gson.reflect.TypeToken;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One complete weekly snapshot and one in-flight request for every calendar consumer. */
public final class ScheduleRepository {
    public static final String CACHE_KEY = "schedule_week_anilist_v1";
    public static final String LEGACY_CACHE_KEY = "schedule_week_jkanime";
    private static volatile ScheduleRepository instance;
    private final CacheRepository cache;
    private final SharedPreferences preferences;
    private final Context appContext;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private volatile Map<String, List<AnimeSchedule>> schedule;
    private AnimeScheduleWeek week;
    private String groupedZone;
    private long cachedAt;
    private boolean loading, diskRead, failed;

    public static final class State {
        public final Map<String, List<AnimeSchedule>> schedule;
        public final boolean loading, failed, previousWeek, saved;
        State(Map<String, List<AnimeSchedule>> schedule, boolean loading, boolean failed,
              boolean previousWeek, boolean saved) {
            this.schedule = schedule; this.loading = loading; this.failed = failed;
            this.previousWeek = previousWeek; this.saved = saved;
        }
    }

    private ScheduleRepository(Context context) {
        appContext = context.getApplicationContext();
        cache = CacheRepository.getInstance(context.getApplicationContext());
        preferences = context.getApplicationContext().getSharedPreferences("calendar_anilist_refresh", Context.MODE_PRIVATE);
    }

    public static ScheduleRepository getInstance(Context context) {
        if (instance == null) {
            synchronized (ScheduleRepository.class) {
                if (instance == null) instance = new ScheduleRepository(context);
            }
        }
        return instance;
    }

    public static Map<String, List<AnimeSchedule>> peekMemory() {
        return instance == null ? null : instance.schedule;
    }

    public LiveData<State> state() { return state; }

    public synchronized void refreshIfNeeded(Activity activity) {
        if (loading) return;
        loading = true;
        io.execute(this::load);
    }

    public void onImportantChange() {
        preferences.edit().putLong("changed_at", System.currentTimeMillis()).apply();
        refreshIfNeeded(null);
    }

    private void load() {
        try {
            ZoneId zone = ZoneId.systemDefault();
            if (!diskRead) { diskRead = true; readDisk(zone); }
            if (week != null && !zone.getId().equals(groupedZone)) {
                schedule = ScheduleWeek.group(week, zone);
                groupedZone = zone.getId();
            }
            long now = System.currentTimeMillis();
            String route = connectedRoute();
            long lastAttempt = preferences.getLong("attempt_at", 0);
            if (ScheduleRefreshPolicy.connectionChangedAfterFailure(lastAttempt, cachedAt,
                    preferences.getString("attempt_route", ""), route)) {
                lastAttempt = 0;
                preferences.edit().remove("attempt_at").apply();
            }
            boolean current = ScheduleWeek.isCurrent(week, now, zone);
            if (!ScheduleRefreshPolicy.shouldRefresh(now, cachedAt, lastAttempt,
                    preferences.getLong("changed_at", 0), schedule != null, current)) return;
            publish(true);
            preferences.edit().putLong("attempt_at", now).putString("attempt_route", route).apply();
            AnimeScheduleWeek fresh = AniListScheduleClient.fetchWeek(now, zone);
            // Only a complete response replaces the saved week, including a valid empty week.
            week = fresh;
            schedule = ScheduleWeek.group(fresh, zone);
            groupedZone = zone.getId();
            cachedAt = System.currentTimeMillis();
            cache.cacheSchedule(CACHE_KEY, GsonInstance.getInstance().toJson(fresh), "anilist");
            BroadcastScheduleResolver.populateFromScheduleMap(schedule);
            failed = false;
            Log.d("ScheduleRepository", "AniList week loaded: " + fresh.entries.size() + " episodes, zone=" + groupedZone);
        } catch (Exception error) {
            failed = true;
            Log.w("ScheduleRepository", "AniList calendar failed; keeping last saved week", error);
        } finally { finish(); }
    }

    private void readDisk(ZoneId zone) {
        try {
            CachedSchedule stored = cache.peekSchedule(CACHE_KEY);
            if (stored != null) {
                AnimeScheduleWeek parsed = GsonInstance.getInstance().fromJson(stored.jsonScheduleData, AnimeScheduleWeek.class);
                if (parsed == null || parsed.weekStart <= 0 || parsed.zoneId == null || parsed.entries == null
                        || parsed.entries.stream().anyMatch(item -> item == null || item.airingAt <= 0 || item.anilistId <= 0)) {
                    throw new IllegalArgumentException("Invalid saved calendar");
                }
                week = parsed;
                schedule = ScheduleWeek.group(parsed, zone);
                groupedZone = zone.getId();
                cachedAt = stored.cachedAt;
            }
        } catch (Exception error) { Log.w("ScheduleRepository", "Cannot read AniList calendar cache", error); }
        if (schedule != null) return;
        try {
            CachedSchedule legacy = cache.peekSchedule(LEGACY_CACHE_KEY);
            if (legacy != null) {
                schedule = GsonInstance.getInstance().fromJson(legacy.jsonScheduleData,
                        new TypeToken<Map<String, List<AnimeSchedule>>>() { }.getType());
                if (schedule != null && schedule.values().stream().noneMatch(items -> items != null && !items.isEmpty())) schedule = null;
                // Retain the old offline snapshot while fetching the first AniList week.
            }
        } catch (Exception error) { Log.w("ScheduleRepository", "Cannot read legacy calendar cache", error); }
    }

    /** A repaired connection may retry immediately; repeated failures on the same route stay throttled. */
    private String connectedRoute() {
        try {
            ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "";
            Network network = cm.getActiveNetwork();
            NetworkCapabilities caps = network == null ? null : cm.getNetworkCapabilities(network);
            if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return "";
            return network.toString() + "|" + String.valueOf(cm.getDefaultProxy());
        } catch (RuntimeException unavailable) { return ""; }
    }

    private synchronized void finish() {
        loading = false;
        publish(false);
    }

    private void publish(boolean loading) {
        long now = System.currentTimeMillis();
        boolean previous = week != null && !ScheduleWeek.isCurrent(week, now, ZoneId.systemDefault());
        State snapshot = new State(schedule, loading, failed, previous,
                failed || week == null || previous || now - cachedAt >= ScheduleRefreshPolicy.REFRESH_INTERVAL_MS);
        main.post(() -> state.setValue(snapshot));
    }
}
