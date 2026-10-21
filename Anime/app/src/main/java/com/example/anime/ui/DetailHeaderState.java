package com.example.anime.ui;

/** Usa posiciones visibles, no un scrollY fijo: el título puede ocupar varias líneas. */
public final class DetailHeaderState {
    private boolean titleVisible;

    public boolean updateTitle(int originalTitleBottom, int headerBottom, int hysteresis) {
        if (!titleVisible && originalTitleBottom <= headerBottom) titleVisible = true;
        else if (titleVisible && originalTitleBottom > headerBottom + hysteresis) titleVisible = false;
        return titleVisible;
    }

    public static float surfaceProgress(int bannerBottom, int headerBottom, int fadeDistance) {
        return Math.max(0f, Math.min(1f,
                (headerBottom + Math.max(1, fadeDistance) - bannerBottom) / (float) Math.max(1, fadeDistance)));
    }
}
