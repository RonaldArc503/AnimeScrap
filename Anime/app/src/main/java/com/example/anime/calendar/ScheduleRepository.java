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
    private final FirebaseScheduleService remote = new FirebaseScheduleService();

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
            long changedAt = preferences.getLong("changed_at", 0);
            boolean needsSource = ScheduleRefreshPolicy.shouldRefresh(now, cachedAt, lastAttempt,
                    changedAt, schedule != null, current);
            boolean retryBlocked = lastAttempt > preferences.getLong("success_at", cachedAt)
                    && now >= lastAttempt && now - lastAttempt < ScheduleRefreshPolicy.FAILURE_BACKOFF_MS;
            if (retryBlocked || (!needsSource && !ScheduleRefreshPolicy.shouldCheckRemote(now,
                    preferences.getLong("remote_check_at", 0)))) return;
            publish(true);
            preferences.edit().putLong("attempt_at", now).putString("attempt_route", route).apply();
            if (route.isEmpty()) throw new java.io.IOException("Calendar is offline");
            boolean owned = false;
            boolean sharedAvailable = false;
            try {
                FirebaseScheduleService.Snapshot shared = remote.read(zone, now);
                sharedAvailable = true;
                preferences.edit().putLong("remote_check_at", now).apply();
                if (FirebaseScheduleService.fresh(shared, now, zone, changedAt)) {
                    if (!current || shared.week.checkedAt >= cachedAt) accept(shared.week, zone);
                    markSuccess();
                    return;
                }
                needsSource |= ScheduleRefreshPolicy.shouldRefresh(now, cachedAt, 0,
                        Math.max(changedAt, shared.changedAt), schedule != null, current);
                shared = remote.claim(zone, changedAt);
                if (FirebaseScheduleService.fresh(shared, System.currentTimeMillis(), zone, changedAt)) {
                    if (!current || shared.week.checkedAt >= cachedAt) accept(shared.week, zone);
                    markSuccess();
                    return;
                }
                needsSource |= ScheduleRefreshPolicy.shouldRefresh(now, cachedAt, 0,
                        Math.max(changedAt, shared.changedAt), schedule != null, current);
                if (shared.busy) {
                    // Another device is refreshing; keep our snapshot and retry within the backoff budget.
                    if (shared.week != null && (week == null || shared.week.checkedAt > cachedAt)) accept(shared.week, zone);
                    failed = true;
                    preferences.edit().putLong("remote_check_at", 0).apply();
                    return;
                }
                owned = shared.owned;
            } catch (Exception unavailable) {
                Log.w("ScheduleRepository", "Shared calendar unavailable; using local/source fallback", unavailable);
                // A valid local week needs no source request just because Firebase is unavailable.
                if (!needsSource) throw unavailable;
            }
            try {
                // Seed Firebase from a valid existing Room week without downloading it again.
                AnimeScheduleWeek fresh = !needsSource && week != null ? week : AniListScheduleClient.fetchWeek(now, zone);
                if (needsSource) fresh.checkedAt = System.currentTimeMillis();
                accept(fresh, zone);
                if (sharedAvailable && owned) {
                    try { remote.save(fresh, true); }
                    catch (Exception writeFailure) {
                        preferences.edit().putLong("remote_check_at", now - ScheduleRefreshPolicy.REMOTE_CHECK_INTERVAL_MS
                                + ScheduleRefreshPolicy.FAILURE_BACKOFF_MS).apply();
                        Log.w("ScheduleRepository", "Calendar kept locally; shared save will retry", writeFailure);
                    }
                }
            } catch (Exception sourceFailure) {
                if (owned) remote.failed(zone);
                throw sourceFailure;
            }
            markSuccess();
            failed = false;
        } catch (Exception error) {
            failed = true;
            Log.w("ScheduleRepository", "AniList calendar failed; keeping last saved week", error);
        } finally { finish(); }
    }

    private void accept(AnimeScheduleWeek fresh, ZoneId zone) {
        ScheduleSnapshot.validate(fresh);
        boolean changed = week == null || !ScheduleSnapshot.fingerprint(week).equals(ScheduleSnapshot.fingerprint(fresh));
        boolean verificationChanged = cachedAt != fresh.checkedAt;
        week = fresh;
        cachedAt = fresh.checkedAt;
        if (changed || schedule == null || !zone.getId().equals(groupedZone)) {
            schedule = ScheduleWeek.group(fresh, zone);
            groupedZone = zone.getId();
            BroadcastScheduleResolver.populateFromScheduleMap(schedule);
        }
        if (changed || verificationChanged) {
            cache.cacheSchedule(CACHE_KEY, GsonInstance.getInstance().toJson(fresh), "anilist");
        }
    }

    private void markSuccess() {
        failed = false;
        preferences.edit().putLong("success_at", System.currentTimeMillis()).apply();
    }

    private void readDisk(ZoneId zone) {
        try {
            CachedSchedule stored = cache.peekSchedule(CACHE_KEY);
            if (stored != null) {
                AnimeScheduleWeek parsed = GsonInstance.getInstance().fromJson(stored.jsonScheduleData, AnimeScheduleWeek.class);
                ScheduleSnapshot.validate(parsed);
                week = parsed;
                schedule = ScheduleWeek.group(parsed, zone);
                groupedZone = zone.getId();
                cachedAt = parsed.checkedAt > 0 ? parsed.checkedAt : stored.cachedAt;
                week.checkedAt = cachedAt;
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
