package com.example.anime.calendar;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.anime.database.entities.CachedSchedule;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.network.ScheduleScraper;
import com.example.anime.network.ScheduleWebRenderer;
import com.example.anime.repository.CacheRepository;
import com.example.anime.utils.BroadcastScheduleResolver;
import com.example.anime.utils.GsonInstance;
import com.google.gson.reflect.TypeToken;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One cache and one in-flight request for all calendar consumers, independent of views. */
public final class ScheduleRepository {
    public static final String CACHE_KEY = "schedule_week_jkanime";
    private static volatile ScheduleRepository instance;
    private final CacheRepository cache;
    private final SharedPreferences preferences;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private volatile Map<String, List<AnimeSchedule>> schedule;
    private long cachedAt;
    private boolean loading;
    private boolean diskRead;
    private boolean awaitingRenderer;
    private volatile WeakReference<Activity> rendererHost = new WeakReference<>(null);

    public static final class State {
        public final Map<String, List<AnimeSchedule>> schedule;
        public final boolean loading;
        public final boolean failed;
        State(Map<String, List<AnimeSchedule>> schedule, boolean loading, boolean failed) {
            this.schedule = schedule; this.loading = loading; this.failed = failed;
        }
    }

    private ScheduleRepository(Context context) {
        cache = CacheRepository.getInstance(context.getApplicationContext());
        preferences = context.getApplicationContext().getSharedPreferences("calendar_refresh", Context.MODE_PRIVATE);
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
        if (activity != null) rendererHost = new WeakReference<>(activity);
        if (loading) return;
        loading = true;
        io.execute(this::load);
    }

    /** Called only when existing remote metadata proves that a known airing day changed. */
    public void onImportantChange() {
        preferences.edit().putLong("changed_at", System.currentTimeMillis()).apply();
        refreshIfNeeded(null);
    }

    private void load() {
        // If headless lookup failed, opening Calendar can still use its renderer immediately
        // without issuing the same HTTP request again during the retry backoff.
        if (awaitingRenderer && rendererHost.get() != null) {
            publish(true, false);
            renderFallback();
            return;
        }
        if (!diskRead) {
            diskRead = true;
            try {
                CachedSchedule stored = cache.peekSchedule(CACHE_KEY);
                if (stored != null) {
                    Map<String, List<AnimeSchedule>> parsed = GsonInstance.getInstance().fromJson(
                            stored.jsonScheduleData, new TypeToken<Map<String, List<AnimeSchedule>>>() { }.getType());
                    if (hasItems(parsed)) { schedule = parsed; cachedAt = stored.cachedAt; }
                }
            } catch (Exception e) { Log.w("ScheduleRepository", "Cannot read calendar cache", e); }
        }
        long now = System.currentTimeMillis();
        if (!ScheduleRefreshPolicy.shouldRefresh(now, cachedAt, preferences.getLong("attempt_at", 0),
                preferences.getLong("changed_at", 0), hasItems(schedule))) {
            finish(false);
            return;
        }
        publish(true, false);
        preferences.edit().putLong("attempt_at", now).apply();
        try {
            Map<String, List<AnimeSchedule>> fresh = ScheduleScraper.fetchSchedule();
            if (hasItems(fresh)) { accept(fresh); return; }
        } catch (Exception e) { Log.w("ScheduleRepository", "Calendar fetch failed; trying renderer", e); }
        renderFallback();
    }

    private void renderFallback() {
        main.post(() -> {
            Activity activity = rendererHost.get();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                awaitingRenderer = true;
                finish(true);
                return;
            }
            awaitingRenderer = false;
            try {
                ScheduleWebRenderer.render(activity, "https://jkanime.net/horario", 18000,
                        new ScheduleWebRenderer.DataCallback() {
                            private boolean completed;
                            @Override public void onResult(Map<String, List<AnimeSchedule>> result, String html) {
                                if (completed) return;
                                completed = true;
                                if (hasItems(result)) io.execute(() -> accept(result)); else finish(true);
                            }
                            @Override public void onError(Exception error) {
                                if (completed) return;
                                completed = true;
                                finish(true);
                            }
                        });
            } catch (Exception e) { finish(true); }
        });
    }

    private void accept(Map<String, List<AnimeSchedule>> fresh) {
        schedule = fresh;
        cachedAt = System.currentTimeMillis();
        cache.cacheSchedule(CACHE_KEY, GsonInstance.getInstance().toJson(fresh), "jkanime");
        BroadcastScheduleResolver.populateFromScheduleMap(fresh);
        finish(false);
    }

    private synchronized void finish(boolean failed) {
        loading = false;
        publish(false, failed);
    }

    private void publish(boolean loading, boolean failed) {
        State snapshot = new State(schedule, loading, failed);
        main.post(() -> state.setValue(snapshot));
    }

    private static boolean hasItems(Map<String, List<AnimeSchedule>> map) {
        if (map == null) return false;
        for (List<AnimeSchedule> items : map.values()) if (items != null && !items.isEmpty()) return true;
        return false;
    }
}
