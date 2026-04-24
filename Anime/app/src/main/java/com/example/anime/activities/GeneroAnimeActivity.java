package com.example.anime.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.AnimeDetailActivity;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.google.android.material.appbar.MaterialToolbar;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GeneroAnimeActivity extends AppCompatActivity {

    public static final String EXTRA_GENERO_SLUG  = "genero_slug";
    public static final String EXTRA_GENERO_NOMBRE = "genero_nombre";

    private RecyclerView rvAnimes;
    private ProgressBar progressBar;
    private ProgressBar progressPaging;
    private GeneroAdapter adapter;
    private List<AnimeItem> animeList = new ArrayList<>();

    private String generoSlug;
    private int currentPage = 1;
    private int totalPages = 1;
    private boolean isLoading = false;
    private boolean initialLoadDone = false;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_genero_anime);

        generoSlug  = getIntent().getStringExtra(EXTRA_GENERO_SLUG);
        String nombre = getIntent().getStringExtra(EXTRA_GENERO_NOMBRE);
        if (nombre == null) nombre = "Anime";

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(nombre);
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        progressBar   = findViewById(R.id.progressBar);
        progressPaging = findViewById(R.id.progressPaging);
        rvAnimes      = findViewById(R.id.rvAnimes);

        GridLayoutManager glm = new GridLayoutManager(this, 3);
        rvAnimes.setLayoutManager(glm);
        adapter = new GeneroAdapter(animeList, item -> {
            Intent intent = new Intent(this, AnimeDetailActivity.class);
            intent.putExtra("detailUrl", item.getDetailUrl());
            intent.putExtra("animeItem", item);
            startActivity(intent);
        });
        rvAnimes.setAdapter(adapter);

        // Paginación infinita
        rvAnimes.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy <= 0 || isLoading) return;
                GridLayoutManager lm = (GridLayoutManager) rv.getLayoutManager();
                if (lm == null) return;
                int total = lm.getItemCount();
                int lastVisible = lm.findLastVisibleItemPosition();
                if (lastVisible >= total - 6 && currentPage < totalPages) {
                    currentPage++;
                    loadPage(currentPage);
                }
            }
        });

        loadInitial();
    }

    private void loadInitial() {
        progressBar.setVisibility(View.VISIBLE);
        executor.execute(() -> {
            try {
                int pages = AnimeAV1Scraper.getTotalPages(generoSlug);
                List<AnimeItem> items = AnimeAV1Scraper.fetchByGenre(generoSlug, 1, 30);
                for (AnimeItem item : items) item.setFuente("animeav1");
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    totalPages = pages;
                    animeList.addAll(items);
                    adapter.notifyDataSetChanged();
                    initialLoadDone = true;
                    if (items.isEmpty()) {
                        Toast.makeText(this, "No se encontraron animes", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void loadPage(int page) {
        if (isLoading) return;
        isLoading = true;
        progressPaging.setVisibility(View.VISIBLE);
        executor.execute(() -> {
            try {
                List<AnimeItem> items = AnimeAV1Scraper.fetchByGenre(generoSlug, page, 30);
                for (AnimeItem item : items) item.setFuente("animeav1");
                mainHandler.post(() -> {
                    progressPaging.setVisibility(View.GONE);
                    isLoading = false;
                    int start = animeList.size();
                    animeList.addAll(items);
                    adapter.notifyItemRangeInserted(start, items.size());
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    progressPaging.setVisibility(View.GONE);
                    isLoading = false;
                    currentPage--;
                });
            }
        });
    }

    @Override
    public boolean onSupportNavigateUp() { finish(); return true; }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }

    // ── Adapter interno ──
    interface OnItemClick { void onClick(AnimeItem item); }

    static class GeneroAdapter extends RecyclerView.Adapter<GeneroAdapter.VH> {
        private final List<AnimeItem> list;
        private final OnItemClick listener;

        GeneroAdapter(List<AnimeItem> list, OnItemClick listener) {
            this.list = list;
            this.listener = listener;
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_anime_grid, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            AnimeItem item = list.get(position);
            holder.tvTitle.setText(item.getTitulo());
            Glide.with(holder.itemView.getContext())
                    .load(item.getImagenUrl())
                    .placeholder(R.drawable.ic_launcher_foreground)
                    .error(R.drawable.ic_launcher_foreground)
                    .into(holder.ivPoster);
            holder.itemView.setOnClickListener(v -> listener.onClick(item));
        }

        @Override public int getItemCount() { return list.size(); }

        static class VH extends RecyclerView.ViewHolder {
            ImageView ivPoster;
            TextView tvTitle;
            VH(@NonNull View v) {
                super(v);
                ivPoster = v.findViewById(R.id.ivPoster);
                tvTitle  = v.findViewById(R.id.tvTitle);
            }
        }
    }
}
