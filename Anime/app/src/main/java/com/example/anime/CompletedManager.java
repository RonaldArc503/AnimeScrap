package com.example.anime;

import android.content.Context;
import android.content.SharedPreferences;
import com.example.anime.completion.CompletionEvidence;
import com.example.anime.completion.CompletionMetadataResolver;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.remote.FirestoreService;
import com.example.anime.data.sync.PlaybackResetState;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.CanonicalAnimeUtil;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Validated completed-series projection. Legacy flags are candidates, never proof of completion. */
public final class CompletedManager {
    private static final String PREFS = "anime_completed";
    private static final String KEY = "completed_list";
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> RETRY_AFTER = new ConcurrentHashMap<>();
    private CompletedManager() { }

    private static SharedPreferences prefs(Context ctx) { return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    private static String id(AnimeItem item) { return CanonicalAnimeUtil.getCanonicalAnimeId(item.getTitulo(), item.getDetailUrl()); }
    private static boolean same(AnimeItem a, AnimeItem b) {
        return CanonicalAnimeUtil.isSameTrackedAnime(a.getTitulo(), a.getDetailUrl(), b.getTitulo(), b.getDetailUrl());
    }

    /** Compatibility entry point: every caller goes through metadata/catalog validation. */
    public static void addCompleted(Context ctx, AnimeItem item) { requestValidation(ctx, item, null); }

    public static void requestValidation(Context ctx, AnimeItem item, AnimeDetail observed) {
        if (ctx == null || item == null || id(item).isEmpty()) return;
        Context context = ctx.getApplicationContext();
        AnimeItem copy = new AnimeItem(item.getTitulo(), "Completado", item.getImagenUrl(),
                WatchedManager.getAnimeBaseUrl(item.getDetailUrl()), 0);
        copy.setFuente(item.getFuente());
        copy.setAnime(true);
        String uid = FirestoreService.getInstance().getCurrentUid();
        String generation = PlaybackResetState.get(context, uid);
        String key = uid + "|" + generation + "|" + id(copy);
        if (!IN_FLIGHT.add(key)) return;
        // Detach the catalog from the Activity's mutable list before leaving its thread.
        AnimeDetail snapshot = observed == null ? null : com.example.anime.utils.GsonInstance.getInstance()
                .fromJson(com.example.anime.utils.GsonInstance.getInstance().toJson(observed), AnimeDetail.class);
        LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(context);
        persistence.executeAsync(() -> {
            if (!current(context, uid, generation)) { IN_FLIGHT.remove(key); return; }
            CompletionEvidence cached = CompletionEvidence.fromJson(prefs(context).getString("proof_" + id(copy), ""));
            if (cached != null && (snapshot == null || snapshot.getCatalogFetchedAt() <= cached.checkedAt)) {
                apply(context, persistence, copy, cached);
                long ttl = "Finalizado".equals(cached.status) ? 86_400_000L : 300_000L;
                if (System.currentTimeMillis() - cached.checkedAt < ttl
                        && (cached.evaluate(url -> WatchedManager.isWatched(context, url, copy.getTitulo()))
                                == CompletionEvidence.Verdict.COMPLETE || !"Finalizado".equals(cached.status))
                        && (snapshot == null || snapshot.getCatalogFetchedAt() <= cached.checkedAt)) {
                    IN_FLIGHT.remove(key);
                    return;
                }
            }
            if (RETRY_AFTER.getOrDefault(key, 0L) > System.currentTimeMillis()) { IN_FLIGHT.remove(key); return; }
            NETWORK.execute(() -> {
                if (!current(context, uid, generation)) { IN_FLIGHT.remove(key); return; }
                CompletionEvidence evidence;
                try { evidence = new CompletionMetadataResolver().resolve(copy, snapshot, System.currentTimeMillis()); }
                catch (RuntimeException error) { evidence = null; android.util.Log.w("CompletedManager", "Completion validation failed", error); }
                final CompletionEvidence result = evidence;
                persistence.executeAsync(() -> {
                    try {
                        if (current(context, uid, generation) && result != null) apply(context, persistence, copy, result);
                        RETRY_AFTER.put(key, System.currentTimeMillis() + 60_000L);
                    } finally { IN_FLIGHT.remove(key); }
                });
            });
        });
    }

    private static boolean current(Context context, String uid, String generation) {
        return Objects.equals(uid, FirestoreService.getInstance().getCurrentUid())
                && Objects.equals(generation, PlaybackResetState.get(context, uid));
    }

    private static void apply(Context context, LocalPersistenceManager persistence, AnimeItem item, CompletionEvidence evidence) {
        CompletionEvidence.Verdict verdict = evidence.evaluate(url -> WatchedManager.isWatched(context, url, item.getTitulo()));
        if (verdict == CompletionEvidence.Verdict.UNKNOWN) return; // Keep previously validated data on partial/network failures.
        // Playback callbacks may supply no artwork; retain the series metadata already in Room.
        for (WatchHistoryEntity row : persistence.getWatchHistory()) {
            if (!CanonicalAnimeUtil.isSameTrackedAnime(row.getTitulo(), row.getDetailUrl(), item.getTitulo(), item.getDetailUrl())) continue;
            // Missing/restoring watched markers cannot undo a persisted completion of the same catalog.
            if (verdict == CompletionEvidence.Verdict.NOT_COMPLETE && shouldKeepValidatedCompletion(row, evidence)) return;
            if (item.getImagenUrl() == null || item.getImagenUrl().isEmpty()) item.setImagenUrl(row.getImagenUrl());
            if (item.getFuente() == null || item.getFuente().isEmpty()) item.setFuente(row.getFuente());
            break;
        }
        List<AnimeItem> candidates = getCandidates(context);
        boolean wasCandidate = false;
        for (AnimeItem candidate : candidates) if (same(candidate, item)) { wasCandidate = true; break; }
        boolean completed = verdict == CompletionEvidence.Verdict.COMPLETE;
        persistence.updateAnimeCompletion(item, evidence.toJson(), completed, wasCandidate);
        synchronized (CompletedManager.class) {
            prefs(context).edit().putString("proof_" + id(item), evidence.toJson()).apply();
            candidates = getCandidates(context);
            candidates.removeIf(candidate -> same(candidate, item));
            if (completed) candidates.add(item);
            save(context, candidates);
        }
    }

    /** Recheck stored flags off the UI thread; used on Profile entry, never from onBindViewHolder. */
    public static void refreshCandidates(Context ctx) {
        Context context = ctx.getApplicationContext();
        LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(context);
        persistence.executeAsync(() -> {
            List<AnimeItem> candidates = getCandidates(context);
            for (WatchHistoryEntity row : persistence.getWatchHistory()) {
                if (!isValidationCandidate(row)) continue;
                AnimeItem item = new AnimeItem(row.getTitulo(), "Completado", row.getImagenUrl(), row.getDetailUrl(), 0);
                item.setFuente(row.getFuente());
                if (row.getCompletionEvidenceJson() != null) prefs(context).edit()
                        .putString("proof_" + id(item), row.getCompletionEvidenceJson()).apply();
                boolean found = false;
                for (AnimeItem candidate : candidates) if (same(candidate, item)) { found = true; break; }
                if (!found) candidates.add(item);
            }
            for (AnimeItem item : candidates) requestValidation(context, item, null);
        });
    }

    public static void removeCompleted(Context ctx, String detailUrl) { removeCompleted(ctx, detailUrl, null); }

    /** A revocation is persisted and synced even when its local card was already removed. */
    public static void removeCompleted(Context ctx, String detailUrl, String title) {
        if (ctx == null || detailUrl == null) return;
        Context context = ctx.getApplicationContext();
        AnimeItem target = new AnimeItem(title, "", null, WatchedManager.getAnimeBaseUrl(detailUrl), 0);
        boolean existed = false;
        synchronized (CompletedManager.class) {
            List<AnimeItem> candidates = getCandidates(context);
            for (AnimeItem candidate : candidates) if (same(candidate, target)) { target = candidate; existed = true; break; }
            AnimeItem selected = target;
            candidates.removeIf(candidate -> same(candidate, selected));
            prefs(context).edit().remove("proof_" + id(selected)).apply();
            save(context, candidates);
        }
        LocalPersistenceManager.getInstance(context).updateAnimeCompletion(target, null, false, existed);
    }

    public static boolean isCompleted(Context ctx, String url) {
        AnimeItem target = new AnimeItem(null, "", null, WatchedManager.getAnimeBaseUrl(url), 0);
        for (AnimeItem item : getCompleted(ctx)) if (same(item, target)) return true;
        return false;
    }

    public static List<AnimeItem> getCompleted(Context ctx) {
        List<AnimeItem> result = new ArrayList<>();
        for (AnimeItem item : getCandidates(ctx)) {
            CompletionEvidence proof = CompletionEvidence.fromJson(prefs(ctx).getString("proof_" + id(item), ""));
            if (proof != null && proof.evaluate(url -> true)
                    == CompletionEvidence.Verdict.COMPLETE) result.add(item);
        }
        return result;
    }

    public static boolean hasValidatedCompletion(Context context, WatchHistoryEntity row) {
        if (row == null || !row.isCompleted()) return false;
        CompletionEvidence proof = CompletionEvidence.fromJson(row.getCompletionEvidenceJson());
        // The stored decision already validated watched episodes; explicit unwatch persists a revocation.
        return proof != null && proof.evaluate(url -> true)
                == CompletionEvidence.Verdict.COMPLETE;
    }

    static boolean shouldKeepValidatedCompletion(WatchHistoryEntity row, CompletionEvidence observed) {
        if (!hasValidatedCompletion(null, row) || !"Finalizado".equals(observed.status)) return false;
        CompletionEvidence previous = CompletionEvidence.fromJson(row.getCompletionEvidenceJson());
        return observed.expectedEpisodes <= previous.expectedEpisodes;
    }

    static boolean isValidationCandidate(WatchHistoryEntity row) {
        return row != null && (row.isCompleted()
                || CompletionEvidence.fromJson(row.getCompletionEvidenceJson()) != null);
    }

    private static List<AnimeItem> getCandidates(Context ctx) {
        List<AnimeItem> result = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(getCompletedJson(ctx));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                AnimeItem item = new AnimeItem(obj.optString("titulo"), "Completado", obj.optString("imagenUrl"), obj.optString("detailUrl"), 0);
                item.setFuente(obj.optString("fuente"));
                item.setAnime(true);
                result.add(item);
            }
        } catch (Exception invalid) { android.util.Log.w("CompletedManager", "Invalid completed cache", invalid); }
        return result;
    }

    public static String getCompletedJson(Context ctx) {
        String raw = prefs(ctx).getString(KEY, "[]");
        try { return new JSONObject(raw).getJSONArray("data").toString(); }
        catch (Exception arrayFormat) { return raw; }
    }

    public static synchronized void replaceCompletedFromJson(Context ctx, String json) {
        try { prefs(ctx).edit().putString(KEY, new JSONArray(json).toString()).apply(); }
        catch (Exception invalid) { prefs(ctx).edit().putString(KEY, "[]").apply(); }
    }

    public static void restoreFromRoom(Context ctx) {
        Context context = ctx.getApplicationContext();
        String uid = FirestoreService.getInstance().getCurrentUid();
        String generation = PlaybackResetState.get(context, uid);
        LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(context);
        persistence.executeAsync(() -> {
            if (!current(context, uid, generation)) return;
            restoreProjection(context, persistence.getWatchHistory());
        });
    }

    /** Reads and projection writes run on the same serial queue as local revocations. */
    private static synchronized void restoreProjection(Context ctx, List<WatchHistoryEntity> history) {
        List<AnimeItem> completed = new ArrayList<>();
        for (WatchHistoryEntity row : history) {
            AnimeItem item = new AnimeItem(row.getTitulo(), "Completado", row.getImagenUrl(), row.getDetailUrl(), 0);
            item.setFuente(row.getFuente());
            if (row.getCompletionEvidenceJson() != null) prefs(ctx).edit().putString("proof_" + id(item), row.getCompletionEvidenceJson()).apply();
            else prefs(ctx).edit().remove("proof_" + id(item)).apply();
            if (row.isCompleted()) completed.add(item);
        }
        save(ctx, completed);
    }

    public static void onEpisodeWatched(Context ctx, String episodeUrl, String title) {
        if (title == null || title.trim().isEmpty()) return;
        requestValidation(ctx, new AnimeItem(title, "", "", WatchedManager.getAnimeBaseUrl(episodeUrl), 0), null);
    }

    private static void save(Context ctx, List<AnimeItem> items) {
        JSONArray arr = new JSONArray();
        for (AnimeItem item : items) {
            JSONObject obj = new JSONObject();
            try {
                obj.put("titulo", item.getTitulo()); obj.put("imagenUrl", item.getImagenUrl());
                obj.put("detailUrl", item.getDetailUrl()); obj.put("fuente", item.getFuente());
                obj.put("episodio", "Completado"); arr.put(obj);
            } catch (Exception invalid) { /* Skip invalid legacy entry. */ }
        }
        prefs(ctx).edit().putString(KEY, arr.toString()).apply();
    }
}
