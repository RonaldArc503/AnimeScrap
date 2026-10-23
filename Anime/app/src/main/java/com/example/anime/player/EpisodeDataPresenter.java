package com.example.anime.player;

import android.content.Context;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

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

/**
 * Presentador desacoplado de datos de episodio y selección inicial de servidores (Fase 30):
 * - Presentación visual de metadatos del anime y episodio (títulos, carátula, sinopsis, badges).
 * - Ordenamiento y filtrado de servidores por idioma y prioridad (DUB vs SUB).
 * - Delegacion de la seleccion inicial al orquestador (memoria previa, HLS e idioma).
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
        boolean isAnimeAV1Source();
        boolean isCurrentEpisodeAv1Playback();
        void prefetchNextEpisode();
        void parseEpisodeUrl();
        void setupEpisodeNavButtons();
        void onSourcesUnavailable();
        @Nullable TextView getTvPlayerTitle();
        @Nullable TextView getTvPlayerEpisode();
        @Nullable TextView getTvSynopsis();
    }

    private final Host host;
    private final EpisodePlaybackOrchestrator orchestrator;
    private final EpisodePlaybackOrchestrator.Selection selection;
    private final EpisodeUiInitializer.Views views;
    private final Context context;

    public EpisodeDataPresenter(@NonNull Host host, @NonNull EpisodeUiInitializer.Views views,
            EpisodePlaybackOrchestrator orchestrator, EpisodePlaybackOrchestrator.Selection selection) {
        this.host = host;
        this.orchestrator = orchestrator;
        this.selection = selection;
        this.views = views;
        this.context = host.getContext();
        if (views.btnAdditionalJkServers != null) {
            views.btnAdditionalJkServers.setOnClickListener(v -> orchestrator.requestAdditionalJkServers());
        }
    }

    public void displayAnimeInfo() {
        if (host.isHostFinishingOrDestroyed()) return;
        AnimeItem animeItem = host.getAnimeItem();
        if (animeItem == null) return;

        TextView tvTitle = views.tvTitle;
        if (tvTitle != null) tvTitle.setText(animeItem.getTitulo());

        TextView tvEpisode = views.tvEpisode;
        if (tvEpisode != null) tvEpisode.setText(animeItem.getEpisodio());

        TextView tvPlayerTitle = host.getTvPlayerTitle();
        if (tvPlayerTitle != null) tvPlayerTitle.setText(animeItem.getTitulo());

        TextView tvPlayerEpisode = host.getTvPlayerEpisode();
        if (tvPlayerEpisode != null) tvPlayerEpisode.setText(animeItem.getEpisodio());

        ActionBar actionBar = host.getSupportActionBar();
        if (actionBar != null) actionBar.setTitle(animeItem.getTitulo());

        ImageView ivThumbnail = views.ivThumbnail;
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
        ProgressBar progressBar = views.progressBar;
        if (progressBar != null) progressBar.setVisibility(View.GONE);

        TextView tvSynopsis = host.getTvSynopsis();
        if (tvSynopsis != null) {
            if (data.sinopsis != null && !data.sinopsis.isEmpty()) {
                tvSynopsis.setText(data.sinopsis);
            } else {
                tvSynopsis.setText(R.string.no_synopsis);
            }
        }

        TextView tvLatinoBadgeEpisode = views.tvLatinoBadgeEpisode;
        TextView tvSubtitle = views.tvSubtitle;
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

        TextView tvServersLabel = views.tvServersLabel;
        TextView tvLoadingStatus = views.tvLoadingStatus;
        if (data.servers == null || data.servers.isEmpty()) {
            host.onSourcesUnavailable();
            return;
        }

        orchestrator.onEpisodeDataApplied(data.servers);
        List<Server> sorted = orchestrator.sortServersByPriority(data.servers);
        Log.d(TAG, "Showing all servers in row: " + sorted.size() + " total");

        selection.clearAttemptedAutoServerIndexes();
        List<Server> serverList = host.getServerList();
        if (serverList != null) {
            serverList.clear();
            serverList.addAll(sorted);
        }
        ServerAdapter serverAdapter = host.getServerAdapter();
        if (serverAdapter != null) {
            serverAdapter.setSourceLabelProvider(orchestrator::getServerSourceLabel);
            serverAdapter.notifyDataSetChanged();
        }

        if (tvServersLabel != null && serverList != null) {
            tvServersLabel.setText(context.getString(R.string.servers_available) + " (" + serverList.size() + ")");
        }

        orchestrator.playInitialServer();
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

        List<Server> filtered = orchestrator.sortServersByPriority(languageManager.filterServers(sourceServers));
        if (filtered == null || filtered.isEmpty()) return;
        filtered = orchestrator.includeAdditionalServers(filtered);

        if (filtered.equals(serverList) && filtered.size() == serverList.size()) {
            return;
        }

        selection.clearAttemptedAutoServerIndexes();
        selection.setServerRetryCount(0);
        serverList.clear();
        serverList.addAll(filtered);
        ServerAdapter serverAdapter = host.getServerAdapter();
        if (serverAdapter != null) serverAdapter.notifyDataSetChanged();

        if (!serverList.isEmpty()) orchestrator.playServer(0);
    }
}
