package com.ronaldcolocho.pelirex.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.ronaldcolocho.pelirex.model.Movie;
import com.ronaldcolocho.pelirex.repository.MovieListCallback;
import com.ronaldcolocho.pelirex.repository.MovieRepository;

import java.util.List;

public class HomeViewModel extends ViewModel {
    private static final int FIRST_PAGE = 1;
    private static final int GENRE_COMEDY = 35;
    private static final int CURRENT_YEAR = 2025;

    private final MovieRepository movieRepository;
    private final MutableLiveData<List<Movie>> movies = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<String> errorMessage = new MutableLiveData<>();

    private final MutableLiveData<List<Movie>> destacadas = new MutableLiveData<>();
    private final MutableLiveData<List<Movie>> esteAno = new MutableLiveData<>();
    private final MutableLiveData<List<Movie>> seriesPopulares = new MutableLiveData<>();
    private final MutableLiveData<List<Movie>> comedia = new MutableLiveData<>();
    private final MutableLiveData<List<Movie>> trilogias = new MutableLiveData<>();

    public HomeViewModel() {
        movieRepository = new MovieRepository();
    }

    public LiveData<List<Movie>> getMovies() {
        return movies;
    }

    public LiveData<Boolean> getLoading() {
        return loading;
    }

    public LiveData<String> getErrorMessage() {
        return errorMessage;
    }

    public LiveData<List<Movie>> getDestacadas() {
        return destacadas;
    }

    public LiveData<List<Movie>> getEsteAno() {
        return esteAno;
    }

    public LiveData<List<Movie>> getSeriesPopulares() {
        return seriesPopulares;
    }

    public LiveData<List<Movie>> getComedia() {
        return comedia;
    }

    public LiveData<List<Movie>> getTrilogias() {
        return trilogias;
    }

    public void loadAllSections() {
        loading.setValue(true);

        movieRepository.getTrendingMovies(new MovieListCallback() {
            @Override
            public void onSuccess(List<Movie> result) {
                destacadas.postValue(result);
                movies.postValue(result);
                loading.postValue(false);
            }

            @Override
            public void onError(String message) {
                loading.postValue(false);
            }
        });

        movieRepository.getMoviesByYear(CURRENT_YEAR, FIRST_PAGE, new MovieListCallback() {
            @Override
            public void onSuccess(List<Movie> result) {
                esteAno.postValue(result);
            }

            @Override
            public void onError(String message) {
                // silently fail section
            }
        });

        movieRepository.getPopularTvShows(FIRST_PAGE, new MovieListCallback() {
            @Override
            public void onSuccess(List<Movie> result) {
                seriesPopulares.postValue(result);
            }

            @Override
            public void onError(String message) {
                // silently fail section
            }
        });

        movieRepository.getMoviesByGenre(GENRE_COMEDY, FIRST_PAGE, new MovieListCallback() {
            @Override
            public void onSuccess(List<Movie> result) {
                comedia.postValue(result);
            }

            @Override
            public void onError(String message) {
                // silently fail section
            }
        });

        movieRepository.getTopRatedMovies(FIRST_PAGE, new MovieListCallback() {
            @Override
            public void onSuccess(List<Movie> result) {
                trilogias.postValue(result);
            }

            @Override
            public void onError(String message) {
                // silently fail section
            }
        });
    }

    public void loadPopularMovies() {
        loading.setValue(true);

        movieRepository.getPopularMovies(FIRST_PAGE, new MovieListCallback() {
            @Override
            public void onSuccess(List<Movie> result) {
                loading.postValue(false);

                if (result == null || result.isEmpty()) {
                    errorMessage.postValue("No hay resultados");
                    return;
                }

                movies.postValue(result);
            }

            @Override
            public void onError(String message) {
                loading.postValue(false);
                errorMessage.postValue("No se pudieron cargar las peliculas");
            }
        });
    }
}
