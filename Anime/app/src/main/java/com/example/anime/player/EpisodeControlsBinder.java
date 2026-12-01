package com.example.anime.player;

import android.view.View;
import android.widget.ImageButton;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;

/**
 * Binder desacoplado para la vinculación de listeners y ajuste de dimensiones
 * de los controles de reproducción y navegación de episodios.
 *
 * Extraído de EpisodeDetailActivity para modularización quirúrgica segura (Fase 7).
 */
public class EpisodeControlsBinder {

    public interface ControlCallbacks {
        void onPlayPauseClicked();
        void onRewindClicked();
        void onForwardClicked();
        void onSkipOpeningClicked();
        void onLanguageSheetRequested();
        default void onVideoSettingsRequested() {}
        void onSeekToPosition(long positionMs);
        void onSeekTrackingStarted();
        void onSeekTrackingStopped();
        void onSeekProgressChanged(int progress, boolean fromUser);
        long getVideoDurationMs();
        String formatTime(long millis);
    }

    public static void bindPlaybackControls(
            @Nullable ImageButton btnPlayPause,
            @Nullable ImageButton btnRewind,
            @Nullable ImageButton btnForward,
            @Nullable View btnSkipOpening,
            @Nullable ImageButton btnSettings,
            @Nullable ImageButton btnLanguage,
            @Nullable SeekBar seekBar,
            @Nullable TextView tvCurrentTime,
            @NonNull ControlCallbacks callbacks) {

        if (btnPlayPause != null) {
            btnPlayPause.setOnClickListener(v -> callbacks.onPlayPauseClicked());
        }

        if (btnRewind != null) {
            btnRewind.setOnClickListener(v -> callbacks.onRewindClicked());
        }

        if (btnForward != null) {
            btnForward.setOnClickListener(v -> callbacks.onForwardClicked());
        }

        if (btnSkipOpening != null) {
            btnSkipOpening.setOnClickListener(v -> callbacks.onSkipOpeningClicked());
        }

        if (btnSettings != null) {
            btnSettings.setOnClickListener(v -> callbacks.onVideoSettingsRequested());
            btnSettings.setContentDescription("Configuración de video");
        }

        if (btnLanguage != null) {
            btnLanguage.setOnClickListener(v -> callbacks.onLanguageSheetRequested());
            btnLanguage.setContentDescription("Cambiar idioma de audio");
        }

        if (seekBar != null) {
            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    callbacks.onSeekProgressChanged(progress, fromUser);
                    if (fromUser) {
                        long totalMs = callbacks.getVideoDurationMs();
                        if (totalMs > 0 && tvCurrentTime != null) {
                            tvCurrentTime.setText(callbacks.formatTime(progress * totalMs / 1000L));
                        }
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar sb) {
                    callbacks.onSeekTrackingStarted();
                }

                @Override
                public void onStopTrackingTouch(SeekBar sb) {
                    finishSeekTracking(sb.getProgress(), callbacks);
                }
            });
        }
    }

    public static void unbindPlaybackControls(@NonNull EpisodeUiInitializer.Views views) {
        View[] buttons = { views.btnPlayPause, views.btnRewind, views.btnForward,
                views.btnSkipOpening, views.btnSettings, views.btnLanguage };
        for (View button : buttons) {
            if (button != null) button.setOnClickListener(null);
        }
        if (views.seekBar != null) views.seekBar.setOnSeekBarChangeListener(null);
    }

    // Sin dependencia de vistas para probar el cierre incluso sin duracion.
    static void finishSeekTracking(int progress, @NonNull ControlCallbacks callbacks) {
        try {
            long totalMs = callbacks.getVideoDurationMs();
            if (totalMs > 0) {
                callbacks.onSeekToPosition(progress * totalMs / 1000L);
            }
        } finally {
            callbacks.onSeekTrackingStopped();
        }
    }

    public static void adjustControlSizesForOrientation(
            boolean isLandscape,
            float density,
            @Nullable View btnSkipOpening,
            @Nullable View btnRewind,
            @Nullable View btnPlayPause,
            @Nullable View btnForward,
            @Nullable TextView tvCurrentTime,
            @Nullable TextView tvTotalTime) {

        if (isLandscape) {
            // Tamaños para LANDSCAPE (horizontal) - más grandes
            if (btnSkipOpening != null && btnSkipOpening.getLayoutParams() != null) {
                btnSkipOpening.getLayoutParams().width = dpToPx(54, density);
                btnSkipOpening.getLayoutParams().height = dpToPx(54, density);
                int p = dpToPx(12, density);
                btnSkipOpening.setPadding(p, p, p, p);
            }
            if (btnRewind != null && btnRewind.getLayoutParams() != null) {
                btnRewind.getLayoutParams().width = dpToPx(54, density);
                btnRewind.getLayoutParams().height = dpToPx(54, density);
                int p = dpToPx(11, density);
                btnRewind.setPadding(p, p, p, p);
            }
            if (btnPlayPause != null && btnPlayPause.getLayoutParams() != null) {
                btnPlayPause.getLayoutParams().width = dpToPx(76, density);
                btnPlayPause.getLayoutParams().height = dpToPx(76, density);
                int p = dpToPx(18, density);
                btnPlayPause.setPadding(p, p, p, p);
            }
            if (btnForward != null && btnForward.getLayoutParams() != null) {
                btnForward.getLayoutParams().width = dpToPx(54, density);
                btnForward.getLayoutParams().height = dpToPx(54, density);
                int p = dpToPx(11, density);
                btnForward.setPadding(p, p, p, p);
            }
            if (tvCurrentTime != null) tvCurrentTime.setTextSize(13);
            if (tvTotalTime != null) tvTotalTime.setTextSize(13);
        } else {
            // Tamaños para PORTRAIT (vertical) - más pequeños y proporcionados
            if (btnSkipOpening != null && btnSkipOpening.getLayoutParams() != null) {
                btnSkipOpening.getLayoutParams().width = dpToPx(40, density);
                btnSkipOpening.getLayoutParams().height = dpToPx(40, density);
                int p = dpToPx(9, density);
                btnSkipOpening.setPadding(p, p, p, p);
            }
            if (btnRewind != null && btnRewind.getLayoutParams() != null) {
                btnRewind.getLayoutParams().width = dpToPx(40, density);
                btnRewind.getLayoutParams().height = dpToPx(40, density);
                int p = dpToPx(8, density);
                btnRewind.setPadding(p, p, p, p);
            }
            if (btnPlayPause != null && btnPlayPause.getLayoutParams() != null) {
                btnPlayPause.getLayoutParams().width = dpToPx(56, density);
                btnPlayPause.getLayoutParams().height = dpToPx(56, density);
                int p = dpToPx(14, density);
                btnPlayPause.setPadding(p, p, p, p);
            }
            if (btnForward != null && btnForward.getLayoutParams() != null) {
                btnForward.getLayoutParams().width = dpToPx(40, density);
                btnForward.getLayoutParams().height = dpToPx(40, density);
                int p = dpToPx(8, density);
                btnForward.setPadding(p, p, p, p);
            }
            if (tvCurrentTime != null) tvCurrentTime.setTextSize(11);
            if (tvTotalTime != null) tvTotalTime.setTextSize(11);
        }

        if (btnSkipOpening != null) btnSkipOpening.requestLayout();
        if (btnRewind != null) btnRewind.requestLayout();
        if (btnPlayPause != null) btnPlayPause.requestLayout();
        if (btnForward != null) btnForward.requestLayout();
    }

    public static void updateFullscreenControlsVisibility(@NonNull EpisodeUiInitializer.Views views, boolean fullscreen) {
        int buttonVisibility = fullscreen ? View.VISIBLE : View.GONE;
        if (views.btnPlayerBack != null) views.btnPlayerBack.setVisibility(buttonVisibility);
        if (views.btnPlayerPrevEpisode != null) views.btnPlayerPrevEpisode.setVisibility(buttonVisibility);
        if (views.btnPlayerNextEpisode != null) views.btnPlayerNextEpisode.setVisibility(buttonVisibility);
        if (views.tvPlayerTitle != null) views.tvPlayerTitle.setVisibility(buttonVisibility);
    }

    public static void updateNavButtonsState(
            @Nullable ImageButton btnPlayerPrevEpisode,
            @Nullable MaterialButton btnPrevEpisode,
            @Nullable ImageButton btnPlayerNextEpisode,
            @Nullable MaterialButton btnNextEpisode,
            int currentEpisodeNumber,
            boolean isNextAvailable) {

        boolean hasPrev = currentEpisodeNumber > 1;
        if (btnPlayerPrevEpisode != null) {
            btnPlayerPrevEpisode.setEnabled(hasPrev);
            btnPlayerPrevEpisode.setAlpha(hasPrev ? 1.0f : 0.4f);
        }
        if (btnPrevEpisode != null) {
            btnPrevEpisode.setEnabled(hasPrev);
        }

        if (btnPlayerNextEpisode != null) {
            btnPlayerNextEpisode.setEnabled(isNextAvailable);
            btnPlayerNextEpisode.setAlpha(isNextAvailable ? 1.0f : 0.4f);
        }
        if (btnNextEpisode != null) {
            btnNextEpisode.setEnabled(isNextAvailable);
        }
    }

    private static int dpToPx(int dp, float density) {
        return (int) (dp * density);
    }
}
