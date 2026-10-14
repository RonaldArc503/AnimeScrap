package com.example.anime.player;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.ContinueWatchingManager;

/**
 * Gestor visual desacoplado de pantallas de carga, animaciones de espera y feedback de reanudación.
 *
 * Responsabilidades:
 * - Animación fluida de gradiente en el overlay de carga (`loadingOverlay`).
 * - Animación pulsante de texto en el estado de carga (`tvLoadingStatus`).
 * - Ocultación y revelado de vistas de reproducción (overlay, progress bar, botón fullscreen).
 * - Mensajes y estados de error visual en la carga de servidores.
 * - Feedback visual tipo Toast de posición de reanudación formateada.
 *
 * Extraído de EpisodeDetailActivity para modularización quirúrgica segura (Fase 10).
 */
public class EpisodeVisualLoadingHelper {

    private final Context context;
    @Nullable
    private final View loadingOverlay;
    @Nullable
    private final ProgressBar progressPlayer;
    @Nullable
    private final TextView tvLoadingStatus;
    @Nullable
    private final ImageView btnFullscreen;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private GradientDrawable loadingGradient;
    private ValueAnimator gradientAnimator;
    private ObjectAnimator pulseAnimator;

    public EpisodeVisualLoadingHelper(
            @NonNull Context context,
            @Nullable View loadingOverlay,
            @Nullable ProgressBar progressPlayer,
            @Nullable TextView tvLoadingStatus,
            @Nullable ImageView btnFullscreen) {
        this.context = context.getApplicationContext();
        this.loadingOverlay = loadingOverlay;
        this.progressPlayer = progressPlayer;
        this.tvLoadingStatus = tvLoadingStatus;
        this.btnFullscreen = btnFullscreen;
    }

    public void startLoadingAnimation() {
        if (loadingOverlay == null) return;
        if (loadingGradient == null) {
            loadingGradient = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xFF000000, 0xFF0a0a0a}
            );
            loadingGradient.setShape(GradientDrawable.RECTANGLE);
            loadingOverlay.setBackground(loadingGradient);
        }
        stopLoadingAnimation();
        gradientAnimator = ValueAnimator.ofFloat(0f, 1f);
        gradientAnimator.setDuration(5000);
        gradientAnimator.setRepeatCount(ValueAnimator.INFINITE);
        gradientAnimator.setRepeatMode(ValueAnimator.REVERSE);
        gradientAnimator.addUpdateListener(anim -> {
            float f = (float) anim.getAnimatedValue();
            int top = blendColors(0xFF000000, 0xFF1a1a1a, f);
            int bot = blendColors(0xFF0a0a0a, 0xFF000000, f);
            if (loadingGradient != null) loadingGradient.setColors(new int[]{top, bot});
        });
        gradientAnimator.start();
        if (tvLoadingStatus != null) {
            pulseAnimator = ObjectAnimator.ofFloat(tvLoadingStatus, "alpha", 0.4f, 1f);
            pulseAnimator.setDuration(1200);
            pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
            pulseAnimator.setRepeatMode(ValueAnimator.REVERSE);
            pulseAnimator.start();
        }
    }

    public void stopLoadingAnimation() {
        if (gradientAnimator != null) {
            gradientAnimator.cancel();
            gradientAnimator = null;
        }
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }
        if (tvLoadingStatus != null) {
            tvLoadingStatus.setAlpha(1f);
        }
    }

    public void hideLoadingOverlay() {
        stopLoadingAnimation();
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.GONE);
        if (progressPlayer != null) progressPlayer.setVisibility(View.GONE);
        if (btnFullscreen != null) btnFullscreen.setVisibility(View.VISIBLE);
    }

    public void showLoading(@Nullable String statusText) {
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.VISIBLE);
        if (progressPlayer != null) progressPlayer.setVisibility(View.VISIBLE);
        if (tvLoadingStatus != null && statusText != null) {
            tvLoadingStatus.setText(statusText);
        }
        startLoadingAnimation();
    }

    public void showLoading(int statusResId) {
        if (context != null) {
            showLoading(context.getString(statusResId));
        } else {
            showLoading((String) null);
        }
    }

    public void showErrorState(@Nullable String errorText) {
        stopLoadingAnimation();
        if (tvLoadingStatus != null && errorText != null) {
            tvLoadingStatus.setText(errorText);
        }
        if (progressPlayer != null) progressPlayer.setVisibility(View.GONE);
        if (loadingOverlay != null) loadingOverlay.setVisibility(View.VISIBLE);
    }

    public void showErrorState(int errorResId) {
        if (context != null) {
            showErrorState(context.getString(errorResId));
        }
    }

    public void setLoadingStatus(@Nullable String statusText) {
        if (tvLoadingStatus != null && statusText != null) {
            tvLoadingStatus.setText(statusText);
        }
    }

    public void setLoadingStatus(int statusResId) {
        if (context != null && tvLoadingStatus != null) {
            tvLoadingStatus.setText(statusResId);
        }
    }

    public void showResumeFeedback(long positionMs) {
        if (context == null) return;
        mainHandler.post(() -> {
            try {
                String formatted = ContinueWatchingManager.formatTime(positionMs);
                Toast.makeText(context, "▶ Reanudando en " + formatted, Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {}
        });
    }

    public void release() {
        stopLoadingAnimation();
        mainHandler.removeCallbacksAndMessages(null);
    }

    private static int blendColors(int from, int to, float fraction) {
        int a = (from >> 24 & 0xff) + (int) (((to >> 24 & 0xff) - (from >> 24 & 0xff)) * fraction);
        int r = (from >> 16 & 0xff) + (int) (((to >> 16 & 0xff) - (from >> 16 & 0xff)) * fraction);
        int g = (from >> 8 & 0xff) + (int) (((to >> 8 & 0xff) - (from >> 8 & 0xff)) * fraction);
        int b = (from & 0xff) + (int) (((to & 0xff) - (from & 0xff)) * fraction);
        return a << 24 | r << 16 | g << 8 | b;
    }
}
