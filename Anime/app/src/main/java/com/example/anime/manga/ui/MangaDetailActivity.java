package com.example.anime.manga.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.anime.R;
import com.example.anime.manga.adapters.MangaChapterAdapter;
import com.example.anime.manga.managers.MangaProgressManager;
import com.example.anime.manga.models.MangaChapter;
import com.example.anime.manga.models.MangaDetail;
import com.example.anime.manga.models.MangaProgress;
import com.example.anime.manga.network.MangaDexRepository;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

public class MangaDetailActivity extends AppCompatActivity implements MangaChapterAdapter.OnChapterClickListener {

    private String mangaId;
    private String mangaTitle;
    private String mangaCover;

    private ImageView ivHeroCover;
    private ImageView ivSmallPoster;
    private TextView tvTitle;
    private TextView tvAuthor;
    private TextView tvStatus;
    private TextView tvTags;
    private TextView tvSynopsis;
    private TextView tvSynopsisToggle;
    private MaterialButton btnStartReading;
    private TextView tvChaptersHeader;
    private TextView tvChaptersEmpty;
    private ProgressBar pbChaptersLoading;

    private RecyclerView rvChapters;
    private MangaChapterAdapter chapterAdapter;
    private final List<MangaChapter> chapterList = new ArrayList<>();

    private MangaDexRepository repository;
    private MangaProgressManager progressManager;
    private boolean isSynopsisExpanded = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_manga_detail);

        repository = MangaDexRepository.getInstance();
        progressManager = MangaProgressManager.getInstance(this);

        mangaId = getIntent().getStringExtra("manga_id");
        mangaTitle = getIntent().getStringExtra("manga_title");
        mangaCover = getIntent().getStringExtra("manga_cover");

        if (mangaId == null || mangaId.isEmpty()) {
            Toast.makeText(this, "Error: Manga no encontrado", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        initViews();
        loadData();
    }

    private void initViews() {
        Toolbar toolbar = findViewById(R.id.toolbarMangaDetail);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("");
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        ivHeroCover = findViewById(R.id.ivMangaHeroCover);
        ivSmallPoster = findViewById(R.id.ivMangaSmallPoster);
        tvTitle = findViewById(R.id.tvDetailTitle);
        tvAuthor = findViewById(R.id.tvDetailAuthor);
        tvStatus = findViewById(R.id.tvDetailStatus);
        tvTags = findViewById(R.id.tvDetailTags);
        tvSynopsis = findViewById(R.id.tvDetailSynopsis);
        tvSynopsisToggle = findViewById(R.id.tvSynopsisToggle);
        btnStartReading = findViewById(R.id.btnStartReading);
        tvChaptersHeader = findViewById(R.id.tvChaptersHeader);
        tvChaptersEmpty = findViewById(R.id.tvChaptersEmpty);
        pbChaptersLoading = findViewById(R.id.pbChaptersLoading);

        rvChapters = findViewById(R.id.rvMangaChapters);
        rvChapters.setLayoutManager(new LinearLayoutManager(this));
        chapterAdapter = new MangaChapterAdapter(this);
        rvChapters.setAdapter(chapterAdapter);

        if (mangaTitle != null) tvTitle.setText(mangaTitle);
        loadCoverImages(mangaCover);

        tvSynopsisToggle.setOnClickListener(v -> toggleSynopsis());

        btnStartReading.setOnClickListener(v -> onMainReadingAction());
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateReadingButton();
        updateChaptersReadStatus();
    }

    private void loadCoverImages(String url) {
        if (url == null || url.isEmpty()) return;

        Glide.with(this)
                .load(url)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .centerCrop()
                .into(ivHeroCover);

        Glide.with(this)
                .load(url)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .centerCrop()
                .into(ivSmallPoster);
    }

    private void toggleSynopsis() {
        isSynopsisExpanded = !isSynopsisExpanded;
        if (isSynopsisExpanded) {
            tvSynopsis.setMaxLines(Integer.MAX_VALUE);
            tvSynopsisToggle.setText("Ver menos");
        } else {
            tvSynopsis.setMaxLines(4);
            tvSynopsisToggle.setText("Ver más");
        }
    }

    private void loadData() {
        // Cargar detalles completos
        repository.getMangaDetail(mangaId, new MangaDexRepository.Callback<MangaDetail>() {
            @Override
            public void onSuccess(MangaDetail detail) {
                bindDetail(detail);
            }

            @Override
            public void onError(Exception error) {
            }
        });

        // Cargar lista de capítulos
        pbChaptersLoading.setVisibility(View.VISIBLE);
        tvChaptersEmpty.setText("Cargando capítulos...");
        tvChaptersEmpty.setVisibility(View.VISIBLE);

        repository.getChapters(mangaId, new MangaDexRepository.Callback<List<MangaChapter>>() {
            @Override
            public void onSuccess(List<MangaChapter> chapters) {
                pbChaptersLoading.setVisibility(View.GONE);
                chapterList.clear();
                if (chapters != null && !chapters.isEmpty()) {
                    chapterList.addAll(chapters);
                    tvChaptersEmpty.setVisibility(View.GONE);
                    tvChaptersHeader.setText("CAPÍTULOS (" + chapters.size() + ")");
                    updateChaptersReadStatus();
                    chapterAdapter.setItems(chapterList);
                    updateReadingButton();
                } else {
                    tvChaptersEmpty.setText("No hay capítulos disponibles en español para este título.");
                    tvChaptersEmpty.setVisibility(View.VISIBLE);
                    btnStartReading.setEnabled(false);
                }
            }

            @Override
            public void onError(Exception error) {
                pbChaptersLoading.setVisibility(View.GONE);
                tvChaptersEmpty.setText("Error al cargar capítulos. Toca para reintentar.");
                tvChaptersEmpty.setOnClickListener(v -> loadData());
                tvChaptersEmpty.setVisibility(View.VISIBLE);
            }
        });
    }

    private void bindDetail(MangaDetail detail) {
        if (detail == null) return;
        mangaTitle = detail.getTitle();
        tvTitle.setText(detail.getTitle());

        if (detail.getCoverUrl() != null && !detail.getCoverUrl().isEmpty()) {
            mangaCover = detail.getCoverUrl();
            loadCoverImages(mangaCover);
        }

        if (detail.getAuthors() != null && !detail.getAuthors().isEmpty()) {
            tvAuthor.setText("Autor: " + String.join(", ", detail.getAuthors()));
            tvAuthor.setVisibility(View.VISIBLE);
        }

        String statusStr = "ongoing".equalsIgnoreCase(detail.getStatus()) ? "EN EMISIÓN" : "FINALIZADO";
        if (detail.getYear() != null && !detail.getYear().isEmpty()) {
            statusStr += " • " + detail.getYear();
        }
        tvStatus.setText(statusStr);

        if (detail.getTags() != null && !detail.getTags().isEmpty()) {
            tvTags.setText(String.join(" • ", detail.getTags().subList(0, Math.min(4, detail.getTags().size()))));
            tvTags.setVisibility(View.VISIBLE);
        }

        String desc = detail.getDescription();
        if (desc == null || desc.isEmpty()) desc = "Sin descripción disponible.";
        tvSynopsis.setText(desc);
    }

    private void updateChaptersReadStatus() {
        if (chapterList.isEmpty() || progressManager == null) return;
        for (MangaChapter ch : chapterList) {
            ch.setRead(progressManager.isChapterRead(mangaId, ch.getId()));
        }
        chapterAdapter.notifyDataSetChanged();
    }

    private void updateReadingButton() {
        if (progressManager == null) return;
        MangaProgress progress = progressManager.getProgress(mangaId);
        if (progress != null && progress.getChapterNumber() != null) {
            btnStartReading.setText("📖 CONTINUAR: CAP. " + progress.getChapterNumber()
                    + " (PÁG. " + progress.getCurrentPage() + ")");
        } else if (!chapterList.isEmpty()) {
            btnStartReading.setText("📖 EMPEZAR A LEER (CAP. " + chapterList.get(0).getChapterNumber() + ")");
        } else {
            btnStartReading.setText("📖 EMPEZAR A LEER");
        }
    }

    private void onMainReadingAction() {
        MangaProgress progress = progressManager.getProgress(mangaId);
        if (progress != null) {
            openReader(progress.getChapterId(), progress.getChapterNumber(), progress.getCurrentPage());
            return;
        }

        // Si no hay progreso previo, buscar el primer capítulo legible (no externo)
        if (!chapterList.isEmpty()) {
            for (MangaChapter ch : chapterList) {
                if (!ch.isExternal()) {
                    openReader(ch.getId(), ch.getChapterNumber(), 1);
                    return;
                }
            }
            // Si todos son externos, abrir el primero
            openChapter(chapterList.get(0));
        } else {
            Toast.makeText(this, "Capítulos no disponibles aún", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onChapterClick(MangaChapter chapter) {
        openChapter(chapter);
    }

    private void openChapter(MangaChapter chapter) {
        if (chapter == null) return;

        if (chapter.isExternal() && chapter.getExternalUrl() != null && !chapter.getExternalUrl().isEmpty()) {
            try {
                CustomTabsIntent customTabsIntent = new CustomTabsIntent.Builder().build();
                customTabsIntent.launchUrl(this, Uri.parse(chapter.getExternalUrl()));
            } catch (Exception e) {
                Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(chapter.getExternalUrl()));
                startActivity(browserIntent);
            }
            return;
        }

        openReader(chapter.getId(), chapter.getChapterNumber(), 1);
    }

    private void openReader(String chapterId, String chapterNumber, int initialPage) {
        Intent intent = new Intent(this, MangaReaderActivity.class);
        intent.putExtra("manga_id", mangaId);
        intent.putExtra("manga_title", mangaTitle);
        intent.putExtra("manga_cover", mangaCover);
        intent.putExtra("chapter_id", chapterId);
        intent.putExtra("chapter_number", chapterNumber);
        intent.putExtra("initial_page", initialPage);
        startActivity(intent);
    }
}
