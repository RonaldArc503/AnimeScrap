package com.example.anime.player;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.CancelableNetworkTask;

import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.function.BiConsumer;
import java.util.concurrent.ExecutorService;

/**
 * Orquestador desacoplado de selección, arranque y transición de reproductores (Fase 22).
 *
 * Responsabilidades:
 * - Conmutación entre servidores (playServer) y reseteo coordinado de estado.
 * - Inicio híbrido rápido (Fast-Start) con arranque inmediato en WebView y migración a ExoPlayer.
 * - Mecanismos de reintento y fallback en cascada (tryNextServer, fallbackToWebView).
 * - Conmutación en tiempo real a respaldo JKAnime cuando los servidores principales fallan (attemptRuntimeFallbackToJk).
 */
public final class EpisodePlaybackOrchestrator {

    private static final String TAG = "EpisodePlaybackOrch";
    public static final long SERVER_PRELOAD_DELAY_MS = 200L;

    public interface Callback {
        boolean isHostFinishing();
        boolean isHostDestroyed();
        boolean hasNativePlayer();
        boolean isPageLoadedSuccessfully();
        void setPageLoadedSuccessfully(boolean loaded);
        void setAutoNextTriggered(boolean triggered);
        List<Server> getServerList();
        boolean isCurrentEpisodeAv1Playback();
        void setCurrentEpisodeUsesAv1Data(boolean usesAv1);
        boolean isLatinoYTSource();
        boolean isAnimeV1Source();
        @Nullable AnimeItem getAnimeItem();
        @Nullable PlayerLanguageManager getLanguageManager();
        void onManualServerSelected(int position);
        float getLastKnownWebCurrentTimeSec();
        void setLastKnownWebCurrentTimeSec(float sec);
        void invalidatePlaybackTiming();
        void incrementWebBootstrapGeneration();
        void removeRevealPlaybackCallbacks();
        void resetAutoplayState();
        void resetWebTimingProgress();
        void resetWebFullscreenState();
        void cancelWebPlaybackProbe();
        void setCurrentPlaybackHost(@NonNull String host);
        void hideNextEpisodeOverlay();
        void hidePlayerControlsImmediate();
        void playWithWebView(@NonNull String embedUrl);
        void playWithExoPlayer(@NonNull String directUrl);
        void stopExoStallMonitor();
        void releaseExoPlayer();
        void resetErrorRetryCount();
        @Nullable EpisodeDataLoader getDataLoader();
        void onBackupServersReady(@NonNull List<Server> backupServers, long resumeMs);
        default void onSourcesUnavailable() { }
        default void setCurrentEpisodeData(JKAnimeScraper.EpisodeData data) { }
    }

    private final Callback callback;
    private final EpisodePlaybackState playbackState;
    private final Executor executor;
    private final EpisodePlayerScheduler mainHandler;
    private final Selection selection;
    private final Supplier<EpisodeServerUiCoordinator> serverUi;
    private final DirectUrlExtractor extractor;
    private final BackupSource backupSource;
    private final BackupSource primarySource;
    private final BiConsumer<Integer, String> trace;
    private final EpisodeServerTimeoutController timeout;
    private boolean released;
    private boolean foreground = true;
    private Runnable foregroundCompletion;
    private long sourceSwitchGeneration = Long.MIN_VALUE;
    // Session-local provenance: original AV1 entries=true, manually added JK entries=false.
    private final Map<Server, Boolean> serverSources = new LinkedHashMap<>();
    private long catalogGeneration;
    private boolean additionalJkLoading;
    private CancelableNetworkTask extractionTask, sourceTask, additionalTask;

    public EpisodePlaybackOrchestrator(Callback callback, ExecutorService executor, EpisodePlaybackState playbackState,
            Selection selection, Supplier<EpisodeServerUiCoordinator> serverUi, EpisodeServerTimeoutController timeout) {
        this(callback, executor, playbackState, selection, serverUi, EpisodePlayerScheduler.mainThread(),
                JKAnimeScraper::extractDirectVideoUrl,
                (url, item) -> {
                    EpisodeDataLoader loader = callback.getDataLoader();
                    return loader != null ? loader.fetchBackupJkEpisodeData(url, item) : null;
                }, (url, item) -> {
                    EpisodeDataLoader loader = callback.getDataLoader();
                    return loader != null ? loader.fetchRecoveredAv1EpisodeData(url, item) : null;
                }, (level, message) -> Log.println(level, TAG, message), timeout);
    }

    EpisodePlaybackOrchestrator(Callback callback, Executor executor, EpisodePlaybackState playbackState,
            Selection selection, Supplier<EpisodeServerUiCoordinator> serverUi, EpisodePlayerScheduler scheduler,
            DirectUrlExtractor extractor, BackupSource backupSource, BiConsumer<Integer, String> trace,
            EpisodeServerTimeoutController timeout) {
        this(callback, executor, playbackState, selection, serverUi, scheduler, extractor, backupSource,
                (url, item) -> null, trace, timeout);
    }

    EpisodePlaybackOrchestrator(Callback callback, Executor executor, EpisodePlaybackState playbackState,
            Selection selection, Supplier<EpisodeServerUiCoordinator> serverUi, EpisodePlayerScheduler scheduler,
            DirectUrlExtractor extractor, BackupSource backupSource, BackupSource primarySource,
            BiConsumer<Integer, String> trace, EpisodeServerTimeoutController timeout) {
        this.callback = callback;
        this.playbackState = playbackState;
        this.executor = executor;
        this.selection = selection;
        this.serverUi = serverUi;
        this.mainHandler = scheduler;
        this.extractor = extractor;
        this.backupSource = backupSource;
        this.primarySource = primarySource;
        this.trace = trace;
        this.timeout = timeout;
    }

    interface DirectUrlExtractor { String extract(String url) throws Exception; }
    interface BackupSource { JKAnimeScraper.EpisodeData fetch(String url, AnimeItem item) throws Exception; }

    /** Datos de seleccion del orquestador; separados del estado de reproduccion. */
    public static final class Selection {
        private int currentServerIndex = -1;
        private final Set<Integer> attempted = new LinkedHashSet<>();
        private int retryCount;
        private boolean runtimeFallbackAttempted;
        private boolean primaryRecoveryAttempted;
        private long startedAtMs;
        private volatile long generation;
        public int getCurrentServerIndex() { return currentServerIndex; }
        public void setCurrentServerIndex(int index) { currentServerIndex = index; generation++; }
        public Set<Integer> getAttemptedAutoServerIndexes() { return attempted; }
        public void addAttemptedAutoServerIndex(int index) { attempted.add(index); }
        public void clearAttemptedAutoServerIndexes() { attempted.clear(); }
        public int getServerRetryCount() { return retryCount; }
        public void setServerRetryCount(int count) { retryCount = count; }
        public boolean isRuntimeFallbackAttempted() { return runtimeFallbackAttempted; }
        public void setRuntimeFallbackAttempted(boolean attempted) {
            runtimeFallbackAttempted = attempted;
            if (!attempted) primaryRecoveryAttempted = false;
        }
        public long getCurrentServerStartedAtMs() { return startedAtMs; }
        public void setCurrentServerStartedAtMs(long time) { startedAtMs = time; }
        public long getGeneration() { return generation; }
        public void invalidate() { generation++; }
    }

    private boolean isCurrent(long generation) {
        return !released && selection.getGeneration() == generation
                && !callback.isHostFinishing() && !callback.isHostDestroyed();
    }

    private void allServersFailed() {
        if (extractionTask != null) extractionTask.cancel(true);
        if (sourceTask != null) sourceTask.cancel(true);
        timeout.cancelTimeout();
        selection.invalidate();
        if (serverUi.get() != null) serverUi.get().showAllServersFailedUi();
        callback.onSourcesUnavailable();
    }

    private void deliverWhenForeground(Runnable completion) {
        if (foreground) completion.run();
        else foregroundCompletion = completion;
    }

    public void setForeground(boolean active) {
        foreground = active;
        if (active && foregroundCompletion != null) {
            Runnable completion = foregroundCompletion;
            foregroundCompletion = null;
            completion.run();
        }
    }

    public void selectManualServer(int position) {
        if (released || callback.isHostFinishing() || callback.isHostDestroyed()) return;
        List<Server> servers = callback.getServerList();
        if (servers == null || position < 0 || position >= servers.size() || servers.get(position) == null) {
            allServersFailed();
            return;
        }
        callback.onManualServerSelected(position);
        selection.clearAttemptedAutoServerIndexes();
        playServer(position);
    }

    public void onEpisodeDataApplied(List<Server> servers) {
        if (additionalTask != null) additionalTask.cancel(true);
        catalogGeneration++;
        additionalJkLoading = false;
        serverSources.clear();
        if (callback.isCurrentEpisodeAv1Playback()) {
            for (Server server : servers) if (server != null) serverSources.put(server, true);
        }
        if (serverUi.get() != null) serverUi.get().setAdditionalJkState(serverSources.isEmpty()
                ? EpisodeServerUiCoordinator.AdditionalJkState.HIDDEN : EpisodeServerUiCoordinator.AdditionalJkState.AVAILABLE);
    }

    public String getServerSourceLabel(Server server) {
        Boolean av1 = serverSources.get(server);
        return av1 == null ? "" : av1 ? "Servidor F1" : "Servidor F2";
    }

    public boolean isAdditionalJkServer(Server server) {
        return Boolean.FALSE.equals(serverSources.get(server));
    }

    public List<Server> includeAdditionalServers(List<Server> primaryServers) {
        List<Server> result = new ArrayList<>(primaryServers);
        for (Map.Entry<Server, Boolean> entry : serverSources.entrySet()) {
            if (!entry.getValue() && !result.contains(entry.getKey())) result.add(entry.getKey());
        }
        return result;
    }

    public void requestAdditionalJkServers() {
        requestAdditionalJkServers((url, item) -> {
            EpisodeDataLoader loader = callback.getDataLoader();
            return loader != null ? loader.fetchAdditionalJkEpisodeData(url, item) : null;
        });
    }

    void requestAdditionalJkServers(BackupSource source) {
        if (released || additionalJkLoading || serverSources.isEmpty() || serverSources.containsValue(false)
                || !callback.isCurrentEpisodeAv1Playback() || selection.getCurrentServerIndex() < 0) return;
        final AnimeItem item = callback.getAnimeItem();
        if (item == null) return;
        final String url = item.getDetailUrl();
        final long catalog = catalogGeneration;
        final long generation = selection.getGeneration();
        additionalJkLoading = true;
        if (serverUi.get() != null) serverUi.get().setAdditionalJkState(EpisodeServerUiCoordinator.AdditionalJkState.LOADING);
        additionalTask = new CancelableNetworkTask(() -> {
            List<Server> extra = new ArrayList<>();
            try {
                JKAnimeScraper.EpisodeData data = catalog == catalogGeneration && isCurrent(generation)
                        ? source.fetch(url, item) : null;
                if (data != null && data.servers != null) {
                    for (Server server : data.servers) {
                        if (server != null && server.getEmbedUrl() != null && !server.getEmbedUrl().trim().isEmpty()) extra.add(server);
                    }
                }
            } catch (Exception ignored) {
                trace.accept(Log.WARN, "Additional JKAnime servers unavailable; current playback unchanged");
            }
            mainHandler.post(() -> {
                if (released || catalog != catalogGeneration) return;
                additionalJkLoading = false;
                if (!isCurrent(generation) || callback.getAnimeItem() != item || extra.isEmpty()) {
                    if (serverUi.get() != null) serverUi.get().setAdditionalJkState(EpisodeServerUiCoordinator.AdditionalJkState.RETRY);
                    return;
                }
                List<Server> servers = callback.getServerList();
                if (servers == null) return;
                int start = servers.size();
                for (Server server : EpisodeServerPriorityManager.sortJkServersByPriority(extra)) {
                    if (serverSources.containsKey(server)) continue;
                    serverSources.put(server, false);
                    servers.add(server);
                }
                if (serverUi.get() != null) serverUi.get().onAdditionalServersAppended(start, servers.size() - start);
            });
        });
        executor.execute(additionalTask);
    }

    public void playServer(int position) {
        if (extractionTask != null) extractionTask.cancel(true);
        if (sourceTask != null) sourceTask.cancel(true);
        if (released || callback.isHostFinishing() || callback.isHostDestroyed()) return;
        List<Server> servers = callback.getServerList();
        if (servers == null || position < 0 || position >= servers.size() || servers.get(position) == null) {
            allServersFailed();
            return;
        }
        if (position == 0) selection.setServerRetryCount(0);
        timeout.cancelTimeout();

        Server server = servers.get(position);
        Boolean av1Source = serverSources.get(server);
        if (av1Source != null) callback.setCurrentEpisodeUsesAv1Data(av1Source);
        final int requestedPosition = position;
        callback.invalidatePlaybackTiming();
        callback.incrementWebBootstrapGeneration();
        callback.removeRevealPlaybackCallbacks();
        selection.addAttemptedAutoServerIndex(position);
        selection.setCurrentServerIndex(position);
        playbackState.setPlaying(false);
        playbackState.setUserPaused(false);
        callback.resetErrorRetryCount();
        callback.setPageLoadedSuccessfully(false);
        callback.setAutoNextTriggered(false);
        selection.setCurrentServerStartedAtMs(System.currentTimeMillis());
        callback.resetAutoplayState();
        callback.resetWebTimingProgress();
        callback.resetWebFullscreenState();
        callback.cancelWebPlaybackProbe();
        callback.setCurrentPlaybackHost("");
        callback.hideNextEpisodeOverlay();
        callback.hidePlayerControlsImmediate();
        if (serverUi.get() != null) serverUi.get().showTryingServerUi(position, server.getNombre());
        final long generation = selection.getGeneration();

        String rawEmbedUrl = server.getEmbedUrl();
        if (rawEmbedUrl == null || rawEmbedUrl.trim().isEmpty()) {
            trace.accept(Log.WARN, "[playServer] Servidor sin URL, probando siguiente");
            tryNextServer();
            return;
        }

        // 1. Si la URL ya es un stream de video directo (HLS .m3u8, MP4 directo, Pixeldrain API, etc.)
        if (EpisodeServerPriorityManager.isDirectPlayableVideoUrl(rawEmbedUrl)) {
            trace.accept(Log.DEBUG, "[playServer] Stream directo instantáneo con ExoPlayer: " + rawEmbedUrl);
            callback.playWithExoPlayer(rawEmbedUrl);
            return;
        }

        // 2. Fast-Start Híbrido Universal para TODOS los servidores web (JKAnime, Byse, Filemoon, VOE, Streamwish, etc.):
        // Arrancar el WebView inmediatamente en el hilo principal sin esperar peticiones bloqueantes de red.
        trace.accept(Log.DEBUG, "[playServer] Fast-Start WebView inmediato: " + rawEmbedUrl);
        mainHandler.post(() -> {
            if (!isCurrent(generation) || selection.getCurrentServerIndex() != requestedPosition) return;
            callback.playWithWebView(rawEmbedUrl);
        });

        // 3. En paralelo en segundo plano, intentar extraer stream directo para mejorar a ExoPlayer si está disponible
        extractionTask = new CancelableNetworkTask(() -> {
            if (!isCurrent(generation)) return;
            String embed = rawEmbedUrl.toLowerCase();
            boolean isLatinoTeraOnePhp = embed.contains("latinoyt.com/new/play/one.php");
            String directUrl = null;

            if (!isLatinoTeraOnePhp && !callback.isAnimeV1Source()) {
                try {
                    directUrl = extractor.extract(rawEmbedUrl);
                } catch (Exception ignored) {}
            }

            final String finalDirectUrl = directUrl;
            if (EpisodeServerPriorityManager.isDirectPlayableVideoUrl(finalDirectUrl)) {
                mainHandler.post(() -> {
                    if (!isCurrent(generation) || selection.getCurrentServerIndex() != requestedPosition
                            || playbackState.isPlaying() || playbackState.isUserPaused() || !foreground
                            || callback.isHostFinishing()
                            || callback.isHostDestroyed()) {
                        return;
                    }
                    trace.accept(Log.DEBUG, "[playServer] Fast upgrade a ExoPlayer: " + finalDirectUrl);
                    callback.playWithExoPlayer(finalDirectUrl);
                });
            }
        });
        executor.execute(extractionTask);
    }

    public void tryNextServer() {
        if (released) return;
        if (sourceSwitchGeneration == selection.getGeneration()) return;
        if (!foreground) {
            final long generation = selection.getGeneration();
            foregroundCompletion = () -> { if (isCurrent(generation)) tryNextServer(); };
            return;
        }
        int retryCount = selection.getServerRetryCount() + 1;
        selection.setServerRetryCount(retryCount);
        callback.cancelWebPlaybackProbe();
        int next = resolveNextServerIndex();
        if (next >= 0) {
            playServer(next);
        } else {
            if (callback.isCurrentEpisodeAv1Playback() && !selection.isRuntimeFallbackAttempted()) {
                attemptRuntimeFallbackToJk();
            } else if (!callback.isCurrentEpisodeAv1Playback() && !selection.primaryRecoveryAttempted
                    && isRecoverableSource()) {
                selection.primaryRecoveryAttempted = true;
                selection.setRuntimeFallbackAttempted(true);
                attemptRuntimeSource(true);
            } else {
                allServersFailed();
            }
        }
    }

    public void attemptRuntimeFallbackToJk() {
        if (released) return;
        if (selection.isRuntimeFallbackAttempted()) return;
        selection.setRuntimeFallbackAttempted(true);
        selection.primaryRecoveryAttempted = true;
        attemptRuntimeSource(false);
    }

    private boolean isRecoverableSource() {
        AnimeItem item = callback.getAnimeItem();
        String url = item != null ? item.getDetailUrl() : null;
        return EpisodeUrlHelper.isAnimeAV1Source(item) || EpisodeUrlHelper.shouldTryAnimeAv1BeforeJk(url, item);
    }

    private void attemptRuntimeSource(boolean av1) {
        if (released) return;
        if (extractionTask != null) extractionTask.cancel(true);
        final long generation = selection.getGeneration();
        sourceSwitchGeneration = generation;

        final long resumeMs = (playbackState.getRecoveryPositionMs() > 0)
                ? playbackState.getRecoveryPositionMs() : (long)(callback.getLastKnownWebCurrentTimeSec() * 1000f);
        final AnimeItem animeItem = callback.getAnimeItem();
        final String currentEpUrl = animeItem != null ? animeItem.getDetailUrl() : "";

        trace.accept(Log.INFO, "Switching episode source to " + (av1 ? "AnimeAV1" : "JKAnime"));
        if (serverUi.get() != null) serverUi.get().showConnectingBackupServerUi();

        sourceTask = new CancelableNetworkTask(() -> {
            try {
                if (!isCurrent(generation)) return;
                JKAnimeScraper.EpisodeData jkData = (av1 ? primarySource : backupSource).fetch(currentEpUrl, animeItem);
                if (jkData == null || jkData.servers == null || jkData.servers.isEmpty()) {
                    throw new Exception("Alternative source has no episode servers");
                }

                mainHandler.post(() -> deliverWhenForeground(() -> {
                    if (!isCurrent(generation)) return;
                    sourceSwitchGeneration = Long.MIN_VALUE;
                    trace.accept(Log.INFO, "Episode source ready; servers=" + jkData.servers.size() + ", resumeMs=" + resumeMs);
                    callback.setCurrentEpisodeUsesAv1Data(av1);
                    callback.setCurrentEpisodeData(jkData);
                    onEpisodeDataApplied(jkData.servers);
                    selection.clearAttemptedAutoServerIndexes();
                    selection.setServerRetryCount(0);
                    List<Server> sorted = sortServersByPriority(jkData.servers);
                    callback.onBackupServersReady(sorted, resumeMs);

                    if (!sorted.isEmpty()) {
                        playServer(0);
                    } else {
                        allServersFailed();
                    }
                }));
            } catch (Exception e) {
                trace.accept(Log.WARN, "Alternative episode source failed: " + e.getMessage());
                mainHandler.post(() -> deliverWhenForeground(() -> {
                    if (!isCurrent(generation)) return;
                    sourceSwitchGeneration = Long.MIN_VALUE;
                    allServersFailed();
                }));
            }
        });
        executor.execute(sourceTask);
    }

    public void fallbackToWebView() {
        if (released) return;
        int currentIndex = selection.getCurrentServerIndex();
        List<Server> servers = callback.getServerList();
        if (servers != null && currentIndex >= 0 && currentIndex < servers.size()) {
            Server server = servers.get(currentIndex);
            if (server != null && server.getEmbedUrl() != null) {
                callback.stopExoStallMonitor();
                callback.releaseExoPlayer();
                callback.playWithWebView(server.getEmbedUrl());
            }
        }
    }

    public void startTimeout() {
        if (released) return;
        List<Server> servers = callback.getServerList();
        int index = selection.getCurrentServerIndex();
        String name = servers != null && index >= 0 && index < servers.size() && servers.get(index) != null
                ? servers.get(index).getNombre() : "";
        timeout.startTimeout(name, callback.isLatinoYTSource(), selection.getServerRetryCount());
    }

    public void onServerTimeout(String serverName) {
        if (released || !foreground) return;
        if (!playbackState.isPlaying() && !playbackState.isUserPaused()) {
            trace.accept(Log.WARN, "Timeout: " + serverName);
            if (callback.hasNativePlayer() && callback.isCurrentEpisodeAv1Playback()) {
                trace.accept(Log.WARN, "ExoPlayer timeout on AV1, falling back to WebView for: " + serverName);
                fallbackToWebView();
                return;
            }
            if (serverUi.get() != null) serverUi.get().onServerLoadFailed();
        }
    }

    public void playInitialServer() {
        List<Server> serverList = callback.getServerList();
        // 1. REGLA DE MEMORIA POR EPISODIO:
        int savedServerIndex = (serverUi.get() != null ? serverUi.get().getSavedSuccessfulServerIndex() : -1);
        if (serverList != null && savedServerIndex >= 0 && savedServerIndex < serverList.size()) {
            trace.accept(Log.DEBUG, "applyEpisodeData: Usando servidor exitoso guardado para este episodio (pos=" + savedServerIndex + ") -> " + serverList.get(savedServerIndex).getNombre());
            selection.setCurrentServerIndex(savedServerIndex);
            playServer(savedServerIndex);
            return;
        }

        // 2. Si no hay servidor guardado previo para este episodio:
        if (callback.isCurrentEpisodeAv1Playback() && serverList != null) {
            int hlsIndex = EpisodeServerPriorityManager.findPreferredAv1HlsIndex(serverList, callback.getLanguageManager() != null ? callback.getLanguageManager().getCurrentLanguage() : null);
            if (hlsIndex >= 0) {
                selection.setCurrentServerIndex(hlsIndex);
                playServer(hlsIndex);
                return;
            }
        }

        // 3. Buscar servidor según preferencia de idioma
        PlayerLanguageManager languageManager = callback.getLanguageManager();
        if (callback.isCurrentEpisodeAv1Playback() && languageManager != null && serverList != null && !serverList.isEmpty()) {
            int preferredIndex = languageManager.findBestServerIndex(serverList);
            if (preferredIndex > 0) {
                selection.setCurrentServerIndex(preferredIndex);
                playServer(preferredIndex);
                return;
            }
            if (preferredIndex == 0 && languageManager.isSpanish()
                    && serverList.get(0).getLanguage() != null
                    && "es".equals(serverList.get(0).getLanguage().getCode())) {
                selection.setCurrentServerIndex(0);
                playServer(0);
                return;
            }
        }

        // 4. Fallback: seleccionar el mejor servidor automáticamente
        autoPlayBestServer();
    }

    public void autoPlayBestServer() {
        List<Server> serverList = callback.getServerList();
        if (serverList == null || serverList.isEmpty()) return;
        int savedIndex = (serverUi.get() != null ? serverUi.get().getSavedSuccessfulServerIndex() : -1);
        PlayerLanguageManager languageManager = callback.getLanguageManager();
        String langCode = languageManager != null ? languageManager.getCurrentLanguage() : "es";
        int targetIndex = EpisodeServerPriorityManager.resolveBestServerIndex(
                serverList,
                selection.getAttemptedAutoServerIndexes(),
                savedIndex,
                callback.isCurrentEpisodeAv1Playback(),
                langCode,
                callback.isLatinoYTSource()
        );
        playServer(targetIndex >= 0 ? targetIndex : 0);
    }

    public int resolveNextServerIndex() {
        List<Server> serverList = callback.getServerList();
        if (serverList == null) return -1;
        Set<Integer> excluded = new LinkedHashSet<>(selection.getAttemptedAutoServerIndexes());
        int current = selection.getCurrentServerIndex();
        if (current >= 0 && current < serverList.size() && isAdditionalJkServer(serverList.get(current))) {
            for (int i = 0; i < serverList.size(); i++) {
                if (Boolean.TRUE.equals(serverSources.get(serverList.get(i)))) excluded.add(i);
            }
        }
        return EpisodeServerPriorityManager.resolveNextServerIndex(
                serverList,
                excluded,
                callback.isCurrentEpisodeAv1Playback(),
                callback.isLatinoYTSource()
        );
    }

    public List<Server> sortServersByPriority(List<Server> servers) {
        PlayerLanguageManager languageManager = callback.getLanguageManager();
        String langCode = languageManager != null ? languageManager.getCurrentLanguage() : "es";
        Boolean originalSource = servers == null || servers.isEmpty() ? null : serverSources.get(servers.get(0));
        boolean av1 = originalSource != null ? originalSource : callback.isCurrentEpisodeAv1Playback();
        List<Server> sorted = EpisodeServerPriorityManager.sortServersByPriority(servers, av1, langCode);
        return !av1 && isRecoverableSource() && !callback.isLatinoYTSource() && !callback.isAnimeV1Source()
                ? EpisodeServerPriorityManager.sortJkServersByPriority(sorted) : sorted;
    }

    public void release() {
        released = true;
        if (extractionTask != null) extractionTask.cancel(true);
        if (sourceTask != null) sourceTask.cancel(true);
        if (additionalTask != null) additionalTask.cancel(true);
        catalogGeneration++;
        serverSources.clear();
        foregroundCompletion = null;
        selection.invalidate();
        mainHandler.clear();
    }
}
