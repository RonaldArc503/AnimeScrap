package com.example.anime.models;

import java.io.Serializable;

/**
 * Modelo que representa un servidor de video (iframe/embed del episodio).
 * Cada episodio puede tener múltiples servidores (OK.ru, Streamtape, etc.).
 */
public class Server implements Serializable {

    private String nombre;
    private String embedUrl;

    public Server() {
    }

    public Server(String nombre, String embedUrl) {
        this.nombre = nombre;
        this.embedUrl = embedUrl;
    }

    // ================== Getters y Setters ==================

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getEmbedUrl() {
        return embedUrl;
    }

    public void setEmbedUrl(String embedUrl) {
        this.embedUrl = embedUrl;
    }

    @Override
    public String toString() {
        return nombre + ": " + embedUrl;
    }
}
