package com.example.anime.player;

import android.content.Context;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;

import com.bumptech.glide.Glide;
import com.example.anime.R;
import com.example.anime.adapters.ServerAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.AudioLanguage;
import com.example.anime.models.Server;
import com.example.anime.network.JKAnimeScraper;

import java.util.List;
import java.util.Set;

/**
 * Presentador desacoplado de datos de episodio y selección inicial de servidores (Fase 30):
 * - Presentación visual de metadatos del anime y episodio (títulos, carátula, sinopsis, badges).
 * - Ordenamiento y filtrado de servidores por idioma y prioridad (DUB vs SUB).
 * - Árbol de decisión para el primer servidor a reproducir (memoria previa, HLS, preferencia de idioma, mejor fallback).
 * - Recarga reactiva de servidores al conmutar el idioma de audio.
 */
public class EpisodeDataPresenter {

    private static final String TAG = "EpisodeDataPresenter";

    public interface Host {
        @NonNull Context getContext();
        boolean isHostFinishingOrDestroyed();
        @Nullable ActionBar getSupportActionBar();
        @Nullable AnimeItem getAnimeItem();
        @Nullable PlayerLanguageManager getLanguageManager();
        @Nullable ServerAdapter getServerAdapter();
        @Nullable List<Server> getServerList();
        @Nullable JKAnimeScraper.EpisodeData getCurrentEpisodeData();
        void setCurrentEpisodeData(@Nullable JKAnimeScraper.EpisodeData data);
        @NonNull Set<Integer> getAttemptedAutoServerIndexes();
        int getCurrentServerIndex();
        void setCurrentServerIndex(int index);
        void setServerRetryCount(int count);
        boolean isAnimeAV1Source();
        boolean isCurrentEpisodeAv1Playback();
        int getSavedSuccessfulServerIndex();
        int findPreferredAv1HlsIndex(@NonNull List<Server> servers);
        @NonNull List<Server> sortServersByPriority(@NonNull List<Server> servers);
        void autoPlayBestServer();
        void playServer(int index);
        void prefetchNextEpisode();
        void parseEpisodeUrl();
        void setupEpisodeNavButtons();
        @Nullable TextView getTvTitle();
        @Nullable TextView getTvEpisode();
        @Nullable TextView getTvPlayerTitle();
        @Nullable TextView getTvPlayerEpisode();
        @Nullable ImageView getIvThumbnail();
        @Nullable ProgressBar getProgressBar();
        @Nullable TextView getTvSynopsis();
        @Nullable TextView getTvSubtitle();
        @Nullable TextView getTvServersLabel();
        @Nullable TextView getTvLoadingStatus();
        @Nullable TextView getTvLatinoBadgeEpisode();
    }

    private final Host host;
    private final Context context;

    public EpisodeDataPresenter(@NonNull Host host) {
        this.host = host;
        this.context = host.getContext();
    }

    public void displayAnimeInfo() {
        if (host.isHostFinishingOrDestroyed()) return;
        AnimeItem animeItem = host.getAnimeItem();
        if (animeItem == null) return;

        TextView tvTitle = host.getTvTitle();
        if (tvTitle != null) tvTitle.setText(animeItem.getTitulo());

        TextView tvEpisode = host.getTvEpisode();
        if (tvEpisode != null) tvEpisode.setText(animeItem.getEpisodio());

        TextView tvPlayerTitle = host.getTvPlayerTitle();
        if (tvPlayerTitle != null) tvPlayerTitle.setText(animeItem.getTitulo());

        TextView tvPlayerEpisode = host.getTvPlayerEpisode();
        if (tvPlayerEpisode != null) tvPlayerEpisode.setText(animeItem.getEpisodio());

        ActionBar actionBar = host.getSupportActionBar();
        if (actionBar != null) actionBar.setTitle(animeItem.getTitulo());

        ImageView ivThumbnail = host.getIvThumbnail();
        if (ivThumbnail != null && animeItem.getImagenUrl() != null && !animeItem.getImagenUrl().isEmpty()) {
            Glide.with(context)
                    .load(animeItem.getImagenUrl())
                    .placeholder(R.drawable.ic_launcher_foreground)
                    .error(R.drawable.ic_launcher_foreground)
                    .into(ivThumbnail);
        }

        host.parseEpisodeUrl();
        host.setupEpisodeNavButtons();
    }

    public void applyEpisodeData(@NonNull JKAnimeScraper.EpisodeData data) {
        ProgressBar progressBar = host.getProgressBar();
        if (progressBar != null) progressBar.setVisibility(View.GONE);

        TextView tvSynopsis = host.getTvSynopsis();
        if (tvSynopsis != null) {
            if (data.sinopsis != null && !data.sinopsis.isEmpty()) {
                tvSynopsis.setText(data.sinopsis);
            } else {
                tvSynopsis.setText(R.string.no_synopsis);
            }
        }

        TextView tvLatinoBadgeEpisode = host.getTvLatinoBadgeEpisode();
        TextView tvSubtitle = host.getTvSubtitle();
        if (data.availableLanguages != null && !data.availableLanguages.isEmpty()) {
            boolean hasLatino = false;
            for (AudioLanguage al : data.availableLanguages) {
                if ("es".equals(al.getCode())) {
                    hasLatino = true;
                    break;
                }
            }
            if (hasLatino && tvLatinoBadgeEpisode != null) {
                tvLatinoBadgeEpisode.setVisibility(View.VISIBLE);
                if (tvSubtitle != null) tvSubtitle.setText("Espanol Latino");
            } else if (tvLatinoBadgeEpisode != null) {
                tvLatinoBadgeEpisode.setVisibility(View.GONE);
            }
        } else if (tvLatinoBadgeEpisode != null) {
            tvLatinoBadgeEpisode.setVisibility(View.GONE);
        }

        TextView tvServersLabel = host.getTvServersLabel();
        TextView tvLoadingStatus = host.getTvLoadingStatus();
        if (data.servers == null || data.servers.isEmpty()) {
            if (tvServersLabel != null) tvServersLabel.setText(R.string.no_servers);
            if (tvLoadingStatus != null) tvLoadingStatus.setText(R.string.no_servers);
            Toast.makeText(context, "No se encontraron servidores para este episodio", Toast.LENGTH_LONG).show();
            return;
        }

        List<Server> sorted = host.sortServersByPriority(data.servers);
        Log.d(TAG, "Showing all servers in row: " + sorted.size() + " total");

        host.getAttemptedAutoServerIndexes().clear();
        List<Server> serverList = host.getServerList();
        if (serverList != null) {
            serverList.clear();
            serverList.addAll(sorted);
        }
        ServerAdapter serverAdapter = host.getServerAdapter();
        if (serverAdapter != null) serverAdapter.notifyDataSetChanged();

        if (tvServersLabel != null && serverList != null) {
            tvServersLabel.setText(context.getString(R.string.servers_available) + " (" + serverList.size() + ")");
        }

        // 1. REGLA DE MEMORIA POR EPISODIO:
        int savedServerIndex = host.getSavedSuccessfulServerIndex();
        if (serverList != null && savedServerIndex >= 0 && savedServerIndex < serverList.size()) {
            Log.d(TAG, "applyEpisodeData: Usando servidor exitoso guardado para este episodio (pos=" + savedServerIndex + ") -> " + serverList.get(savedServerIndex).getNombre());
            host.setCurrentServerIndex(savedServerIndex);
            host.playServer(savedServerIndex);
            host.prefetchNextEpisode();
            return;
        }

        // 2. Si no hay servidor guardado previo para este episodio:
        if (host.isCurrentEpisodeAv1Playback() && serverList != null) {
            int hlsIndex = host.findPreferredAv1HlsIndex(serverList);
            if (hlsIndex >= 0) {
                host.setCurrentServerIndex(hlsIndex);
                host.playServer(hlsIndex);
                host.prefetchNextEpisode();
                return;
            }
        }

        // 3. Buscar servidor según preferencia de idioma
        PlayerLanguageManager languageManager = host.getLanguageManager();
        if (host.isCurrentEpisodeAv1Playback() && languageManager != null && serverList != null && !serverList.isEmpty()) {
            int preferredIndex = languageManager.findBestServerIndex(serverList);
            if (preferredIndex > 0) {
                host.setCurrentServerIndex(preferredIndex);
                host.playServer(preferredIndex);
                host.prefetchNextEpisode();
                return;
            }
            if (preferredIndex == 0 && languageManager.isSpanish()
                    && serverList.get(0).getLanguage() != null
                    && "es".equals(serverList.get(0).getLanguage().getCode())) {
                host.setCurrentServerIndex(0);
                host.playServer(0);
                host.prefetchNextEpisode();
                return;
            }
        }

        // 4. Fallback: seleccionar el mejor servidor automáticamente
        host.autoPlayBestServer();
        host.prefetchNextEpisode();
    }

    public void reloadServersByLanguage(@NonNull String langCode) {
        List<Server> serverList = host.getServerList();
        if (!(host.isAnimeAV1Source() || host.isCurrentEpisodeAv1Playback()) || serverList == null) return;

        JKAnimeScraper.EpisodeData currentEpisodeData = host.getCurrentEpisodeData();
        List<Server> sourceServers = (currentEpisodeData != null && currentEpisodeData.servers != null && !currentEpisodeData.servers.isEmpty())
                ? currentEpisodeData.servers
                : serverList;
        if (sourceServers == null || sourceServers.isEmpty()) return;

        PlayerLanguageManager languageManager = host.getLanguageManager();
        if (languageManager == null) return;

        List<Server> filtered = host.sortServersByPriority(languageManager.filterServers(sourceServers));
        if (filtered == null || filtered.isEmpty()) return;

        if (filtered.equals(serverList) && filtered.size() == serverList.size()) {
            return;
        }

        host.getAttemptedAutoServerIndexes().clear();
        host.setServerRetryCount(0);
        serverList.clear();
        serverList.addAll(filtered);
        ServerAdapter serverAdapter = host.getServerAdapter();
        if (serverAdapter != null) serverAdapter.notifyDataSetChanged();

        if (!serverList.isEmpty()) host.playServer(0);
    }
}
