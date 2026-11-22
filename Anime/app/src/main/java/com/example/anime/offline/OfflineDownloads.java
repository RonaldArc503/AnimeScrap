package com.example.anime.offline;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.Nullable;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.C;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.ResolvingDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheKeyFactory;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.NoOpCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.offline.DefaultDownloadIndex;
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadCursor;
import androidx.media3.exoplayer.offline.Downloader;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.offline.DownloadService;
import androidx.media3.exoplayer.scheduler.Requirements;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import com.example.anime.AnimeApp;
import com.example.anime.R;
import com.example.anime.WatchedManager;
import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.network.TrustAllOkHttpClient;
import com.example.anime.player.EpisodeMediaSourceHelper;
import com.example.anime.utils.NetworkUtils;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class OfflineDownloads {
    public static final String EXTRA_DOWNLOAD_ID = "offline_download_id";
    private static OfflineDownloads instance;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SimpleCache cache;
    private final OfflineRequestStore requests;
    private final DownloadManager manager;
    private final SharedPreferences storage;
    private final Map<String, Download> downloads = new LinkedHashMap<>();
    private final Set<String> verified = new HashSet<>();
    private final Map<String, Runnable> afterRemoval = new HashMap<>();
    private final Set<String> submitting = new HashSet<>();
    private final Map<String, OfflineEpisode> pendingJobs = new HashMap<>();
    private final Set<String> expiring = new HashSet<>();
    private final List<Runnable> cleanupWaiters = new ArrayList<>();
    private final Runnable expirationTimer = () -> cleanupExpired(null);
    private final List<Runnable> observers = new ArrayList<>();
    private final List<Runnable> readyCallbacks = new ArrayList<>();
    private boolean ready;
    private long revision;
    private static final String MEDIA_PREFIX = "offline-media-v1:";
    private volatile Set<String> legacyMediaNeeded = java.util.Collections.emptySet();
    private boolean legacySweepNeeded = true, legacySweepRunning;

    public interface Result { void done(@Nullable String error); }
    public interface BatchResult { void done(int added, int skipped, int failed, @Nullable String error); }
    public static final class PackageInfo {
        public final String slot, title;
        public int total, available;
        public long expiresAt = Long.MAX_VALUE;
        PackageInfo(String slot, String title) { this.slot = slot; this.title = title; }
    }

    public static OfflineDownloads get(Context context) {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Use the main thread");
        if (instance == null) instance = new OfflineDownloads(context.getApplicationContext());
        return instance;
    }

    private OfflineDownloads(Context context) {
        this.context = context;
        storage = context.getSharedPreferences("offline_settings", 0);
        // Media and credentials must not be restored to another device through Android backup.
        StandaloneDatabaseProvider database = new StandaloneDatabaseProvider(context);
        cache = new SimpleCache(new File(context.getNoBackupFilesDir(), "episodes"), new NoOpCacheEvictor(), database);
        requests = new OfflineRequestStore(new File(context.getNoBackupFilesDir(), "episode_requests"),
                () -> main.post(this::notifyObservers));
        manager = new DownloadManager(context,
                new DefaultDownloadIndex(database, "offline_episodes"),
                this::createDownloader);
        manager.setMaxParallelDownloads(1);
        manager.setRequirements(new Requirements(wifiOnly()
                ? Requirements.NETWORK_UNMETERED : Requirements.NETWORK));
        manager.addListener(new DownloadManager.Listener() {
            @Override public void onInitialized(DownloadManager ignored) { loadIndex(); }
            @Override public void onDownloadChanged(DownloadManager ignored, Download download, @Nullable Exception error) {
                revision++;
                downloads.put(download.request.id, download);
                if (download.state != Download.STATE_REMOVING) {
                    submitting.remove(download.request.id);
                    pendingJobs.remove(download.request.id);
                }
                rememberCompletion(download);
                refreshLegacyReferences();
                if (download.state == Download.STATE_COMPLETED) verified.add(download.request.id);
                else verified.remove(download.request.id);
                notifyObservers();
            }
            @Override public void onDownloadRemoved(DownloadManager ignored, Download download) {
                revision++;
                downloads.remove(download.request.id);
                verified.remove(download.request.id);
                requests.remove(download.request.id);
                storage.edit().remove("completed_" + download.request.id).apply();
                expiring.remove(download.request.id);
                OfflineEpisode removed = OfflineEpisode.decode(download.request.data);
                if (removed != null && !removed.isolatedCache) legacySweepNeeded = true;
                refreshLegacyReferences();
                Runnable next = afterRemoval.remove(download.request.id);
                if (next == null) { submitting.remove(download.request.id); pendingJobs.remove(download.request.id); }
                if (next != null) next.run();
                finishCleanup();
                notifyObservers();
            }
        });
        FirebaseAuth.getInstance().addAuthStateListener(auth -> whenReady(() -> {
            String activeOwner = owner();
            for (Download download : new ArrayList<>(downloads.values())) {
                OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
                if (episode != null && !activeOwner.equals(episode.owner) && !download.isTerminalState()
                        && download.stopReason != 2) manager.setStopReason(download.request.id, 2);
            }
            notifyObservers();
        }));
    }

    private void loadIndex() {
        long version = revision;
        AnimeApp.APP_IO.execute(() -> {
            Map<String, Download> initial = new LinkedHashMap<>();
            Set<String> valid = new HashSet<>();
            try (DownloadCursor cursor = manager.getDownloadIndex().getDownloads()) {
                while (cursor.moveToNext()) {
                    Download download = cursor.getDownload();
                    initial.put(download.request.id, download);
                    if (download.state == Download.STATE_COMPLETED && !expired(download)) {
                        try {
                            // Verify the selected manifest and segments using a data source with no network.
                            DownloadRequest effective = effectiveRequest(download.request);
                            if (effective == null) throw new IOException("Missing media request");
                            new DefaultDownloaderFactory(cacheFactory(effective, false))
                                    .createDownloader(effective).download(null);
                            valid.add(download.request.id);
                        } catch (IOException | InterruptedException | RuntimeException invalid) {
                            android.util.Log.w("OfflineDownloads", "Incomplete local download: " + download.request.id);
                        }
                    }
                }
            } catch (IOException error) {
                android.util.Log.e("OfflineDownloads", "Cannot read download index", error);
            }
            main.post(() -> {
                if (version != revision) { loadIndex(); return; }
                downloads.clear();
                downloads.putAll(initial);
                verified.clear();
                verified.addAll(valid);
                ready = true;
                for (Download download : initial.values()) rememberCompletion(download);
                refreshLegacyReferences();
                cleanupExpired(null);
                OfflineCleanupWorker.install(context);
                List<Runnable> callbacks = new ArrayList<>(readyCallbacks);
                readyCallbacks.clear();
                for (Runnable callback : callbacks) callback.run();
                notifyObservers();
            });
        });
    }

    public DownloadManager manager() { return manager; }
    public boolean isReady() { return ready; }
    public void whenReady(Runnable callback) {
        if (ready) callback.run(); else if (!readyCallbacks.contains(callback)) readyCallbacks.add(callback);
    }
    public void observe(Runnable callback) { observers.add(callback); }
    public void removeObserver(Runnable callback) { observers.remove(callback); }
    private void notifyObservers() {
        scheduleExpiration();
        for (Runnable observer : new ArrayList<>(observers)) observer.run();
    }

    private String owner() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user == null ? "" : user.getUid();
    }

    public List<Download> all() {
        List<Download> result = new ArrayList<>();
        String owner = owner();
        for (Download download : downloads.values()) {
            OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
            if (episode != null && !owner.isEmpty() && owner.equals(episode.owner)) result.add(download);
        }
        result.sort(Comparator.comparingLong((Download d) -> d.startTimeMs).reversed());
        return result;
    }

    public boolean hasPlayable() {
        for (Download download : all()) if (playable(download)) return true;
        return false;
    }

    public boolean playable(Download download) {
        OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
        if (episode == null || expired(download) || download.state != Download.STATE_COMPLETED
                || owner().isEmpty() || !owner().equals(episode.owner) || !verified.contains(download.request.id)) return false;
        DownloadRequest effective = effectiveRequest(download.request);
        if (effective == null) return false;
        String key = cacheKey(effective, new DataSpec.Builder().setUri(effective.uri).setKey(effective.customCacheKey).build());
        boolean exists = false;
        for (CacheSpan span : cache.getCachedSpans(key)) {
            if (span.file != null && span.file.isFile() && span.file.length() >= span.length) { exists = true; break; }
        }
        return OfflineAccessPolicy.canPlay(download.state,
                !owner().isEmpty() && owner().equals(episode.owner), exists && verified.contains(download.request.id));
    }

    private DownloadRequest effectiveRequest(DownloadRequest job) {
        OfflineEpisode episode = OfflineEpisode.decode(job.data);
        return episode != null && episode.automatic ? requests.get(job.id) : job;
    }

    private String cacheKey(DownloadRequest request, DataSpec spec) {
        OfflineEpisode episode = OfflineEpisode.decode(request.data);
        String key = CacheKeyFactory.DEFAULT.buildCacheKey(spec);
        return episode != null && episode.isolatedCache ? MEDIA_PREFIX + request.id + ":" + key : key;
    }

    private CacheDataSource.Factory cacheFactory(DownloadRequest request, boolean network) {
        OfflineEpisode episode = OfflineEpisode.decode(request.data);
        String prefix = episode != null && episode.isolatedCache ? MEDIA_PREFIX + request.id + ":" : "";
        CacheDataSource.Factory factory = new CacheDataSource.Factory().setCache(cache)
                .setCacheKeyFactory(spec -> prefix + CacheKeyFactory.DEFAULT.buildCacheKey(spec));
        return network ? factory.setUpstreamDataSourceFactory(networkFactory(OfflineEpisode.decode(request.data)))
                : factory.setUpstreamDataSourceFactory(null).setCacheWriteDataSinkFactory(null);
    }

    private Downloader directDownloader(DownloadRequest request) {
        Downloader delegate = new DefaultDownloaderFactory(cacheFactory(request, true)).createDownloader(request);
        OfflineEpisode episode = OfflineEpisode.decode(request.data);
        if (episode == null || episode.isolatedCache) return delegate;
        // Old downloads may share cache resources. Keep those until their remaining owners expire.
        return new Downloader() {
            @Override public void download(ProgressListener progress) throws IOException, InterruptedException { delegate.download(progress); }
            @Override public void cancel() { delegate.cancel(); }
            @Override public void remove() {
                for (String id : legacyMediaNeeded) if (!id.equals(request.id)) return;
                delegate.remove();
            }
        };
    }

    private Downloader createDownloader(DownloadRequest request) {
        OfflineEpisode episode = OfflineEpisode.decode(request.data);
        if (episode == null || !episode.automatic) return directDownloader(request);
        return new AutomaticEpisodeDownloader(request, requests, this::directDownloader, OfflineEpisodeSources::load,
                new OfflineRequestPreparer(context, this::networkFactory),
                () -> NetworkUtils.isInternetAvailable(context) && episode.owner.equals(owner())
                        && new File(context.getNoBackupFilesDir(), "episodes").getUsableSpace() > 16L * 1024 * 1024);
    }

    @Nullable public Download playable(String id) {
        Download download = downloads.get(id);
        return download != null && playable(download) ? download : null;
    }

    @Nullable public Download findEpisode(String url, @Nullable String language) {
        String normalized = WatchedManager.normalize(url);
        for (Download download : all()) {
            OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
            if (episode != null && normalized.equals(WatchedManager.normalize(episode.item.getDetailUrl()))
                    && (language == null || language.equals(episode.language)) && playable(download)) return download;
        }
        return null;
    }

    @Nullable public Download findDownload(String url, @Nullable String language) {
        String normalized = WatchedManager.normalize(url);
        Download pending = null;
        for (Download download : all()) {
            OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
            if (episode == null || !normalized.equals(WatchedManager.normalize(episode.item.getDetailUrl()))
                    || (language != null && !language.equals(episode.language)) || download.state == Download.STATE_REMOVING) continue;
            if (playable(download)) return download;
            if (pending == null) pending = download;
        }
        return pending;
    }

    public String status(Download download) {
        if (expired(download)) return context.getString(R.string.offline_expired);
        if (playable(download)) return context.getString(R.string.offline_ready);
        switch (download.state) {
            case Download.STATE_COMPLETED: return context.getString(R.string.offline_missing);
            case Download.STATE_FAILED: return context.getString(R.string.offline_failed);
            case Download.STATE_STOPPED: return context.getString(R.string.offline_paused);
            case Download.STATE_REMOVING: return context.getString(R.string.offline_removing);
            case Download.STATE_DOWNLOADING:
                OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
                if (episode != null && episode.automatic && effectiveRequest(download.request) == null)
                    return context.getString(R.string.offline_resolving);
                float percent = download.getPercentDownloaded();
                return percent == C.PERCENTAGE_UNSET ? context.getString(R.string.offline_downloading)
                        : context.getString(R.string.offline_percent, Math.round(percent));
            default: return context.getString(manager.getNotMetRequirements() != 0
                    ? R.string.offline_waiting_network : R.string.offline_queued);
        }
    }

    public String statusForEpisode(String url) {
        Download download = findDownload(url, null);
        if (download == null) return "";
        if (expired(download)) return context.getString(R.string.offline_expired);
        if (download.state == Download.STATE_DOWNLOADING) {
            OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
            return context.getString(episode != null && episode.automatic && effectiveRequest(download.request) == null
                    ? R.string.offline_resolving : R.string.offline_downloading);
        }
        if (download.state == Download.STATE_FAILED) return context.getString(R.string.offline_failed_short);
        if (download.state == Download.STATE_COMPLETED && !playable(download)) return context.getString(R.string.offline_missing_short);
        return status(download);
    }

    private void rememberCompletion(Download download) {
        if (download.state == Download.STATE_COMPLETED && !storage.contains("completed_" + download.request.id)) {
            storage.edit().putLong("completed_" + download.request.id, download.updateTimeMs).apply();
        }
    }

    private long completedAt(Download download) {
        return storage.getLong("completed_" + download.request.id,
                download.state == Download.STATE_COMPLETED ? download.updateTimeMs : 0L);
    }
    private long deadline(Download download) {
        return OfflineStoragePolicy.deadline(download.startTimeMs, completedAt(download), retentionDays());
    }
    private boolean expired(Download download) { return System.currentTimeMillis() >= deadline(download); }
    public boolean expired(String id) {
        Download download = downloads.get(id);
        return expiring.contains(id) || (download != null && expired(download));
    }
    public int retentionDays() { return OfflineStoragePolicy.retentionDays(storage.getInt("retention_days", 14)); }
    public void setRetentionDays(int days) {
        storage.edit().putInt("retention_days", OfflineStoragePolicy.retentionDays(days)).apply();
        cleanupExpired(null);
        notifyObservers();
    }

    private void scheduleExpiration() {
        main.removeCallbacks(expirationTimer);
        if (!ready) return;
        long next = Long.MAX_VALUE;
        for (Download download : downloads.values()) {
            if (!expiring.contains(download.request.id) && download.state != Download.STATE_REMOVING)
                next = Math.min(next, deadline(download));
        }
        if (next != Long.MAX_VALUE) main.postDelayed(expirationTimer, Math.max(1000L, next - System.currentTimeMillis()));
    }

    public void cleanupExpired(@Nullable Runnable done) {
        if (!ready) { whenReady(() -> cleanupExpired(done)); return; }
        if (done != null) cleanupWaiters.add(done);
        refreshLegacyReferences();
        for (Download download : new ArrayList<>(downloads.values())) {
            if (expired(download) && expiring.add(download.request.id)) {
                verified.remove(download.request.id);
                // Removal reads the local cache; no foreground-service start or network is required.
                manager.removeDownload(download.request.id);
            }
        }
        finishCleanup();
        scheduleExpiration();
    }

    private void finishCleanup() {
        if (!expiring.isEmpty()) return;
        if (legacySweepRunning) return;
        boolean legacyRecords = false;
        for (Download download : downloads.values()) {
            OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
            if (episode != null && !episode.isolatedCache) { legacyRecords = true; break; }
        }
        if (legacySweepNeeded && !legacyRecords) {
            legacySweepNeeded = false; legacySweepRunning = true;
            AnimeApp.APP_IO.execute(() -> {
                try { for (String key : cache.getKeys()) if (!key.startsWith(MEDIA_PREFIX)) cache.removeResource(key); }
                finally { main.post(() -> { legacySweepRunning = false; finishCleanup(); }); }
            });
            return;
        }
        List<Runnable> callbacks = new ArrayList<>(cleanupWaiters);
        cleanupWaiters.clear();
        for (Runnable callback : callbacks) callback.run();
    }

    private void refreshLegacyReferences() {
        Set<String> needed = new HashSet<>();
        for (Download download : downloads.values()) {
            OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
            if (episode != null && !episode.isolatedCache && !expired(download)) needed.add(download.request.id);
        }
        legacyMediaNeeded = java.util.Collections.unmodifiableSet(needed);
    }

    private String slot(OfflineEpisode episode) {
        String pack = episode.packageId == null || episode.packageId.isEmpty()
                ? OfflineSeasonPackages.fallbackKey(episode.item) : episode.packageId;
        return OfflineAccessPolicy.id(episode.owner, pack, episode.language, 0);
    }

    private Map<String, Set<String>> occupiedSlots() {
        Map<String, Set<String>> occupied = new LinkedHashMap<>();
        for (Download download : downloads.values()) {
            OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
            if (episode != null) occupied.computeIfAbsent(slot(episode), ignored -> new HashSet<>()).add(download.request.id);
        }
        for (Map.Entry<String, OfflineEpisode> pending : pendingJobs.entrySet())
            occupied.computeIfAbsent(slot(pending.getValue()), ignored -> new HashSet<>()).add(pending.getKey());
        return occupied;
    }

    public int packageCount() { return occupiedSlots().size(); }

    public List<PackageInfo> packages() {
        Map<String, PackageInfo> result = new LinkedHashMap<>();
        for (Download download : all()) {
            OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
            if (episode == null) continue;
            String slot = slot(episode);
            String label = episode.packageLabel == null || episode.packageLabel.isEmpty()
                    ? context.getString(R.string.offline_package) : episode.packageLabel;
            String language = context.getString("es".equals(episode.language) ? R.string.offline_language_spanish : R.string.offline_language_japanese);
            PackageInfo pack = result.get(slot);
            if (pack == null) {
                pack = new PackageInfo(slot, context.getString(R.string.offline_package_title, episode.item.getTitulo(), label, language));
                result.put(slot, pack);
            }
            pack.total++;
            if (playable(download)) pack.available++;
            pack.expiresAt = Math.min(pack.expiresAt, deadline(download));
        }
        return new ArrayList<>(result.values());
    }

    public String packageProgress(String id) {
        Download download = downloads.get(id);
        OfflineEpisode episode = download == null ? null : OfflineEpisode.decode(download.request.data);
        if (episode == null) return null;
        for (PackageInfo pack : packages()) {
            if (pack.slot.equals(slot(episode))) return context.getString(R.string.offline_package_progress, pack.title, pack.available, pack.total);
        }
        return null;
    }

    public void removePackage(String slot) {
        for (Download download : all()) {
            OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
            if (episode != null && slot.equals(slot(episode)) && download.state != Download.STATE_REMOVING) remove(download.request.id);
        }
    }

    public String expirationLabel(Download download) {
        long at = deadline(download);
        return at == Long.MAX_VALUE ? "" : context.getString(R.string.offline_expires_on,
                android.text.format.DateFormat.getDateFormat(context).format(new java.util.Date(at)));
    }

    public boolean wifiOnly() { return context.getSharedPreferences("offline_settings", 0).getBoolean("wifi_only", true); }
    public void setWifiOnly(boolean value) {
        context.getSharedPreferences("offline_settings", 0).edit().putBoolean("wifi_only", value).apply();
        DownloadService.sendSetRequirements(context, EpisodeDownloadService.class,
                new Requirements(value ? Requirements.NETWORK_UNMETERED : Requirements.NETWORK), true);
    }

    private DataSource.Factory networkFactory(@Nullable OfflineEpisode episode) {
        OkHttpDataSource.Factory http = new OkHttpDataSource.Factory(TrustAllOkHttpClient.buildMediaClient(context));
        return new ResolvingDataSource.Factory(http, spec -> {
            Map<String, String> headers = EpisodeMediaSourceHelper.buildExoPlayerHeaders(
                    spec.uri.toString(), episode == null ? null : episode.item, EpisodeMediaSourceHelper.DEFAULT_USER_AGENT);
            if (episode != null && episode.serverUrl.contains("jkanime.net/")) {
                headers.put("Referer", "https://jkanime.net/");
                headers.put("Origin", "https://jkanime.net");
            }
            // Cookies are obtained for each target URI, never copied between CDN hosts.
            return spec.withAdditionalHeaders(headers);
        });
    }

    public void enqueue(AnimeItem item, String language, int height, Result result) {
        enqueue(item, OfflineSeasonPackages.fallbackKey(item), "", language, height, result);
    }

    public void enqueue(AnimeItem item, String packageId, String label, String language, int height, Result result) {
        enqueuePackage(java.util.Collections.singletonList(item), packageId, label, language, height, (added, skipped, failed, error) -> {
            if (error != null) result.done(error);
            else if (added > 0) result.done(null);
            else {
                Download existing = findDownload(item.getDetailUrl(), language);
                result.done(context.getString(existing != null && playable(existing)
                        ? R.string.offline_already_downloaded : R.string.offline_already_queued));
            }
        });
    }

    public void enqueuePackage(List<AnimeItem> items, String packageId, String label, String language, int height, BatchResult result) {
        if (items == null || items.isEmpty() || items.size() > OfflineStoragePolicy.MAX_EPISODES) {
            result.done(0, 0, 0, context.getString(R.string.offline_package_size_limit)); return;
        }
        String requestedOwner = owner();
        whenReady(() -> cleanupExpired(() -> {
            if (!NetworkUtils.isInternetAvailable(context)) { result.done(0, 0, 0, context.getString(R.string.offline_need_network)); return; }
            if (requestedOwner.isEmpty() || !requestedOwner.equals(owner())) { result.done(0, 0, 0, context.getString(R.string.offline_need_account)); return; }
            if (!("es".equals(language) || "ja".equals(language))) { result.done(0, 0, 0, context.getString(R.string.offline_unsupported)); return; }
            Map<String, OfflineEpisode> additions = new LinkedHashMap<>();
            Set<String> seen = new HashSet<>();
            int skipped = 0;
            for (AnimeItem item : items) {
                if (item == null || item.getDetailUrl() == null || !seen.add(WatchedManager.normalize(item.getDetailUrl()))) { skipped++; continue; }
                String id = OfflineAccessPolicy.id(requestedOwner, WatchedManager.normalize(item.getDetailUrl()), language, height);
                Download variant = findDownload(item.getDetailUrl(), language);
                boolean pendingVariant = false;
                for (OfflineEpisode pending : pendingJobs.values())
                    if (requestedOwner.equals(pending.owner) && language.equals(pending.language)
                            && WatchedManager.normalize(item.getDetailUrl()).equals(WatchedManager.normalize(pending.item.getDetailUrl()))) { pendingVariant = true; break; }
                if (pendingVariant || submitting.contains(id) || (variant != null && (playable(variant) || !variant.isTerminalState()))) { skipped++; continue; }
                OfflineEpisode episode = new OfflineEpisode();
                episode.item = new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(item), AnimeItem.class);
                episode.owner = requestedOwner; episode.language = language; episode.maxHeight = height;
                episode.serverUrl = item.getDetailUrl(); episode.serverName = ""; episode.automatic = true;
                episode.isolatedCache = true;
                episode.packageId = packageId == null || packageId.isEmpty() ? OfflineSeasonPackages.fallbackKey(item) : packageId;
                episode.packageLabel = label;
                if (variant != null) {
                    id = variant.request.id;
                    OfflineEpisode previous = OfflineEpisode.decode(variant.request.data);
                    if (previous != null && previous.packageId != null) {
                        episode.packageId = previous.packageId; episode.packageLabel = previous.packageLabel;
                    }
                }
                additions.put(id, episode);
            }
            if (additions.isEmpty()) { result.done(0, skipped, 0, null); return; }
            Map<String, Set<String>> occupied = occupiedSlots();
            for (Map.Entry<String, OfflineEpisode> addition : additions.entrySet()) {
                String slot = slot(addition.getValue());
                if (!OfflineStoragePolicy.canReserve(occupied, slot, java.util.Collections.singleton(addition.getKey()))) {
                    result.done(0, skipped, 0, context.getString(R.string.offline_package_limit)); return;
                }
                occupied.computeIfAbsent(slot, ignored -> new HashSet<>()).add(addition.getKey());
            }
            if (new File(context.getNoBackupFilesDir(), "episodes").getUsableSpace() < 100L * 1024 * 1024) {
                result.done(0, skipped, 0, context.getString(R.string.offline_no_space)); return;
            }
            pendingJobs.putAll(additions);
            submitting.addAll(additions.keySet());
            int skippedCount = skipped;
            int[] remaining = {additions.size()}, added = {0}, failed = {0};
            String[] lastError = {null};
            for (Map.Entry<String, OfflineEpisode> entry : additions.entrySet()) {
                String id = entry.getKey(); OfflineEpisode episode = entry.getValue();
                Result completed = error -> {
                    if (error == null) added[0]++; else { failed[0]++; lastError[0] = error; }
                    if (--remaining[0] == 0) result.done(added[0], skippedCount, failed[0], added[0] == 0 ? lastError[0] : null);
                };
                if (downloads.containsKey(id)) {
                    afterRemoval.put(id, () -> addAutomatic(episode, id, completed));
                    remove(id);
                } else addAutomatic(episode, id, completed);
            }
            notifyObservers();
        }));
    }

    private void addAutomatic(OfflineEpisode episode, String id, Result result) {
        if (!episode.owner.equals(owner())) { submitting.remove(id); pendingJobs.remove(id); result.done(context.getString(R.string.offline_need_account)); return; }
        DownloadRequest job = new DownloadRequest.Builder(id, Uri.parse(episode.item.getDetailUrl()))
                .setMimeType(MimeTypes.APPLICATION_M3U8).setData(episode.encode()).build();
        try {
            DownloadService.sendAddDownload(context, EpisodeDownloadService.class, job, true);
            DownloadService.sendResumeDownloads(context, EpisodeDownloadService.class, true);
            result.done(null);
        } catch (RuntimeException error) { submitting.remove(id); pendingJobs.remove(id); result.done(context.getString(R.string.offline_failed)); }
    }

    public void retry(Download download, Result result) {
        OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
        if (episode == null) { result.done(context.getString(R.string.offline_failed)); return; }
        enqueue(episode.item, episode.packageId, episode.packageLabel, episode.language, episode.maxHeight, result);
    }
    public void setPaused(String id, boolean paused) {
        DownloadService.sendSetStopReason(context, EpisodeDownloadService.class, id, paused ? 1 : 0, true);
        if (!paused) DownloadService.sendResumeDownloads(context, EpisodeDownloadService.class, true);
    }
    public void remove(String id) { DownloadService.sendRemoveDownload(context, EpisodeDownloadService.class, id, true); }
    public void invalidate(String id) { verified.remove(id); notifyObservers(); }

    public static String playbackUri(String id) { return "offline:" + id; }
    public static boolean isOfflineUri(String value) { return value != null && value.startsWith("offline:"); }

    public MediaSource mediaSource(String id) {
        Download download = playable(id);
        if (download == null) throw new IllegalStateException("Download unavailable");
        DownloadRequest effective = effectiveRequest(download.request);
        if (effective == null) throw new IllegalStateException("Download unavailable");
        return new DefaultMediaSourceFactory(cacheFactory(effective, false)).createMediaSource(effective.toMediaItem());
    }

    public static Intent playbackIntent(Context context, Download download) {
        OfflineEpisode episode = OfflineEpisode.decode(download.request.data);
        return new Intent(context, EpisodeDetailActivity.class).putExtra(EXTRA_DOWNLOAD_ID, download.request.id)
                .putExtra("anime_item", episode == null ? null : episode.item);
    }
}
