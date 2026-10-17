package com.example.anime.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Coordina marcado y fin de episodios WebView conservando el despacho al hilo principal. */
public final class EpisodeWebEndActions {
    private final Consumer<Runnable> postToMain;
    private final Supplier<EpisodeNavigationCoordinator> navigation;
    private final Supplier<EpisodeWatchedStateCoordinator> watched;
    private final EpisodeNextOverlayController overlay;

    public EpisodeWebEndActions(
            @NonNull Consumer<Runnable> postToMain,
            @NonNull Supplier<EpisodeNavigationCoordinator> navigation,
            @NonNull Supplier<EpisodeWatchedStateCoordinator> watched,
            @Nullable EpisodeNextOverlayController overlay) {
        this.postToMain = postToMain;
        this.navigation = navigation;
        this.watched = watched;
        this.overlay = overlay;
    }

    public boolean isAutoNextTriggered() {
        EpisodeNavigationCoordinator current = navigation.get();
        return current != null && current.isAutoNextTriggered();
    }

    @Nullable
    public Boolean getNextEpisodeAvailable() {
        EpisodeNavigationCoordinator current = navigation.get();
        return current != null ? current.getNextEpisodeAvailable() : null;
    }

    public void markEpisodeWatched() {
        postToMain.accept(() -> {
            EpisodeWatchedStateCoordinator current = watched.get();
            if (current != null) current.markCurrentEpisodeWatched();
        });
    }

    public void triggerAutoNext() {
        EpisodeNavigationCoordinator current = navigation.get();
        if (current != null) current.setAutoNextTriggered(true);
        postToMain.accept(() -> {
            if (overlay != null) overlay.hide();
            EpisodeNavigationCoordinator active = navigation.get();
            if (active != null) active.checkAndNavigateNext(true);
        });
    }

    public void returnToOriginAfterFinalEpisode() {
        postToMain.accept(() -> {
            EpisodeNavigationCoordinator current = navigation.get();
            if (current != null) current.returnToOriginAfterFinalEpisode();
        });
    }
}
