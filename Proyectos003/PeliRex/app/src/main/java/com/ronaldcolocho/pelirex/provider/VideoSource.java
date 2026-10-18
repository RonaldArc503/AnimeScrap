package com.ronaldcolocho.pelirex.provider;

import java.io.Serializable;

public class VideoSource implements Serializable {
    private static final long serialVersionUID = 1L;

    private String provider;
    private String quality;
    private String url;
    private String language;

    public VideoSource() {
    }

    public VideoSource(String provider, String quality, String url, String language) {
        this.provider = provider;
        this.quality = quality;
        this.url = url;
        this.language = language;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getQuality() {
        return quality;
    }

    public void setQuality(String quality) {
        this.quality = quality;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getDisplayLabel() {
        StringBuilder label = new StringBuilder();

        if (quality != null && !quality.trim().isEmpty()) {
            label.append(quality);
        }

        if (language != null && !language.trim().isEmpty()) {
            if (label.length() > 0) {
                label.append(" - ");
            }
            label.append(language);
        }

        if (label.length() == 0) {
            label.append(provider != null && !provider.trim().isEmpty() ? provider : "Fuente");
        }

        return label.toString();
    }
}
