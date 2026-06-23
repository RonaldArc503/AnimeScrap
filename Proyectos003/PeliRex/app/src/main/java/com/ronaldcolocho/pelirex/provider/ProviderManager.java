package com.ronaldcolocho.pelirex.provider;

import java.util.ArrayList;
import java.util.List;

public class ProviderManager {
    private final List<VideoProvider> providers = new ArrayList<>();

    public ProviderManager() {
        providers.add(new AllCalidadProvider());
    }

    public void getMovieSources(long postId, VideoProvider.SourcesCallback callback) {
        if (providers.isEmpty()) {
            if (callback != null) {
                callback.onError("No hay providers configurados");
            }
            return;
        }

        providers.get(0).getMovieSources(postId, callback);
    }

    public void getMovieSources(long postId, String movieTitle, VideoProvider.SourcesCallback callback) {
        if (providers.isEmpty()) {
            if (callback != null) {
                callback.onError("No hay providers configurados");
            }
            return;
        }

        providers.get(0).getMovieSources(postId, movieTitle, callback);
    }

    public void getMovieSources(long postId,
                                String movieTitle,
                                String movieOverview,
                                String originalTitle,
                                VideoProvider.SourcesCallback callback) {
        if (providers.isEmpty()) {
            if (callback != null) {
                callback.onError("No hay providers configurados");
            }
            return;
        }

        providers.get(0).getMovieSources(postId, movieTitle, movieOverview, originalTitle, callback);
    }

    public void getSeriesEpisodes(long postId, VideoProvider.SourcesCallback callback) {
        if (providers.isEmpty()) {
            if (callback != null) {
                callback.onError("No hay providers configurados");
            }
            return;
        }

        providers.get(0).getSeriesEpisodes(postId, callback);
    }

    public void getPlayerConfig(long postId, VideoProvider.PlayerConfigCallback callback) {
        if (providers.isEmpty()) {
            if (callback != null) {
                callback.onError("No hay providers configurados");
            }
            return;
        }

        providers.get(0).getPlayerConfig(postId, callback);
    }
}
