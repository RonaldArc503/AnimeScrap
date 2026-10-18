package com.ronaldcolocho.pelirex.ui.home;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.ronaldcolocho.pelirex.R;
import com.ronaldcolocho.pelirex.model.Movie;
import com.ronaldcolocho.pelirex.network.ApiConstants;
import com.ronaldcolocho.pelirex.ui.detail.DetailActivity;
import com.ronaldcolocho.pelirex.ui.doramas.DoramasActivity;

import java.util.List;

public class HomeActivity extends AppCompatActivity {

    private HomeViewModel homeViewModel;
    private ProgressBar progressBar;
    private ImageView imgHeroBackdrop;
    private TextView txtHeroTitle;
    private Button btnHeroPlay;

    private HorizontalMovieAdapter destacadasAdapter;
    private HorizontalMovieAdapter esteAnoAdapter;
    private HorizontalMovieAdapter seriesPopularesAdapter;
    private HorizontalMovieAdapter comediaAdapter;
    private HorizontalMovieAdapter trilogiasAdapter;

    private Movie heroMovie;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        setupViews();
        setupSectionRecyclerViews();
        setupBottomNavigation();
        setupViewModel();

        homeViewModel.loadAllSections();
    }

    private void setupViews() {
        progressBar = findViewById(R.id.progress_home);
        imgHeroBackdrop = findViewById(R.id.img_hero_backdrop);
        txtHeroTitle = findViewById(R.id.txt_hero_title);
        btnHeroPlay = findViewById(R.id.btn_hero_play);

        btnHeroPlay.setOnClickListener(v -> {
            if (heroMovie != null) {
                openDetail(heroMovie);
            }
        });
    }

    private void setupSectionRecyclerViews() {
        destacadasAdapter = new HorizontalMovieAdapter(this::openDetail);
        esteAnoAdapter = new HorizontalMovieAdapter(this::openDetail);
        seriesPopularesAdapter = new HorizontalMovieAdapter(this::openDetail);
        comediaAdapter = new HorizontalMovieAdapter(this::openDetail);
        trilogiasAdapter = new HorizontalMovieAdapter(this::openDetail);

        setupHorizontalRecycler(R.id.recycler_destacadas, destacadasAdapter);
        setupHorizontalRecycler(R.id.recycler_este_ano, esteAnoAdapter);
        setupHorizontalRecycler(R.id.recycler_series_populares, seriesPopularesAdapter);
        setupHorizontalRecycler(R.id.recycler_comedia, comediaAdapter);
        setupHorizontalRecycler(R.id.recycler_trilogias, trilogiasAdapter);
    }

    private void setupHorizontalRecycler(int recyclerViewId, HorizontalMovieAdapter adapter) {
        RecyclerView recyclerView = findViewById(recyclerViewId);
        LinearLayoutManager layoutManager =
                new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false);
        recyclerView.setLayoutManager(layoutManager);
        recyclerView.setAdapter(adapter);
        recyclerView.setHasFixedSize(false);
    }

    private void setupBottomNavigation() {
        setupNavClick(R.id.nav_home, true);
        setupNavClick(R.id.nav_search, false);
        setupNavClick(R.id.nav_movies, false);
        setupNavClick(R.id.nav_series, false);
        setupNavClick(R.id.nav_doramas, false);
        setupNavClick(R.id.nav_canales, false);
        setupNavClick(R.id.nav_football, false);
    }

    private void setupNavClick(int navItemId, boolean isInitiallySelected) {
        LinearLayout navItem = findViewById(navItemId);
        if (navItem == null) {
            return;
        }

        applyNavSelection(navItem, isInitiallySelected);
        navItem.setOnClickListener(v -> {
            clearAllNavSelection();
            applyNavSelection(navItem, true);

            if (navItemId == R.id.nav_doramas) {
                startActivity(new Intent(this, DoramasActivity.class));
                return;
            }

            if (navItemId != R.id.nav_home) {
                Toast.makeText(this, R.string.coming_soon, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void clearAllNavSelection() {
        int[] navIds = {
                R.id.nav_home,
                R.id.nav_search,
                R.id.nav_movies,
                R.id.nav_series,
                R.id.nav_doramas,
                R.id.nav_canales,
                R.id.nav_football
        };

        for (int navId : navIds) {
            LinearLayout item = findViewById(navId);
            if (item != null) {
                applyNavSelection(item, false);
            }
        }
    }

    private void applyNavSelection(LinearLayout navItem, boolean selected) {
        int color = getColor(selected ? R.color.netflix_red : android.R.color.white);

        for (int i = 0; i < navItem.getChildCount(); i++) {
            View child = navItem.getChildAt(i);
            if (child instanceof ImageView) {
                ((ImageView) child).setColorFilter(color);
            } else if (child instanceof TextView) {
                ((TextView) child).setTextColor(color);
            }
        }
    }

    private void setupViewModel() {
        homeViewModel = new ViewModelProvider(this).get(HomeViewModel.class);

        homeViewModel.getLoading().observe(this, isLoading ->
                progressBar.setVisibility(Boolean.TRUE.equals(isLoading) ? View.VISIBLE : View.GONE)
        );

        homeViewModel.getErrorMessage().observe(this, msg -> {
            if (msg != null && !msg.trim().isEmpty()) {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            }
        });

        homeViewModel.getDestacadas().observe(this, movies -> {
            destacadasAdapter.submitMovies(movies);
            updateHero(movies);
        });

        homeViewModel.getEsteAno().observe(this, esteAnoAdapter::submitMovies);
        homeViewModel.getSeriesPopulares().observe(this, seriesPopularesAdapter::submitMovies);
        homeViewModel.getComedia().observe(this, comediaAdapter::submitMovies);
        homeViewModel.getTrilogias().observe(this, trilogiasAdapter::submitMovies);
    }

    private void updateHero(List<Movie> movies) {
        if (movies == null || movies.isEmpty()) return;
        heroMovie = movies.get(0);
        txtHeroTitle.setText(heroMovie.getTitle());

        String backdropPath = heroMovie.getBackdropPath();
        if (backdropPath != null && !backdropPath.isEmpty()) {
            Glide.with(this)
                    .load(ApiConstants.IMAGE_BASE_URL + backdropPath)
                    .centerCrop()
                    .into(imgHeroBackdrop);
        }
    }

    private void openDetail(Movie movie) {
        Intent intent = new Intent(this, DetailActivity.class);
        intent.putExtra(DetailActivity.EXTRA_MOVIE_ID, movie.getId());
        intent.putExtra(DetailActivity.EXTRA_MOVIE_TITLE, movie.getTitle());
        intent.putExtra(DetailActivity.EXTRA_IS_TV_CONTENT, movie.isTvContent());
        startActivity(intent);
    }
}

