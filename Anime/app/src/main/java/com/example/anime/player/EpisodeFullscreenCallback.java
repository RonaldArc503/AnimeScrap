package com.example.anime.player;

import android.view.View;

import androidx.annotation.NonNull;

/** Conecta fullscreen con las vistas y los controles; delega solo el estado de la pantalla. */
public final class EpisodeFullscreenCallback implements EpisodeFullscreenController.FullscreenCallback {
    public interface Host {
        boolean isUltraStableWebViewMode();
        boolean isProblematicWebFullscreenServer();
        boolean isCurrentServerAlphaLike();
        boolean isActivityFinishingOrDestroyed();
        void onFullscreenChanged(boolean isFullscreen);
    }

    private final Host host;
    private final EpisodeUiInitializer.Views views;
    private final Runnable forceWebAudioUnmute;

    public EpisodeFullscreenCallback(
            @NonNull Host host,
            @NonNull EpisodeUiInitializer.Views views,
            @NonNull Runnable forceWebAudioUnmute) {
        this.host = host;
        this.views = views;
        this.forceWebAudioUnmute = forceWebAudioUnmute;
    }

    @Override
    public boolean isUltraStableWebViewMode() {
        return host.isUltraStableWebViewMode();
    }

    @Override
    public boolean isWebPlayerVisible() {
        return views.webViewPlayer != null && views.webViewPlayer.getVisibility() == View.VISIBLE;
    }

    @Override
    public boolean isProblematicWebFullscreenServer() {
        return host.isProblematicWebFullscreenServer();
    }

    @Override
    public boolean isCurrentServerAlphaLike() {
        return host.isCurrentServerAlphaLike();
    }

    @Override
    public void postWebAudioUnmute(long delayMs) {
        if (views.webViewPlayer != null) {
            views.webViewPlayer.postDelayed(forceWebAudioUnmute, delayMs);
        }
    }

    @Override
    public boolean isActivityFinishingOrDestroyed() {
        return host.isActivityFinishingOrDestroyed();
    }

    @Override
    public void onFullscreenChanged(boolean isFullscreen) {
        host.onFullscreenChanged(isFullscreen);
    }
}
