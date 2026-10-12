package com.example.anime.models;

import androidx.annotation.DrawableRes;

import java.io.Serializable;

/**
 * Representa una tarjeta de género visual para el explorador 2x de búsqueda.
 */
public class GenreCardItem implements Serializable {

    private final String displayName;
    private final String slug;
    private final String bannerUrl;
    @DrawableRes
    private final int iconRes;
    private final int accentColor;

    public GenreCardItem(String displayName, String slug, String bannerUrl, @DrawableRes int iconRes, int accentColor) {
        this.displayName = displayName;
        this.slug = slug;
        this.bannerUrl = bannerUrl;
        this.iconRes = iconRes;
        this.accentColor = accentColor;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getSlug() {
        return slug;
    }

    public String getBannerUrl() {
        return bannerUrl;
    }

    @DrawableRes
    public int getIconRes() {
        return iconRes;
    }

    public int getAccentColor() {
        return accentColor;
    }
}
