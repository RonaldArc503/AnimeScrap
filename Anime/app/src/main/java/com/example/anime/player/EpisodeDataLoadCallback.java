package com.example.anime.player;

import android.content.Context;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.example.anime.R;
import com.example.anime.network.JKAnimeScraper;

/** Presenta carga y errores de servidores; delega el estado del episodio a un contrato reducido. */
public final class EpisodeDataLoadCallback implements EpisodeDataLoader.Callback {
    public interface Host {
        boolean isHostFinishingOrDestroyed();
        void resetRuntimeFallback();
        void onEpisodeDataLoaded(@NonNull JKAnimeScraper.EpisodeData data, boolean fromAv1);
        String buildEpisodeUrl(int episodeNumber);
    }

    private final Context context;
    private final EpisodeUiInitializer.Views views;
    private final Host host;

    public EpisodeDataLoadCallback(
            @NonNull Context context,
            @NonNull EpisodeUiInitializer.Views views,
            @NonNull Host host) {
        this.context = context;
        this.views = views;
        this.host = host;
    }

    @Override
    public boolean isHostFinishingOrDestroyed() {
        return host.isHostFinishingOrDestroyed();
    }

    @Override
    public void onLoadStarted() {
        views.progressBar.setVisibility(View.VISIBLE);
        views.tvServersLabel.setText(R.string.loading_servers);
        views.tvLoadingStatus.setText(R.string.loading_servers);
        host.resetRuntimeFallback();
    }

    @Override
    public void onEpisodeDataLoaded(@NonNull JKAnimeScraper.EpisodeData data, boolean fromAv1) {
        host.onEpisodeDataLoaded(data, fromAv1);
    }

    @Override
    public void onEpisodeDataError(@NonNull Exception error) {
        views.progressBar.setVisibility(View.GONE);
        views.tvServersLabel.setText(R.string.no_servers);
        String message = "Error: " + error.getMessage();
        views.tvLoadingStatus.setText(message);
        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
    }

    @Override
    public String buildEpisodeUrl(int episodeNumber) {
        return host.buildEpisodeUrl(episodeNumber);
    }
}
