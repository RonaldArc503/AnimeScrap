package com.example.anime.data.models;

import com.google.firebase.firestore.IgnoreExtraProperties;

import java.util.HashMap;
import java.util.Map;

/**
 * Perfil de usuario almacenado en Firestore (users/{uid}/profile).
 * Contiene datos personales y preferencias de la app.
 */
@IgnoreExtraProperties
public class UserProfile {

    public static final String COLLECTION = "users";
    public static final String DOCUMENT = "profile";

    private String uid;
    private String displayName;
    private String username;
    private String email;
    private String profileImageUrl;
    private String bannerUrl;
    private long createdAt;
    private long lastLoginAt;
    private Map<String, Object> preferences;

    public UserProfile() {
        this.preferences = new HashMap<>();
        setDefaultPreferences();
    }

    public UserProfile(String uid, String email, String displayName) {
        this.uid = uid;
        this.email = email;
        this.displayName = displayName;
        this.createdAt = System.currentTimeMillis();
        this.lastLoginAt = System.currentTimeMillis();
        this.preferences = new HashMap<>();
        setDefaultPreferences();
    }

    private void setDefaultPreferences() {
        preferences.put("audioLanguage", "dub");
        preferences.put("ultraStableWebView", true);
        preferences.put("autoPlay", true);
        preferences.put("autoNextEpisode", true);
    }

    // --- Getters y Setters ---

    public String getUid() { return uid; }
    public void setUid(String uid) { this.uid = uid; }

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getProfileImageUrl() { return profileImageUrl; }
    public void setProfileImageUrl(String profileImageUrl) { this.profileImageUrl = profileImageUrl; }

    public String getBannerUrl() { return bannerUrl; }
    public void setBannerUrl(String bannerUrl) { this.bannerUrl = bannerUrl; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getLastLoginAt() { return lastLoginAt; }
    public void setLastLoginAt(long lastLoginAt) { this.lastLoginAt = lastLoginAt; }

    public Map<String, Object> getPreferences() { return preferences; }
    public void setPreferences(Map<String, Object> preferences) { this.preferences = preferences; }

    public String getAudioLanguage() {
        Object val = preferences != null ? preferences.get("audioLanguage") : null;
        if (val instanceof String) {
            String s = (String) val;
            if ("dub".equals(s) || "es".equals(s) || "spa".equals(s)) return "es";
            if ("sub".equals(s) || "ja".equals(s) || "jpn".equals(s)) return "ja";
            return s;
        }
        return "es";
    }

    /** @return ultraStableWebView from preferences map */
    public boolean isUltraStableWebView() {
        Object val = preferences != null ? preferences.get("ultraStableWebView") : null;
        return val instanceof Boolean ? (Boolean) val : true;
    }

    /** @return autoPlay from preferences map */
    public boolean isAutoPlay() {
        Object val = preferences != null ? preferences.get("autoPlay") : null;
        return val instanceof Boolean ? (Boolean) val : true;
    }

    /** @return autoNextEpisode from preferences map */
    public boolean isAutoNextEpisode() {
        Object val = preferences != null ? preferences.get("autoNextEpisode") : null;
        return val instanceof Boolean ? (Boolean) val : true;
    }
}
