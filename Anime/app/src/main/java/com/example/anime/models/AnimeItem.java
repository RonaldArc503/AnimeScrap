package com.example.anime.models;

import java.io.Serializable;

/**
 * Modelo que representa un item de anime (episodio reciente o resultado de búsqueda).
 *
 * ADVERTENCIA LEGAL:
 * Uso personal y educativo únicamente. No redistribuir.
 * Respeta los términos de servicio de jkanime.net.
 */
public class AnimeItem implements Serializable {

    private String titulo;
    private String episodio;
    private String imagenUrl;
    private String detailUrl;
    private String sinopsis;

    public AnimeItem() {
    }

    public AnimeItem(String titulo, String episodio, String imagenUrl, String detailUrl) {
        this.titulo = titulo;
        this.episodio = episodio;
        this.imagenUrl = imagenUrl;
        this.detailUrl = detailUrl;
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

    @Override
    public String toString() {
        return titulo + " - " + episodio;
    }
}
