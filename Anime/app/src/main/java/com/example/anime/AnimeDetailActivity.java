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
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.AnimeAV1Scraper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
    private SeasonAdapter seasonAdapter;
    private List<String> seasonUrls = new ArrayList<>();
    private AnimeItem parentAnimeItem;
    private ExecutorService executor = Executors.newSingleThreadExecutor();
    private Set<String> loadingSeasonUrls = new HashSet<>();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_anime_detail);

        // Toolbar con flecha de regreso
        androidx.appcompat.widget.Toolbar toolbar = findViewById(R.id.toolbar);
        collapsingToolbar = findViewById(R.id.collapsingToolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        toolbar.setNavigationOnClickListener(v -> finish());
        collapsingToolbar.setTitle("");

        // Bind views
        ivAnimeImage = findViewById(R.id.ivAnimeImage);
        tvTitle = findViewById(R.id.tvAnimeTitle);
        tvSynopsis = findViewById(R.id.tvAnimeSynopsis);
        tvEpisodeCount = findViewById(R.id.tvEpisodeCount);
        rvSeasons = findViewById(R.id.rvSeasons);
        progress = findViewById(R.id.progressDetail);
        tvDetailError = findViewById(R.id.tvDetailError);
        cardSynopsis = findViewById(R.id.cardSynopsis);
        layoutEpisodeInfo = findViewById(R.id.layoutEpisodeInfo);
        tvLatinoBadge = findViewById(R.id.tvLatinoBadge);

        rvSeasons.setLayoutManager(new LinearLayoutManager(this));
        rvSeasons.setHasFixedSize(false);
        rvSeasons.setItemViewCacheSize(4);
        rvSeasons.setNestedScrollingEnabled(false);

        fabFavorite = findViewById(R.id.fabFavorite);

        // Obtener URL e información del item
        detailUrl = getIntent().getStringExtra("detailUrl");

        try {
            parentAnimeItem = (AnimeItem) getIntent().getSerializableExtra("animeItem");
            if (parentAnimeItem != null && parentAnimeItem.getSeasonUrls() != null) {
                seasonUrls = parentAnimeItem.getSeasonUrls();
                android.util.Log.d("AnimeDetailActivity", "Received " + seasonUrls.size() + " season URLs");
            }
        } catch (Exception e) {
            android.util.Log.w("AnimeDetailActivity", "Could not get animeItem: " + e.getMessage());
        }

        if (detailUrl == null || detailUrl.isEmpty()) {
            Toast.makeText(this, "No se recibió la URL de detalle", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Cargar detalle
        progress.setVisibility(View.VISIBLE);
        tvDetailError.setVisibility(View.GONE);

        // Leer la fuente explícita pasada por el Intent (p. ej. desde el carrusel)
        String fuente = getIntent().getStringExtra("fuente");
        if (fuente == null) fuente = "jkanime";
        fetchDetailForUrl(detailUrl, fuente);
    }

    /**
     * Detecta la fuente del AnimeItem recibido por Intent.
     * Retorna "animev1", "latinoyt", "jkanime", etc.
     */
    private String detectFuente() {
        try {
            if (parentAnimeItem != null && parentAnimeItem.getFuente() != null) {
                return parentAnimeItem.getFuente().toLowerCase();
            }
        } catch (Exception ignored) {}

        // Fallback: inferir por URL
        if (detailUrl != null) {
            String lower = detailUrl.toLowerCase();
            if (lower.contains("animeav1.com")) return "animeav1";
            if (lower.contains("animev1.com")) return "animev1";
            if (lower.contains("latinoyt.com")) return "latinoyt";
        }
        return "jkanime";
    }

    private boolean isAnimeAV1Source() {
        if (parentAnimeItem == null) return false;
        String fuente = parentAnimeItem.getFuente() != null ? parentAnimeItem.getFuente().toLowerCase().trim() : "";
        if ("animeav1".equals(fuente)) return true;
        String url = parentAnimeItem.getDetailUrl();
        return url != null && url.contains("animeav1.com");
    }

    /**
     * Llama al scraper correcto según la fuente.
     */
    private void fetchDetailForUrl(String url, String fuente) {
        executor.execute(() -> {
            try {
                final AnimeDetail detail;

                if ("animev1".equals(fuente) || (url != null && url.toLowerCase().contains("animev1.com"))) {
                    android.util.Log.d("AnimeDetailActivity", "Using AnimeV1Scraper for: " + url);
                    detail = AnimeV1Scraper.getAnimeDetail(url);
                } else if ("animeav1".equals(fuente) || (url != null && url.toLowerCase().contains("animeav1.com"))) {
                    android.util.Log.d("AnimeDetailActivity", "Using AnimeAV1Scraper for: " + url);
                    detail = AnimeAV1Scraper.getAnimeDetail(url);
                } else {
                    android.util.Log.d("AnimeDetailActivity", "Using JKAnimeScraper for: " + url);
                    detail = JKAnimeScraper.getAnimeDetail(url);
                }

                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    progress.setVisibility(View.GONE);
                    bindDetail(detail);

                    // Cargar temporadas adicionales después de mostrar el detalle principal
                    if (!seasonUrls.isEmpty()) {
                        loadAdditionalSeasons(detail);
                    }
                });
            } catch (Exception e) {
                android.util.Log.e("AnimeDetailActivity", "Error fetching detail", e);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    progress.setVisibility(View.GONE);
                    tvDetailError.setText("Error cargando detalle: " + e.getMessage());
                    tvDetailError.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    private void bindDetail(AnimeDetail detail) {
        // Título
        if (detail.getTitle() != null) {
            tvTitle.setText(detail.getTitle());
            collapsingToolbar.setTitle(detail.getTitle());
        }

        // Imagen
        if (detail.getPoster() != null && !detail.getPoster().isEmpty()) {
            Glide.with(this)
                    .load(detail.getPoster())
                    .placeholder(R.drawable.ic_launcher_foreground)
                    .error(R.drawable.ic_launcher_foreground)
                    .into(ivAnimeImage);
        }

        // Sinopsis
        if (detail.getDescription() != null && !detail.getDescription().isEmpty()) {
            tvSynopsis.setText(detail.getDescription());
            cardSynopsis.setVisibility(View.VISIBLE);
        } else {
            cardSynopsis.setVisibility(View.GONE);
        }

        // Badge Latino
        if (detail.isHasLatino()) {
            tvLatinoBadge.setVisibility(View.VISIBLE);
        } else {
            tvLatinoBadge.setVisibility(View.GONE);
        }

        // Episodios
        List<Season> seasons = detail.getSeasons();
        if (seasons == null || seasons.isEmpty()) {
            tvDetailError.setText("No se encontraron episodios");
            tvDetailError.setVisibility(View.VISIBLE);
            layoutEpisodeInfo.setVisibility(View.GONE);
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
        } else {
            layoutEpisodeInfo.setVisibility(View.GONE);
        }

        // Datos para navegación al episodio
        final String animeTitle = detail.getTitle() != null ? detail.getTitle() : "";
        final String animePoster = detail.getPoster() != null ? detail.getPoster() : "";
        final String animeFuente = detectFuente();

        // Botón favorito
        final AnimeItem favItem = new AnimeItem(animeTitle, "", animePoster, detailUrl, 0);
        favItem.setFuente(animeFuente);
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

            AnimeItem epItem = new AnimeItem(
                    animeTitle,
                    episode.getTitle() != null ? episode.getTitle()
                            : (episode.getEpisodeNumber() != null
                            ? "Episodio " + episode.getEpisodeNumber() : "Episodio"),
                    animePoster,
                    episode.getDetailUrl(),
                    0
            );
            // Propagar fuente
            epItem.setFuente(animeFuente);

            // Si hay episodios de temporadas adicionales, también preservar la fuente
            if (parentAnimeItem != null && parentAnimeItem.getFuente() != null) {
                epItem.setFuente(parentAnimeItem.getFuente());
            }

            Intent i = new Intent(AnimeDetailActivity.this, EpisodeDetailActivity.class);
            i.putExtra("anime_item", epItem);
            startActivity(i);
        });
        rvSeasons.setAdapter(seasonAdapter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Recargar datos si es necesario
        if (detailUrl != null && !detailUrl.isEmpty() && (seasonAdapter == null || seasonAdapter.getItemCount() == 0)) {
            progress.setVisibility(View.VISIBLE);
            tvDetailError.setVisibility(View.GONE);
            fetchDetailForUrl(detailUrl, detectFuente());
        }
    }

    private void updateFabIcon(AnimeItem item) {
        if (FavoritesManager.isFavorite(this, item)) {
            fabFavorite.setImageResource(R.drawable.ic_favorite);
        } else {
            fabFavorite.setImageResource(R.drawable.ic_favorite_border);
        }
    }

    /**
     * Carga episodios de temporadas adicionales y los agrega al detalle actual
     */
    private void loadAdditionalSeasons(AnimeDetail mainDetail) {
        if (seasonUrls == null || seasonUrls.isEmpty()) return;

        for (String seasonUrl : seasonUrls) {
            if (seasonUrl == null || seasonUrl.isEmpty()) continue;
            if (loadingSeasonUrls.contains(seasonUrl)) continue;

            loadingSeasonUrls.add(seasonUrl);

            executor.execute(() -> {
                try {
                    android.util.Log.d("AnimeDetailActivity", "Loading additional season: " + seasonUrl);

                    AnimeDetail seasonDetail;
                    String fuente = detectFuente();

                    if ("animev1".equals(fuente) || seasonUrl.toLowerCase().contains("animev1.com")) {
                        seasonDetail = AnimeV1Scraper.getAnimeDetail(seasonUrl);
                    } else if ("animeav1".equals(fuente) || seasonUrl.toLowerCase().contains("animeav1.com")) {
                        seasonDetail = AnimeAV1Scraper.getAnimeDetail(seasonUrl);
                    } else {
                        seasonDetail = AnimeDetailScraper.fetchSync(seasonUrl);
                    }

                    if (seasonDetail != null && seasonDetail.getSeasons() != null && !seasonDetail.getSeasons().isEmpty()) {
                        runOnUiThread(() -> {
                            if (isDestroyed() || isFinishing()) return;

                            // Agregar las temporadas al detalle principal
                            for (Season season : seasonDetail.getSeasons()) {
                                if (!mainDetail.getSeasons().contains(season)) {
                                    mainDetail.getSeasons().add(season);
                                }
                            }

                            // Actualizar el adapter
                            if (seasonAdapter != null) {
                                seasonAdapter.notifyDataSetChanged();
                            }

                            // Actualizar conteo de episodios
                            int totalEps = 0;
                            for (Season s : mainDetail.getSeasons()) {
                                totalEps += s.getEpisodes().size();
                            }
                            if (totalEps > 0) {
                                tvEpisodeCount.setText(totalEps + " Episodios");
                                layoutEpisodeInfo.setVisibility(View.VISIBLE);
                            }

                            android.util.Log.d("AnimeDetailActivity", "Additional season loaded, total episodes: " + totalEps);
                        });
                    }
                } catch (Exception e) {
                    android.util.Log.w("AnimeDetailActivity", "Error loading additional season: " + e.getMessage());
                } finally {
                    loadingSeasonUrls.remove(seasonUrl);
                }
            });
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (executor != null && !executor.isShutdown()) {
            executor.shutdown();
        }
    }
}