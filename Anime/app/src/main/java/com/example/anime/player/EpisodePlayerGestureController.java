package com.example.anime.player;

import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Controlador desacoplado de gestos táctiles del reproductor:
 * - Tap central inmediato; tap lateral confirmado para no mostrar controles durante seek.
 * - Detección de doble tap en los tercios de la pantalla (retroceso 10s izquierda, avance 10s derecha, play/pause centro).
 * - Animación visual de feedback para adelantar/retroceder.
 * - Bloqueo de gestos multitáctiles (evita zoom accidental con 2 dedos en WebView y player).
 *
 * Extraído de EpisodeDetailActivity para modularización quirúrgica segura (Fase 6).
 */
public class EpisodePlayerGestureController {

    private static final long DOUBLE_TAP_TIMEOUT_MS = 300L;

    public interface GestureListener {
        void onSingleTapToggleControls();
        void onSingleTapHideControlsImmediate();
        boolean areControlsVisible();
        void onDoubleTapSeek(long millis, boolean forward);
        void onDoubleTapTogglePlayPause();
    }

    private final View playerContainer;
    private final View playerTouchOverlay;
    private final View customControlsContainer;
    private final ImageView ivSeekFeedbackLeft;
    private final ImageView ivSeekFeedbackRight;
    private final GestureListener listener;
    private final EpisodePlayerScheduler mainHandler;
    private Runnable pendingSingleTap;
    private boolean destroyed;
    private final float density;

    private float touchDownX = 0f;
    private float touchDownY = 0f;
    private long touchDownTime = 0L;
    private boolean isPotentialTap = false;
    private boolean hasPreviousTap = false;
    private long lastTapTime = 0L;
    private float lastTapX = 0f;
    private float lastTapY = 0f;

    public EpisodePlayerGestureController(
            @Nullable View playerContainer,
            @Nullable View playerTouchOverlay,
            @Nullable View customControlsContainer,
            @Nullable ImageView ivSeekFeedbackLeft,
            @Nullable ImageView ivSeekFeedbackRight,
            @NonNull GestureListener listener) {
        this(playerContainer, playerTouchOverlay, customControlsContainer, ivSeekFeedbackLeft,
                ivSeekFeedbackRight, listener, EpisodePlayerScheduler.mainThread());
    }

    EpisodePlayerGestureController(View playerContainer, View playerTouchOverlay,
            View customControlsContainer, ImageView ivSeekFeedbackLeft, ImageView ivSeekFeedbackRight,
            GestureListener listener, EpisodePlayerScheduler scheduler) {
        this.mainHandler = scheduler;
        this.playerContainer = playerContainer;
        this.playerTouchOverlay = playerTouchOverlay;
        this.customControlsContainer = customControlsContainer;
        this.ivSeekFeedbackLeft = ivSeekFeedbackLeft;
        this.ivSeekFeedbackRight = ivSeekFeedbackRight;
        this.listener = listener;
        this.density = (playerContainer != null && playerContainer.getContext() != null)
                ? playerContainer.getContext().getResources().getDisplayMetrics().density
                : 1.0f;
    }

    public void setupTouchListeners() {
        View.OnTouchListener touchListener = (v, event) -> handleTouch(v, event);

        if (playerTouchOverlay != null) {
            playerTouchOverlay.setOnTouchListener(touchListener);
            playerTouchOverlay.setClickable(true);
            playerTouchOverlay.setFocusable(true);
        }

        if (customControlsContainer != null) {
            customControlsContainer.setOnTouchListener(touchListener);
            customControlsContainer.setClickable(true);
            customControlsContainer.setFocusable(true);
            if (customControlsContainer instanceof EpisodePlayerControlsLayout) {
                ((EpisodePlayerControlsLayout) customControlsContainer)
                        .setDoubleTapInterceptor(this::shouldInterceptDoubleTap);
            }
        }
    }

    private boolean shouldInterceptDoubleTap(MotionEvent event) {
        return shouldInterceptDoubleTap(event.getActionMasked(), event.getPointerCount(),
                event.getX(), event.getY(), SystemClock.uptimeMillis());
    }

    // El tap central puede revelar botones antes del segundo toque del gesto.
    boolean shouldInterceptDoubleTap(int action, int pointerCount, float x, float y, long now) {
        return !destroyed && action == MotionEvent.ACTION_DOWN && pointerCount == 1
                && isDoubleTapCandidate(x, y, now);
    }

    private boolean isDoubleTapCandidate(float x, float y, long now) {
        long elapsed = now - lastTapTime;
        return hasPreviousTap && elapsed >= 0 && elapsed < DOUBLE_TAP_TIMEOUT_MS
                && Math.abs(x - lastTapX) <= dpToPx(45)
                && Math.abs(y - lastTapY) <= dpToPx(45);
    }

    public boolean handleTouch(View v, MotionEvent event) {
        return handleTouch(event.getActionMasked(), event.getPointerCount(), event.getX(), event.getY(),
                SystemClock.uptimeMillis(), playerContainer != null ? playerContainer.getWidth() : 0);
    }

    // La misma maquina de gestos, con entrada determinista para pruebas sin MotionEvent.
    boolean handleTouch(int action, int pointerCount, float x, float y, long now, int width) {
        if (destroyed) return true;
        if (pointerCount > 1) {
            cancelPendingSingleTap();
            return true; // Bloqueo total de zoom con dos dedos en WebView y player
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                touchDownX = x;
                touchDownY = y;
                touchDownTime = now;
                isPotentialTap = true;
                if (isDoubleTapCandidate(x, y, now)) cancelPendingControlsReveal();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (isPotentialTap) {
                    float dx = Math.abs(x - touchDownX);
                    float dy = Math.abs(y - touchDownY);
                    if (dx > dpToPx(24) || dy > dpToPx(24)) {
                        cancelPendingSingleTap();
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (isPotentialTap) {
                    long duration = now - touchDownTime;
                    float dx = Math.abs(x - touchDownX);
                    float dy = Math.abs(y - touchDownY);

                    if (duration < 500 && dx <= dpToPx(24) && dy <= dpToPx(24)) {
                        boolean isDoubleTap = isDoubleTapCandidate(x, y, now);

                        if (isDoubleTap) {
                            cancelPendingControlsReveal();
                            hasPreviousTap = false;
                            if (width > 0 && x < width / 3f) {
                                if (listener != null) {
                                    listener.onSingleTapHideControlsImmediate();
                                    listener.onDoubleTapSeek(-10000L, false);
                                }
                                showSeekFeedback(false);
                            } else if (width > 0 && x > 2 * width / 3f) {
                                if (listener != null) {
                                    listener.onSingleTapHideControlsImmediate();
                                    listener.onDoubleTapSeek(10000L, true);
                                }
                                showSeekFeedback(true);
                            } else {
                                if (listener != null) {
                                    listener.onSingleTapHideControlsImmediate();
                                    listener.onDoubleTapTogglePlayPause();
                                }
                            }
                        } else {
                            cancelPendingControlsReveal();
                            lastTapTime = now;
                            lastTapX = x;
                            lastTapY = y;
                            hasPreviousTap = true;

                            boolean areControlsVisible = listener != null && listener.areControlsVisible();

                            if (areControlsVisible) {
                                if (listener != null) listener.onSingleTapHideControlsImmediate();
                            } else if (width > 0 && (x < width / 3f || x > 2 * width / 3f)) {
                                scheduleControlsReveal();
                            } else {
                                if (listener != null) listener.onSingleTapToggleControls();
                            }
                        }
                    } else {
                        cancelPendingSingleTap();
                    }
                }
                isPotentialTap = false;
                return true;

            case MotionEvent.ACTION_CANCEL:
                cancelPendingSingleTap();
                return true;
        }
        return true;
    }

    public void showSeekFeedback(boolean forward) {
        if (destroyed) return;
        ImageView target = forward ? ivSeekFeedbackRight : ivSeekFeedbackLeft;
        if (target == null) return;
        target.animate().cancel();
        target.setVisibility(View.VISIBLE);
        target.setAlpha(0f);
        target.setScaleX(0.82f);
        target.setScaleY(0.82f);
        target.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(110)
                .withEndAction(() -> target.animate()
                        .alpha(0f)
                        .setDuration(180)
                        .withEndAction(() -> target.setVisibility(View.GONE))
                        .start())
                .start();
    }

    public void cancelPendingSingleTap() {
        cancelPendingControlsReveal();
        isPotentialTap = false;
        hasPreviousTap = false;
        lastTapTime = 0L;
    }

    private void cancelPendingControlsReveal() {
        if (pendingSingleTap != null) {
            mainHandler.remove(pendingSingleTap);
            pendingSingleTap = null;
        }
    }

    private void scheduleControlsReveal() {
        pendingSingleTap = new Runnable() {
            @Override public void run() {
                if (destroyed || pendingSingleTap != this) return;
                pendingSingleTap = null;
                hasPreviousTap = false;
                if (listener != null && !listener.areControlsVisible()) {
                    listener.onSingleTapToggleControls();
                }
            }
        };
        mainHandler.postDelayed(pendingSingleTap, DOUBLE_TAP_TIMEOUT_MS);
    }

    public void destroy() {
        destroyed = true;
        cancelPendingSingleTap();
        mainHandler.clear();
        if (playerTouchOverlay != null) playerTouchOverlay.setOnTouchListener(null);
        if (customControlsContainer != null) {
            customControlsContainer.setOnTouchListener(null);
            if (customControlsContainer instanceof EpisodePlayerControlsLayout) {
                ((EpisodePlayerControlsLayout) customControlsContainer).setDoubleTapInterceptor(null);
            }
        }
        if (ivSeekFeedbackLeft != null) ivSeekFeedbackLeft.animate().cancel();
        if (ivSeekFeedbackRight != null) ivSeekFeedbackRight.animate().cancel();
    }

    private int dpToPx(int dp) {
        return (int) (dp * density);
    }
}
