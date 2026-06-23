package com.ronaldcolocho.pelirex.ui.doramas;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ronaldcolocho.pelirex.R;
import com.ronaldcolocho.pelirex.model.Movie;
import com.ronaldcolocho.pelirex.ui.detail.DetailActivity;
import com.ronaldcolocho.pelirex.ui.home.MovieAdapter;

public class DoramasActivity extends AppCompatActivity {

    private DoramasViewModel doramasViewModel;
    private MovieAdapter movieAdapter;
    private RecyclerView recyclerView;
    private ProgressBar progressBar;
    private TextView emptyText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_doramas);

        setupToolbar();
        setupViews();
        setupViewModel();

        doramasViewModel.loadDoramas();
    }

    private void setupToolbar() {
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.doramas_title);
        }
    }

    private void setupViews() {
        recyclerView = findViewById(R.id.recycler_doramas);
        progressBar = findViewById(R.id.progress_doramas);
        emptyText = findViewById(R.id.text_empty_doramas);

        movieAdapter = new MovieAdapter(this::openDetail);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(movieAdapter);
    }

    private void setupViewModel() {
        doramasViewModel = new ViewModelProvider(this).get(DoramasViewModel.class);

        doramasViewModel.getLoading().observe(this, isLoading ->
                progressBar.setVisibility(Boolean.TRUE.equals(isLoading) ? View.VISIBLE : View.GONE)
        );

        doramasViewModel.getDoramas().observe(this, doramas -> {
            movieAdapter.submitMovies(doramas);
            boolean hasItems = doramas != null && !doramas.isEmpty();
            emptyText.setVisibility(hasItems ? View.GONE : View.VISIBLE);
            recyclerView.setVisibility(hasItems ? View.VISIBLE : View.GONE);
        });

        doramasViewModel.getError().observe(this, errorMessage -> {
            if (errorMessage != null && !errorMessage.trim().isEmpty()) {
                Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void openDetail(Movie movie) {
        Intent intent = new Intent(this, DetailActivity.class);
        intent.putExtra(DetailActivity.EXTRA_MOVIE_ID, movie.getId());
        intent.putExtra(DetailActivity.EXTRA_MOVIE_TITLE, movie.getTitle());
        intent.putExtra(DetailActivity.EXTRA_IS_TV_CONTENT, true);
        startActivity(intent);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
