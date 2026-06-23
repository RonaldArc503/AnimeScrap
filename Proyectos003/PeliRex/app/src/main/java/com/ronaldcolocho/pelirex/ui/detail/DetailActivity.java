package com.ronaldcolocho.pelirex.ui.detail;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.ronaldcolocho.pelirex.R;
import com.ronaldcolocho.pelirex.model.Genre;
import com.ronaldcolocho.pelirex.model.MovieDetail;
import com.ronaldcolocho.pelirex.network.ApiConstants;
import com.ronaldcolocho.pelirex.provider.VideoSource;
import com.ronaldcolocho.pelirex.ui.player.PlayerActivity;

import java.util.List;

public class DetailActivity extends AppCompatActivity {
    public static final String EXTRA_MOVIE_ID = "movieId";
    public static final String EXTRA_MOVIE_TITLE = "movieTitle";
    public static final String EXTRA_IS_TV_CONTENT = "isTvContent";
    public static final String EXTRA_STREAM_URL = "streamUrl";
    public static final String EXTRA_QUALITY = "quality";

    private int movieId;
    private boolean isTvContent;
    private String movieTitle;
    private String movieOverview;
    private String movieOriginalTitle;
    private DetailViewModel detailViewModel;
    private ProgressBar progressBar;
    private View contentView;
    private ImageView backdropImageView;
    private ImageView posterImageView;
    private TextView titleTextView;
    private TextView yearTextView;
    private TextView ratingTextView;
    private TextView genresTextView;
    private TextView overviewTextView;
    private Button playButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);

        readIntentExtras();
        setupViews();
        setupViewModel();

        detailViewModel.loadMovieDetail(movieId, isTvContent);
    }

    private void readIntentExtras() {
        movieId = getIntent().getIntExtra(EXTRA_MOVIE_ID, 0);
        isTvContent = getIntent().getBooleanExtra(EXTRA_IS_TV_CONTENT, false);
        movieTitle = getIntent().getStringExtra(EXTRA_MOVIE_TITLE);
        if (movieTitle == null) {
            movieTitle = "";
        }

        movieOverview = "";
        movieOriginalTitle = "";
    }

    private void setupViews() {
        progressBar = findViewById(R.id.progress_detail);
        contentView = findViewById(R.id.content_detail);
        backdropImageView = findViewById(R.id.image_detail_backdrop);
        posterImageView = findViewById(R.id.image_detail_poster);
        titleTextView = findViewById(R.id.text_detail_title);
        yearTextView = findViewById(R.id.text_detail_year);
        ratingTextView = findViewById(R.id.text_detail_rating);
        genresTextView = findViewById(R.id.text_detail_genres);
        overviewTextView = findViewById(R.id.text_detail_overview);
        playButton = findViewById(R.id.btnPlay);

        titleTextView.setText(valueOrFallback(movieTitle, getString(R.string.detail_unknown_title)));

        playButton.setOnClickListener(view ->
            detailViewModel.loadMovieSources(movieTitle, movieOverview, movieOriginalTitle)
        );
    }

    private void setupViewModel() {
        detailViewModel = new ViewModelProvider(this).get(DetailViewModel.class);

        detailViewModel.getMovieDetail().observe(this, this::bindMovieDetail);

        detailViewModel.getLoading().observe(this, isLoading -> {
            boolean showLoading = Boolean.TRUE.equals(isLoading);
            progressBar.setVisibility(showLoading ? View.VISIBLE : View.GONE);
            contentView.setVisibility(showLoading ? View.GONE : View.VISIBLE);
        });

        detailViewModel.getError().observe(this, errorMessage -> {
            if (errorMessage != null && !errorMessage.trim().isEmpty()) {
                Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show();
            }
        });

        detailViewModel.getSourceLoading().observe(this, isLoading -> {
            boolean loadingSources = Boolean.TRUE.equals(isLoading);
            progressBar.setVisibility(loadingSources ? View.VISIBLE : View.GONE);
            playButton.setEnabled(!loadingSources);
        });

        detailViewModel.getSourceError().observe(this, errorMessage -> {
            if (errorMessage == null || errorMessage.trim().isEmpty()) {
                return;
            }

            if (errorMessage.contains("No hay fuentes")) {
                showNoSourcesDialog();
            } else {
                Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show();
            }
        });

        detailViewModel.getVideoSources().observe(this, sources -> {
            if (sources == null || sources.isEmpty()) {
                showNoSourcesDialog();
                return;
            }

            VideoSource firstSource = sources.get(0);
            android.util.Log.d("DetailActivity", "Auto seleccion primer server: " + firstSource.getDisplayLabel());
            openPlayer(firstSource);
        });
    }

    private void bindMovieDetail(MovieDetail detail) {
        if (detail == null) {
            return;
        }

        movieTitle = valueOrFallback(detail.getTitle(), movieTitle);
        movieOverview = valueOrFallback(detail.getOverview(), "");
        movieOriginalTitle = valueOrFallback(detail.getOriginalTitle(), "");

        titleTextView.setText(valueOrFallback(detail.getTitle(), getString(R.string.detail_unknown_title)));
        yearTextView.setText(getReleaseYear(detail.getReleaseDate()));
        ratingTextView.setText(getString(R.string.movie_rating, detail.getVoteAverage()));
        genresTextView.setText(buildGenresText(detail.getGenres()));
        overviewTextView.setText(valueOrFallback(detail.getOverview(), getString(R.string.detail_no_overview)));

        loadImage(backdropImageView, detail.getBackdropPath());
        loadImage(posterImageView, detail.getPosterPath());
    }

    private void loadImage(ImageView imageView, String imagePath) {
        if (imagePath == null || imagePath.trim().isEmpty()) {
            imageView.setImageDrawable(null);
            return;
        }

        Glide.with(this)
                .load(buildImageUrl(imagePath))
                .centerCrop()
                .into(imageView);
    }

    private void openPlayer(VideoSource source) {
        if (source == null || source.getUrl() == null || source.getUrl().trim().isEmpty()) {
            showNoSourcesDialog();
            return;
        }

        android.util.Log.d("DetailActivity", "URL final seleccionada: " + source.getUrl());

        Intent intent = new Intent(DetailActivity.this, PlayerActivity.class);
        intent.putExtra(EXTRA_MOVIE_ID, movieId);
        intent.putExtra(EXTRA_MOVIE_TITLE, movieTitle);
        intent.putExtra("title", movieTitle);
        intent.putExtra(EXTRA_STREAM_URL, source.getUrl());
        intent.putExtra(EXTRA_QUALITY, source.getQuality());
        startActivity(intent);
    }

    private void showNoSourcesDialog() {
        new AlertDialog.Builder(this)
                .setMessage(R.string.no_sources_available)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private String buildImageUrl(String imagePath) {
        if (imagePath.startsWith("/")) {
            return ApiConstants.IMAGE_BASE_URL + imagePath.substring(1);
        }

        return ApiConstants.IMAGE_BASE_URL + imagePath;
    }

    private String getReleaseYear(String releaseDate) {
        if (releaseDate == null || releaseDate.length() < 4) {
            return getString(R.string.detail_unknown_year);
        }

        return releaseDate.substring(0, 4);
    }

    private String buildGenresText(List<Genre> genres) {
        if (genres == null || genres.isEmpty()) {
            return getString(R.string.detail_no_genres);
        }

        StringBuilder builder = new StringBuilder();
        for (Genre genre : genres) {
            if (genre == null || genre.getName() == null || genre.getName().trim().isEmpty()) {
                continue;
            }

            if (builder.length() > 0) {
                builder.append(", ");
            }
            builder.append(genre.getName());
        }

        if (builder.length() == 0) {
            return getString(R.string.detail_no_genres);
        }

        return builder.toString();
    }

    private String valueOrFallback(String value, String fallback) {
        if (value == null || value.trim().isEmpty()) {
            return fallback;
        }

        return value;
    }
}
