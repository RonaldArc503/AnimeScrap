package com.example.anime.models;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

/**
 * Modelo para la colección colaborativa 'catalogo_metadata' en Cloud Firestore.
 * Almacena el estado de emisión ("En emisión" / "Finalizado") y conteo de episodios
 * descubierto colaborativamente por los usuarios para minimizar peticiones a las webs.
 */
public class CatalogAnimeMetadata implements Serializable {

    private String slug;
    private String title;
    private String status; // "En emisión", "Finalizado"
    private int totalEpisodes;
    private int lastEpisodeNumber;
    private String poster;
    private String cover;
    private String episodeThumbTemplate;
    private Map<String, String> episodePreviews = new HashMap<>();
    private String source;
    private String broadcastDay; // "LUNES", "MARTES", "MIERCOLES", "JUEVES", "VIERNES", "SABADO", "DOMINGO"
    private long updatedAt;
    private String discoveredBy;

    public CatalogAnimeMetadata() {
    }

    public CatalogAnimeMetadata(String slug, String title, String status, int totalEpisodes,
                                int lastEpisodeNumber, String poster, String source) {
        this.slug = slug;
        this.title = title;
        this.status = status;
        this.totalEpisodes = totalEpisodes;
        this.lastEpisodeNumber = lastEpisodeNumber;
        this.poster = poster;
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

    public String getStatus() {
        return status != null ? status : "";
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getTotalEpisodes() {
        return totalEpisodes;
    }

    public void setTotalEpisodes(int totalEpisodes) {
        this.totalEpisodes = totalEpisodes;
    }

    public int getLastEpisodeNumber() {
        return lastEpisodeNumber;
    }

    public void setLastEpisodeNumber(int lastEpisodeNumber) {
        this.lastEpisodeNumber = lastEpisodeNumber;
    }

    public String getPoster() {
        return poster != null ? poster : "";
    }

    public void setPoster(String poster) {
        this.poster = poster;
    }

    public String getCover() {
        return cover != null ? cover : "";
    }

    public void setCover(String cover) {
        this.cover = cover;
    }

    public String getEpisodeThumbTemplate() {
        return episodeThumbTemplate != null ? episodeThumbTemplate : "";
    }

    public void setEpisodeThumbTemplate(String episodeThumbTemplate) {
        this.episodeThumbTemplate = episodeThumbTemplate;
    }

    public Map<String, String> getEpisodePreviews() {
        return episodePreviews != null ? episodePreviews : new HashMap<>();
    }

    public void setEpisodePreviews(Map<String, String> episodePreviews) {
        this.episodePreviews = episodePreviews != null ? episodePreviews : new HashMap<>();
    }

    public String getSource() {
        return source != null ? source : "";
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getBroadcastDay() {
        return broadcastDay != null ? broadcastDay : "";
    }

    public void setBroadcastDay(String broadcastDay) {
        this.broadcastDay = broadcastDay;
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

    public boolean isFinalizado() {
        String s = getStatus().toLowerCase();
        return s.contains("finalizado") || s.contains("terminado") || s.contains("concluido");
    }

    public boolean isEnEmision() {
        String s = getStatus().toLowerCase();
        return s.contains("emision") || s.contains("emisión");
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("slug", slug != null ? slug : "");
        map.put("title", title != null ? title : "");
        map.put("status", status != null ? status : "");
        map.put("totalEpisodes", totalEpisodes);
        map.put("lastEpisodeNumber", lastEpisodeNumber);
        String sharedPoster = com.example.anime.utils.ArtworkUrls.permanentOrEmpty(poster);
        String sharedCover = com.example.anime.utils.ArtworkUrls.permanentOrEmpty(cover);
        if (!sharedPoster.isEmpty()) map.put("poster", sharedPoster);
        if (!sharedCover.isEmpty()) map.put("cover", sharedCover);
        if (episodeThumbTemplate != null && !episodeThumbTemplate.isEmpty()) {
            map.put("episodeThumbTemplate", episodeThumbTemplate);
        }
        if (episodePreviews != null && !episodePreviews.isEmpty()) {
            map.put("episodePreviews", episodePreviews);
        }
        map.put("source", source != null ? source : "");
        if (broadcastDay != null && !broadcastDay.isEmpty()) {
            map.put("broadcastDay", broadcastDay);
        }
        map.put("updatedAt", updatedAt > 0 ? updatedAt : System.currentTimeMillis());
        if (discoveredBy != null && !discoveredBy.isEmpty()) {
            map.put("discoveredBy", discoveredBy);
        }
        return map;
    }
}
