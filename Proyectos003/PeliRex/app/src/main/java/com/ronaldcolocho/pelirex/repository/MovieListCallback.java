package com.ronaldcolocho.pelirex.repository;

import com.ronaldcolocho.pelirex.model.Movie;

import java.util.List;

public interface MovieListCallback {
    void onSuccess(List<Movie> movies);

    void onError(String errorMessage);
}
