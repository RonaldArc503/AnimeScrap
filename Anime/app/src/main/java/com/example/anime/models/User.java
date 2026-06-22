package com.example.anime.models;

import com.example.anime.data.models.UserProfile;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

/**
 * User model - Bridge entre código legacy y UserProfile de Firestore.
 * Se mantiene para compatibilidad con código existente, pero internamente
 * ahora usa UserProfile para la persistencia cloud.
 * 
 * @deprecated Usar {@link UserProfile} para nuevas implementaciones.
 */
@Deprecated
public class User implements Serializable {
    
    public String uid;
    public String email;
    public String displayName;
    public String profileImageUrl;
    public long createdAt;
    public long lastLoginAt;
    public boolean isDarkMode;
    public String preferredLanguage;

    public User() {}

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
     * Convierte este User legacy a UserProfile de Firestore.
     */
    public UserProfile toUserProfile() {
        UserProfile profile = new UserProfile(uid, email, displayName);
        profile.setProfileImageUrl(profileImageUrl);
        profile.setCreatedAt(createdAt);
        profile.setLastLoginAt(lastLoginAt);
        profile.getPreferences().put("audioLanguage",
                preferredLanguage != null ? preferredLanguage : "dub");
        profile.getPreferences().put("darkMode", isDarkMode);
        return profile;
    }

    /**
     * Crea un User legacy desde un UserProfile de Firestore.
     */
    public static User fromUserProfile(UserProfile profile) {
        if (profile == null) return null;
        User user = new User(profile.getUid(), profile.getEmail(), profile.getDisplayName());
        user.profileImageUrl = profile.getProfileImageUrl();
        user.createdAt = profile.getCreatedAt();
        user.lastLoginAt = profile.getLastLoginAt();
        user.preferredLanguage = profile.getAudioLanguage();
        user.isDarkMode = false;
        return user;
    }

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