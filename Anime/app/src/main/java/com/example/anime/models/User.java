package com.example.anime.models;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

/**
 * User model for Firebase Realtime Database
 */
public class User implements Serializable {
    
    public String uid;              // Firebase UID
    public String email;            // User email
    public String displayName;      // User display name / username
    public String profileImageUrl;  // Profile image URL (optional)
    public long createdAt;          // Timestamp when user was created
    public long lastLoginAt;        // Last login timestamp
    
    // User preferences
    public boolean isDarkMode;      // Dark mode preference
    public String preferredLanguage; // Preferred audio language (dub/sub)
    
    /**
     * No-arg constructor for Firebase
     */
    public User() {
    }
    
    /**
     * Constructor for creating new user
     */
    public User(String uid, String email, String displayName) {
        this.uid = uid;
        this.email = email;
        this.displayName = displayName;
        this.createdAt = System.currentTimeMillis();
        this.lastLoginAt = System.currentTimeMillis();
        this.isDarkMode = false;
        this.preferredLanguage = "dub";
    }
    
    /**
     * Convert to map for Firebase database
     */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("uid", uid);
        map.put("email", email);
        map.put("displayName", displayName);
        map.put("profileImageUrl", profileImageUrl);
        map.put("createdAt", createdAt);
        map.put("lastLoginAt", lastLoginAt);
        map.put("isDarkMode", isDarkMode);
        map.put("preferredLanguage", preferredLanguage);
        return map;
    }
    
    @Override
    public String toString() {
        return "User{" +
                "uid='" + uid + '\'' +
                ", email='" + email + '\'' +
                ", displayName='" + displayName + '\'' +
                '}';
    }
}
