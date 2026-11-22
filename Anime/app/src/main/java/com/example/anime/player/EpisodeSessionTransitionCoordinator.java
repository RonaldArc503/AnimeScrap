package com.example.anime.player;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.AnimeDetailActivity;
import com.example.anime.DismissedContinueWatchingManager;
import com.example.anime.HomeFragment;
import com.example.anime.models.AnimeItem;

import java.util.function.Consumer;

/**
 * Coordinador de transición de sesión entre episodios y navegación externa (Fase 32):
 * - Gestión atómica de transición entre episodios (navigateToEpisode).
 * - Reseteo higiénico de reproductores (ExoPlayer y WebView) y estados de buffering/stalling.
 * - Registro en historial y DismissedContinueWatching.
 * - Sincronización de URLs de sesión (parseEpisodeUrl, buildEpisodeUrl).
 * - Lanzamiento seguro de intents externos (AnimeDetailActivity, navegador web).
 */
public class EpisodeSessionTransitionCoordinator {

    public interface Host {
        @NonNull Context getContext();
        boolean isHostFinishingOrDestroyed();

        // Datos del episodio y URLs
        @Nullable AnimeItem getAnimeItem();
        void setAnimeItem(@Nullable AnimeItem item);
        @NonNull String getAnimeBaseUrl();
        void setAnimeBaseUrl(@NonNull String url);
        int getCurrentEpisodeNumber();
        void setCurrentEpisodeNumber(int number);
        @NonNull String getAnimeEpisodeUrlSuffix();
        void setAnimeEpisodeUrlSuffix(@NonNull String suffix);

        // Banderas de estado de reproducción
        boolean isFullscreenMode();
        void setAutoEnterFullscreenPending(boolean pending);
        void setPageLoadedSuccessfully(boolean loaded);
        void setEpisodeMarkedWatched(boolean marked);
        void setSkipOpeningToastShown(boolean shown);

        // Coordinadores y motores de reproducción
        void invalidatePlaybackTiming();
        void cancelTimeout();
        void invalidateWebTiming();
        void stopExoPlayerEndChecker();
        void removeNextEpisodeCountdownCallbacks();
        void hideNextEpisodeOverlay();
        void resetNavigationState();
        void resetWatchedCoordinator();
        void releaseExoPlayer();
        void resetWebViewToBlank();
        void clearServerList();
        void notifyServerAdapterChanged();

        // Actualizaciones de UI y datos
        void displayAnimeInfo();
        void updatePlayerTitles(@NonNull String title, @NonNull String episodeText);
        void loadEpisodeData();
        void reapplyFullscreen();
        void scrollToTop();

        // Lanzamiento de Intents
        void startActivity(@NonNull Intent intent);
    }

    private final Host host;
    private final EpisodeProgressSyncCoordinator progress;
    private final EpisodePlaybackState playbackState;
    private final EpisodePlaybackOrchestrator.Selection selection;
    private final Consumer<AnimeItem> recordEpisodeHistory;

    public EpisodeSessionTransitionCoordinator(@NonNull Host host, EpisodePlaybackState playbackState, EpisodePlaybackOrchestrator.Selection selection, EpisodeProgressSyncCoordinator progress) {
        this(host, item -> {
            Context context = host.getContext();
            DismissedContinueWatchingManager.undismissAnime(context, item.getTitulo(), item.getDetailUrl());
            com.example.anime.data.local.LocalPersistenceManager.getInstance(context)
                    .recordEpisodeHistory(item, item.getReplayStartedAt() > 0L);
            HomeFragment.saveToHistory(context, item);
        }, playbackState, selection, progress);
    }

    // Permite probar las transiciones sin escribir en el historial del dispositivo.
    EpisodeSessionTransitionCoordinator(@NonNull Host host, @NonNull Consumer<AnimeItem> recordEpisodeHistory, EpisodePlaybackState playbackState, EpisodePlaybackOrchestrator.Selection selection, EpisodeProgressSyncCoordinator progress) {
        this.host = host;
        this.progress = progress;
        this.playbackState = playbackState;
        this.selection = selection;
        this.recordEpisodeHistory = recordEpisodeHistory;
    }

    public void parseEpisodeUrl() {
        AnimeItem animeItem = host.getAnimeItem();
        if (animeItem == null) return;
        EpisodeUrlHelper.ParsedEpisodeUrl parsed = EpisodeUrlHelper.parseEpisodeUrl(animeItem.getDetailUrl());
        host.setAnimeBaseUrl(parsed.baseUrl != null ? parsed.baseUrl : "");
        host.setCurrentEpisodeNumber(parsed.episodeNumber);
        host.setAnimeEpisodeUrlSuffix(parsed.urlSuffix != null ? parsed.urlSuffix : "/");
    }

    @NonNull
    public String buildEpisodeUrl(int episodeNumber) {
        return EpisodeUrlHelper.buildEpisodeUrl(host.getAnimeBaseUrl(), episodeNumber, host.getAnimeEpisodeUrlSuffix());
    }

    public void navigateToEpisode(int episodeNumber) {
        if (host.isHostFinishingOrDestroyed()) return;

        AnimeItem currentItem = host.getAnimeItem();
        if (currentItem == null) return;

        transitionToEpisode(currentItem, episodeNumber, buildEpisodeUrl(episodeNumber));
    }

    private void transitionToEpisode(@NonNull AnimeItem sourceItem, int episodeNumber, @NonNull String newUrl) {
        // Guardar mientras el Host conserva la identidad y posicion del episodio saliente.
        host.invalidatePlaybackTiming();
        progress.saveCurrentProgressSnapshot();

        AnimeItem newItem = new AnimeItem(
                sourceItem.getTitulo(),
                "Episodio " + episodeNumber,
                sourceItem.getAnimePosterUrl() != null && !sourceItem.getAnimePosterUrl().isEmpty()
                        ? sourceItem.getAnimePosterUrl() : sourceItem.getImagenUrl(),
                newUrl,
                sourceItem.getDayOfWeek()
        );
        newItem.setFuente(sourceItem.getFuente());
        newItem.setAnimePosterUrl(sourceItem.getAnimePosterUrl() != null
                ? sourceItem.getAnimePosterUrl() : sourceItem.getImagenUrl());

        boolean wasFullscreen = host.isFullscreenMode();
        host.cancelTimeout();
        host.invalidateWebTiming();
        host.stopExoPlayerEndChecker();
        host.removeNextEpisodeCountdownCallbacks();
        host.hideNextEpisodeOverlay();

        playbackState.setRecoveryPositionMs(0L);
        playbackState.setPlayingBeforePause(false);
        selection.setCurrentServerIndex(-1);
        playbackState.setPlaying(false);
        selection.setRuntimeFallbackAttempted(false);
        host.setPageLoadedSuccessfully(false);
        host.setAutoEnterFullscreenPending(true);
        host.resetWatchedCoordinator();
        host.setEpisodeMarkedWatched(false);
        host.setSkipOpeningToastShown(false);
        host.resetNavigationState();

        host.releaseExoPlayer();
        host.resetWebViewToBlank();
        host.clearServerList();
        host.notifyServerAdapterChanged();

        host.setAnimeItem(newItem);
        recordEpisodeHistory.accept(newItem);
        parseEpisodeUrl();

        host.displayAnimeInfo();
        host.updatePlayerTitles(newItem.getTitulo(), "Episodio " + episodeNumber);

        host.loadEpisodeData();

        if (wasFullscreen) {
            host.reapplyFullscreen();
        }
        host.scrollToTop();
    }

    public void reloadForNewEpisode(@NonNull AnimeItem newItem) {
        if (host.isHostFinishingOrDestroyed()) return;

        EpisodeUrlHelper.ParsedEpisodeUrl target = EpisodeUrlHelper.parseEpisodeUrl(newItem.getDetailUrl());
        String newUrl = EpisodeUrlHelper.buildEpisodeUrl(target.baseUrl, target.episodeNumber, target.urlSuffix);
        transitionToEpisode(newItem, target.episodeNumber, newUrl);
    }

    public void openAnimeDetail() {
        AnimeItem animeItem = host.getAnimeItem();
        if (animeItem == null) return;
        String rawUrl = animeItem.getDetailUrl();
        String url = EpisodeUrlHelper.normalizeAnimeDetailUrl(rawUrl, host.getAnimeBaseUrl());
        Context context = host.getContext();
        if (url == null || url.isEmpty()) {
            Toast.makeText(context, "No se pudo abrir el detalle del anime", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(context, AnimeDetailActivity.class);
        intent.putExtra("detailUrl", url);
        intent.putExtra("animeItem", animeItem);
        host.startActivity(intent);
    }

    public void openInBrowser() {
        AnimeItem animeItem = host.getAnimeItem();
        if (animeItem == null) return;
        Context context = host.getContext();
        try {
            host.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(animeItem.getDetailUrl())));
        } catch (Exception e) {
            Toast.makeText(context, "No se pudo abrir el navegador", Toast.LENGTH_SHORT).show();
        }
    }
}
