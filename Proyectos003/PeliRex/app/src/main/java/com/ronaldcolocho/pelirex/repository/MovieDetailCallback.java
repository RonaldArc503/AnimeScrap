package com.ronaldcolocho.pelirex.repository;

import com.ronaldcolocho.pelirex.model.MovieDetail;

public interface MovieDetailCallback {
    void onSuccess(MovieDetail movieDetail);

    void onError(String errorMessage);
}
