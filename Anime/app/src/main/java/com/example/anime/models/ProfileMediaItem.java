package com.example.anime.models;

import com.google.gson.annotations.SerializedName;
import java.io.Serializable;

public class ProfileMediaItem implements Serializable {

    @SerializedName("id")
    private String id;

    @SerializedName("title")
    private String title;

    @SerializedName("public_id")
    private String publicId;

    @SerializedName("format")
    private String format;

    @SerializedName("optimized_url")
    private String optimizedUrl;

    @SerializedName("thumbnail_url")
    private String thumbnailUrl;

    @SerializedName("secure_url")
    private String secureUrl;

    public ProfileMediaItem() {}

    public ProfileMediaItem(String id, String title, String publicId, String format,
                            String optimizedUrl, String thumbnailUrl, String secureUrl) {
        this.id = id;
        this.title = title;
        this.publicId = publicId;
        this.format = format;
        this.optimizedUrl = optimizedUrl;
        this.thumbnailUrl = thumbnailUrl;
        this.secureUrl = secureUrl;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getPublicId() { return publicId; }
    public void setPublicId(String publicId) { this.publicId = publicId; }

    public String getFormat() { return format; }
    public void setFormat(String format) { this.format = format; }

    public String getOptimizedUrl() { return optimizedUrl; }
    public void setOptimizedUrl(String optimizedUrl) { this.optimizedUrl = optimizedUrl; }

    public String getThumbnailUrl() { return thumbnailUrl; }
    public void setThumbnailUrl(String thumbnailUrl) { this.thumbnailUrl = thumbnailUrl; }

    public String getSecureUrl() { return secureUrl; }
    public void setSecureUrl(String secureUrl) { this.secureUrl = secureUrl; }
}
