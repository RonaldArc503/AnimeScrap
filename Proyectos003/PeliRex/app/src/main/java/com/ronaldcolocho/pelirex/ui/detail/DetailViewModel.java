package com.ronaldcolocho.pelirex.ui.detail;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.ronaldcolocho.pelirex.model.MovieDetail;
import com.ronaldcolocho.pelirex.provider.ProviderManager;
import com.ronaldcolocho.pelirex.provider.VideoProvider;
import com.ronaldcolocho.pelirex.provider.VideoSource;
import com.ronaldcolocho.pelirex.repository.MovieDetailCallback;
import com.ronaldcolocho.pelirex.repository.MovieRepository;

import java.util.List;

public class DetailViewModel extends ViewModel {
    private final MovieRepository movieRepository;
    private final ProviderManager providerManager;
    private final MutableLiveData<MovieDetail> movieDetail = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final MutableLiveData<List<VideoSource>> videoSources = new MutableLiveData<>();
    private final MutableLiveData<Boolean> sourceLoading = new MutableLiveData<>(false);
    private final MutableLiveData<String> sourceError = new MutableLiveData<>();

    public DetailViewModel() {
        movieRepository = new MovieRepository();
        providerManager = new ProviderManager();
    }

    public LiveData<MovieDetail> getMovieDetail() {
        return movieDetail;
    }

    public LiveData<Boolean> getLoading() {
        return loading;
    }

    public LiveData<String> getError() {
        return error;
    }

    public LiveData<List<VideoSource>> getVideoSources() {
        return videoSources;
    }

    public LiveData<Boolean> getSourceLoading() {
        return sourceLoading;
    }

    public LiveData<String> getSourceError() {
        return sourceError;
    }

    public void loadMovieDetail(int movieId, boolean isTvContent) {
        if (movieId <= 0) {
            error.setValue("Pelicula no valida");
            return;
        }

        loading.setValue(true);

        movieRepository.getContentDetail(movieId, isTvContent, new MovieDetailCallback() {
            @Override
            public void onSuccess(MovieDetail result) {
                loading.postValue(false);

                if (result == null) {
                    error.postValue("No se encontro informacion de la pelicula");
                    return;
                }

                movieDetail.postValue(result);
            }

            @Override
            public void onError(String errorMessage) {
                loading.postValue(false);
                error.postValue("No se pudo cargar el detalle de la pelicula");
            }
        });
    }

    public void loadMovieSources(long postId) {
        loadMovieSources("", "", "");
    }

    public void loadMovieSources(long postId, String movieTitle) {
        loadMovieSources(movieTitle, "", "");
    }

    public void loadMovieSources(String movieTitle) {
        loadMovieSources(movieTitle, "", "");
    }

    public void loadMovieSources(String movieTitle, String movieOverview, String originalTitle) {
        String safeTitle = movieTitle != null ? movieTitle.trim() : "";
        String safeOverview = movieOverview != null ? movieOverview.trim() : "";
        String safeOriginalTitle = originalTitle != null ? originalTitle.trim() : "";
        if (safeTitle.isEmpty()) {
            sourceError.setValue("Pelicula no valida");
            return;
        }

        sourceLoading.setValue(true);

        providerManager.getMovieSources(0L, safeTitle, safeOverview, safeOriginalTitle, new VideoProvider.SourcesCallback() {
            @Override
            public void onSuccess(List<VideoSource> sources) {
                sourceLoading.postValue(false);

                if (sources == null || sources.isEmpty()) {
                    sourceError.postValue("No hay fuentes disponibles.");
                    return;
                }

                videoSources.postValue(sources);
            }

            @Override
            public void onError(String errorMessage) {
                sourceLoading.postValue(false);
                sourceError.postValue(errorMessage != null ? errorMessage : "Error consultando fuentes");
            }
        });
    }
}
