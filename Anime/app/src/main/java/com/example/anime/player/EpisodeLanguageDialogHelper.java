package com.example.anime.player;

import android.content.Context;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;

import com.example.anime.models.AudioLanguage;
import com.example.anime.models.Server;
import com.example.anime.network.JKAnimeScraper;

import java.util.ArrayList;
import java.util.List;

/**
 * Helper para construir las opciones de idioma de audio y presentar el selector.
 * Desacoplado de EpisodeDetailActivity para reducir tamaño y modularizar de forma segura.
 */
public class EpisodeLanguageDialogHelper {

    public static List<AudioLanguage> buildAvailableLanguages(
            @Nullable JKAnimeScraper.EpisodeData currentEpisodeData,
            @Nullable AudioTrackHelper audioTrackHelper,
            boolean isExoPlayerActive) {

        List<AudioLanguage> languages = new ArrayList<>();

        // 1. Confiar en los metadatos del episodio primero.
        if (currentEpisodeData != null && currentEpisodeData.availableLanguages != null) {
            for (AudioLanguage language : currentEpisodeData.availableLanguages) {
                addLanguageOption(languages, language);
            }
        }

        // 2. Detectar según metadatos o nombres de servidores como respaldo.
        if (currentEpisodeData != null && currentEpisodeData.servers != null) {
            for (Server server : currentEpisodeData.servers) {
                if (server.getLanguage() != null) {
                    addLanguageOption(languages, server.getLanguage());
                }

                String name = server.getNombre() != null ? server.getNombre().toLowerCase() : "";
                String url = server.getEmbedUrl() != null ? server.getEmbedUrl().toLowerCase() : "";
                boolean looksSpanish = name.contains("dub") || name.contains("latino")
                        || name.contains("espa") || name.contains("doblado")
                        || url.contains("dub") || url.contains("latino");
                if (looksSpanish) {
                    addLanguageOption(languages, PlayerLanguageManager.createSpanish());
                } else if (name.contains("sub")) {
                    addLanguageOption(languages, PlayerLanguageManager.createJapanese());
                }
            }
        }

        // 3. Añadir pistas reales de ExoPlayer si están disponibles.
        if (isExoPlayerActive && audioTrackHelper != null) {
            List<AudioLanguage> exoTracks = audioTrackHelper.getAvailableAudioTracks();
            if (exoTracks != null) {
                for (AudioLanguage language : exoTracks) {
                    addLanguageOption(languages, language);
                }
            }
        }

        // 4. Respaldo definitivo: al menos mostrar Japonés
        if (languages.isEmpty()) {
            languages.add(PlayerLanguageManager.createJapanese());
        }

        return languages;
    }

    public static void showLanguageSheet(
            Context context,
            FragmentManager fragmentManager,
            @Nullable PlayerLanguageManager languageManager,
            @Nullable JKAnimeScraper.EpisodeData currentEpisodeData,
            @Nullable AudioTrackHelper audioTrackHelper,
            boolean isExoPlayerActive) {

        if (context == null || fragmentManager == null || languageManager == null) return;

        List<AudioLanguage> languages = buildAvailableLanguages(currentEpisodeData, audioTrackHelper, isExoPlayerActive);

        LanguageSelectorDialog dialog = new LanguageSelectorDialog(
                languages, languageManager.getCurrentLanguage()
        );
        dialog.setOnLanguageSelectedListener(langCode -> {
            try {
                if (langCode == null || langCode.equals(languageManager.getCurrentLanguage())) return;

                boolean switched = false;
                if (isExoPlayerActive && audioTrackHelper != null) {
                    try {
                        switched = audioTrackHelper.trySwitchLanguage(langCode);
                    } catch (Throwable t) {
                        android.util.Log.w("EpisodeLanguageDialog", "Error switching audio track: " + t.getMessage(), t);
                    }
                }
                if (!switched) {
                    languageManager.setLanguage(langCode, true);
                } else {
                    languageManager.setLanguage(langCode, false);
                }

                String msg = PlayerLanguageManager.LANG_SPANISH.equals(langCode)
                        ? "Cambiando a Español Latino..."
                        : "Cambiando a Japonés Subtitulado...";
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                android.util.Log.e("EpisodeLanguageDialog", "Error processing language selection: " + t.getMessage(), t);
            }
        });
        dialog.show(fragmentManager, "LanguageSelector");
    }

    private static boolean containsCode(List<AudioLanguage> languages, String code) {
        if (languages == null || code == null) return false;
        for (AudioLanguage l : languages) {
            if (code.equals(l.getCode())) return true;
        }
        return false;
    }

    private static void addLanguageOption(List<AudioLanguage> languages, AudioLanguage language) {
        if (languages == null || language == null || language.getCode() == null) return;
        if (!containsCode(languages, language.getCode())) {
            languages.add(language);
        }
    }
}
