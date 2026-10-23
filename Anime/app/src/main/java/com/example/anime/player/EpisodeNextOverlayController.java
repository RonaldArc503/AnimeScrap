package com.example.anime.player;

import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;

/**
 * Controlador desacoplado para el overlay flotante de cuenta regresiva
 * hacia el siguiente episodio (estilo Netflix).
 * Extraído de EpisodeDetailActivity de manera modular y segura.
 */
public class EpisodeNextOverlayController {

    public interface PlayerAdvancingProvider {
        boolean isPlayerAdvancing();
    }

    public interface OnNextEpisodeClickListener {
        void onNextEpisodeClicked();
    }

    private final View overlayView;
    private final TextView tvLabel;
    private final TextView tvCountdown;
    private final PlayerAdvancingProvider advancingProvider;
    private final OnNextEpisodeClickListener clickListener;
    private final EpisodePlayerScheduler mainHandler;
    private boolean destroyed;

    private boolean overlayShown = false;
    private int localCountdownRemaining = -1;
    private int lastOverlayRemainingSecond = -1;
    private Runnable countdownRunnable;

    public EpisodeNextOverlayController(
            @Nullable View overlayView,
            @Nullable TextView tvLabel,
            @Nullable TextView tvCountdown,
            @Nullable PlayerAdvancingProvider advancingProvider,
            @Nullable OnNextEpisodeClickListener clickListener) {
        this(overlayView, tvLabel, tvCountdown, advancingProvider, clickListener, EpisodePlayerScheduler.mainThread());
    }

    EpisodeNextOverlayController(View overlayView, TextView tvLabel, TextView tvCountdown,
            PlayerAdvancingProvider advancingProvider, OnNextEpisodeClickListener clickListener,
            EpisodePlayerScheduler scheduler) {
        this.mainHandler = scheduler;
        this.overlayView = overlayView;
        this.tvLabel = tvLabel;
        this.tvCountdown = tvCountdown;
        this.advancingProvider = advancingProvider;
        this.clickListener = clickListener;

        if (this.overlayView != null) {
            this.overlayView.setOnClickListener(v -> {
                hide();
                if (this.clickListener != null) {
                    this.clickListener.onNextEpisodeClicked();
                }
            });
        }
    }

    public boolean isShown() {
        return overlayShown;
    }

    public int getRemainingSeconds() {
        return localCountdownRemaining;
    }

    public void show(int secondsRemaining, int currentEpisodeNumber, @Nullable String animeBaseUrl, @Nullable Boolean nextEpisodeAvailable) {
        if (destroyed) return;
        if (overlayShown || currentEpisodeNumber <= 0 || animeBaseUrl == null || animeBaseUrl.isEmpty()) return;
        if (Boolean.FALSE.equals(nextEpisodeAvailable)) return;

        overlayShown = true;
        localCountdownRemaining = secondsRemaining;
        lastOverlayRemainingSecond = secondsRemaining;

        mainHandler.post(() -> {
            if (destroyed) return;
            if (overlayView != null) {
                overlayView.setVisibility(View.VISIBLE);
                if (tvLabel != null) {
                    tvLabel.setText("Siguiente episodio");
                }
                if (tvCountdown != null) {
                    tvCountdown.setText(secondsRemaining + "s");
                }
            }
        });
        if (secondsRemaining > 0) startCountdownTicker();
    }

    public void updateCountdown(int secondsRemaining) {
        if (destroyed) return;
        if (lastOverlayRemainingSecond == secondsRemaining) return;
        lastOverlayRemainingSecond = secondsRemaining;
        mainHandler.post(() -> {
            if (destroyed) return;
            if (tvCountdown != null && overlayView != null && overlayView.getVisibility() == View.VISIBLE) {
                tvCountdown.setText(secondsRemaining + "s");
            }
        });
    }

    public void hide() {
        if (destroyed) return;
        overlayShown = false;
        localCountdownRemaining = -1;
        lastOverlayRemainingSecond = -1;
        stopCountdownTicker();
        mainHandler.post(() -> {
            if (destroyed) return;
            if (overlayView != null) {
                overlayView.setVisibility(View.GONE);
            }
        });
    }

    public void syncOverlayForRemainingMs(long remainingMs, boolean shouldShowOverlay, int currentEpisodeNumber,
                                          @Nullable String animeBaseUrl, @Nullable Boolean nextEpisodeAvailable) {
        if (destroyed) return;
        if (!shouldShowOverlay || remainingMs < 0L) {
            if (overlayShown) hide();
            return;
        }
        if (Boolean.FALSE.equals(nextEpisodeAvailable)) {
            if (overlayShown) hide();
            return;
        }
        int remainingSeconds = (int) ((remainingMs + 999L) / 1000L);
        if (!overlayShown) {
            show(remainingSeconds, currentEpisodeNumber, animeBaseUrl, nextEpisodeAvailable);
        } else {
            if (remainingSeconds == 0 || localCountdownRemaining <= 0 || Math.abs(localCountdownRemaining - remainingSeconds) > 2) {
                boolean countdownWasFinished = localCountdownRemaining <= 0;
                localCountdownRemaining = remainingSeconds;
                updateCountdown(remainingSeconds);
                if (remainingSeconds == 0) stopCountdownTicker();
                else if (countdownWasFinished) startCountdownTicker();
            }
        }
    }

    public void syncOverlayForRemainingMs(long remainingMs, int currentEpisodeNumber,
                                          @Nullable String animeBaseUrl, @Nullable Boolean nextEpisodeAvailable) {
        syncOverlayForRemainingMs(remainingMs, remainingMs >= 0L && remainingMs <= 100_000L,
                currentEpisodeNumber, animeBaseUrl, nextEpisodeAvailable);
    }

    public void startCountdownTicker() {
        if (destroyed) return;
        stopCountdownTicker();
        countdownRunnable = new Runnable() {
            @Override
            public void run() {
                if (destroyed || !overlayShown) return;
                boolean advancing = advancingProvider != null && advancingProvider.isPlayerAdvancing();
                if (advancing && localCountdownRemaining > 0) {
                    localCountdownRemaining--;
                    updateCountdown(localCountdownRemaining);
                }
                if (overlayShown && localCountdownRemaining > 0) {
                    mainHandler.postDelayed(this, 1000);
                }
            }
        };
        mainHandler.postDelayed(countdownRunnable, 1000);
    }

    public void stopCountdownTicker() {
        if (countdownRunnable != null) {
            mainHandler.remove(countdownRunnable);
            countdownRunnable = null;
        }
    }

    public void destroy() {
        destroyed = true;
        overlayShown = false;
        stopCountdownTicker();
        mainHandler.clear();
        if (overlayView != null) overlayView.setOnClickListener(null);
    }

    public void onResume(boolean isActivityPaused) {
        if (isActivityPaused) return;
        if (overlayShown && localCountdownRemaining > 0) {
            startCountdownTicker();
        }
    }
}
