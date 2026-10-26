package com.example.anime.player;

import android.util.Log;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

import com.example.anime.models.AudioLanguage;

import java.util.ArrayList;
import java.util.List;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class AudioTrackHelper {

    private static final String TAG = "AudioTrackHelper";

    public interface TrackChangeListener {
        void onAudioTracksChanged(List<AudioLanguage> availableTracks);
    }

    private TrackChangeListener trackListener;
    private final ExoPlayer player;
    private final DefaultTrackSelector trackSelector;
    private final PlayerLanguageManager languageManager;

    public AudioTrackHelper(ExoPlayer player, DefaultTrackSelector trackSelector, PlayerLanguageManager languageManager) {
        this.player = player;
        this.trackSelector = trackSelector;
        this.languageManager = languageManager;
    }

    public void setTrackChangeListener(TrackChangeListener listener) {
        this.trackListener = listener;
    }

    public List<AudioLanguage> getAvailableAudioTracks() {
        List<AudioLanguage> tracks = new ArrayList<>();
        if (player == null) return tracks;
        try {
            Tracks currentTracks = player.getCurrentTracks();
            if (currentTracks == null) return tracks;

            for (Tracks.Group group : currentTracks.getGroups()) {
                if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
                for (int i = 0; i < group.length; i++) {
                    Format format = group.getTrackFormat(i);
                    String langCode = format.language;
                    if (langCode == null) continue;

                    String normalized = normalizeLanguageCode(langCode);
                    AudioLanguage lang = mapToAudioLanguage(normalized);
                    if (lang != null && !tracks.contains(lang)) {
                        tracks.add(lang);
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Error retrieving audio tracks from player: " + t.getMessage());
        }

        return tracks;
    }

    public boolean selectBestAudioTrack(String targetLangCode) {
        if (trackSelector == null) return false;
        try {
            String normalizedTarget = normalizeLanguageCode(targetLangCode);
            List<AudioLanguage> available = getAvailableAudioTracks();
            boolean hasTargetTrack = false;
            for (AudioLanguage lang : available) {
                if (lang != null && normalizedTarget.equals(normalizeLanguageCode(lang.getCode()))) {
                    hasTargetTrack = true;
                    break;
                }
            }
            if (!hasTargetTrack) {
                return false;
            }

            String langCode = PlayerLanguageManager.LANG_SPANISH.equals(normalizedTarget) ? "es" : "ja";
            trackSelector.setParameters(
                    trackSelector.buildUponParameters()
                            .setPreferredAudioLanguage(langCode)
            );

            Log.d(TAG, "Switched preferred audio language to: " + targetLangCode);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "Error selecting audio track: " + t.getMessage());
            return false;
        }
    }

    public boolean trySwitchLanguage(String langCode) {
        if (selectBestAudioTrack(langCode)) {
            languageManager.setLanguage(langCode, false);
            return true;
        }
        return false;
    }

    public void configurePreferredLanguage(String langCode) {
        if (trackSelector == null) return;
        String normalized = normalizeLanguageCode(langCode);
        String preferred = PlayerLanguageManager.LANG_SPANISH.equals(normalized) ? "es" : "ja";

        trackSelector.setParameters(
                trackSelector.buildUponParameters()
                        .setPreferredAudioLanguage(preferred)
        );
    }

    private String normalizeLanguageCode(String code) {
        if (code == null) return "";
        String lower = code.toLowerCase().trim();
        if ("spa".equals(lower) || "es".equals(lower) || "es-mx".equals(lower) || "es-es".equals(lower)) {
            return PlayerLanguageManager.LANG_SPANISH;
        }
        if ("jpn".equals(lower) || "ja".equals(lower) || "jp".equals(lower)) {
            return PlayerLanguageManager.LANG_JAPANESE;
        }
        return lower;
    }

    private AudioLanguage mapToAudioLanguage(String normalized) {
        if (PlayerLanguageManager.LANG_JAPANESE.equals(normalized)) {
            return PlayerLanguageManager.createJapanese();
        }
        if (PlayerLanguageManager.LANG_SPANISH.equals(normalized)) {
            return PlayerLanguageManager.createSpanish();
        }
        return null;
    }
}
