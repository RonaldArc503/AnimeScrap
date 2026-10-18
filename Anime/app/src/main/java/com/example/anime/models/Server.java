package com.example.anime.models;

import java.io.Serializable;

public class Server implements Serializable {

    private String nombre;
    private String embedUrl;
    private AudioLanguage language;

    public Server() {
    }

    public Server(String nombre, String embedUrl) {
        this.nombre = nombre;
        this.embedUrl = embedUrl;
        this.language = detectLanguage();
    }

    public Server(String nombre, String embedUrl, AudioLanguage language) {
        this.nombre = nombre;
        this.embedUrl = embedUrl;
        this.language = language;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
        this.language = detectLanguage();
    }

    public String getEmbedUrl() {
        return embedUrl;
    }

    public void setEmbedUrl(String embedUrl) {
        this.embedUrl = embedUrl;
        this.language = detectLanguage();
    }

    public AudioLanguage getLanguage() {
        return language;
    }

    public void setLanguage(AudioLanguage language) {
        this.language = language;
    }

    private AudioLanguage detectLanguage() {
        String name = nombre != null ? nombre.toLowerCase() : "";
        String url = embedUrl != null ? embedUrl.toLowerCase() : "";
        boolean isDub = name.contains("dub") || name.contains("latino")
                || name.contains("espa") || name.contains("doblado")
                || url.contains("dub") || url.contains("latino");
        if (isDub) {
            return new AudioLanguage(
                    "es", "Espa\u00F1ol", "Espa\u00F1ol Latino (Doblado)",
                    com.example.anime.R.drawable.ic_flag_mx,
                    AudioLanguage.Type.LATINO
            );
        }
        return new AudioLanguage(
                "ja", "\u65E5\u672C\u8A9E", "Japon\u00E9s (Subtitulado)",
                com.example.anime.R.drawable.ic_flag_jp,
                AudioLanguage.Type.SUBBED
        );
    }

    @Override
    public String toString() {
        return nombre + ": " + embedUrl;
    }
}
