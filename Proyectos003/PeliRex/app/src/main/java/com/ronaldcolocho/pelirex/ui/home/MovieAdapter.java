package com.ronaldcolocho.pelirex.ui.home;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.ronaldcolocho.pelirex.R;
import com.ronaldcolocho.pelirex.model.Movie;
import com.ronaldcolocho.pelirex.network.ApiConstants;

import java.util.ArrayList;
import java.util.List;

public class MovieAdapter extends RecyclerView.Adapter<MovieAdapter.MovieViewHolder> {
    private final List<Movie> movies = new ArrayList<>();
    private final OnMovieClickListener onMovieClickListener;

    public MovieAdapter(OnMovieClickListener onMovieClickListener) {
        this.onMovieClickListener = onMovieClickListener;
    }

    @NonNull
    @Override
    public MovieViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_movie, parent, false);
        return new MovieViewHolder(view, onMovieClickListener);
    }

    @Override
    public void onBindViewHolder(@NonNull MovieViewHolder holder, int position) {
        holder.bind(movies.get(position));
    }

    @Override
    public int getItemCount() {
        return movies.size();
    }

    public void submitMovies(List<Movie> newMovies) {
        movies.clear();
        if (newMovies != null) {
            movies.addAll(newMovies);
        }
        notifyDataSetChanged();
    }

    public interface OnMovieClickListener {
        void onMovieClick(Movie movie);
    }

    static class MovieViewHolder extends RecyclerView.ViewHolder {
        private final ImageView posterImageView;
        private final TextView titleTextView;
        private final TextView ratingTextView;
        private final OnMovieClickListener onMovieClickListener;

        MovieViewHolder(@NonNull View itemView, OnMovieClickListener onMovieClickListener) {
            super(itemView);
            posterImageView = itemView.findViewById(R.id.image_movie_poster);
            titleTextView = itemView.findViewById(R.id.text_movie_title);
            ratingTextView = itemView.findViewById(R.id.text_movie_rating);
            this.onMovieClickListener = onMovieClickListener;
        }

        void bind(Movie movie) {
            titleTextView.setText(movie.getTitle());
            ratingTextView.setText(itemView.getContext().getString(
                    R.string.movie_rating,
                    movie.getRating()
            ));

            String posterPath = movie.getPosterPath();
            if (posterPath == null || posterPath.trim().isEmpty()) {
                posterImageView.setImageDrawable(null);
            } else {
                Glide.with(itemView)
                        .load(buildImageUrl(posterPath))
                        .centerCrop()
                        .into(posterImageView);
            }

            itemView.setOnClickListener(view -> {
                if (onMovieClickListener != null) {
                    onMovieClickListener.onMovieClick(movie);
                }
            });
        }

        private String buildImageUrl(String imagePath) {
            if (imagePath.startsWith("/")) {
                return ApiConstants.IMAGE_BASE_URL + imagePath.substring(1);
            }

            return ApiConstants.IMAGE_BASE_URL + imagePath;
        }
    }
}
