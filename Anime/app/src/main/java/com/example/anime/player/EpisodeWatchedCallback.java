package com.example.anime.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.models.AnimeItem;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Conecta el estado de episodios vistos con navegacion y overlay, sin depender de la Activity. */
public final class EpisodeWatchedCallback implements EpisodeWatchedStateCoordinator.Callback {
    private final BooleanSupplier hostUnavailable;
    private final Supplier<AnimeItem> currentItem;
    private final IntSupplier currentEpisodeNumber;
    private final EpisodeNavigationCoordinator navigation;
    private final EpisodeNextOverlayController nextOverlay;

    public EpisodeWatchedCallback(
            @NonNull BooleanSupplier hostUnavailable,
            @NonNull Supplier<AnimeItem> currentItem,
            @NonNull IntSupplier currentEpisodeNumber,
            @Nullable EpisodeNavigationCoordinator navigation,
            @Nullable EpisodeNextOverlayController nextOverlay) {
        this.hostUnavailable = hostUnavailable;
        this.currentItem = currentItem;
        this.currentEpisodeNumber = currentEpisodeNumber;
        this.navigation = navigation;
        this.nextOverlay = nextOverlay;
    }

    @Override
    public boolean isHostFinishingOrDestroyed() {
        return hostUnavailable.getAsBoolean();
    }

    @Nullable
    @Override
    public AnimeItem getAnimeItem() {
        return currentItem.get();
    }

    @Override
    public int getCurrentEpisodeNumber() {
        return currentEpisodeNumber.getAsInt();
    }

    @Override
    public void setNextEpisodeAvailable(@Nullable Boolean available, @NonNull String nextUrl) {
        if (navigation != null) {
            navigation.setNextEpisodeAvailable(available, nextUrl);
        }
    }

    @Override
    public void syncNextEpisodeUi() {
        if (navigation != null) {
            navigation.syncNextEpisodeUi();
        }
    }

    @Override
    public boolean isNextEpisodeOverlayShown() {
        return nextOverlay != null && nextOverlay.isShown();
    }

    @Override
    public void hideNextEpisodeOverlay() {
        if (nextOverlay != null) {
            nextOverlay.hide();
        }
    }
}
