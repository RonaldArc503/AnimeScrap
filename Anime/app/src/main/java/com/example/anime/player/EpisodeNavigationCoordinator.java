package com.example.anime.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.AnimeApp;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.NextEpisodeValidator;
import com.example.anime.utils.PlaybackConstants;

/**
 * Coordinador desacoplado de navegación y verificación de disponibilidad de episodios:
 * - Detección de disponibilidad del siguiente episodio en segundo plano.
 * - Sincronización visual de botones de navegación (Prev / Next en barra y player controls).
 * - Avance automático o manual con verificación de umbral del 90%.
 * - Manejo de retorno a origen tras el episodio final.
 *
 * Extraído de EpisodeDetailActivity para modularización quirúrgica segura (Fase 15).
 */
public class EpisodeNavigationCoordinator {

    public interface Callback {
        boolean isHostFinishing();
        boolean isHostDestroyed();
        int getCurrentEpisodeNumber();
        String getAnimeBaseUrl();
        @Nullable AnimeItem getAnimeItem();
        String buildEpisodeUrl(int episodeNumber);
        boolean isEpisodeMarkedWatched();
        long getPlaybackDurationMs();
        long getPlaybackCurrentPositionMs();
        void savePendingWatchedEpisode(String url, String title);
        void markCurrentEpisodeWatched();
        void saveCurrentProgressSnapshot();
        void hideNextEpisodeOverlay();
        void onNavigateToEpisode(int episodeNumber);
        void onReturnToOrigin();
    }

    private final Context context;
    private final Callback callback;
    private final EpisodeUiInitializer.Views views;
    private final Handler mainHandler;

    @Nullable private Boolean nextEpisodeAvailable = null;
    @NonNull private String nextEpisodeAvailabilityUrl = "";
    private boolean nextEpisodeAvailabilityCheckInFlight = false;
    private boolean autoNextTriggered = false;
    private boolean finalEpisodeReturnTriggered = false;

    public EpisodeNavigationCoordinator(
            @NonNull Context context,
            @NonNull Callback callback,
            @NonNull EpisodeUiInitializer.Views views) {
        this.context = context;
        this.callback = callback;
        this.views = views;
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public void setupEpisodeNavButtons() {
        int currentEpisodeNumber = callback.getCurrentEpisodeNumber();
        String animeBaseUrl = callback.getAnimeBaseUrl();

        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) {
            if (views.btnPrevEpisode != null) { views.btnPrevEpisode.setEnabled(false); views.btnPrevEpisode.setAlpha(0.4f); }
            if (views.btnPlayerPrevEpisode != null) { views.btnPlayerPrevEpisode.setEnabled(false); views.btnPlayerPrevEpisode.setAlpha(0.4f); }
            nextEpisodeAvailable = Boolean.FALSE;
            nextEpisodeAvailabilityUrl = "";
            nextEpisodeAvailabilityCheckInFlight = false;
            syncNextEpisodeUi();
            return;
        }

        if (views.btnPrevEpisode != null) {
            boolean hasPrev = currentEpisodeNumber > 1;
            views.btnPrevEpisode.setEnabled(hasPrev);
            views.btnPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
            views.btnPrevEpisode.setOnClickListener(v -> {
                if (hasPrev) callback.onNavigateToEpisode(currentEpisodeNumber - 1);
            });
            if (views.btnPlayerPrevEpisode != null) {
                views.btnPlayerPrevEpisode.setEnabled(hasPrev);
                views.btnPlayerPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
            }
        }
        if (views.btnPlayerPrevEpisode != null) {
            boolean hasPrev = currentEpisodeNumber > 1;
            views.btnPlayerPrevEpisode.setOnClickListener(v -> {
                if (hasPrev) callback.onNavigateToEpisode(currentEpisodeNumber - 1);
            });
        }
        if (views.btnNextEpisode != null) {
            views.btnNextEpisode.setOnClickListener(v -> checkAndNavigateNext(false));
        }
        if (views.btnPlayerNextEpisode != null) {
            views.btnPlayerNextEpisode.setOnClickListener(v -> checkAndNavigateNext(false));
        }
        requestNextEpisodeAvailabilityCheck();
        syncNextEpisodeUi();
    }

    public void checkAndNavigateNext(boolean isAutomatic) {
        int currentEpisodeNumber = callback.getCurrentEpisodeNumber();
        String animeBaseUrl = callback.getAnimeBaseUrl();

        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()
                || callback.isHostDestroyed() || callback.isHostFinishing()) {
            return;
        }

        if (!isAutomatic && nextEpisodeAvailable == null) {
            Toast.makeText(context, "Verificando disponibilidad...", Toast.LENGTH_SHORT).show();
            return;
        }

        // --- Lógica 85% para salto manual ---
        if (!isAutomatic && !callback.isEpisodeMarkedWatched()) {
            AnimeItem animeItem = callback.getAnimeItem();
            if (animeItem != null) {
                long duration = callback.getPlaybackDurationMs();
                long current = callback.getPlaybackCurrentPositionMs();
                if (duration > 0 && current > 0) {
                    float progressPercent = (float) current / duration;
                    if (progressPercent >= PlaybackConstants.MANUAL_NEXT_PENDING_PERCENTAGE) {
                        callback.savePendingWatchedEpisode(animeItem.getDetailUrl(), animeItem.getTitulo());
                    }
                }
            }
        }
        // -------------------------------------------

        if (isAutomatic) {
            callback.markCurrentEpisodeWatched(); // idempotente por el flag episodeMarkedWatched
        }

        int nextEp = currentEpisodeNumber + 1;
        String nextUrl = callback.buildEpisodeUrl(nextEp);

        if (Boolean.FALSE.equals(nextEpisodeAvailable) && nextUrl.equals(nextEpisodeAvailabilityUrl)) {
            callback.hideNextEpisodeOverlay();
            if (isAutomatic) {
                returnToOriginAfterFinalEpisode();
            } else {
                Toast.makeText(context, "No hay episodio siguiente disponible", Toast.LENGTH_SHORT).show();
            }
            return;
        }

        if (Boolean.TRUE.equals(nextEpisodeAvailable) && nextUrl.equals(nextEpisodeAvailabilityUrl)) {
            callback.onNavigateToEpisode(nextEp);
            return;
        }

        AnimeApp.APP_IO.execute(() -> {
            boolean exists = false;
            for (int retry = 0; retry < (isAutomatic ? 3 : 1); retry++) {
                exists = NextEpisodeValidator.checkEpisodeExists(nextUrl);
                if (exists) break;
                if (retry < 2) {
                    try { Thread.sleep(2000); } catch (InterruptedException ignored) {}
                }
            }
            final boolean finalExists = exists;
            mainHandler.post(() -> {
                if (callback.isHostFinishing() || callback.isHostDestroyed()) return;
                nextEpisodeAvailabilityCheckInFlight = false;
                nextEpisodeAvailabilityUrl = nextUrl;
                nextEpisodeAvailable = finalExists;
                syncNextEpisodeUi();
                if (finalExists) {
                    callback.onNavigateToEpisode(nextEp);
                } else {
                    callback.hideNextEpisodeOverlay();
                    if (isAutomatic) {
                        returnToOriginAfterFinalEpisode();
                    } else {
                        Toast.makeText(context, "No hay episodio siguiente disponible", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        });
    }

    public void requestNextEpisodeAvailabilityCheck() {
        int currentEpisodeNumber = callback.getCurrentEpisodeNumber();
        String animeBaseUrl = callback.getAnimeBaseUrl();

        if (currentEpisodeNumber <= 0 || animeBaseUrl.isEmpty()) {
            nextEpisodeAvailable = Boolean.FALSE;
            nextEpisodeAvailabilityUrl = "";
            nextEpisodeAvailabilityCheckInFlight = false;
            syncNextEpisodeUi();
            return;
        }

        String nextUrl = callback.buildEpisodeUrl(currentEpisodeNumber + 1);
        if (nextUrl == null || nextUrl.isEmpty()) {
            nextEpisodeAvailable = Boolean.FALSE;
            nextEpisodeAvailabilityUrl = "";
            nextEpisodeAvailabilityCheckInFlight = false;
            syncNextEpisodeUi();
            return;
        }

        if (nextUrl.equals(nextEpisodeAvailabilityUrl) && nextEpisodeAvailable != null) {
            syncNextEpisodeUi();
            return;
        }

        if (nextEpisodeAvailabilityCheckInFlight && nextUrl.equals(nextEpisodeAvailabilityUrl)) {
            return;
        }

        nextEpisodeAvailabilityUrl = nextUrl;
        nextEpisodeAvailable = null;
        nextEpisodeAvailabilityCheckInFlight = true;
        syncNextEpisodeUi();

        AnimeApp.APP_IO.execute(() -> {
            boolean exists = NextEpisodeValidator.checkEpisodeExists(nextUrl);
            mainHandler.post(() -> {
                if (callback.isHostFinishing() || callback.isHostDestroyed()) return;
                int currentEp = callback.getCurrentEpisodeNumber();
                String currentBase = callback.getAnimeBaseUrl();
                String currentExpected = (currentEp > 0 && !currentBase.isEmpty())
                        ? callback.buildEpisodeUrl(currentEp + 1)
                        : "";
                if (!nextUrl.equals(currentExpected)) {
                    return;
                }
                nextEpisodeAvailabilityCheckInFlight = false;
                nextEpisodeAvailabilityUrl = nextUrl;
                nextEpisodeAvailable = exists;
                AnimeItem animeItem = callback.getAnimeItem();
                if (exists && animeItem != null) {
                    NextEpisodeValidator.removePendingForEpisodeUrl(context, nextUrl);
                    NextEpisodeValidator.removePendingForAnime(context, animeItem.getDetailUrl());
                }
                syncNextEpisodeUi();
            });
        });
    }

    public void returnToOriginAfterFinalEpisode() {
        if (finalEpisodeReturnTriggered || callback.isHostFinishing() || callback.isHostDestroyed()) return;
        finalEpisodeReturnTriggered = true;
        autoNextTriggered = true;
        callback.hideNextEpisodeOverlay();
        callback.markCurrentEpisodeWatched();
        callback.saveCurrentProgressSnapshot();
        Toast.makeText(context, "No hay mas episodios disponibles", Toast.LENGTH_SHORT).show();
        callback.onReturnToOrigin();
    }

    public void syncNextEpisodeUi() {
        mainHandler.post(() -> {
            if (callback.isHostFinishing() || callback.isHostDestroyed()) return;
            boolean showNext = isNextEpisodeKnownAvailable();
            EpisodeControlsBinder.updateNavButtonsState(
                    views.btnPlayerPrevEpisode,
                    views.btnPrevEpisode,
                    views.btnPlayerNextEpisode,
                    views.btnNextEpisode,
                    callback.getCurrentEpisodeNumber(),
                    showNext
            );
            if (views.btnNextEpisode != null) {
                views.btnNextEpisode.setVisibility(View.VISIBLE);
                views.btnNextEpisode.setText("Siguiente");
            }
            if (views.btnPlayerNextEpisode != null) {
                views.btnPlayerNextEpisode.setVisibility(View.VISIBLE);
            }
            if (Boolean.FALSE.equals(nextEpisodeAvailable)) {
                callback.hideNextEpisodeOverlay();
            }
        });
    }

    public void updatePlayerNavControlsVisibility() {
        int currentEpisodeNumber = callback.getCurrentEpisodeNumber();
        if (views.btnPlayerPrevEpisode != null) {
            views.btnPlayerPrevEpisode.setVisibility(View.VISIBLE);
            boolean hasPrev = currentEpisodeNumber > 1;
            views.btnPlayerPrevEpisode.setEnabled(hasPrev);
            views.btnPlayerPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
        }
        if (views.btnPlayerNextEpisode != null) {
            views.btnPlayerNextEpisode.setVisibility(View.VISIBLE);
            boolean showNext = isNextEpisodeKnownAvailable();
            views.btnPlayerNextEpisode.setEnabled(showNext);
            views.btnPlayerNextEpisode.setAlpha(showNext ? 1.0f : 0.4f);
        }
    }

    @Nullable
    public Boolean getNextEpisodeAvailable() {
        return nextEpisodeAvailable;
    }

    public void setNextEpisodeAvailable(@Nullable Boolean available, @NonNull String url) {
        this.nextEpisodeAvailable = available;
        this.nextEpisodeAvailabilityUrl = url;
        syncNextEpisodeUi();
    }

    public boolean isNextEpisodeKnownAvailable() {
        return Boolean.TRUE.equals(nextEpisodeAvailable);
    }

    public boolean isAutoNextTriggered() {
        return autoNextTriggered;
    }

    public void setAutoNextTriggered(boolean autoNextTriggered) {
        this.autoNextTriggered = autoNextTriggered;
    }

    public boolean isFinalEpisodeReturnTriggered() {
        return finalEpisodeReturnTriggered;
    }

    public void resetNavigationState() {
        this.autoNextTriggered = false;
        this.finalEpisodeReturnTriggered = false;
        this.nextEpisodeAvailable = null;
        this.nextEpisodeAvailabilityUrl = "";
        this.nextEpisodeAvailabilityCheckInFlight = false;
    }
}
