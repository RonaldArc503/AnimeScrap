package com.example.anime;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.example.anime.adapters.SeasonAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.network.AnimeDetailScraper;

import java.util.List;

public class AnimeDetailActivity extends AppCompatActivity {

    private ImageView ivAnimeImage;
    private TextView tvTitle, tvSynopsis, tvEpisodeCount, tvDetailError, tvLatinoBadge;
    private RecyclerView rvSeasons;
    private ProgressBar progress;
    private CardView cardSynopsis;
    private View layoutEpisodeInfo;
    private CollapsingToolbarLayout collapsingToolbar;
    private FloatingActionButton fabFavorite;
    private String detailUrl;
    private com.example.anime.adapters.SeasonAdapter seasonAdapter;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_anime_detail);

        // ── Toolbar con flecha de regreso ──
        androidx.appcompat.widget.Toolbar toolbar = findViewById(R.id.toolbar);
        collapsingToolbar = findViewById(R.id.collapsingToolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        toolbar.setNavigationOnClickListener(v -> finish());
        collapsingToolbar.setTitle("");

        // ── Bind views ──
        ivAnimeImage    = findViewById(R.id.ivAnimeImage);
        tvTitle         = findViewById(R.id.tvAnimeTitle);
        tvSynopsis      = findViewById(R.id.tvAnimeSynopsis);
        tvEpisodeCount  = findViewById(R.id.tvEpisodeCount);
        rvSeasons       = findViewById(R.id.rvSeasons);
        progress        = findViewById(R.id.progressDetail);
        tvDetailError   = findViewById(R.id.tvDetailError);
        cardSynopsis    = findViewById(R.id.cardSynopsis);
        layoutEpisodeInfo = findViewById(R.id.layoutEpisodeInfo);
        tvLatinoBadge   = findViewById(R.id.tvLatinoBadge);

        rvSeasons.setLayoutManager(new LinearLayoutManager(this));
        rvSeasons.setHasFixedSize(false);
        rvSeasons.setItemViewCacheSize(4);
        rvSeasons.setNestedScrollingEnabled(false);

        fabFavorite = findViewById(R.id.fabFavorite);

        // ── Obtener URL ──
        detailUrl = getIntent().getStringExtra("detailUrl");
        if (detailUrl == null || detailUrl.isEmpty()) {
            Toast.makeText(this, "No se recibió la URL de detalle", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // ── Cargar detalle ──
        progress.setVisibility(View.VISIBLE);
        tvDetailError.setVisibility(View.GONE);

        AnimeDetailScraper.fetch(this, detailUrl, new AnimeDetailScraper.DetailCallback() {
            @Override
            public void onResult(AnimeDetail detail) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    bindDetail(detail);
                });
            }

            @Override
            public void onError(Exception e) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    tvDetailError.setText("Error cargando detalle: " + e.getMessage());
                    tvDetailError.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    private void bindDetail(AnimeDetail detail) {
        // ── Título ──
        if (detail.getTitle() != null) {
            tvTitle.setText(detail.getTitle());
            collapsingToolbar.setTitle(detail.getTitle());
        }

        // ── Imagen ──
        if (detail.getPoster() != null && !detail.getPoster().isEmpty()) {
            Glide.with(this)
                    .load(detail.getPoster())
                    .placeholder(R.drawable.ic_launcher_foreground)
                    .into(ivAnimeImage);
        }

        // ── Sinopsis ──
        if (detail.getDescription() != null && !detail.getDescription().isEmpty()) {
            tvSynopsis.setText(detail.getDescription());
            cardSynopsis.setVisibility(View.VISIBLE);
        }

        // ── Badge Latino ──
        if (detail.isHasLatino()) {
            tvLatinoBadge.setVisibility(View.VISIBLE);
        } else {
            tvLatinoBadge.setVisibility(View.GONE);
        }

        // ── Episodios ──
        List<Season> seasons = detail.getSeasons();
        if (seasons == null || seasons.isEmpty()) {
            tvDetailError.setText("No se encontraron episodios");
            tvDetailError.setVisibility(View.VISIBLE);
            return;
        }

        // Conteo total de episodios
        int totalEps = 0;
        for (Season s : seasons) {
            totalEps += s.getEpisodes().size();
        }
        if (totalEps > 0) {
            tvEpisodeCount.setText(totalEps + " Episodios");
            layoutEpisodeInfo.setVisibility(View.VISIBLE);
        }

        // Datos para navegación al episodio
        final String animeTitle  = detail.getTitle()  != null ? detail.getTitle()  : "";
        final String animePoster = detail.getPoster()  != null ? detail.getPoster()  : "";

        // ── Botón favorito ──
        final AnimeItem favItem = new AnimeItem(animeTitle, "", animePoster, detailUrl, 0);
        updateFabIcon(favItem);
        fabFavorite.setOnClickListener(v -> {
            if (FavoritesManager.isFavorite(this, favItem)) {
                FavoritesManager.removeFavorite(this, favItem);
                Toast.makeText(this, "Eliminado de favoritos", Toast.LENGTH_SHORT).show();
            } else {
                FavoritesManager.addFavorite(this, favItem);
                Toast.makeText(this, "Agregado a favoritos ♥", Toast.LENGTH_SHORT).show();
            }
            updateFabIcon(favItem);
        });

        seasonAdapter = new SeasonAdapter(this, seasons, episode -> {
            if (episode == null || episode.getDetailUrl() == null) return;

            com.example.anime.models.AnimeItem epItem = new com.example.anime.models.AnimeItem(
                    animeTitle,
                    episode.getTitle() != null ? episode.getTitle()
                            : (episode.getEpisodeNumber() != null
                            ? "Episodio " + episode.getEpisodeNumber() : "Episodio"),
                    animePoster,
                    episode.getDetailUrl(),
                    0
            );

            Intent i = new Intent(AnimeDetailActivity.this,
                    com.example.anime.activities.EpisodeDetailActivity.class);
            i.putExtra("anime_item", epItem);
            startActivity(i);
        });
        rvSeasons.setAdapter(seasonAdapter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (seasonAdapter != null) seasonAdapter.notifyDataSetChanged();
    }

    private void updateFabIcon(AnimeItem item) {
        if (FavoritesManager.isFavorite(this, item)) {
            fabFavorite.setImageResource(R.drawable.ic_favorite);
        } else {
            fabFavorite.setImageResource(R.drawable.ic_favorite_border);
        }
    }
}
