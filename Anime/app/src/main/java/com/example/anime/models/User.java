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
    public String username;
    public String profileImageUrl;
    public String bannerUrl;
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
        profile.setUsername(username);
        profile.setProfileImageUrl(profileImageUrl);
        profile.setBannerUrl(bannerUrl);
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
        String email = profile.getEmail();
        if (email == null || email.trim().isEmpty()) {
            try {
                com.google.firebase.auth.FirebaseUser fbUser = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
                if (fbUser != null && fbUser.getUid().equals(profile.getUid()) && fbUser.getEmail() != null) {
                    email = fbUser.getEmail();
                }
            } catch (Exception ignored) {}
        }
        User user = new User(profile.getUid(), email, profile.getDisplayName());
        user.username = profile.getUsername();
        user.profileImageUrl = profile.getProfileImageUrl();
        user.bannerUrl = profile.getBannerUrl();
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
        map.put("username", username);
        map.put("profileImageUrl", profileImageUrl);
        map.put("bannerUrl", bannerUrl);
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
