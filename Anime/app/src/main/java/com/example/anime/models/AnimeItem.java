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

    // 0=Lunes, 1=Martes, ..., 6=Domingo
    private int dayOfWeek = 0;

    /** true = serie de anime completa, false = episodio individual */
    private boolean isAnime = false;

    /** true = tiene audio en español latino */
    private boolean hasLatino = false;

    private String titulo;
    private String episodio;
    private String imagenUrl;
    private String detailUrl;
    private String sinopsis;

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
