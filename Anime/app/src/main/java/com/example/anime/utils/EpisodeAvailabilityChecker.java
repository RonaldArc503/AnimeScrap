package com.example.anime.utils;

import android.content.Context;

import androidx.annotation.Nullable;

import com.example.anime.WatchedManager;
import com.example.anime.models.AnimeItem;

/**
 * Validador modular para comprobar disponibilidad inmediata del siguiente episodio al marcar uno como visto.
 * Extraído de HomeFragment para modularizar responsabilidades de red y estado.
 */
public final class EpisodeAvailabilityChecker {

    public interface OnNextEpisodeAvailableListener {
        void onEpisodeAvailable(AnimeItem nextItem, String cleanNextUrl);
    }

    private EpisodeAvailabilityChecker() {
        // Utility class
    }

    /**
     * Comprueba en segundo plano si el siguiente episodio del anime está disponible.
     * Si existe, invoca el listener para añadirlo a Continuar Viendo con badge de nuevo.
     * Si no existe aún, lo registra como pendiente en NextEpisodeValidator.
     */
    public static void checkNextEpisodeAvailability(
            @Nullable Context context,
            @Nullable AnimeItem item,
            @Nullable OnNextEpisodeAvailableListener listener) {

        if (context == null || item == null) return;
        String currentUrl = WatchedManager.cleanUrl(item.getDetailUrl());
        if (currentUrl.isEmpty()) return;

        String nextUrl = WatchedManager.buildNextEpisodeUrl(currentUrl);
        if (nextUrl == null || nextUrl.isEmpty()) return;

        String cleanNextUrl = WatchedManager.cleanUrl(nextUrl);
        if (cleanNextUrl.isEmpty()) return;

        int nextEpNum = WatchedManager.extractEpisodeNumber(cleanNextUrl);
        if (nextEpNum <= 0) return;

        // Si ya fue visto, omitir
        if (WatchedManager.isWatched(context, cleanNextUrl)) return;

        boolean exists = NextEpisodeValidator.checkEpisodeExists(cleanNextUrl);
        if (exists) {
            String titulo = item.getTitulo() != null ? item.getTitulo() : "";
            String fuente = item.getFuente() != null ? item.getFuente() : "";
            String imagen = item.getImagenUrl() != null ? item.getImagenUrl() : "";
            AnimeItem nextItem = new AnimeItem(titulo, "Episodio " + nextEpNum, imagen, cleanNextUrl, 0);
            if (!fuente.isEmpty()) nextItem.setFuente(fuente);
            nextItem.setNewEpisode(true);

            if (listener != null) {
                listener.onEpisodeAvailable(nextItem, cleanNextUrl);
            }
        } else {
            // Próximo episodio aún no disponible: guardar como pendiente para escaneos futuros
            NextEpisodeValidator.createPendingFromWatched(context, item, cleanNextUrl, nextEpNum);
        }
    }
}
