package com.example.anime.player;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.ContinueWatchingManager;
import com.example.anime.HomeFragment;
import com.example.anime.WatchedHistoryManager;
import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.data.ContinueWatchingHistoryManager;
import com.example.anime.utils.NextEpisodeValidator;

import java.util.concurrent.ExecutorService;

/**
 * Coordinador de estado de episodios vistos, historial y validación de siguiente episodio (Fase 24).
 *
 * Responsabilidades:
 * - Mantener el flag de marcado de episodio visto (isEpisodeMarkedWatched, reset, setEpisodeMarkedWatched).
 * - Marcar episodio como visto en WatchedManager, WatchedHistoryManager y limpiar "Continuar viendo".
 * - Validar asíncronamente en background si el siguiente episodio existe mediante NextEpisodeValidator.
 * - Sincronizar UI de navegación y overlay cuando el siguiente episodio está o no disponible.
 * - Gestionar guardado y verificación de episodios pendientes de marcado (savePendingWatchedEpisode, checkAndMarkPendingWatchedEpisode).
 */
public final class EpisodeWatchedStateCoordinator {

    private static final String TAG = "EpisodeWatchedCoord";

    public interface Callback {
        boolean isHostFinishingOrDestroyed();
        @Nullable AnimeItem getAnimeItem();
        int getCurrentEpisodeNumber();
        void setNextEpisodeAvailable(@Nullable Boolean available, @NonNull String nextUrl);
        void syncNextEpisodeUi();
        boolean isNextEpisodeOverlayShown();
        void hideNextEpisodeOverlay();
    }

    private final Context context;
    private final Callback callback;
    private final ExecutorService executor;
    private boolean episodeMarkedWatched = false;

    public EpisodeWatchedStateCoordinator(
            @NonNull Context context,
            @NonNull Callback callback,
            @NonNull ExecutorService executor) {
        this.context = context;
        this.callback = callback;
        this.executor = executor;
    }

    public boolean isEpisodeMarkedWatched() {
        return episodeMarkedWatched;
    }

    public void setEpisodeMarkedWatched(boolean marked) {
        this.episodeMarkedWatched = marked;
    }

    public void reset() {
        this.episodeMarkedWatched = false;
    }

    public void markCurrentEpisodeWatched() {
        AnimeItem animeItem = callback.getAnimeItem();
        if (animeItem == null || animeItem.getDetailUrl() == null
                || animeItem.getDetailUrl().trim().isEmpty()) {
            return;
        }
        if (episodeMarkedWatched) {
            return; // idempotente
        }
        episodeMarkedWatched = true;

        // 1. Limpiar URL y marcar como visto
        String currentUrl = WatchedManager.cleanUrl(animeItem.getDetailUrl());
        WatchedManager.markWatched(context, currentUrl, animeItem.getTitulo());
        WatchedHistoryManager.addWatchedEpisode(
                context,
                animeItem,
                ContinueWatchingManager.getSavedProgressMs(context, currentUrl)
        );
        // Remover de inmediato para que no siga apareciendo en "Continuar viendo".
        // Si el siguiente episodio existe, se vuelve a guardar en el callback.
        ContinueWatchingHistoryManager.removeEpisodeFromHistory(context, animeItem);

        // 2. Calcular URL del siguiente episodio
        String nextUrl = WatchedManager.buildNextEpisodeUrl(currentUrl);

        if (nextUrl == null || nextUrl.isEmpty()) {
            // Serie terminada: quitar del historial
            ContinueWatchingHistoryManager.removeEpisodeFromHistory(context, animeItem);
            // También limpiar cualquier pending registrado
            NextEpisodeValidator.removePendingForAnime(context, currentUrl);
            Log.d(TAG, "Continuar viendo -> serie terminada, removida del historial");
            return;
        }

        // 3. Validar en background si el siguiente episodio YA está disponible
        // antes de guardarlo en "Continuar viendo". Esto corrige el bug principal:
        // series en emisión ya no avanzarán a episodios inexistentes.
        Log.d(TAG, "Validando disponibilidad del siguiente episodio: " + nextUrl);

        int currentEpisodeNumber = callback.getCurrentEpisodeNumber();

        NextEpisodeValidator.validateAndSaveNext(
                context,
                animeItem,
                currentEpisodeNumber,
                nextUrl,
                executor,
                (nextItem, isNew) -> {
                    if (callback.isHostFinishingOrDestroyed()) {
                        return;
                    }
                    if (nextItem != null) {
                        // El episodio existe -> guardar en historial normalmente
                        // Si el episodio ya fue visto, no lo metas a Continuar Viendo
                        if (WatchedManager.isWatched(context, nextUrl)) {
                            callback.setNextEpisodeAvailable(Boolean.TRUE, nextUrl);
                            NextEpisodeValidator.removePendingForAnime(context, animeItem.getDetailUrl());
                            callback.syncNextEpisodeUi();
                            Log.d(TAG, "Continuar viendo -> siguiente ep ya visto, omitido: " + nextUrl);
                            return;
                        }
                        callback.setNextEpisodeAvailable(Boolean.TRUE, nextUrl);
                        HomeFragment.saveToHistory(context, nextItem);
                        callback.syncNextEpisodeUi();
                        // El overlay ya se activó desde startExoPlayerEndChecker al llegar al trigger
                        Log.d(TAG, "Continuar viendo -> siguiente ep disponible: " + nextUrl);
                    } else {
                        // El episodio NO existe aún (serie en emisión):
                        // - Se guardó un "pending" interno en NextEpisodeValidator
                        // - Quitar el episodio actual de "Continuar viendo" para no
                        //   mostrar contenido inaccesible
                        callback.setNextEpisodeAvailable(Boolean.FALSE, nextUrl);
                        callback.syncNextEpisodeUi();
                        ContinueWatchingHistoryManager.removeEpisodeFromHistory(context, animeItem);
                        // Ocultar overlay si estaba visible (el siguiente episodio no existe)
                        if (callback.isNextEpisodeOverlayShown()) {
                            callback.hideNextEpisodeOverlay();
                        }
                        Log.d(TAG, "Continuar viendo -> ep siguiente no disponible aún, pending guardado");
                    }
                });
    }

    public void savePendingWatchedEpisode(@NonNull String url, @Nullable String title) {
        EpisodePlaybackStorageHelper.savePendingWatchedEpisode(context, url, title);
    }

    public void checkAndMarkPendingWatchedEpisode(@Nullable String animeTitle) {
        EpisodePlaybackStorageHelper.checkAndMarkPendingWatchedEpisode(
                context,
                animeTitle != null ? animeTitle : "Anime"
        );
    }
}
