package com.example.anime.models;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class AnimeDetail implements Serializable {
    private String title;
    private String poster;
    private String cover;
    private String description;
    private boolean hasLatino = false;
    private boolean hasSub = true;
    private String audioBadgeText = null; // "Dob | Sub", "Dob", "Sub"
    private String score = "";
    private String studio = "";
    private String statusText = "";
    // Raw provider observation; enriched/legacy statusText is never completion evidence.
    private String providerStatus = "";
    private long catalogFetchedAt;
    private int declaredEpisodeCount;
    private List<com.example.anime.network.AniListApiClient.GenreTag> genres = new ArrayList<>();
    private List<Season> seasons = new ArrayList<>();
    private List<String> seasonUrls = new ArrayList<>();  // URLs de temporadas adicionales detectadas
    private List<RelatedAnime> related = new ArrayList<>();

    public AnimeDetail() {}

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getPoster() { return poster; }
    public void setPoster(String poster) { this.poster = poster; }

    public String getCover() { return cover; }
    public void setCover(String cover) { this.cover = cover; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public boolean isHasLatino() { return hasLatino; }
    public void setHasLatino(boolean hasLatino) { this.hasLatino = hasLatino; }

    public boolean isHasSub() { return hasSub; }
    public void setHasSub(boolean hasSub) { this.hasSub = hasSub; }

    public String getAudioBadgeText() { return audioBadgeText; }
    public void setAudioBadgeText(String audioBadgeText) { this.audioBadgeText = audioBadgeText; }

    public String getScore() { return score != null ? score : ""; }
    public void setScore(String score) { this.score = score; }

    public String getStudio() { return studio != null ? studio : ""; }
    public void setStudio(String studio) { this.studio = studio; }

    public String getStatusText() { return statusText != null ? statusText : ""; }
    public void setStatusText(String statusText) { this.statusText = statusText; }
    public String getProviderStatus() { return providerStatus == null ? "" : providerStatus; }
    public void setProviderStatus(String value) { providerStatus = value; }
    public long getCatalogFetchedAt() { return catalogFetchedAt; }
    public void setCatalogFetchedAt(long value) { catalogFetchedAt = value; }
    public int getDeclaredEpisodeCount() { return declaredEpisodeCount; }
    public void setDeclaredEpisodeCount(int value) { declaredEpisodeCount = Math.max(0, value); }

    public List<com.example.anime.network.AniListApiClient.GenreTag> getGenres() {
        return genres != null ? genres : new ArrayList<>();
    }
    public void setGenres(List<com.example.anime.network.AniListApiClient.GenreTag> genres) {
        this.genres = genres != null ? genres : new ArrayList<>();
    }

    public List<Season> getSeasons() { return seasons; }
    public void setSeasons(List<Season> seasons) { this.seasons = seasons; }

    public int getTotalEpisodes() {
        int count = 0;
        if (seasons != null) {
            for (Season s : seasons) {
                if (s != null && s.getEpisodes() != null) {
                    count += s.getEpisodes().size();
                }
            }
        }
        return count;
    }

    public boolean isEnEmision() {
        if (statusText == null) return false;
        String s = statusText.toLowerCase();
        return s.contains("emision") || s.contains("emisión");
    }

    public boolean isFinalizado() {
        if (statusText == null) return false;
        String s = statusText.toLowerCase();
        return s.contains("finalizado") || s.contains("terminado") || s.contains("concluido");
    }

    public List<String> getSeasonUrls() { return seasonUrls; }
    public void setSeasonUrls(List<String> seasonUrls) { this.seasonUrls = seasonUrls != null ? seasonUrls : new ArrayList<>(); }
    public void addSeasonUrl(String url) { if (url != null && !url.isEmpty()) this.seasonUrls.add(url); }

    // Campo y getter/setter para animes relacionados
    public List<RelatedAnime> getRelated() { return related; }
    public void setRelated(List<RelatedAnime> related) { this.related = related != null ? related : new ArrayList<>(); }
    public void addRelated(RelatedAnime r) { if (r != null) this.related.add(r); }

    // Clase interna para representar animes relacionados
    public static class RelatedAnime implements Serializable {
        private String title;
        private String type;
        private String poster;
        private String url;
        private int year = 0;

        // Constructor con parámetros (rápido y limpio para crear instancias desde scrapers)
        public RelatedAnime(String title, String type, String poster, String url) {
            this.title = title;
            this.type = type;
            this.poster = poster;
            this.url = url;
        }

        // Constructor vacío (por si lo usas en otros lugares)
        public RelatedAnime() {}

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }

        public String getType() { return type; }
        public void setType(String type) { this.type = type; }

        public String getPoster() { return poster; }
        public void setPoster(String poster) { this.poster = poster; }

        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }

        public int getYear() { return year; }
        public void setYear(int year) { this.year = year; }
    }
}
