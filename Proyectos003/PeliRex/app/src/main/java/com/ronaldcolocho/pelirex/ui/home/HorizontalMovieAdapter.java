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

public class HorizontalMovieAdapter extends RecyclerView.Adapter<HorizontalMovieAdapter.ViewHolder> {

    public interface OnMovieClickListener {
        void onMovieClick(Movie movie);
    }

    private final List<Movie> movies = new ArrayList<>();
    private final OnMovieClickListener listener;

    public HorizontalMovieAdapter(OnMovieClickListener listener) {
        this.listener = listener;
    }

    public void submitMovies(List<Movie> newMovies) {
        movies.clear();
        if (newMovies != null) {
            movies.addAll(newMovies);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_movie_horizontal, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Movie movie = movies.get(position);
        holder.bind(movie, listener);
    }

    @Override
    public int getItemCount() {
        return movies.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final ImageView poster;
        private final TextView title;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            poster = itemView.findViewById(R.id.img_movie_poster_h);
            title = itemView.findViewById(R.id.txt_movie_title_h);
        }

        void bind(Movie movie, OnMovieClickListener listener) {
            title.setText(movie.getTitle());

            String posterPath = movie.getPosterPath();
            if (posterPath != null && !posterPath.isEmpty()) {
                Glide.with(poster.getContext())
                        .load(ApiConstants.IMAGE_BASE_URL + posterPath)
                        .placeholder(R.drawable.ic_placeholder_poster)
                        .into(poster);
            } else {
                poster.setImageResource(R.drawable.ic_placeholder_poster);
            }

            itemView.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onMovieClick(movie);
                }
            });
        }
    }
}
