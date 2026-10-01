package com.example.anime.manga.ui;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.example.anime.R;
import com.example.anime.manga.adapters.ChapterSelectionAdapter;
import com.example.anime.manga.adapters.MangaReaderHorizontalAdapter;
import com.example.anime.manga.adapters.MangaReaderVerticalAdapter;
import com.example.anime.manga.managers.MangaProgressManager;
import com.example.anime.manga.models.MangaChapter;
import com.example.anime.manga.models.MangaPageList;
import com.example.anime.manga.models.MangaProgress;
import com.example.anime.manga.network.MangaDexRepository;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

public class MangaReaderActivity extends AppCompatActivity {

    private String mangaId;
    private String mangaTitle;
    private String mangaCover;
    private String chapterId;
    private String chapterNumber;
    private int currentPage = 1;
    private int totalPages = 1;

    // Vistas y Contenedores
    private RecyclerView rvVertical;
    private ViewPager2 vpHorizontal;
    private LinearLayout layoutTopControls;
    private LinearLayout layoutBottomControls;
    private ProgressBar pbLoading;
    private LinearLayout layoutError;
    private TextView tvError;
    private MaterialButton btnRetry;

    // Controles
    private TextView tvMangaTitle;
    private TextView tvChapterTitle;
    private LinearLayout layoutTopChapterInfo;
    private ImageButton btnReaderChaptersList;
    private MaterialButton btnToggleMode;
    private SeekBar sbBrightness;
    private SeekBar sbPageSlider;
    private TextView tvPageIndicator;
    private MaterialButton btnPrevChapter;
    private MaterialButton btnSelectChapter;
    private MaterialButton btnNextChapter;

    // Adapters
    private MangaReaderVerticalAdapter verticalAdapter;
    private MangaReaderHorizontalAdapter horizontalAdapter;
    private LinearLayoutManager verticalLayoutManager;

    private MangaDexRepository repository;
    private MangaProgressManager progressManager;
    private final List<MangaChapter> chapterList = new ArrayList<>();
    private final List<String> pageUrls = new ArrayList<>();

    private int currentMode; // 0 = Vertical Webtoon, 1 = Horizontal Paginado
    private boolean areControlsVisible = true;
    private final Handler autoHideHandler = new Handler(Looper.getMainLooper());
    private final Runnable autoHideRunnable = this::hideControls;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_manga_reader);

        repository = MangaDexRepository.getInstance();
        progressManager = MangaProgressManager.getInstance(this);

        mangaId = getIntent().getStringExtra("manga_id");
        mangaTitle = getIntent().getStringExtra("manga_title");
        mangaCover = getIntent().getStringExtra("manga_cover");
        chapterId = getIntent().getStringExtra("chapter_id");
        chapterNumber = getIntent().getStringExtra("chapter_number");
        currentPage = getIntent().getIntExtra("initial_page", 1);

        currentMode = progressManager.getReaderMode();

        initViews();
        setupImmersiveMode();
        loadChaptersList();
        loadChapterPages();

        if ((mangaTitle == null || mangaTitle.isEmpty() || mangaCover == null || mangaCover.isEmpty()) && mangaId != null) {
            repository.getMangaDetail(mangaId, new MangaDexRepository.Callback<com.example.anime.manga.models.MangaDetail>() {
                @Override
                public void onSuccess(com.example.anime.manga.models.MangaDetail detail) {
                    if (detail != null) {
                        if (mangaTitle == null || mangaTitle.isEmpty()) {
                            mangaTitle = detail.getTitle();
                            if (tvMangaTitle != null) tvMangaTitle.setText(mangaTitle);
                        }
                        if (mangaCover == null || mangaCover.isEmpty()) {
                            mangaCover = detail.getCoverUrl();
                        }
                        saveCurrentProgress();
                    }
                }

                @Override
                public void onError(Exception error) {}
            });
        }
    }

    private void initViews() {
        rvVertical = findViewById(R.id.rvReaderVertical);
        vpHorizontal = findViewById(R.id.vpReaderHorizontal);
        layoutTopControls = findViewById(R.id.layoutTopControls);
        layoutBottomControls = findViewById(R.id.layoutBottomControls);
        pbLoading = findViewById(R.id.pbChapterPagesLoading);
        layoutError = findViewById(R.id.layoutReaderError);
        tvError = findViewById(R.id.tvReaderErrorMessage);
        btnRetry = findViewById(R.id.btnReaderRetry);

        tvMangaTitle = findViewById(R.id.tvReaderMangaTitle);
        tvChapterTitle = findViewById(R.id.tvReaderChapterTitle);
        layoutTopChapterInfo = findViewById(R.id.layoutTopChapterInfo);
        btnReaderChaptersList = findViewById(R.id.btnReaderChaptersList);
        btnToggleMode = findViewById(R.id.btnToggleReaderMode);
        sbBrightness = findViewById(R.id.sbBrightness);
        sbPageSlider = findViewById(R.id.sbPageSlider);
        tvPageIndicator = findViewById(R.id.tvPageIndicator);
        btnPrevChapter = findViewById(R.id.btnPrevChapter);
        btnSelectChapter = findViewById(R.id.btnSelectChapter);
        btnNextChapter = findViewById(R.id.btnNextChapter);
        ImageButton btnBack = findViewById(R.id.btnReaderBack);

        if (mangaTitle != null) tvMangaTitle.setText(mangaTitle);
        updateChapterControlsState();

        btnBack.setOnClickListener(v -> finish());
        btnRetry.setOnClickListener(v -> loadChapterPages());

        // Configuración de adaptadores
        verticalAdapter = new MangaReaderVerticalAdapter(this::toggleControls);
        verticalLayoutManager = new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false);
        rvVertical.setLayoutManager(verticalLayoutManager);
        rvVertical.setAdapter(verticalAdapter);

        horizontalAdapter = new MangaReaderHorizontalAdapter(this::toggleControls);
        vpHorizontal.setAdapter(horizontalAdapter);

        applyReaderMode(currentMode);

        btnToggleMode.setOnClickListener(v -> {
            int newMode = (currentMode == MangaProgressManager.MODE_VERTICAL)
                    ? MangaProgressManager.MODE_HORIZONTAL
                    : MangaProgressManager.MODE_VERTICAL;
            currentMode = newMode;
            progressManager.setReaderMode(newMode);
            applyReaderMode(newMode);
            resetAutoHide();
        });

        // Control de Brillo personalizado in-app
        sbBrightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    float brightness = Math.max(0.05f, progress / 100f);
                    WindowManager.LayoutParams layout = getWindow().getAttributes();
                    layout.screenBrightness = brightness;
                    getWindow().setAttributes(layout);
                    resetAutoHide();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        // Control de Páginas con SeekBar
        sbPageSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    int targetPage = Math.max(1, progress + 1);
                    onPageSelected(targetPage, false);
                    resetAutoHide();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        // Escucha de scroll en modo vertical
        rvVertical.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                if (currentMode == MangaProgressManager.MODE_VERTICAL) {
                    int firstVisible = verticalLayoutManager.findFirstVisibleItemPosition();
                    if (firstVisible >= 0 && firstVisible < totalPages) {
                        onPageSelected(firstVisible + 1, true);
                    }
                }
            }
        });

        // Escucha de cambio de página en modo horizontal
        vpHorizontal.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                if (currentMode == MangaProgressManager.MODE_HORIZONTAL) {
                    MangaReaderActivity.this.onPageSelected(position + 1, true);
                }
            }
        });

        btnPrevChapter.setOnClickListener(v -> navigateAdjacentChapter(-1));
        btnNextChapter.setOnClickListener(v -> navigateAdjacentChapter(1));
        if (btnSelectChapter != null) btnSelectChapter.setOnClickListener(v -> showChapterSelectionBottomSheet());
        if (btnReaderChaptersList != null) btnReaderChaptersList.setOnClickListener(v -> showChapterSelectionBottomSheet());
        if (layoutTopChapterInfo != null) layoutTopChapterInfo.setOnClickListener(v -> showChapterSelectionBottomSheet());
    }

    private void applyReaderMode(int mode) {
        if (mode == MangaProgressManager.MODE_VERTICAL) {
            btnToggleMode.setText("Webtoon");
            rvVertical.setVisibility(View.VISIBLE);
            vpHorizontal.setVisibility(View.GONE);
            if (!pageUrls.isEmpty() && currentPage <= pageUrls.size()) {
                rvVertical.scrollToPosition(currentPage - 1);
            }
        } else {
            btnToggleMode.setText("Paginado");
            rvVertical.setVisibility(View.GONE);
            vpHorizontal.setVisibility(View.VISIBLE);
            if (!pageUrls.isEmpty() && currentPage <= pageUrls.size()) {
                vpHorizontal.setCurrentItem(currentPage - 1, false);
            }
        }
    }

    private WindowInsetsControllerCompat insetsController;

    private void setupImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        insetsController = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        insetsController.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);

        // Control dinámico de insets para evitar que la barra de estado y los botones del teléfono
        // (regresar, círculo, cuadrado) tapen los controles del lector.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layoutReaderRoot), (view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
            );

            int statusBarH = getStatusBarHeight();
            int navBarH = getNavigationBarHeight();

            // Espacio superior seguro para notch, cámara y barra de estado
            int safeTopPadding = Math.max(insets.top, statusBarH) + dpToPx(8);
            layoutTopControls.setPadding(
                    layoutTopControls.getPaddingLeft(),
                    safeTopPadding,
                    layoutTopControls.getPaddingRight(),
                    dpToPx(12)
            );

            // Espacio inferior seguro para controles de navegación del teléfono
            int safeBottomPadding = Math.max(insets.bottom, navBarH) + dpToPx(18);
            layoutBottomControls.setPadding(
                    layoutBottomControls.getPaddingLeft(),
                    dpToPx(14),
                    layoutBottomControls.getPaddingRight(),
                    safeBottomPadding
            );

            return windowInsets;
        });

        resetAutoHide();
    }

    private int getNavigationBarHeight() {
        int resourceId = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        if (resourceId > 0) {
            return getResources().getDimensionPixelSize(resourceId);
        }
        return dpToPx(48);
    }

    private int getStatusBarHeight() {
        int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId > 0) {
            return getResources().getDimensionPixelSize(resourceId);
        }
        return dpToPx(28);
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void toggleControls() {
        if (areControlsVisible) {
            hideControls();
        } else {
            showControls();
        }
    }

    private void showControls() {
        areControlsVisible = true;
        if (insetsController != null) {
            insetsController.show(WindowInsetsCompat.Type.systemBars());
        }
        layoutTopControls.animate().alpha(1.0f).setDuration(200).withStartAction(() -> layoutTopControls.setVisibility(View.VISIBLE)).start();
        layoutBottomControls.animate().alpha(1.0f).setDuration(200).withStartAction(() -> layoutBottomControls.setVisibility(View.VISIBLE)).start();
        resetAutoHide();
    }

    private void hideControls() {
        areControlsVisible = false;
        if (insetsController != null) {
            insetsController.hide(WindowInsetsCompat.Type.systemBars());
        }
        layoutTopControls.animate().alpha(0.0f).setDuration(200).withEndAction(() -> layoutTopControls.setVisibility(View.GONE)).start();
        layoutBottomControls.animate().alpha(0.0f).setDuration(200).withEndAction(() -> layoutBottomControls.setVisibility(View.GONE)).start();
        autoHideHandler.removeCallbacks(autoHideRunnable);
    }

    private void resetAutoHide() {
        autoHideHandler.removeCallbacks(autoHideRunnable);
        if (areControlsVisible) {
            autoHideHandler.postDelayed(autoHideRunnable, 6000);
        }
    }

    private void loadChapterPages() {
        if (chapterId == null) return;

        pbLoading.setVisibility(View.VISIBLE);
        layoutError.setVisibility(View.GONE);

        repository.getChapterPages(chapterId, false, new MangaDexRepository.Callback<MangaPageList>() {
            @Override
            public void onSuccess(MangaPageList result) {
                pbLoading.setVisibility(View.GONE);
                pageUrls.clear();
                if (result != null && !result.getPageUrls().isEmpty()) {
                    for (String url : result.getPageUrls()) {
                        if (url != null && !url.trim().isEmpty() && !pageUrls.contains(url.trim())) {
                            pageUrls.add(url.trim());
                        }
                    }
                    totalPages = pageUrls.size();

                    verticalAdapter.setPages(pageUrls);
                    horizontalAdapter.setPages(pageUrls);

                    sbPageSlider.setMax(Math.max(1, totalPages - 1));

                    int targetPage = Math.min(Math.max(1, currentPage), totalPages);
                    onPageSelected(targetPage, false);

                    if (currentMode == MangaProgressManager.MODE_VERTICAL) {
                        rvVertical.scrollToPosition(targetPage - 1);
                    } else {
                        vpHorizontal.setCurrentItem(targetPage - 1, false);
                    }

                    updateChapterControlsState();
                    resetAutoHide();
                } else {
                    showError("No se pudieron obtener las páginas de este capítulo");
                }
            }

            @Override
            public void onError(Exception error) {
                pbLoading.setVisibility(View.GONE);
                showError("Error de conexión al cargar páginas");
            }
        });
    }

    private void showError(String msg) {
        layoutError.setVisibility(View.VISIBLE);
        tvError.setText(msg);
    }

    private void onPageSelected(int page, boolean fromScroll) {
        this.currentPage = page;
        tvPageIndicator.setText(page + " / " + totalPages);

        if (!fromScroll) {
            sbPageSlider.setProgress(page - 1);
            if (currentMode == MangaProgressManager.MODE_VERTICAL) {
                rvVertical.scrollToPosition(page - 1);
            } else {
                vpHorizontal.setCurrentItem(page - 1, false);
            }
        } else {
            sbPageSlider.setProgress(page - 1);
        }

        // Si se leyó la última página o más del 80% del capítulo, registrar como leído
        if (totalPages > 0 && (page >= totalPages || (totalPages > 3 && page >= (totalPages - 1)))) {
            if (progressManager != null && mangaId != null && chapterId != null) {
                progressManager.markChapterRead(mangaId, chapterId, chapterNumber);
            }
        }

        saveCurrentProgress();
    }

    private void saveCurrentProgress() {
        if (mangaId == null || chapterId == null || progressManager == null) return;
        MangaProgress progress = new MangaProgress(
                mangaId,
                mangaTitle != null ? mangaTitle : "Manga",
                mangaCover,
                chapterId,
                chapterNumber != null ? chapterNumber : "1",
                "Capítulo " + chapterNumber,
                currentPage,
                totalPages
        );
        progressManager.saveProgress(progress);
    }

    private void updateChapterControlsState() {
        String displayNum = (chapterNumber != null && !chapterNumber.trim().isEmpty()) ? chapterNumber.trim() : "-";
        if (tvChapterTitle != null) {
            tvChapterTitle.setText("Capítulo " + displayNum + " ▾");
        }
        if (btnSelectChapter != null) {
            btnSelectChapter.setText("Cap. " + displayNum + " ▾");
        }

        int currentIndex = getCurrentChapterIndex();
        boolean hasPrev = currentIndex > 0;
        boolean hasNext = currentIndex != -1 && currentIndex < (chapterList.size() - 1);

        if (btnPrevChapter != null) {
            btnPrevChapter.setEnabled(hasPrev);
            btnPrevChapter.setAlpha(hasPrev ? 1.0f : 0.35f);
        }
        if (btnNextChapter != null) {
            btnNextChapter.setEnabled(hasNext);
            btnNextChapter.setAlpha(hasNext ? 1.0f : 0.35f);
        }
    }

    private int getCurrentChapterIndex() {
        if (chapterList.isEmpty() || chapterId == null) return -1;
        for (int i = 0; i < chapterList.size(); i++) {
            if (chapterId.equals(chapterList.get(i).getId())) {
                return i;
            }
        }
        return -1;
    }

    private void updateChapterReadStatus() {
        if (chapterList.isEmpty() || progressManager == null || mangaId == null) return;
        for (MangaChapter ch : chapterList) {
            ch.setRead(progressManager.isChapterRead(mangaId, ch.getId()));
        }
    }

    private void loadChaptersList() {
        if (mangaId == null) return;
        repository.getChapters(mangaId, new MangaDexRepository.Callback<List<MangaChapter>>() {
            @Override
            public void onSuccess(List<MangaChapter> chapters) {
                chapterList.clear();
                if (chapters != null) {
                    chapterList.addAll(chapters);
                }
                updateChapterReadStatus();
                updateChapterControlsState();
            }

            @Override
            public void onError(Exception error) {
                updateChapterControlsState();
            }
        });
    }

    private void showChapterSelectionBottomSheet() {
        resetAutoHide();
        if (isFinishing() || isDestroyed()) return;

        BottomSheetDialog dialog = new BottomSheetDialog(this, com.google.android.material.R.style.Theme_Design_BottomSheetDialog);
        View sheetView = getLayoutInflater().inflate(R.layout.bottom_sheet_reader_chapters, null);
        dialog.setContentView(sheetView);

        TextView tvCount = sheetView.findViewById(R.id.tvSheetChaptersCount);
        ProgressBar pbSheet = sheetView.findViewById(R.id.pbSheetLoading);
        TextView tvEmpty = sheetView.findViewById(R.id.tvSheetEmpty);
        RecyclerView rvSheet = sheetView.findViewById(R.id.rvSheetChapters);

        rvSheet.setLayoutManager(new LinearLayoutManager(this));

        updateChapterReadStatus();

        ChapterSelectionAdapter adapter = new ChapterSelectionAdapter(chapter -> {
            if (chapter == null) return;
            if (chapter.isExternal()) {
                Toast.makeText(this, "Capítulo externo no disponible en el lector", Toast.LENGTH_SHORT).show();
                return;
            }

            dialog.dismiss();

            if (chapter.getId() != null && chapter.getId().equals(chapterId)) {
                return; // Ya está en este capítulo
            }

            // Marcar capítulo anterior como leído antes de cambiar
            if (chapterId != null && !chapterId.isEmpty() && progressManager != null) {
                progressManager.markChapterRead(mangaId, chapterId, chapterNumber);
            }

            this.chapterId = chapter.getId();
            this.chapterNumber = chapter.getChapterNumber();
            this.currentPage = 1;
            this.totalPages = 1;
            updateChapterControlsState();
            loadChapterPages();
            saveCurrentProgress();
        });

        rvSheet.setAdapter(adapter);

        if (chapterList.isEmpty()) {
            pbSheet.setVisibility(View.VISIBLE);
            tvEmpty.setVisibility(View.GONE);
            repository.getChapters(mangaId, new MangaDexRepository.Callback<List<MangaChapter>>() {
                @Override
                public void onSuccess(List<MangaChapter> chapters) {
                    pbSheet.setVisibility(View.GONE);
                    chapterList.clear();
                    if (chapters != null && !chapters.isEmpty()) {
                        chapterList.addAll(chapters);
                        updateChapterReadStatus();
                        adapter.setData(chapterList, chapterId);
                        tvCount.setText(chapterList.size() + " disponibles");
                        updateChapterControlsState();
                        int pos = adapter.getPositionForChapterId(chapterId);
                        if (pos >= 0) rvSheet.scrollToPosition(pos);
                    } else {
                        tvEmpty.setVisibility(View.VISIBLE);
                    }
                }

                @Override
                public void onError(Exception error) {
                    pbSheet.setVisibility(View.GONE);
                    tvEmpty.setText("Error al cargar capítulos");
                    tvEmpty.setVisibility(View.VISIBLE);
                }
            });
        } else {
            pbSheet.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.GONE);
            adapter.setData(chapterList, chapterId);
            tvCount.setText(chapterList.size() + " disponibles");
            int pos = adapter.getPositionForChapterId(chapterId);
            if (pos >= 0) {
                rvSheet.scrollToPosition(pos);
            }
        }

        dialog.show();
    }

    private void navigateAdjacentChapter(int delta) {
        if (chapterList.isEmpty()) {
            Toast.makeText(this, "Cargando lista de capítulos...", Toast.LENGTH_SHORT).show();
            loadChaptersList();
            return;
        }

        int currentIndex = getCurrentChapterIndex();
        if (currentIndex == -1) {
            Toast.makeText(this, "Capítulo no encontrado en la lista", Toast.LENGTH_SHORT).show();
            return;
        }

        int targetIndex = currentIndex + delta;
        if (targetIndex < 0) {
            Toast.makeText(this, "Estás en el primer capítulo", Toast.LENGTH_SHORT).show();
            return;
        }
        if (targetIndex >= chapterList.size()) {
            Toast.makeText(this, "Estás en el último capítulo disponible", Toast.LENGTH_SHORT).show();
            return;
        }

        MangaChapter nextChapter = chapterList.get(targetIndex);
        if (nextChapter.isExternal()) {
            Toast.makeText(this, "El capítulo siguiente es externo (" + nextChapter.getScanlationGroup() + ")", Toast.LENGTH_SHORT).show();
            return;
        }

        // Marcar capítulo anterior como leído antes de avanzar
        if (chapterId != null && !chapterId.isEmpty() && progressManager != null) {
            progressManager.markChapterRead(mangaId, chapterId, chapterNumber);
        }

        this.chapterId = nextChapter.getId();
        this.chapterNumber = nextChapter.getChapterNumber();
        this.currentPage = 1;
        this.totalPages = 1;
        updateChapterControlsState();

        loadChapterPages();
        saveCurrentProgress();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (totalPages > 0 && (currentPage >= totalPages || (totalPages > 3 && currentPage >= (totalPages - 1)))) {
            if (progressManager != null && mangaId != null && chapterId != null) {
                progressManager.markChapterRead(mangaId, chapterId, chapterNumber);
            }
        }
        saveCurrentProgress();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        autoHideHandler.removeCallbacks(autoHideRunnable);
    }
}
