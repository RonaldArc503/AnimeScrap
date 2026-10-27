package com.example.anime.manga.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import androidx.recyclerview.widget.ConcatAdapter;
import com.example.anime.ui.DetailContentRows;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.widget.ImageButton;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.anime.R;
import com.example.anime.manga.adapters.MangaChapterAdapter;
import com.example.anime.manga.managers.MangaFavoritesManager;
import com.example.anime.manga.managers.MangaProgressManager;
import com.example.anime.manga.models.MangaChapter;
import com.example.anime.manga.models.MangaDetail;
import com.example.anime.manga.models.MangaFavorite;
import com.example.anime.manga.models.MangaProgress;
import com.example.anime.manga.network.MangaDexRepository;
import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

public class MangaDetailActivity extends AppCompatActivity implements MangaChapterAdapter.OnChapterClickListener {

    private final MangaLoadSession loads = new MangaLoadSession();
    private boolean chaptersLoading;
    private boolean currentLoad(int token) { return loads.current(token) && !isFinishing() && !isDestroyed(); }
    private String mangaId;
    private String mangaTitle;
    private String mangaCover;
    private String mangaStatus = "";
    private String mangaYear = "";

    private ImageView ivHeroCover;
    private ImageView ivSmallPoster;
    private TextView tvTitle;
    private TextView tvAuthor;
    private TextView tvStatus;
    private TextView tvTags;
    private TextView tvSynopsis;
    private TextView tvSynopsisToggle;
    private MaterialButton btnStartReading;
    private ImageButton btnMangaFavorite;
    private MaterialButton btnActionFavorite;
    private TextView tvChaptersHeader;
    private TextView tvChaptersEmpty;
    private ProgressBar pbChaptersLoading;
    private ShimmerFrameLayout shimmerChapters;

    private RecyclerView rvChapters;
    private DetailContentRows contentRows;
    private MangaChapterAdapter chapterAdapter;
    private final List<MangaChapter> chapterList = new ArrayList<>();

    private MangaDexRepository repository;
    private com.example.anime.manga.network.OnfMangasRepository onfMangasRepository;
    private com.example.anime.manga.network.LectorMangasLatRepository lectorMangasLatRepository;
    private com.example.anime.manga.network.LectorTmoRepository lectorTmoRepository;
    private com.example.anime.manga.network.HybridMangaRepository hybridRepository;
    private MangaProgressManager progressManager;
    private MangaFavoritesManager favoritesManager;
    private boolean isSynopsisExpanded = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loads.open();
        setContentView(R.layout.activity_manga_detail);

        repository = MangaDexRepository.getInstance();
        onfMangasRepository = com.example.anime.manga.network.OnfMangasRepository.getInstance();
        lectorMangasLatRepository = com.example.anime.manga.network.LectorMangasLatRepository.getInstance();
        lectorTmoRepository = com.example.anime.manga.network.LectorTmoRepository.getInstance();
        hybridRepository = com.example.anime.manga.network.HybridMangaRepository.getInstance(this);
        progressManager = MangaProgressManager.getInstance(this);
        favoritesManager = MangaFavoritesManager.getInstance(this);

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

    private <T extends View> T detailView(int id) {
        T attached = super.findViewById(id);
        return attached != null ? attached : contentRows.findView(id);
    }

    private void initViews() {
        rvChapters = findViewById(R.id.rvMangaChapters);
        rvChapters.setLayoutManager(new LinearLayoutManager(this));
        rvChapters.setItemAnimator(null);
        contentRows = new DetailContentRows((ViewGroup) getLayoutInflater()
                .inflate(R.layout.manga_detail_content_rows, rvChapters, false));
        // ── Ajuste de márgenes seguros del sistema (WindowInsets / Edge-to-Edge) ──
        View coordinatorRoot = findViewById(R.id.coordinatorMangaDetailRoot);
        View layoutContent = rvChapters;
        if (coordinatorRoot != null) {
            final int basePaddingBottom = (layoutContent != null) ? layoutContent.getPaddingBottom() : 0;
            ViewCompat.setOnApplyWindowInsetsListener(coordinatorRoot, (v, windowInsets) -> {
                Insets navInsets = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars());
                if (layoutContent != null) {
                    layoutContent.setPadding(
                            layoutContent.getPaddingLeft(),
                            layoutContent.getPaddingTop(),
                            layoutContent.getPaddingRight(),
                            basePaddingBottom + navInsets.bottom
                    );
                }
                return ViewCompat.onApplyWindowInsets(v, windowInsets);
            });
            ViewCompat.requestApplyInsets(coordinatorRoot);
        }

        Toolbar toolbar = findViewById(R.id.toolbarMangaDetail);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("");
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        ivHeroCover = findViewById(R.id.ivMangaHeroCover);
        ivSmallPoster = detailView(R.id.ivMangaSmallPoster);
        tvTitle = detailView(R.id.tvDetailTitle);
        tvAuthor = detailView(R.id.tvDetailAuthor);
        tvStatus = detailView(R.id.tvDetailStatus);
        tvTags = detailView(R.id.tvDetailTags);
        tvSynopsis = detailView(R.id.tvDetailSynopsis);
        tvSynopsisToggle = detailView(R.id.tvSynopsisToggle);
        btnStartReading = detailView(R.id.btnStartReading);
        btnMangaFavorite = findViewById(R.id.btnMangaFavorite);
        btnActionFavorite = detailView(R.id.btnActionFavorite);
        tvChaptersHeader = detailView(R.id.tvChaptersHeader);
        tvChaptersEmpty = detailView(R.id.tvChaptersEmpty);
        pbChaptersLoading = detailView(R.id.pbChaptersLoading);
        shimmerChapters = detailView(R.id.shimmerChapters);

        chapterAdapter = new MangaChapterAdapter(this);
        rvChapters.setAdapter(new ConcatAdapter(contentRows, chapterAdapter));

        if (mangaTitle != null) tvTitle.setText(mangaTitle);
        loadCoverImages(mangaCover);

        tvSynopsisToggle.setOnClickListener(v -> toggleSynopsis());
        btnStartReading.setOnClickListener(v -> onMainReadingAction());

        if (btnMangaFavorite != null) {
            btnMangaFavorite.setOnClickListener(v -> toggleFavorite());
        }
        if (btnActionFavorite != null) {
            btnActionFavorite.setOnClickListener(v -> toggleFavorite());
        }
        updateFavoriteUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loads.visible(true);
        setChaptersLoading(chaptersLoading);
        updateReadingButton();
        updateChaptersReadStatus();
        updateFavoriteUi();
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

    private void setChaptersLoading(boolean loading) {
        chaptersLoading = loading;
        if (pbChaptersLoading != null) {
            pbChaptersLoading.setVisibility(loading && !chapterList.isEmpty() ? View.VISIBLE : View.GONE);
        }
        if (shimmerChapters != null) {
            if (loading && chapterList.isEmpty()) {
                shimmerChapters.setVisibility(View.VISIBLE);
                if (loads.isVisible()) shimmerChapters.startShimmer(); else shimmerChapters.stopShimmer();
                if (tvChaptersEmpty != null) tvChaptersEmpty.setVisibility(View.GONE);
            } else {
                shimmerChapters.stopShimmer();
                shimmerChapters.setVisibility(View.GONE);
            }
        }
    }

    private void loadData() {
        final int loadToken = loads.begin();
        setChaptersLoading(true);

        if (mangaId != null && mangaId.startsWith("onf_")) {
            // Origen nativo OnfMangas
            onfMangasRepository.getMangaDetail(mangaId, new com.example.anime.manga.network.OnfMangasRepository.Callback<MangaDetail>() {
                @Override
                public void onSuccess(MangaDetail detail) {
                    if (!currentLoad(loadToken)) return;
                    if (detail != null) {
                        if (detail != null && detail.getTitle() != null) mangaTitle = detail.getTitle();
                        loads.publish(loadToken, "detail", () -> bindDetail(detail));
                    }
                    loadChapters(null, loadToken);
                }

                @Override
                public void onError(Exception error) {
                    if (!currentLoad(loadToken)) return;
                    android.util.Log.w("MangaDetailActivity", "Error cargando detalle OnfMangas, cargando capítulos", error);
                    loadChapters(null, loadToken);
                }
            });
        } else if (mangaId != null && mangaId.startsWith("lat_")) {
            // Origen nativo LectorMangasLat
            lectorMangasLatRepository.getMangaDetail(mangaId, new com.example.anime.manga.network.LectorMangasLatRepository.Callback<MangaDetail>() {
                @Override
                public void onSuccess(MangaDetail detail) {
                    if (!currentLoad(loadToken)) return;
                    if (detail != null) {
                        if (detail != null && detail.getTitle() != null) mangaTitle = detail.getTitle();
                        loads.publish(loadToken, "detail", () -> bindDetail(detail));
                    }
                    loadChapters(null, loadToken);
                }

                @Override
                public void onError(Exception error) {
                    if (!currentLoad(loadToken)) return;
                    android.util.Log.w("MangaDetailActivity", "Error cargando detalle LectorMangasLat, cargando capítulos", error);
                    loadChapters(null, loadToken);
                }
            });
        } else if (mangaId != null && mangaId.startsWith("tmo_")) {
            // Origen nativo LectorTmo
            lectorTmoRepository.getMangaDetail(mangaId, new com.example.anime.manga.network.LectorTmoRepository.Callback<MangaDetail>() {
                @Override
                public void onSuccess(MangaDetail detail) {
                    if (!currentLoad(loadToken)) return;
                    if (detail != null) {
                        if (detail != null && detail.getTitle() != null) mangaTitle = detail.getTitle();
                        loads.publish(loadToken, "detail", () -> bindDetail(detail));
                    }
                    loadChapters(null, loadToken);
                }

                @Override
                public void onError(Exception error) {
                    if (!currentLoad(loadToken)) return;
                    android.util.Log.w("MangaDetailActivity", "Error cargando detalle LectorTmo, cargando capítulos", error);
                    loadChapters(null, loadToken);
                }
            });
        } else {
            // Origen MangaDex
            repository.getMangaDetail(mangaId, new MangaDexRepository.Callback<MangaDetail>() {
                @Override
                public void onSuccess(MangaDetail detail) {
                    if (!currentLoad(loadToken)) return;
                    if (detail != null && detail.getTitle() != null) mangaTitle = detail.getTitle();
                    loads.publish(loadToken, "detail", () -> bindDetail(detail));
                    List<String> altTitles = (detail != null) ? detail.getAllAltTitles() : null;
                    loadChapters(altTitles, loadToken);
                }

                @Override
                public void onError(Exception error) {
                    if (!currentLoad(loadToken)) return;
                    loadChapters(null, loadToken);
                }
            });
        }
    }

    private void loadChapters(List<String> altTitles, int loadToken) {
        if (!currentLoad(loadToken)) return;
        setChaptersLoading(true);

        hybridRepository.getHybridChapters(mangaId, mangaTitle, altTitles, new com.example.anime.manga.network.HybridMangaRepository.Callback<List<MangaChapter>>() {
            @Override public boolean isCurrent() { return currentLoad(loadToken); }
            @Override public void onCandidates(String source, List<com.example.anime.manga.models.MangaItem> candidates,
                    java.util.function.Consumer<com.example.anime.manga.models.MangaItem> selection) {
                if (!currentLoad(loadToken)) return;
                loads.publish(loadToken, "source_choice", () -> {
                    String[] titles = new String[candidates.size()];
                    for (int i = 0; i < candidates.size(); i++) titles[i] = candidates.get(i).getTitle();
                    String sourceName = "onfmangas".equals(source) ? "ONF Mangas"
                            : "lectortmo".equals(source) ? "LectorTmo" : "LectorMangasLat";
                    new androidx.appcompat.app.AlertDialog.Builder(MangaDetailActivity.this)
                            .setTitle("Selecciona la obra en " + sourceName)
                            .setItems(titles, (dialog, which) -> selection.accept(candidates.get(which)))
                            .setNegativeButton("Omitir fuente", (dialog, which) -> selection.accept(null))
                            .setOnCancelListener(dialog -> selection.accept(null)).show();
                });
            }
            @Override
            public void onSuccess(List<MangaChapter> chapters) {
                if (!currentLoad(loadToken)) return;
                loads.publish(loadToken, "chapters", () -> {
                    if (!currentLoad(loadToken)) return;
                    setChaptersLoading(false);
                    chapterList.clear();
                    chapterAdapter.setItems(chapterList);
                    tvChaptersEmpty.setOnClickListener(null);
                    if (chapters != null && !chapters.isEmpty()) {
                        chapterList.addAll(chapters);
                        tvChaptersEmpty.setVisibility(View.GONE);
                        tvChaptersHeader.setText("CAPÍTULOS (" + chapters.size() + ")");
                        updateChaptersReadStatus();
                        chapterAdapter.setItems(chapterList);
                        btnStartReading.setEnabled(true);
                        updateReadingButton();
                        if (getIntent().getBooleanExtra("resume_reading", false)) {
                            getIntent().removeExtra("resume_reading");
                            onMainReadingAction();
                        }
                    } else {
                        tvChaptersEmpty.setText(R.string.manga_sources_empty);
                        tvChaptersEmpty.setOnClickListener(v -> { hybridRepository.invalidateCache(mangaId); loadData(); });
                        tvChaptersEmpty.setVisibility(View.VISIBLE);
                        tvChaptersHeader.setText("CAPÍTULOS (0)");
                        btnStartReading.setEnabled(false);
                    }

                });
            }

            @Override
            public void onError(Exception error) {
                if (!currentLoad(loadToken)) return;
                loads.publish(loadToken, "chapters", () -> {
                    if (!currentLoad(loadToken)) return;
                    setChaptersLoading(false);
                    if (chapterList.isEmpty()) {
                        tvChaptersEmpty.setText("Error al cargar capítulos. Toca para reintentar.");
                        tvChaptersEmpty.setOnClickListener(v -> loadData());
                        tvChaptersEmpty.setVisibility(View.VISIBLE);
                    }

                });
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

        mangaStatus = detail.getStatus();
        mangaYear = detail.getYear();

        String statusStr;
        switch (detail.getStatus() == null ? "" : detail.getStatus().toLowerCase(java.util.Locale.ROOT)) {
            case "ongoing": statusStr = "EN EMISIÓN"; break;
            case "completed": statusStr = "FINALIZADO"; break;
            case "hiatus": statusStr = "EN PAUSA"; break;
            case "cancelled": statusStr = "CANCELADO"; break;
            default: statusStr = "ESTADO NO DISPONIBLE";
        }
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

        updateFavoriteUi();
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
            String chId = progress.getChapterId();
            MangaChapter targetCh = null;
            for (MangaChapter c : chapterList) {
                if (c.getId() != null && c.getId().equals(chId)) {
                    targetCh = c;
                    break;
                }
            }
            if (targetCh == null) {
                for (MangaChapter chapter : chapterList) {
                    if (com.example.anime.manga.models.ChapterNumbers.same(chapter.getChapterNumber(), progress.getChapterNumber())) {
                        targetCh = chapter; break;
                    }
                }
            }
            if (targetCh == null) {
                Toast.makeText(this, "El capítulo guardado no está disponible. Selecciona otro capítulo.", Toast.LENGTH_LONG).show();
                return;
            }
            boolean sameEdition = targetCh.getId().equals(chId);
            openReader(targetCh.getId(), targetCh.getChapterNumber(), sameEdition ? progress.getCurrentPage() : 1,
                    targetCh.getExternalUrl(), targetCh.getSource(), targetCh.isFallbackEnglish(),
                    sameEdition ? progress.getVerticalPageOffset() : 0d);
            return;
        }

        // Si no hay progreso previo, buscar el primer capítulo legible (no externo)
        if (!chapterList.isEmpty()) {
            for (MangaChapter ch : chapterList) {
                if (!ch.isExternal()) {
                    openChapter(ch);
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

        openReader(chapter.getId(), chapter.getChapterNumber(), 1,
                chapter.getExternalUrl(), chapter.getSource(), chapter.isFallbackEnglish());
    }

    private void toggleFavorite() {
        if (mangaId == null || favoritesManager == null) return;
        boolean isFav = favoritesManager.isFavorite(mangaId);
        if (isFav) {
            favoritesManager.removeFavorite(mangaId);
            Toast.makeText(this, "Eliminado de Favoritos", Toast.LENGTH_SHORT).show();
        } else {
            MangaFavorite favorite = new MangaFavorite(
                    mangaId,
                    mangaTitle != null ? mangaTitle : "Manga",
                    mangaCover != null ? mangaCover : "",
                    mangaStatus != null ? mangaStatus : "",
                    mangaYear != null ? mangaYear : ""
            );
            favoritesManager.addFavorite(favorite);
            Toast.makeText(this, "Añadido a Favoritos", Toast.LENGTH_SHORT).show();
        }
        updateFavoriteUi();
    }

    private void updateFavoriteUi() {
        if (favoritesManager == null || mangaId == null) return;
        boolean isFav = favoritesManager.isFavorite(mangaId);
        int iconRes = isFav ? R.drawable.ic_favorite : R.drawable.ic_favorite_border;
        int tintColor = isFav ? Color.parseColor("#E91E63") : Color.WHITE;

        if (btnMangaFavorite != null) {
            btnMangaFavorite.setImageResource(iconRes);
            btnMangaFavorite.setImageTintList(ColorStateList.valueOf(tintColor));
        }
        if (btnActionFavorite != null) {
            btnActionFavorite.setIconResource(iconRes);
            btnActionFavorite.setIconTint(ColorStateList.valueOf(tintColor));
            if (isFav) {
                btnActionFavorite.setStrokeColor(ColorStateList.valueOf(Color.parseColor("#E91E63")));
            } else {
                btnActionFavorite.setStrokeColor(ColorStateList.valueOf(Color.parseColor("#BB86FC")));
            }
        }
    }

    private void openReader(String chapterId, String chapterNumber, int initialPage,
                            String chapterUrl, String chapterSource, boolean isFallbackEnglish) {
        openReader(chapterId, chapterNumber, initialPage, chapterUrl, chapterSource, isFallbackEnglish, 0d);
    }

    private void openReader(String chapterId, String chapterNumber, int initialPage,
                            String chapterUrl, String chapterSource, boolean isFallbackEnglish,
                            double verticalPageOffset) {
        Intent intent = new Intent(this, MangaReaderActivity.class);
        intent.putExtra("manga_id", mangaId);
        intent.putExtra("manga_title", mangaTitle);
        intent.putExtra("manga_cover", mangaCover);
        intent.putExtra("chapter_id", chapterId);
        intent.putExtra("chapter_number", chapterNumber);
        intent.putExtra("initial_page", initialPage);
        intent.putExtra("initial_page_offset", verticalPageOffset);
        intent.putExtra("chapter_url", chapterUrl);
        intent.putExtra("chapter_source", chapterSource);
        intent.putExtra("is_fallback_english", isFallbackEnglish);
        MangaLanguageNotice.confirm(this, mangaId, isFallbackEnglish, () -> startActivity(intent));
    }
    @Override protected void onPause() {
        loads.visible(false);
        if (shimmerChapters != null) shimmerChapters.stopShimmer();
        super.onPause();
    }
    @Override protected void onDestroy() {
        loads.close();
        if (shimmerChapters != null) shimmerChapters.stopShimmer();
        if (rvChapters != null) rvChapters.setAdapter(null);
        super.onDestroy();
    }

}
