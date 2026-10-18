package com.ronaldcolocho.pelirex.model;

import java.io.Serializable;

public class VideoSource implements Serializable {
    private static final long serialVersionUID = 1L;

    private String provider;
    private String quality;
    private String url;

    public VideoSource() {
    }

    public VideoSource(String provider, String quality, String url) {
        this.provider = provider;
        this.quality = quality;
        this.url = url;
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
}
