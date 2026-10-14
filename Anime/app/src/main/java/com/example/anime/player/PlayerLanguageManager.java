package com.example.anime.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.anime.data.models.UserProfile;
import com.example.anime.data.sync.SyncEngine;
import com.example.anime.data.sync.SyncOperation;
import com.example.anime.models.AudioLanguage;
import com.example.anime.models.Server;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PlayerLanguageManager {

    private static final String TAG = "PlayerLanguageManager";
    private static final String PREFS_NAME = "video_progress";
    private static final String PREF_LANGUAGE_KEY = "language_preference";

    public static final String LANG_SPANISH = "es";
    public static final String LANG_JAPANESE = "ja";

    private String currentLanguage;
    private final Context context;
    private OnLanguageChangeListener listener;

    public interface OnLanguageChangeListener {
        void onLanguageChanged(String newLangCode, boolean needsServerReload);
    }

    public PlayerLanguageManager(Context context) {
        this.context = context.getApplicationContext();
        this.currentLanguage = loadPreference();
    }

    private String loadPreference() {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(PREF_LANGUAGE_KEY, LANG_SPANISH);
    }

    public void savePreference(String languageCode) {
        currentLanguage = languageCode;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(PREF_LANGUAGE_KEY, languageCode)
                .apply();
        syncToFirestore(languageCode);
    }

    private void syncToFirestore(String languageCode) {
        try {
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user == null) return;
            FirebaseFirestore db = FirebaseFirestore.getInstance();
            db.collection("users").document(user.getUid())
                    .update("preferences.audioLanguage", languageCode)
                    .addOnSuccessListener(aVoid -> Log.d(TAG, "Preference synced to Firestore: " + languageCode))
                    .addOnFailureListener(e -> Log.w(TAG, "Failed to sync preference to Firestore", e));
            SyncOperation op = new SyncOperation(
                    SyncOperation.TYPE_PROFILE, SyncOperation.ACTION_SET,
                    user.getUid(), null, 1);
            SyncEngine.getInstance(context).enqueueOperation(op);
        } catch (Throwable t) {
            Log.w(TAG, "Failed to sync preference to Firestore: " + t.getMessage(), t);
        }
    }

    public void loadFromFirestore(UserProfile profile) {
        if (profile == null) return;
        String fbLang = profile.getAudioLanguage();
        if (fbLang != null && !fbLang.isEmpty()) {
            String mapped = mapFirestoreLanguage(fbLang);
            currentLanguage = mapped;
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(PREF_LANGUAGE_KEY, mapped)
                    .apply();
            Log.d(TAG, "Loaded language from Firestore: " + mapped);
        }
    }

    private String mapFirestoreLanguage(String fbLang) {
        if ("dub".equals(fbLang) || "es".equals(fbLang) || "spa".equals(fbLang)) return LANG_SPANISH;
        if ("sub".equals(fbLang) || "ja".equals(fbLang) || "jpn".equals(fbLang)) return LANG_JAPANESE;
        return LANG_SPANISH;
    }

    public String getCurrentLanguage() {
        return currentLanguage;
    }

    public boolean isSpanish() {
        return LANG_SPANISH.equals(currentLanguage);
    }

    public boolean isJapanese() {
        return LANG_JAPANESE.equals(currentLanguage);
    }

    public void setLanguage(String languageCode) {
        if (languageCode.equals(currentLanguage)) return;
        savePreference(languageCode);
        if (listener != null) {
            listener.onLanguageChanged(languageCode, true);
        }
    }

    public void setLanguage(String languageCode, boolean needsServerReload) {
        if (languageCode.equals(currentLanguage)) return;
        savePreference(languageCode);
        if (listener != null) {
            listener.onLanguageChanged(languageCode, needsServerReload);
        }
    }

    public void setOnLanguageChangeListener(OnLanguageChangeListener listener) {
        this.listener = listener;
    }

    public List<Server> filterServers(List<Server> allServers) {
        if (allServers == null || allServers.isEmpty()) return allServers;

        List<Server> matched = new ArrayList<>();
        List<Server> unmatched = new ArrayList<>();

        for (Server server : allServers) {
            if (serverMatchesLanguage(server, currentLanguage)) {
                matched.add(server);
            } else {
                unmatched.add(server);
            }
        }

        if (matched.isEmpty()) return allServers;

        List<Server> result = new ArrayList<>();
        result.addAll(matched);
        result.addAll(unmatched);
        return result;
    }

    public int findBestServerIndex(List<Server> servers) {
        if (servers == null || servers.isEmpty()) return -1;
        for (int i = 0; i < servers.size(); i++) {
            if (serverMatchesLanguage(servers.get(i), currentLanguage)) {
                return i;
            }
        }
        return 0;
    }

    public static boolean serverMatchesLanguage(Server server, String langCode) {
        if (server == null) return false;
        String name = server.getNombre() != null ? server.getNombre().toLowerCase() : "";
        String url = server.getEmbedUrl() != null ? server.getEmbedUrl().toLowerCase() : "";

        boolean isDub = name.contains("dub") || name.contains("latino")
                || name.contains("espa") || name.contains("doblado")
                || url.contains("dub") || url.contains("latino");
        boolean isSub = name.contains("sub") && !name.contains("sub.espa")
                || (name.contains("sub") && !isDub);

        if (LANG_SPANISH.equals(langCode)) {
            return isDub || name.contains("espanol") || name.contains("latino");
        } else {
            return !isDub;
        }
    }

    public static AudioLanguage createJapanese() {
        return new AudioLanguage(
                LANG_JAPANESE,
                "\u65E5\u672C\u8A9E",
                "Japon\u00E9s (Subtitulado)",
                com.example.anime.R.drawable.ic_flag_jp,
                AudioLanguage.Type.SUBBED
        );
    }

    public static AudioLanguage createSpanish() {
        return new AudioLanguage(
                LANG_SPANISH,
                "Espa\u00F1ol",
                "Espa\u00F1ol Latino (Doblado)",
                com.example.anime.R.drawable.ic_flag_mx,
                AudioLanguage.Type.LATINO
        );
    }

    public List<AudioLanguage> detectAvailableLanguages(List<Server> servers) {
        List<AudioLanguage> languages = new ArrayList<>();
        if (servers == null) return languages;

        boolean hasDub = false;
        boolean hasSub = false;

        for (Server s : servers) {
            String name = s.getNombre() != null ? s.getNombre().toLowerCase() : "";
            if (name.contains("dub") || name.contains("latino") || name.contains("espa") || name.contains("doblado")) {
                hasDub = true;
            }
            if (name.contains("sub") || (!hasDub && !name.contains("dub") && !name.contains("latino"))) {
                hasSub = true;
            }
        }

        if (hasSub) {
            languages.add(createJapanese());
        }
        if (hasDub) {
            languages.add(createSpanish());
        }

        return languages;
    }

    public String getLanguageDisplayName() {
        return isSpanish() ? "ES" : "JP";
    }
}
