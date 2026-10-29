package com.example.anime.models;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

/**
 * Modelo para la colección 'catalogo_audio' en Cloud Firestore.
 * Almacena los metadatos de audio (Dob, Sub, Dob | Sub) descubiertos colaborativamente por los usuarios.
 */
public class CatalogAudioInfo implements Serializable {

    private String slug;
    private String title;
    private String audioBadgeText; // "Dob | Sub", "Dob", "Sub"
    private boolean hasDub;
    private boolean hasSub;
    private String source; // "animeav1", "jkanime", etc.
    private long updatedAt;
    private String discoveredBy;
    private String detailUrl;
    private String poster;

    public String getDetailUrl() { return detailUrl; }
    public void setDetailUrl(String value) { detailUrl = value; }
    public String getPoster() { return poster; }
    public void setPoster(String value) { poster = value; }

    public CatalogAudioInfo() {
    }

    public CatalogAudioInfo(String slug, String title, String audioBadgeText, boolean hasDub, boolean hasSub, String source) {
        this.slug = slug;
        this.title = title;
        this.audioBadgeText = audioBadgeText;
        this.hasDub = hasDub;
        this.hasSub = hasSub;
        this.source = source;
        this.updatedAt = System.currentTimeMillis();
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getAudioBadgeText() {
        return audioBadgeText;
    }

    public void setAudioBadgeText(String audioBadgeText) {
        this.audioBadgeText = audioBadgeText;
    }

    public boolean isHasDub() {
        return hasDub;
    }

    public void setHasDub(boolean hasDub) {
        this.hasDub = hasDub;
    }

    public boolean isHasSub() {
        return hasSub;
    }

    public void setHasSub(boolean hasSub) {
        this.hasSub = hasSub;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getDiscoveredBy() {
        return discoveredBy;
    }

    public void setDiscoveredBy(String discoveredBy) {
        this.discoveredBy = discoveredBy;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("slug", slug != null ? slug : "");
        map.put("title", title != null ? title : "");
        map.put("audioBadgeText", audioBadgeText != null ? audioBadgeText : "Sub");
        map.put("hasDub", hasDub);
        map.put("hasSub", hasSub);
        map.put("source", source != null ? source : "");
        String safeUrl = com.example.anime.home.DubbedCatalogCards.safeDetailUrl(detailUrl);
        String safePoster = com.example.anime.utils.ArtworkUrls.permanentOrEmpty(poster);
        if (!safeUrl.isEmpty()) map.put("detailUrl", safeUrl);
        if (!safePoster.isEmpty()) map.put("poster", safePoster);
        map.put("updatedAt", updatedAt > 0 ? updatedAt : System.currentTimeMillis());
        if (discoveredBy != null && !discoveredBy.isEmpty()) {
            map.put("discoveredBy", discoveredBy);
        }
        return map;
    }
}
