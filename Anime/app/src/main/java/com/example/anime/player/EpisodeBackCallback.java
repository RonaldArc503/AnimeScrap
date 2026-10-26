package com.example.anime.player;

import androidx.activity.OnBackPressedCallback;
import java.util.function.BooleanSupplier;

/** A custom HTML fullscreen view consumes Back before the episode saves progress and exits. */
public final class EpisodeBackCallback extends OnBackPressedCallback {
    private final BooleanSupplier exitCustomFullscreen;
    private final Runnable finishWithProgress;

    public EpisodeBackCallback(BooleanSupplier exitCustomFullscreen, Runnable finishWithProgress) {
        super(true);
        this.exitCustomFullscreen = exitCustomFullscreen;
        this.finishWithProgress = finishWithProgress;
    }

    @Override public void handleOnBackPressed() {
        if (!exitCustomFullscreen.getAsBoolean()) finishWithProgress.run();
    }
}
