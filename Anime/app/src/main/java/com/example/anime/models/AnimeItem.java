package com.example.anime.models;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Modelo que representa un item de anime (episodio reciente o resultado de búsqueda).
 *
 * ADVERTENCIA LEGAL:
 * Uso personal y educativo únicamente. No redistribuir.
 * Respeta los términos de servicio de jkanime.net.
 */
public class AnimeItem implements Serializable {
    private long replayStartedAt;

    public long getReplayStartedAt() { return replayStartedAt; }
    public void setReplayStartedAt(long replayStartedAt) { this.replayStartedAt = replayStartedAt; }
    // Preserve serialized navigation items from the version before catalog provenance was added.
    private static final long serialVersionUID = -7370284757304459870L;

    // 0=Lunes, 1=Martes, ..., 6=Domingo
    private int dayOfWeek = 0;

    /** true = serie de anime completa, false = episodio individual */
    private boolean isAnime = false;

    /** true = tiene audio en español latino */
    private boolean hasLatino = false;

    private String titulo;
    private String episodio;
    private String imagenUrl;
    /** Episode screenshot, kept separate from the anime poster in playback history. */
    private String episodeThumbnailUrl;
    private String animePosterUrl;
    private String kitsuAnimeId;
    /** Banner panoramico independiente del poster y de la captura de episodio. */
    private String animeBannerUrl;
    private String detailUrl;
    private String sinopsis;
    private String catalogMetadataSource;
    public String getCatalogMetadataSource() { return catalogMetadataSource == null ? "" : catalogMetadataSource; }
    public void setCatalogMetadataSource(String value) { catalogMetadataSource = value; }
    
    /** true = anime doblado de latinoyt.com */
    private boolean isDublado = false;

    // Indica que este item corresponde a un episodio reciÃ©n lanzado (badge "Nuevo")
    // No se persiste en disco: se recalcula al detectar el pending disponible.
    private transient boolean isNewEpisode = false;
    
    /** Fuente del anime: "jkanime" o "latinoyt" */
    private String fuente = "jkanime";
    
    /** URLs de temporadas adicionales del mismo anime (para evitar duplicados en búsqueda) */
    private List<String> seasonUrls = new ArrayList<>();

    private long progressMs = 0L;
    private long durationMs = 0L;
    private long lastWatchedAt = 0L;
    private long newEpisodeDetectedAt = 0L;

    public AnimeItem() {
    }

    public AnimeItem(String titulo, String episodio, String imagenUrl, String detailUrl, int dayOfWeek) {
        this.titulo = titulo;
        this.episodio = episodio;
        this.imagenUrl = imagenUrl;
        this.detailUrl = detailUrl;
        this.dayOfWeek = dayOfWeek;
    }
    public int getDayOfWeek() {
        return dayOfWeek;
    }

    public void setDayOfWeek(int dayOfWeek) {
        this.dayOfWeek = dayOfWeek;
    }

    public boolean isAnime() {
        return isAnime;
    }

    public void setAnime(boolean anime) {
        isAnime = anime;
    }

    public boolean isHasLatino() {
        return hasLatino;
    }

    public void setHasLatino(boolean hasLatino) {
        this.hasLatino = hasLatino;
    }

    // ================== Getters y Setters ==================

    public String getTitulo() {
        return titulo;
    }

    public void setTitulo(String titulo) {
        this.titulo = titulo;
    }

    public String getEpisodio() {
        return episodio;
    }

    public void setEpisodio(String episodio) {
        this.episodio = episodio;
    }

    public String getImagenUrl() {
        return imagenUrl;
    }

    public void setImagenUrl(String imagenUrl) {
        this.imagenUrl = imagenUrl;
    }

    public String getEpisodeThumbnailUrl() { return episodeThumbnailUrl; }
    public void setEpisodeThumbnailUrl(String value) { episodeThumbnailUrl = value; }
    public String getAnimePosterUrl() { return animePosterUrl; }
    public void setAnimePosterUrl(String value) { animePosterUrl = value; }
    public String getKitsuAnimeId() { return kitsuAnimeId == null ? "" : kitsuAnimeId; }
    public void setKitsuAnimeId(String value) { kitsuAnimeId = value; }
    public String getAnimeBannerUrl() { return animeBannerUrl; }
    public void setAnimeBannerUrl(String value) { animeBannerUrl = value; }

    public String getPreviewUrl() { return episodeThumbnailUrl; }
    public void setPreviewUrl(String value) { episodeThumbnailUrl = value; }
    public String getPosterUrl() { return animePosterUrl; }
    public void setPosterUrl(String value) { animePosterUrl = value; }

    public long getNewEpisodeDetectedAt() { return newEpisodeDetectedAt; }
    public void setNewEpisodeDetectedAt(long timestamp) { this.newEpisodeDetectedAt = timestamp; }

    public String getEffectiveImageUrl() {
        if (episodeThumbnailUrl != null && !episodeThumbnailUrl.trim().isEmpty()
                && !episodeThumbnailUrl.trim().equalsIgnoreCase("null")
                && !episodeThumbnailUrl.trim().equalsIgnoreCase("undefined")) {
            return episodeThumbnailUrl.trim();
        }
        if (animePosterUrl != null && !animePosterUrl.trim().isEmpty()
                && !animePosterUrl.trim().equalsIgnoreCase("null")
                && !animePosterUrl.trim().equalsIgnoreCase("undefined")) {
            return animePosterUrl.trim();
        }
        return imagenUrl != null ? imagenUrl.trim() : "";
    }

    public String getDetailUrl() {
        return detailUrl;
    }

    public void setDetailUrl(String detailUrl) {
        this.detailUrl = detailUrl;
    }

    public String getSinopsis() {
        return sinopsis;
    }

    public void setSinopsis(String sinopsis) {
        this.sinopsis = sinopsis;
    }

    public boolean isDublado() {
        return isDublado;
    }

    public void setDublado(boolean dublado) {
        isDublado = dublado;
    }

    public boolean isNewEpisode() {
        return isNewEpisode;
    }

    public void setNewEpisode(boolean newEpisode) {
        isNewEpisode = newEpisode;
    }

    public String getFuente() {
        return fuente;
    }

    public void setFuente(String fuente) {
        this.fuente = fuente;
    }

    public List<String> getSeasonUrls() {
        return seasonUrls;
    }

    public void setSeasonUrls(List<String> seasonUrls) {
        this.seasonUrls = seasonUrls != null ? seasonUrls : new ArrayList<>();
    }

    public void addSeasonUrl(String url) {
        if (url != null && !url.isEmpty()) {
            this.seasonUrls.add(url);
        }
    }

    // Aliases para compatibilidad
    public void setPortada(String portada) {
        this.imagenUrl = portada;
    }

    public String getPortada() {
        return imagenUrl;
    }

    public void setDescripcion(String descripcion) {
        this.sinopsis = descripcion;
    }

    public String getDescripcion() {
        return sinopsis;
    }

    public long getProgressMs() {
        return progressMs;
    }

    public void setProgressMs(long progressMs) {
        this.progressMs = progressMs;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
    }

    public long getLastWatchedAt() {
        return lastWatchedAt;
    }

    public void setLastWatchedAt(long lastWatchedAt) {
        this.lastWatchedAt = lastWatchedAt;
    }

    @Override
    public String toString() {
        return titulo + " - " + episodio;
    }
}
