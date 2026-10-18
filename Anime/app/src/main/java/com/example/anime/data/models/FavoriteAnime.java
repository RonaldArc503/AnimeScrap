package com.example.anime.data.models;

import com.example.anime.data.local.entity.FavoriteAnimeEntity;

public class FavoriteAnime {

    public static final String SUBCOLLECTION = "favorites";

    private String animeId;
    private String titulo;
    private String imagenUrl;
    private String detailUrl;
    private String episodio;
    private String sinopsis;
    private long addedAt;
    private long updatedAt;
    private int version;

    public FavoriteAnime() {}

    public FavoriteAnime(String animeId, String titulo, String imagenUrl,
                         String detailUrl, String episodio, String sinopsis) {
        this.animeId = animeId;
        this.titulo = titulo;
        this.imagenUrl = imagenUrl;
        this.detailUrl = detailUrl;
        this.episodio = episodio;
        this.sinopsis = sinopsis;
        this.addedAt = System.currentTimeMillis();
        this.updatedAt = System.currentTimeMillis();
        this.version = 1;
    }

    public String getAnimeId() { return animeId; }
    public void setAnimeId(String animeId) { this.animeId = animeId; }

    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }

    public String getImagenUrl() { return imagenUrl; }
    public void setImagenUrl(String imagenUrl) { this.imagenUrl = imagenUrl; }

    public String getDetailUrl() { return detailUrl; }
    public void setDetailUrl(String detailUrl) { this.detailUrl = detailUrl; }

    public String getEpisodio() { return episodio; }
    public void setEpisodio(String episodio) { this.episodio = episodio; }

    public String getSinopsis() { return sinopsis; }
    public void setSinopsis(String sinopsis) { this.sinopsis = sinopsis; }

    public long getAddedAt() { return addedAt; }
    public void setAddedAt(long addedAt) { this.addedAt = addedAt; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }

    public FavoriteAnimeEntity toEntity() {
        FavoriteAnimeEntity entity = new FavoriteAnimeEntity(
                animeId, titulo, imagenUrl, detailUrl, episodio, sinopsis);
        entity.setAddedAt(addedAt);
        entity.setUpdatedAt(updatedAt);
        entity.setVersion(version);
        return entity;
    }
}
