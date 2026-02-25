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
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.adapters.SeasonAdapter;
import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.models.AnimeDetail;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.network.AnimeDetailScraper;

import java.util.List;

public class AnimeDetailActivity extends AppCompatActivity {

    private ImageView ivAnimeImage;
    private TextView tvTitle, tvSynopsis;
    private RecyclerView rvSeasons;
    private ProgressBar progress;
    private TextView tvDetailError;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_anime_detail);

        ivAnimeImage = findViewById(R.id.ivAnimeImage);
        tvTitle = findViewById(R.id.tvAnimeTitle);
        tvSynopsis = findViewById(R.id.tvAnimeSynopsis);
        rvSeasons = findViewById(R.id.rvSeasons);
        progress = findViewById(R.id.progressDetail);
        tvDetailError = findViewById(R.id.tvDetailError);

        Intent intent = getIntent();
        String detailUrl = intent.getStringExtra("detailUrl");
        if (detailUrl == null || detailUrl.isEmpty()) {
            Toast.makeText(this, "No se recibió la URL de detalle", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        rvSeasons.setLayoutManager(new LinearLayoutManager(this));

        // Cargar detalle en background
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
        if (detail.getTitle() != null) tvTitle.setText(detail.getTitle());
        if (detail.getPoster() != null && !detail.getPoster().isEmpty()) {
            Glide.with(this).load(detail.getPoster()).placeholder(R.drawable.ic_launcher_foreground).into(ivAnimeImage);
        }
        if (detail.getDescription() != null) tvSynopsis.setText(detail.getDescription());

        List<Season> seasons = detail.getSeasons();
        if (seasons == null || seasons.isEmpty()) return;

        SeasonAdapter sa = new SeasonAdapter(this, seasons, episode -> {
            // Abrir EpisodeDetailActivity
            if (episode != null) {
                Intent i = new Intent(AnimeDetailActivity.this, EpisodeDetailActivity.class);
                i.putExtra("episode_url", episode.getDetailUrl());
                startActivity(i);
            }
        });
        rvSeasons.setAdapter(sa);
    }
}
