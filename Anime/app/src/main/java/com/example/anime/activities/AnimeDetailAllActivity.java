package com.example.anime.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.R;
import com.example.anime.adapters.SeasonAdapter;
import com.example.anime.models.AnimeDetail;
import com.example.anime.network.JKAnimeScraper;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AnimeDetailAllActivity extends AppCompatActivity {

    public static final String EXTRA_DETAIL_URL = "detail_url";

    private ImageView ivPoster;
    private TextView tvTitle, tvDescription;
    private RecyclerView rvSeasons;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_anime_detail_all);

        ivPoster = findViewById(R.id.ivPoster);
        tvTitle = findViewById(R.id.tvTitle);
        tvDescription = findViewById(R.id.tvDescription);
        rvSeasons = findViewById(R.id.rvSeasons);

        rvSeasons.setLayoutManager(new LinearLayoutManager(this));

        String detailUrl = getIntent().getStringExtra(EXTRA_DETAIL_URL);
        if (detailUrl != null && !detailUrl.isEmpty()) {
            loadDetail(detailUrl);
        } else {
            // Nothing to load
            tvTitle.setText(R.string.app_name);
        }
    }

    private void loadDetail(String url) {
        // background fetch
        executor.submit(() -> {
            try {
                AnimeDetail detail = JKAnimeScraper.getAnimeDetail(url);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    bindDetail(detail);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    tvTitle.setText("Error cargando detalle");
                });
            }
        });
    }

    private void bindDetail(AnimeDetail detail) {
        if (detail == null) return;
        if (detail.getPoster() != null && !detail.getPoster().isEmpty()) {
            Glide.with(this).load(detail.getPoster()).placeholder(R.drawable.ic_launcher_foreground).into(ivPoster);
        }
        tvTitle.setText(detail.getTitle() == null ? "" : detail.getTitle());
        tvDescription.setText(detail.getDescription() == null ? "" : detail.getDescription());

        List<com.example.anime.models.Season> seasons = detail.getSeasons();
        SeasonAdapter adapter = new SeasonAdapter(this, seasons, episode -> {
            // On episode click: open EpisodeDetailActivity
            com.example.anime.models.AnimeItem item = buildEpisodeItem(detail, episode);
            if (item.getDetailUrl() == null || item.getDetailUrl().trim().isEmpty()) {
                return;
            }
            Intent it = new Intent(AnimeDetailAllActivity.this, com.example.anime.activities.EpisodeDetailActivity.class);
            it.putExtra("anime_item", item);
            startActivity(it);
        });
        rvSeasons.setAdapter(adapter);
    }

    private com.example.anime.models.AnimeItem buildEpisodeItem(AnimeDetail detail,
                                                               com.example.anime.models.Episode episode) {
        String title = "";
        if (detail != null && detail.getTitle() != null) {
            title = detail.getTitle();
        } else if (tvTitle != null) {
            title = tvTitle.getText().toString();
        }

        String episodeLabel = "Episodio";
        if (episode != null) {
            if (episode.getEpisodeNumber() != null && !episode.getEpisodeNumber().trim().isEmpty()) {
                episodeLabel = "Episodio " + episode.getEpisodeNumber().trim();
            } else if (episode.getTitle() != null && !episode.getTitle().trim().isEmpty()) {
                episodeLabel = episode.getTitle().trim();
            }
        }

        String poster = (detail != null && detail.getPoster() != null) ? detail.getPoster() : "";
        if ((poster == null || poster.isEmpty()) && episode != null && episode.getThumbnail() != null) {
            poster = episode.getThumbnail();
        }

        String url = episode != null ? episode.getDetailUrl() : "";
        com.example.anime.models.AnimeItem item = new com.example.anime.models.AnimeItem(
                title,
                episodeLabel,
                poster,
                url,
                0
        );
        item.setFuente("jkanime");
        item.setAnime(false);
        return item;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
