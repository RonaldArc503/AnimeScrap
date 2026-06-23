package com.ronaldcolocho.pelirex.ui.doramas;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.ronaldcolocho.pelirex.model.Movie;
import com.ronaldcolocho.pelirex.repository.MovieListCallback;
import com.ronaldcolocho.pelirex.repository.MovieRepository;

import java.util.List;

public class DoramasViewModel extends ViewModel {
    private static final int FIRST_PAGE = 1;

    private final MovieRepository movieRepository;
    private final MutableLiveData<List<Movie>> doramas = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<String> error = new MutableLiveData<>();

    public DoramasViewModel() {
        movieRepository = new MovieRepository();
    }

    public LiveData<List<Movie>> getDoramas() {
        return doramas;
    }

    public LiveData<Boolean> getLoading() {
        return loading;
    }

    public LiveData<String> getError() {
        return error;
    }

    public void loadDoramas() {
        loading.setValue(true);

        movieRepository.getDoramas(FIRST_PAGE, new MovieListCallback() {
            @Override
            public void onSuccess(List<Movie> movies) {
                loading.postValue(false);
                doramas.postValue(movies);
            }

            @Override
            public void onError(String errorMessage) {
                loading.postValue(false);
                error.postValue("No se pudieron cargar los doramas");
            }
        });
    }
}
