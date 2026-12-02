package com.example.anime.manga.ui;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.FrameLayout;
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
import com.example.anime.auth.LocalAccountData;
import com.example.anime.manga.adapters.ChapterSelectionAdapter;
import com.example.anime.manga.adapters.MangaReaderHorizontalAdapter;
import com.example.anime.manga.adapters.MangaReaderVerticalAdapter;
import com.example.anime.manga.managers.MangaProgressManager;
import com.example.anime.manga.models.MangaChapter;
import com.example.anime.manga.models.MangaProgress;
import com.example.anime.manga.models.MangaReadingPosition;
import com.example.anime.manga.network.HybridMangaRepository;
import com.example.anime.manga.network.ManhuaTopClient;
import com.example.anime.manga.network.ManhuaTopRepository;
import com.example.anime.manga.network.MangaDexRepository;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

public class MangaReaderActivity extends AppCompatActivity {

    private final MangaLoadSession chapterLoads = new MangaLoadSession();
    private ReaderPagePreloader imagePreloader;
    private int chapterGeneration;
    private String mangaId;
    private String mangaTitle;
    private String mangaCover;
    private String chapterId;
    private String chapterNumber;
    private String chapterUrl;
    private String chapterSource = MangaChapter.SOURCE_MANGADEX;
    private boolean isFallbackEnglish = false;
    private int currentPage = 1;
    private int totalPages = 1;
    private double verticalPageOffset;
    private boolean rightToLeft;
    private boolean chapterPagesLoaded;
    private boolean restoringVerticalPosition;
    private boolean restoreOffsetApplied;
    private int pageLoadGeneration;
    private final ViewTreeObserver.OnPreDrawListener positionRestoreListener = this::restoreVerticalAnchor;

    // Vistas y Contenedores
    private RecyclerView rvVertical;
    private ViewPager2 vpHorizontal;
    private LinearLayout layoutTopControls;
    private LinearLayout layoutBottomControls;
    private ProgressBar pbLoading;
    private LinearLayout layoutError;
    private TextView tvError;
    private MaterialButton btnRetry;

    // Indicadores de Over-Scroll
    private LinearLayout layoutWebtoonOverscroll;
    private ImageView ivWebtoonOverscrollIcon;
    private TextView tvWebtoonOverscrollText;
    private LinearLayout layoutHorizontalOverscroll;
    private ImageView ivHorizontalOverscrollIcon;
    private TextView tvHorizontalOverscrollText;
    private LinearLayout layoutHorizontalPrevOverscroll;
    private ImageView ivHorizontalPrevOverscrollIcon;
    private TextView tvHorizontalPrevOverscrollText;
    private boolean isTransitioningChapter = false;
    private boolean startAtLastPage = false;

    // Controles
    private TextView tvMangaTitle;
    private TextView tvChapterTitle;
    private LinearLayout layoutTopChapterInfo;
    private ImageButton btnReaderChaptersList;
    private MaterialButton btnToggleMode;
    private MaterialButton btnReaderDirection;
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
    private HybridMangaRepository hybridRepository;
    private ManhuaTopRepository manhuaTopRepository;
    private com.example.anime.manga.network.OnfMangasRepository onfMangasRepository;
    private com.example.anime.manga.network.LectorMangasLatRepository lectorMangasLatRepository;
    private com.example.anime.manga.network.LectorTmoRepository lectorTmoRepository;
    private MangaProgressManager progressManager;
    private final long librarySession = LocalAccountData.generation();
    private final List<MangaChapter> chapterList = new ArrayList<>();
    private final List<String> pageUrls = new ArrayList<>();

    private int currentMode; // 0 = Vertical Webtoon, 1 = Horizontal Paginado
    private boolean areControlsVisible = true;
    private final Handler autoHideHandler = new Handler(Looper.getMainLooper());
    private final Runnable autoHideRunnable = this::hideControls;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        chapterLoads.open();
        imagePreloader = new ReaderPagePreloader(com.bumptech.glide.Glide.with(this));
        setContentView(R.layout.activity_manga_reader);

        repository = MangaDexRepository.getInstance();
        hybridRepository = HybridMangaRepository.getInstance(this);
        manhuaTopRepository = ManhuaTopRepository.getInstance();
        onfMangasRepository = com.example.anime.manga.network.OnfMangasRepository.getInstance();
        lectorMangasLatRepository = com.example.anime.manga.network.LectorMangasLatRepository.getInstance();
        lectorTmoRepository = com.example.anime.manga.network.LectorTmoRepository.getInstance();
        progressManager = MangaProgressManager.getInstance(this);

        mangaId = getIntent().getStringExtra("manga_id");
        mangaTitle = getIntent().getStringExtra("manga_title");
        mangaCover = getIntent().getStringExtra("manga_cover");
        chapterId = getIntent().getStringExtra("chapter_id");
        chapterNumber = getIntent().getStringExtra("chapter_number");
        chapterUrl = getIntent().getStringExtra("chapter_url");
        chapterSource = getIntent().getStringExtra("chapter_source");
        if (chapterSource == null || chapterSource.isEmpty()) {
            if (chapterId != null && chapterId.startsWith("onf_")) {
                chapterSource = MangaChapter.SOURCE_ONFMANGAS;
            } else if (chapterId != null && chapterId.startsWith("lat_")) {
                chapterSource = MangaChapter.SOURCE_LECTORMANGAS_LAT;
            } else if (chapterId != null && chapterId.startsWith("tmo_")) {
                chapterSource = MangaChapter.SOURCE_LECTORTMO;
            } else if (chapterId != null && chapterId.startsWith("mf_")) {
                chapterSource = MangaChapter.SOURCE_MANGAFIRE;
            } else if (chapterId != null && chapterId.startsWith("manhuatop_")) {
                chapterSource = MangaChapter.SOURCE_MANHUATOP;
            } else {
                chapterSource = MangaChapter.SOURCE_MANGADEX;
            }
        }
        isFallbackEnglish = getIntent().getBooleanExtra("is_fallback_english", false)
                || MangaChapter.SOURCE_MANGAFIRE.equals(chapterSource);
        currentPage = getIntent().getIntExtra("initial_page", 1);
        verticalPageOffset = MangaReadingPosition.clampOffset(getIntent().getDoubleExtra("initial_page_offset", 0d));

        currentMode = progressManager.getReaderMode();
        rightToLeft = progressManager.isRightToLeft(mangaId);
        if (savedInstanceState != null) {
            chapterId = savedInstanceState.getString("reader_chapter_id", chapterId);
            chapterNumber = savedInstanceState.getString("reader_chapter_number", chapterNumber);
            chapterUrl = savedInstanceState.getString("reader_chapter_url", chapterUrl);
            chapterSource = savedInstanceState.getString("reader_chapter_source", chapterSource);
            isFallbackEnglish = savedInstanceState.getBoolean("reader_english", isFallbackEnglish);
            currentPage = savedInstanceState.getInt("reader_page", currentPage);
            verticalPageOffset = MangaReadingPosition.clampOffset(savedInstanceState.getDouble("reader_offset", verticalPageOffset));
            currentMode = savedInstanceState.getInt("reader_mode", currentMode);
            startAtLastPage = savedInstanceState.getBoolean("reader_start_at_last", false);
        }

        initViews();
        setupImmersiveMode();
        loadChaptersList();
        loadChapterPages();

        if ((mangaTitle == null || mangaTitle.isEmpty() || mangaCover == null || mangaCover.isEmpty()) && mangaId != null) {
            if (mangaId.startsWith("onf_")) {
                onfMangasRepository.getMangaDetail(mangaId, new com.example.anime.manga.network.OnfMangasRepository.Callback<com.example.anime.manga.models.MangaDetail>() {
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
            } else if (mangaId.startsWith("lat_")) {
                lectorMangasLatRepository.getMangaDetail(mangaId, new com.example.anime.manga.network.LectorMangasLatRepository.Callback<com.example.anime.manga.models.MangaDetail>() {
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
            } else if (mangaId.startsWith("tmo_")) {
                lectorTmoRepository.getMangaDetail(mangaId, new com.example.anime.manga.network.LectorTmoRepository.Callback<com.example.anime.manga.models.MangaDetail>() {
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
            } else {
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
    }

    private void initViews() {
        rvVertical = findViewById(R.id.rvReaderVertical);
        vpHorizontal = findViewById(R.id.vpReaderHorizontal);
        com.example.anime.ui.scroll.ScrollPhysics.configurePagerTouch(vpHorizontal);
        layoutTopControls = findViewById(R.id.layoutTopControls);
        layoutBottomControls = findViewById(R.id.layoutBottomControls);
        pbLoading = findViewById(R.id.pbChapterPagesLoading);
        layoutError = findViewById(R.id.layoutReaderError);
        tvError = findViewById(R.id.tvReaderErrorMessage);
        btnRetry = findViewById(R.id.btnReaderRetry);

        // Indicadores visuales de arrastre al siguiente capítulo
        layoutWebtoonOverscroll = findViewById(R.id.layoutWebtoonOverscrollIndicator);
        ivWebtoonOverscrollIcon = findViewById(R.id.ivWebtoonOverscrollIcon);
        tvWebtoonOverscrollText = findViewById(R.id.tvWebtoonOverscrollText);

        layoutHorizontalOverscroll = findViewById(R.id.layoutHorizontalOverscrollIndicator);
        ivHorizontalOverscrollIcon = findViewById(R.id.ivHorizontalOverscrollIcon);
        tvHorizontalOverscrollText = findViewById(R.id.tvHorizontalOverscrollText);

        layoutHorizontalPrevOverscroll = findViewById(R.id.layoutHorizontalPrevOverscrollIndicator);
        ivHorizontalPrevOverscrollIcon = findViewById(R.id.ivHorizontalPrevOverscrollIcon);
        tvHorizontalPrevOverscrollText = findViewById(R.id.tvHorizontalPrevOverscrollText);

        tvMangaTitle = findViewById(R.id.tvReaderMangaTitle);
        tvChapterTitle = findViewById(R.id.tvReaderChapterTitle);
        layoutTopChapterInfo = findViewById(R.id.layoutTopChapterInfo);
        btnReaderChaptersList = findViewById(R.id.btnReaderChaptersList);
        btnToggleMode = findViewById(R.id.btnToggleReaderMode);
        btnReaderDirection = findViewById(R.id.btnReaderDirection);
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
        // The reader restores its own chapter/page anchor after asynchronous image layout.
        rvVertical.setSaveFromParentEnabled(false);
        vpHorizontal.setSaveFromParentEnabled(false);
        rvVertical.getViewTreeObserver().addOnPreDrawListener(positionRestoreListener);

        // Modo Paginado: toques laterales pasan página, toque central abre/cierra controles
        horizontalAdapter = new MangaReaderHorizontalAdapter(new MangaReaderHorizontalAdapter.OnHorizontalPageTapListener() {
            @Override
            public void onLeftTap() {
                navigatePageByTap(true);
            }

            @Override
            public void onCenterTap() {
                toggleControls();
            }

            @Override
            public void onRightTap() {
                navigatePageByTap(false);
            }
        });
        vpHorizontal.setAdapter(horizontalAdapter);
        applyReadingDirection();
        btnReaderDirection.setOnClickListener(v -> showReadingDirectionDialog());

        setupWebtoonOverscroll();
        setupHorizontalOverscroll();

        applyReaderMode(currentMode);

        btnToggleMode.setOnClickListener(v -> {
            captureVerticalPosition();
            int newMode = (currentMode == MangaProgressManager.MODE_VERTICAL)
                    ? MangaProgressManager.MODE_HORIZONTAL
                    : MangaProgressManager.MODE_VERTICAL;
            currentMode = newMode;
            progressManager.setReaderMode(newMode);
            applyReaderMode(newMode);
            saveCurrentProgress();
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
                if (currentMode == MangaProgressManager.MODE_VERTICAL && chapterPagesLoaded && !restoringVerticalPosition) {
                    int firstVisible = verticalLayoutManager.findFirstVisibleItemPosition();
                    int previousPage = currentPage;
                    captureVerticalPosition();
                    if (firstVisible >= 0 && firstVisible < totalPages && currentPage != previousPage) {
                        onPageSelected(currentPage, true);
                    }
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    // A deliberate drag takes precedence over a pending image restoration.
                    restoringVerticalPosition = false;
                    restoreOffsetApplied = false;
                } else if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    saveCurrentProgress();
                }
            }
        });

        // Escucha de cambio de página en modo horizontal
        vpHorizontal.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                if (chapterPagesLoaded && currentMode == MangaProgressManager.MODE_HORIZONTAL && (position + 1) != currentPage) {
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
        if (rvVertical != null) {
            rvVertical.setTranslationY(0f);
            rvVertical.setAlpha(1.0f);
        }
        if (vpHorizontal != null) {
            vpHorizontal.setTranslationX(0f);
            vpHorizontal.setAlpha(1.0f);
        }
        hideWebtoonOverscrollIndicator();
        hideHorizontalOverscrollIndicator();
        hideHorizontalPrevOverscrollIndicator();
        sbPageSlider.setLayoutDirection(mode == MangaProgressManager.MODE_HORIZONTAL && rightToLeft
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        if (mode == MangaProgressManager.MODE_VERTICAL) {
            btnToggleMode.setText("Webtoon");
            rvVertical.setVisibility(View.VISIBLE);
            vpHorizontal.setVisibility(View.GONE);
            if (!pageUrls.isEmpty()) {
                if (!verticalAdapter.hasPages(pageUrls)) {
                    verticalAdapter.setPages(pageUrls);
                }
                if (currentPage <= pageUrls.size()) {
                    beginVerticalRestore();
                }
            }
        } else {
            restoringVerticalPosition = false;
            btnToggleMode.setText("Paginado");
            rvVertical.setVisibility(View.GONE);
            vpHorizontal.setVisibility(View.VISIBLE);
            if (!pageUrls.isEmpty()) {
                if (!horizontalAdapter.hasPages(pageUrls)) {
                    horizontalAdapter.setPages(pageUrls);
                }
                if (currentPage <= pageUrls.size()) {
                    vpHorizontal.setCurrentItem(currentPage - 1, false);
                }
            }
        }
    }

    private void navigatePageByTap(boolean leftSide) {
        if (currentMode != MangaProgressManager.MODE_HORIZONTAL || !chapterPagesLoaded) return;
        int target = vpHorizontal.getCurrentItem() + ReaderNavigation.pageDeltaForTap(rightToLeft, leftSide);
        if (target >= 0 && target < totalPages) vpHorizontal.setCurrentItem(target, true);
    }

    private void showReadingDirectionDialog() {
        autoHideHandler.removeCallbacks(autoHideRunnable);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.reader_direction_title)
                .setSingleChoiceItems(new String[] {getString(R.string.reader_direction_ltr),
                        getString(R.string.reader_direction_rtl)}, rightToLeft ? 1 : 0, (dialog, which) -> {
                    rightToLeft = which == 1;
                    progressManager.setRightToLeft(mangaId, rightToLeft);
                    applyReadingDirection();
                    dialog.dismiss();
                })
                .setOnDismissListener(dialog -> resetAutoHide())
                .show();
    }

    private void applyReadingDirection() {
        int page = currentPage;
        vpHorizontal.setLayoutDirection(rightToLeft ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        if (chapterPagesLoaded) vpHorizontal.setCurrentItem(Math.max(0, page - 1), false);
        sbPageSlider.setLayoutDirection(currentMode == MangaProgressManager.MODE_HORIZONTAL && rightToLeft
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        btnReaderDirection.setText(getString(R.string.reader_direction_button,
                getString(rightToLeft ? R.string.reader_direction_rtl : R.string.reader_direction_ltr)));
        btnPrevChapter.setText(rightToLeft ? R.string.reader_previous_rtl : R.string.reader_previous_ltr);
        btnNextChapter.setText(rightToLeft ? R.string.reader_next_rtl : R.string.reader_next_ltr);
        FrameLayout.LayoutParams nextParams = (FrameLayout.LayoutParams) layoutHorizontalOverscroll.getLayoutParams();
        nextParams.gravity = (rightToLeft ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL;
        nextParams.leftMargin = nextParams.rightMargin = dpToPx(16);
        layoutHorizontalOverscroll.setLayoutParams(nextParams);
        FrameLayout.LayoutParams prevParams = (FrameLayout.LayoutParams) layoutHorizontalPrevOverscroll.getLayoutParams();
        prevParams.gravity = (rightToLeft ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL;
        prevParams.leftMargin = prevParams.rightMargin = dpToPx(16);
        layoutHorizontalPrevOverscroll.setLayoutParams(prevParams);
        ivHorizontalOverscrollIcon.setRotation(rightToLeft ? 0f : 180f);
        ivHorizontalPrevOverscrollIcon.setRotation(rightToLeft ? 180f : 0f);
        hideHorizontalOverscrollIndicator();
        hideHorizontalPrevOverscrollIndicator();
    }

    private void captureVerticalPosition() {
        if (currentMode != MangaProgressManager.MODE_VERTICAL || !chapterPagesLoaded || restoringVerticalPosition) return;
        int position = verticalLayoutManager.findFirstVisibleItemPosition();
        View pageView = verticalLayoutManager.findViewByPosition(position);
        if (position < 0 || position >= totalPages || pageView == null) return;
        ImageView image = pageView.findViewById(R.id.ivReaderPage);
        if (image == null || image.getDrawable() == null || image.isLayoutRequested()) return;
        currentPage = position + 1;
        verticalPageOffset = MangaReadingPosition.offsetFromTop(pageView.getTop() + image.getTop(),
                image.getHeight(), rvVertical.getPaddingTop());
        tvPageIndicator.setText(currentPage + " / " + totalPages);
        sbPageSlider.setProgress(currentPage - 1);
        if (imagePreloader != null) imagePreloader.onPageVisible(currentPage - 1);
    }

    private void beginVerticalRestore() {
        restoringVerticalPosition = true;
        restoreOffsetApplied = false;
        verticalLayoutManager.scrollToPositionWithOffset(Math.max(0, currentPage - 1), 0);
        rvVertical.requestLayout();
    }

    private boolean restoreVerticalAnchor() {
        if (!restoringVerticalPosition || !chapterPagesLoaded || currentMode != MangaProgressManager.MODE_VERTICAL) return true;
        if (restoreOffsetApplied) {
            restoringVerticalPosition = false;
            captureVerticalPosition();
            saveCurrentProgress();
            return true;
        }
        View pageView = verticalLayoutManager.findViewByPosition(currentPage - 1);
        if (pageView == null) return true;
        ImageView image = pageView.findViewById(R.id.ivReaderPage);
        // Wait for Glide and the image's final measured height, not the loading placeholder.
        if (verticalPageOffset > 0d && (image == null || image.getDrawable() == null || image.isLayoutRequested())) return true;
        int offset = MangaReadingPosition.scrollOffset(verticalPageOffset, image != null ? image.getHeight() : 0);
        verticalLayoutManager.scrollToPositionWithOffset(currentPage - 1, offset);
        restoreOffsetApplied = true;
        rvVertical.requestLayout();
        return false;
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
        if (MangaLanguageNotice.needed(this, mangaId, isFallbackEnglish)) {
            pbLoading.setVisibility(View.GONE);
            MangaLanguageNotice.confirm(this, mangaId, true, this::loadChapterPages,
                    () -> showError(getString(R.string.manga_english_cancelled)));
            return;
        }

        if (chapterId == null) return;
        final int loadGeneration = ++pageLoadGeneration;
        if (imagePreloader != null) imagePreloader.setPages(java.util.Collections.emptyList());
        chapterPagesLoaded = false;
        restoringVerticalPosition = false;

        pbLoading.setVisibility(View.VISIBLE);
        layoutError.setVisibility(View.GONE);

        if (MangaChapter.SOURCE_MANGAFIRE.equals(chapterSource) || (chapterId != null && chapterId.startsWith("mf_"))) {
            com.example.anime.manga.network.MangaFireRepository.getInstance().pages(chapterId,
                    new HybridMangaRepository.Callback<List<String>>() {
                @Override public boolean isCurrent() { return isCurrentPageLoad(loadGeneration); }
                @Override public void onSuccess(List<String> pages) {
                    if (isCurrent()) displayChapterPages(pages);
                }
                @Override public void onError(Exception error) {
                    if (!isCurrent()) return;
                    pbLoading.setVisibility(View.GONE);
                    showError(getString(R.string.manga_english_load_error));
                }
            });
            return;
        }

        boolean isOnfMangas = MangaChapter.SOURCE_ONFMANGAS.equals(chapterSource)
                || (chapterId != null && chapterId.startsWith("onf_"))
                || (chapterUrl != null && chapterUrl.contains("onfmangas.com"));

        // Resolver URL si es OnfMangas y no está presente
        if (isOnfMangas && (chapterUrl == null || chapterUrl.isEmpty())) {
            for (MangaChapter c : chapterList) {
                if (c.getId() != null && c.getId().equals(chapterId)) {
                    chapterUrl = c.getExternalUrl();
                    break;
                }
            }
            if (chapterUrl == null || chapterUrl.isEmpty()) {
                try {
                    String sub = chapterId.replaceAll("^.*_ch_", "");
                    chapterUrl = com.example.anime.manga.network.OnfMangasClient.BASE_URL + "/lector/" + sub + "/capitulo";
                } catch (Exception ignored) {}
            }
        }

        if (isOnfMangas && chapterUrl != null && !chapterUrl.isEmpty()) {
            onfMangasRepository.getChapterPages(chapterUrl, new com.example.anime.manga.network.OnfMangasRepository.Callback<List<String>>() {
                @Override
                public void onSuccess(List<String> pages) {
                    if (!isCurrentPageLoad(loadGeneration)) return;
                    displayChapterPages(pages);
                }

                @Override
                public void onError(Exception error) {
                    if (!isCurrentPageLoad(loadGeneration)) return;
                    pbLoading.setVisibility(View.GONE);
                    showError("Error al cargar páginas de ONF Mangas");
                }
            });
            return;
        }

        boolean isLectorMangasLat = MangaChapter.SOURCE_LECTORMANGAS_LAT.equals(chapterSource)
                || (chapterId != null && chapterId.startsWith("lat_"))
                || (chapterUrl != null && chapterUrl.contains("lector-mangas.lat"));

        // Resolver URL si es LectorMangasLat y no está presente
        if (isLectorMangasLat && (chapterUrl == null || chapterUrl.isEmpty())) {
            for (MangaChapter c : chapterList) {
                if (c.getId() != null && c.getId().equals(chapterId)) {
                    chapterUrl = c.getExternalUrl();
                    break;
                }
            }
            if (chapterUrl == null || chapterUrl.isEmpty()) {
                try {
                    String sub = chapterId.substring("lat_".length());
                    int idx = sub.indexOf("_ch_");
                    if (idx != -1) {
                        String slug = sub.substring(0, idx);
                        String chNum = sub.substring(idx + 4);
                        chapterUrl = com.example.anime.manga.network.LectorMangasLatClient.BASE_URL + "/comics/" + slug + "/capitulo-" + chNum;
                    }
                } catch (Exception ignored) {}
            }
        }

        if (isLectorMangasLat && chapterUrl != null && !chapterUrl.isEmpty()) {
            lectorMangasLatRepository.getChapterPages(chapterUrl, new com.example.anime.manga.network.LectorMangasLatRepository.Callback<List<String>>() {
                @Override
                public void onSuccess(List<String> pages) {
                    if (!isCurrentPageLoad(loadGeneration)) return;
                    displayChapterPages(pages);
                }

                @Override
                public void onError(Exception error) {
                    if (!isCurrentPageLoad(loadGeneration)) return;
                    pbLoading.setVisibility(View.GONE);
                    showError("Error al cargar páginas de LectorManga");
                }
            });
            return;
        }

        boolean isLectorTmo = MangaChapter.SOURCE_LECTORTMO.equals(chapterSource)
                || (chapterId != null && chapterId.startsWith("tmo_"))
                || (chapterUrl != null && chapterUrl.contains("lectortmo.vip"));

        // Resolver URL si es LectorTmo y no está presente
        if (isLectorTmo && (chapterUrl == null || chapterUrl.isEmpty())) {
            for (MangaChapter c : chapterList) {
                if (c.getId() != null && c.getId().equals(chapterId)) {
                    chapterUrl = c.getExternalUrl();
                    break;
                }
            }
            if (chapterUrl == null || chapterUrl.isEmpty()) {
                try {
                    String sub = chapterId.substring("tmo_".length());
                    int idx = sub.indexOf("_ch_");
                    if (idx != -1) {
                        String slug = sub.substring(0, idx);
                        String chNum = sub.substring(idx + 4).replace('.', '-');
                        chapterUrl = com.example.anime.manga.network.LectorTmoClient.BASE_URL + "/manga-chapter/" + slug + "-capitulo-" + chNum + "/";
                    }
                } catch (Exception ignored) {}
            }
        }

        if (isLectorTmo && chapterUrl != null && !chapterUrl.isEmpty()) {
            lectorTmoRepository.getChapterPages(chapterUrl, new com.example.anime.manga.network.LectorTmoRepository.Callback<List<String>>() {
                @Override
                public void onSuccess(List<String> pages) {
                    if (!isCurrentPageLoad(loadGeneration)) return;
                    displayChapterPages(pages);
                }

                @Override
                public void onError(Exception error) {
                    if (!isCurrentPageLoad(loadGeneration)) return;
                    pbLoading.setVisibility(View.GONE);
                    showError("Error de conexión al cargar páginas de LectorTmo");
                }
            });
            return;
        }

        boolean isManhuaTop = MangaChapter.SOURCE_MANHUATOP.equals(chapterSource)
                || (chapterId != null && chapterId.startsWith("manhuatop_"));

        // Resolver URL si es ManhuaTop y no está presente
        if (isManhuaTop && (chapterUrl == null || chapterUrl.isEmpty())) {
            for (MangaChapter c : chapterList) {
                if (c.getId() != null && c.getId().equals(chapterId)) {
                    chapterUrl = c.getExternalUrl();
                    break;
                }
            }
            if (chapterUrl == null || chapterUrl.isEmpty()) {
                try {
                    String sub = chapterId.substring("manhuatop_".length());
                    int idx = sub.indexOf("_ch_");
                    if (idx != -1) {
                        String slug = sub.substring(0, idx);
                        String chNum = sub.substring(idx + 4).replace('.', '-');
                        chapterUrl = ManhuaTopClient.BASE_URL + "/manhua/" + slug + "/chapter-" + chNum + "/";
                    }
                } catch (Exception ignored) {}
            }
        }

        if (isManhuaTop && chapterUrl != null && !chapterUrl.isEmpty()) {
            manhuaTopRepository.getChapterPages(chapterUrl, new ManhuaTopRepository.Callback<List<String>>() {
                @Override
                public void onSuccess(List<String> pages) {
                    if (!isCurrentPageLoad(loadGeneration)) return;
                    displayChapterPages(pages);
                }

                @Override
                public void onError(Exception error) {
                    if (!isCurrentPageLoad(loadGeneration)) return;
                    pbLoading.setVisibility(View.GONE);
                    showError("Error de conexión al cargar páginas");
                }
            });
            return;
        }

        pbLoading.setVisibility(View.GONE);
        showError("Selecciona un capítulo de una fuente externa. MangaDex se usa únicamente como catálogo.");
    }

    private boolean isCurrentPageLoad(int generation) {
        return generation == pageLoadGeneration && !isFinishing() && !isDestroyed();
    }

    private void displayChapterPages(List<String> pages) {
        pbLoading.setVisibility(View.GONE);
        pageUrls.clear();
        if (pages != null) {
            for (String url : pages) {
                if (url != null && !url.trim().isEmpty() && !pageUrls.contains(url.trim())) {
                    pageUrls.add(url.trim());
                }
            }
        }
        if (pageUrls.isEmpty()) {
            showError("No se pudieron obtener las páginas de este capítulo");
            return;
        }
        totalPages = pageUrls.size();
        int targetPage = startAtLastPage ? totalPages : Math.min(Math.max(1, currentPage), totalPages);
        if (startAtLastPage || targetPage != currentPage) verticalPageOffset = 0d;
        startAtLastPage = false;
        currentPage = targetPage;
        sbPageSlider.setMax(Math.max(1, totalPages - 1));
        // Keep both modes attached to this chapter, including equal-sized chapter lists.
        verticalAdapter.setPages(pageUrls);
        horizontalAdapter.setPages(pageUrls);
        imagePreloader.setPages(pageUrls);
        imagePreloader.onPageVisible(currentPage - 1);
        chapterPagesLoaded = true;
        applyReaderMode(currentMode);
        onPageSelected(targetPage, true);
        updateChapterControlsState();
        resetAutoHide();
    }

    private void showError(String msg) {
        layoutError.setVisibility(View.VISIBLE);
        tvError.setText(msg);
    }

    private void onPageSelected(int page, boolean fromScroll) {
        if (page != currentPage || !fromScroll) verticalPageOffset = 0d;
        this.currentPage = page;
        if (imagePreloader != null) imagePreloader.onPageVisible(page - 1);
        tvPageIndicator.setText(page + " / " + totalPages);

        if (!fromScroll) {
            sbPageSlider.setProgress(page - 1);
            if (currentMode == MangaProgressManager.MODE_VERTICAL) {
                beginVerticalRestore();
            } else {
                vpHorizontal.setCurrentItem(page - 1, false);
            }
        } else {
            sbPageSlider.setProgress(page - 1);
        }

        // Si se leyó la última página o más del 80% del capítulo, registrar como leído
        if (totalPages > 0 && (page >= totalPages || (totalPages > 3 && page >= (totalPages - 1)))) {
            if (progressManager != null && mangaId != null && chapterId != null) {
                markCurrentChapterRead();
            }
        }

        saveCurrentProgress(false);
    }

    private void saveCurrentProgress() {
        saveCurrentProgress(false);
    }

    private void saveCurrentProgress(boolean forceCloudSync) {
        if (!LocalAccountData.isCurrent(librarySession)
                || mangaId == null || chapterId == null || progressManager == null || !chapterPagesLoaded) return;
        captureVerticalPosition();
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
        progress.setVerticalPageOffset(verticalPageOffset);
        progressManager.saveProgress(progress, forceCloudSync);
    }

    private void markCurrentChapterRead() {
        if (LocalAccountData.isCurrent(librarySession)) {
            progressManager.markChapterRead(mangaId, chapterId, chapterNumber);
        }
    }

    private void updateChapterControlsState() {
        String displayNum = (chapterNumber != null && !chapterNumber.trim().isEmpty()) ? chapterNumber.trim() : "-";
        boolean isEn = isFallbackEnglish || MangaChapter.SOURCE_MANGAFIRE.equals(chapterSource)
                || (chapterId != null && chapterId.startsWith("manhuatop_"));
        String suffix = isEn ? " [EN]" : " [ES]";
        if (tvChapterTitle != null) {
            tvChapterTitle.setText("Capítulo " + displayNum + suffix + " ▾");
        }
        if (btnSelectChapter != null) {
            btnSelectChapter.setText("Cap. " + displayNum + suffix + " ▾");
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
        // An in-progress English edition may have been superseded by Spanish in the refreshed list.
        // Keep reading its current pages; locate the logical chapter for next/previous navigation.
        for (int i = 0; i < chapterList.size(); i++) {
            if (com.example.anime.manga.models.ChapterNumbers.same(chapterNumber, chapterList.get(i).getChapterNumber())) return i;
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
        final int chapterToken = chapterGeneration = chapterLoads.begin();
        if (mangaId == null) return;
        hybridRepository.getHybridChapters(mangaId, mangaTitle, null, new HybridMangaRepository.Callback<List<MangaChapter>>() {
            @Override public boolean isCurrent() { return chapterLoads.current(chapterToken) && !isFinishing() && !isDestroyed(); }
            @Override
            public void onSuccess(List<MangaChapter> chapters) {
                if (!chapterLoads.current(chapterToken) || isFinishing() || isDestroyed()) return;
                chapterList.clear();
                if (chapters != null) {
                    chapterList.addAll(chapters);
                    for (MangaChapter c : chapterList) {
                        if (c.getId() != null && c.getId().equals(chapterId)) {
                            chapterUrl = c.getExternalUrl();
                            chapterSource = c.getSource();
                            isFallbackEnglish = c.isFallbackEnglish();
                            break;
                        }
                    }
                }
                if (MangaChapter.SOURCE_MANGADEX.equals(chapterSource)) {
                    for (MangaChapter chapter : chapterList) {
                        if (com.example.anime.manga.models.ChapterNumbers.same(chapter.getChapterNumber(), chapterNumber)) {
                            chapterId = chapter.getId(); chapterUrl = chapter.getExternalUrl();
                            chapterSource = chapter.getSource(); isFallbackEnglish = chapter.isFallbackEnglish();
                            loadChapterPages(); break;
                        }
                    }
                }
                updateChapterReadStatus();
                updateChapterControlsState();
            }

            @Override
            public void onError(Exception error) {
                if (!chapterLoads.current(chapterToken) || isFinishing() || isDestroyed()) return;
                updateChapterControlsState();
            }
        });
    }

    private void showChapterSelectionBottomSheet() {
        resetAutoHide();
        if (isFinishing() || isDestroyed()) return;

        final int chapterToken = chapterGeneration;
        final java.util.concurrent.atomic.AtomicBoolean sheetClosed = new java.util.concurrent.atomic.AtomicBoolean();
        BottomSheetDialog dialog = new BottomSheetDialog(this, com.google.android.material.R.style.Theme_Design_BottomSheetDialog);
        dialog.setOnDismissListener(ignored -> sheetClosed.set(true));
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

            MangaLanguageNotice.confirm(this, mangaId, chapter.isFallbackEnglish(), () -> {
                dialog.dismiss();

                if (chapter.getId() != null && chapter.getId().equals(chapterId)) {
                    return; // Ya está en este capítulo
                }

                // Marcar capítulo anterior como leído antes de cambiar
                if (chapterId != null && !chapterId.isEmpty() && progressManager != null) {
                    markCurrentChapterRead();
                }

                saveCurrentProgress(true);
                this.chapterId = chapter.getId();
                this.chapterNumber = chapter.getChapterNumber();
                this.chapterUrl = chapter.getExternalUrl();
                this.chapterSource = chapter.getSource();
                this.isFallbackEnglish = chapter.isFallbackEnglish();
                this.currentPage = 1;
                this.verticalPageOffset = 0d;
                this.totalPages = 1;
                updateChapterControlsState();
                loadChapterPages();
                saveCurrentProgress();
            });
        });

        rvSheet.setAdapter(adapter);

        if (chapterList.isEmpty()) {
            pbSheet.setVisibility(View.VISIBLE);
            tvEmpty.setVisibility(View.GONE);
            hybridRepository.getHybridChapters(mangaId, mangaTitle, null, new HybridMangaRepository.Callback<List<MangaChapter>>() {
                @Override public boolean isCurrent() { return !sheetClosed.get() && chapterLoads.current(chapterToken) && !isFinishing() && !isDestroyed(); }
                @Override
                public void onSuccess(List<MangaChapter> chapters) {
                    if (!isCurrent()) return;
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
                    if (!isCurrent()) return;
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
        transitionToAdjacentChapter(delta, currentMode == MangaProgressManager.MODE_VERTICAL);
    }

    private boolean hasNextChapter() {
        int currentIndex = getCurrentChapterIndex();
        return currentIndex != -1 && currentIndex < (chapterList.size() - 1);
    }

    private boolean hasPrevChapter() {
        int currentIndex = getCurrentChapterIndex();
        return currentIndex > 0;
    }

    private void transitionToAdjacentChapter(int delta, boolean isVertical) {
        if (isTransitioningChapter) return;
        if (chapterList.isEmpty()) {
            Toast.makeText(this, "Cargando lista de capítulos...", Toast.LENGTH_SHORT).show();
            loadChaptersList();
            if (isVertical) bounceBackWebtoon();
            else bounceBackHorizontal();
            return;
        }

        int currentIndex = getCurrentChapterIndex();
        if (currentIndex == -1) {
            Toast.makeText(this, "Capítulo no encontrado en la lista", Toast.LENGTH_SHORT).show();
            if (isVertical) bounceBackWebtoon();
            else bounceBackHorizontal();
            return;
        }

        int targetIndex = currentIndex + delta;
        if (targetIndex < 0) {
            Toast.makeText(this, "Estás en el primer capítulo", Toast.LENGTH_SHORT).show();
            if (isVertical) bounceBackWebtoon();
            else bounceBackHorizontal();
            return;
        }
        if (targetIndex >= chapterList.size()) {
            Toast.makeText(this, "Estás en el último capítulo disponible", Toast.LENGTH_SHORT).show();
            if (isVertical) bounceBackWebtoon();
            else bounceBackHorizontal();
            return;
        }

        MangaChapter nextChapter = chapterList.get(targetIndex);
        if (nextChapter.isExternal()) {
            Toast.makeText(this, "El capítulo seleccionado es externo (" + nextChapter.getScanlationGroup() + ")", Toast.LENGTH_SHORT).show();
            if (isVertical) bounceBackWebtoon();
            else bounceBackHorizontal();
            return;
        }

        if (MangaLanguageNotice.needed(this, mangaId, nextChapter.isFallbackEnglish())) {
            if (isVertical) bounceBackWebtoon(); else bounceBackHorizontal();
            MangaLanguageNotice.confirm(this, mangaId, true, () -> transitionToAdjacentChapter(delta, isVertical));
            return;
        }

        isTransitioningChapter = true;
        this.startAtLastPage = (delta < 0);

        // Marcar capítulo anterior como leído antes de avanzar
        if (chapterId != null && !chapterId.isEmpty() && progressManager != null) {
            markCurrentChapterRead();
        }

        hideWebtoonOverscrollIndicator();
        hideHorizontalOverscrollIndicator();
        hideHorizontalPrevOverscrollIndicator();

        View targetView = isVertical ? rvVertical : vpHorizontal;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        DecelerateInterpolator interpolator = new DecelerateInterpolator(1.6f);

        if (isVertical) {
            float exitDistance = delta > 0 ? -screenH * 0.40f : screenH * 0.40f;
            float entryDistance = delta > 0 ? screenH * 0.40f : -screenH * 0.40f;

            targetView.animate()
                    .translationY(exitDistance)
                    .alpha(0.0f)
                    .setDuration(420)
                    .setInterpolator(interpolator)
                    .withEndAction(() -> {
                        saveCurrentProgress(true);
                        this.chapterId = nextChapter.getId();
                        this.chapterNumber = nextChapter.getChapterNumber();
                        this.chapterUrl = nextChapter.getExternalUrl();
                        this.chapterSource = nextChapter.getSource();
                        this.isFallbackEnglish = nextChapter.isFallbackEnglish();
                        this.currentPage = delta < 0 ? 9999 : 1;
                        this.verticalPageOffset = 0d;
                        this.totalPages = 1;
                        updateChapterControlsState();
                        loadChapterPages();
                        saveCurrentProgress();

                        targetView.setTranslationY(entryDistance);
                        targetView.animate()
                                .translationY(0f)
                                .alpha(1.0f)
                                .setDuration(520)
                                .setInterpolator(interpolator)
                                .withEndAction(() -> isTransitioningChapter = false)
                                .start();
                    })
                    .start();
        } else {
            int direction = ReaderNavigation.forwardDirection(rightToLeft);
            float exitDistance = (delta > 0 ? -screenW * 0.40f : screenW * 0.40f) * direction;
            float entryDistance = -exitDistance;

            targetView.animate()
                    .translationX(exitDistance)
                    .alpha(0.0f)
                    .setDuration(420)
                    .setInterpolator(interpolator)
                    .withEndAction(() -> {
                        saveCurrentProgress(true);
                        this.chapterId = nextChapter.getId();
                        this.chapterNumber = nextChapter.getChapterNumber();
                        this.chapterUrl = nextChapter.getExternalUrl();
                        this.chapterSource = nextChapter.getSource();
                        this.isFallbackEnglish = nextChapter.isFallbackEnglish();
                        this.currentPage = delta < 0 ? 9999 : 1;
                        this.verticalPageOffset = 0d;
                        this.totalPages = 1;
                        updateChapterControlsState();
                        loadChapterPages();
                        saveCurrentProgress();

                        targetView.setTranslationX(entryDistance);
                        targetView.animate()
                                .translationX(0f)
                                .alpha(1.0f)
                                .setDuration(520)
                                .setInterpolator(interpolator)
                                .withEndAction(() -> isTransitioningChapter = false)
                                .start();
                    })
                    .start();
        }
    }

    private void setupWebtoonOverscroll() {
        final float DAMPING = 0.32f;
        final float THRESHOLD_DP = 80f;
        final float thresholdPx = THRESHOLD_DP * getResources().getDisplayMetrics().density;

        rvVertical.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            private float startY = 0f;
            private boolean isPulling = false;

            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                if (currentMode != MangaProgressManager.MODE_VERTICAL || isTransitioningChapter) return false;

                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    startY = e.getRawY();
                    isPulling = false;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    if (!rv.canScrollVertically(1)) {
                        float diffY = startY - e.getRawY();
                        if (diffY > ViewConfiguration.get(rv.getContext()).getScaledTouchSlop()) {
                            isPulling = true;
                            return true;
                        }
                    } else {
                        startY = e.getRawY();
                    }
                }
                return false;
            }

            @Override
            public void onTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                if (currentMode != MangaProgressManager.MODE_VERTICAL || isTransitioningChapter) return;

                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_MOVE) {
                    if (!rv.canScrollVertically(1)) {
                        float diffY = startY - e.getRawY();
                        if (diffY > 0) {
                            float visualOffset = diffY * DAMPING;
                            rv.setTranslationY(-visualOffset);
                            updateWebtoonOverscrollIndicator(visualOffset, thresholdPx);
                        } else {
                            rv.setTranslationY(0f);
                            hideWebtoonOverscrollIndicator();
                            startY = e.getRawY();
                        }
                    } else {
                        startY = e.getRawY();
                        rv.setTranslationY(0f);
                        hideWebtoonOverscrollIndicator();
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (isPulling) {
                        float diffY = startY - e.getRawY();
                        float visualOffset = diffY * DAMPING;
                        if (visualOffset >= thresholdPx && hasNextChapter()) {
                            transitionToAdjacentChapter(1, true);
                        } else {
                            bounceBackWebtoon();
                        }
                        isPulling = false;
                    } else {
                        bounceBackWebtoon();
                    }
                }
            }
        });
    }

    private void updateWebtoonOverscrollIndicator(float offset, float threshold) {
        if (layoutWebtoonOverscroll == null) return;
        int nextIdx = getCurrentChapterIndex() + 1;
        boolean hasNext = nextIdx < chapterList.size();

        layoutWebtoonOverscroll.setVisibility(View.VISIBLE);
        layoutWebtoonOverscroll.setTranslationY(-offset * 0.7f);

        if (!hasNext) {
            tvWebtoonOverscrollText.setText("Último capítulo alcanzado");
            ivWebtoonOverscrollIcon.setVisibility(View.GONE);
            layoutWebtoonOverscroll.setAlpha(Math.min(1.0f, offset / 30f));
        } else {
            ivWebtoonOverscrollIcon.setVisibility(View.VISIBLE);
            MangaChapter nextCh = chapterList.get(nextIdx);
            String nextNum = nextCh.getChapterNumber() != null ? nextCh.getChapterNumber() : "";
            if (offset >= threshold) {
                tvWebtoonOverscrollText.setText("¡Suelta para leer Cap. " + nextNum + "!");
                tvWebtoonOverscrollText.setTextColor(getResources().getColor(R.color.purple_200));
                ivWebtoonOverscrollIcon.setRotation(0);
                layoutWebtoonOverscroll.setAlpha(1.0f);
            } else {
                tvWebtoonOverscrollText.setText("Desliza para Cap. " + nextNum + " ▾");
                tvWebtoonOverscrollText.setTextColor(getResources().getColor(R.color.white));
                ivWebtoonOverscrollIcon.setRotation(90);
                layoutWebtoonOverscroll.setAlpha(Math.min(0.9f, 0.4f + (offset / threshold) * 0.5f));
            }
        }
    }

    private void hideWebtoonOverscrollIndicator() {
        if (layoutWebtoonOverscroll != null && layoutWebtoonOverscroll.getVisibility() == View.VISIBLE) {
            layoutWebtoonOverscroll.animate()
                    .alpha(0f)
                    .setDuration(200)
                    .withEndAction(() -> {
                        layoutWebtoonOverscroll.setVisibility(View.GONE);
                        layoutWebtoonOverscroll.setTranslationY(0f);
                    })
                    .start();
        }
    }

    private void bounceBackWebtoon() {
        if (rvVertical != null) {
            rvVertical.animate()
                    .translationY(0f)
                    .setDuration(280)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }
        hideWebtoonOverscrollIndicator();
    }

    private void setupHorizontalOverscroll() {
        final float DAMPING = 0.35f;

        View internalChild = vpHorizontal.getChildAt(0);
        if (!(internalChild instanceof RecyclerView)) return;
        RecyclerView rv = (RecyclerView) internalChild;

        rv.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            private float startX = 0f;
            private int pullDirection = 0; // 1 = siguiente, -1 = anterior, según la dirección elegida

            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView v, @NonNull MotionEvent e) {
                if (currentMode != MangaProgressManager.MODE_HORIZONTAL || isTransitioningChapter || !chapterPagesLoaded) return false;

                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    startX = e.getRawX();
                    pullDirection = 0;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    float diffX = (startX - e.getRawX()) * ReaderNavigation.forwardDirection(rightToLeft);
                    float touchSlop = ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
                    int lastPos = totalPages - 1;
                    int currentPos = vpHorizontal.getCurrentItem();

                    // Arrastrar en el sentido de avance desde la última página.
                    if (diffX > touchSlop && currentPos >= lastPos && !v.canScrollHorizontally(ReaderNavigation.forwardDirection(rightToLeft))) {
                        pullDirection = 1;
                        return true;
                    }
                    // Arrastrar en sentido inverso desde la primera página.
                    else if (diffX < -touchSlop && currentPos <= 0 && !v.canScrollHorizontally(-ReaderNavigation.forwardDirection(rightToLeft))) {
                        pullDirection = -1;
                        return true;
                    } else {
                        if (v.canScrollHorizontally(1) && v.canScrollHorizontally(-1)) {
                            startX = e.getRawX();
                        }
                    }
                }
                return false;
            }

            @Override
            public void onTouchEvent(@NonNull RecyclerView v, @NonNull MotionEvent e) {
                if (currentMode != MangaProgressManager.MODE_HORIZONTAL || isTransitioningChapter || !chapterPagesLoaded) return;

                int screenWidth = getResources().getDisplayMetrics().widthPixels;
                // Sensibilidad calibrada: ~22% del ancho de pantalla para cambio con medio desliz
                float dragThreshold = Math.min(screenWidth * 0.22f, 100f * getResources().getDisplayMetrics().density);

                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_MOVE) {
                    float diffX = (startX - e.getRawX()) * ReaderNavigation.forwardDirection(rightToLeft);
                    if (pullDirection == 1) {
                        // Siguiente capítulo
                        if (diffX > 0) {
                            float visualOffset = diffX * DAMPING;
                            vpHorizontal.setTranslationX(-visualOffset * ReaderNavigation.forwardDirection(rightToLeft));
                            updateHorizontalOverscrollIndicator(diffX, dragThreshold);
                        } else {
                            vpHorizontal.setTranslationX(0f);
                            hideHorizontalOverscrollIndicator();
                            startX = e.getRawX();
                        }
                    } else if (pullDirection == -1) {
                        // Capítulo anterior
                        float pullRight = -diffX;
                        if (pullRight > 0) {
                            float visualOffset = pullRight * DAMPING;
                            vpHorizontal.setTranslationX(visualOffset * ReaderNavigation.forwardDirection(rightToLeft));
                            updateHorizontalPrevOverscrollIndicator(pullRight, dragThreshold);
                        } else {
                            vpHorizontal.setTranslationX(0f);
                            hideHorizontalPrevOverscrollIndicator();
                            startX = e.getRawX();
                        }
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    float diffX = (startX - e.getRawX()) * ReaderNavigation.forwardDirection(rightToLeft);
                    if (pullDirection == 1) {
                        if (diffX >= dragThreshold && hasNextChapter()) {
                            transitionToAdjacentChapter(1, false);
                        } else {
                            bounceBackHorizontal();
                        }
                    } else if (pullDirection == -1) {
                        float pullRight = -diffX;
                        if (pullRight >= dragThreshold && hasPrevChapter()) {
                            transitionToAdjacentChapter(-1, false);
                        } else {
                            bounceBackHorizontal();
                        }
                    } else {
                        bounceBackHorizontal();
                    }
                    pullDirection = 0;
                }
            }
        });
    }

    private void updateHorizontalOverscrollIndicator(float pullDistance, float threshold) {
        if (layoutHorizontalOverscroll == null) return;
        int nextIdx = getCurrentChapterIndex() + 1;
        boolean hasNext = nextIdx < chapterList.size();

        layoutHorizontalOverscroll.setVisibility(View.VISIBLE);
        layoutHorizontalOverscroll.setTranslationX(-pullDistance * 0.20f * ReaderNavigation.forwardDirection(rightToLeft));

        if (!hasNext) {
            tvHorizontalOverscrollText.setText("Último capítulo alcanzado");
            ivHorizontalOverscrollIcon.setVisibility(View.GONE);
            layoutHorizontalOverscroll.setAlpha(Math.min(1.0f, pullDistance / 40f));
        } else {
            ivHorizontalOverscrollIcon.setVisibility(View.VISIBLE);
            MangaChapter nextCh = chapterList.get(nextIdx);
            String nextNum = nextCh.getChapterNumber() != null ? nextCh.getChapterNumber() : "";
            if (pullDistance >= threshold) {
                tvHorizontalOverscrollText.setText("¡Suelta para leer Cap. " + nextNum + "!");
                tvHorizontalOverscrollText.setTextColor(getResources().getColor(R.color.purple_200));
                layoutHorizontalOverscroll.setAlpha(1.0f);
            } else {
                tvHorizontalOverscrollText.setText("Siguiente Cap. " + nextNum + (rightToLeft ? " ▶" : " ◀"));
                tvHorizontalOverscrollText.setTextColor(getResources().getColor(R.color.white));
                layoutHorizontalOverscroll.setAlpha(Math.min(0.9f, 0.4f + (pullDistance / threshold) * 0.5f));
            }
        }
    }

    private void hideHorizontalOverscrollIndicator() {
        if (layoutHorizontalOverscroll != null && layoutHorizontalOverscroll.getVisibility() == View.VISIBLE) {
            layoutHorizontalOverscroll.animate()
                    .alpha(0f)
                    .setDuration(200)
                    .withEndAction(() -> {
                        layoutHorizontalOverscroll.setVisibility(View.GONE);
                        layoutHorizontalOverscroll.setTranslationX(0f);
                    })
                    .start();
        }
    }

    private void updateHorizontalPrevOverscrollIndicator(float pullDistance, float threshold) {
        if (layoutHorizontalPrevOverscroll == null) return;
        int prevIdx = getCurrentChapterIndex() - 1;
        boolean hasPrev = prevIdx >= 0 && prevIdx < chapterList.size();

        layoutHorizontalPrevOverscroll.setVisibility(View.VISIBLE);
        layoutHorizontalPrevOverscroll.setTranslationX(pullDistance * 0.20f * ReaderNavigation.forwardDirection(rightToLeft));

        if (!hasPrev) {
            tvHorizontalPrevOverscrollText.setText("Primer capítulo alcanzado");
            ivHorizontalPrevOverscrollIcon.setVisibility(View.GONE);
            layoutHorizontalPrevOverscroll.setAlpha(Math.min(1.0f, pullDistance / 40f));
        } else {
            ivHorizontalPrevOverscrollIcon.setVisibility(View.VISIBLE);
            MangaChapter prevCh = chapterList.get(prevIdx);
            String prevNum = prevCh.getChapterNumber() != null ? prevCh.getChapterNumber() : "";
            if (pullDistance >= threshold) {
                tvHorizontalPrevOverscrollText.setText("¡Suelta para leer Cap. " + prevNum + "!");
                tvHorizontalPrevOverscrollText.setTextColor(getResources().getColor(R.color.purple_200));
                layoutHorizontalPrevOverscroll.setAlpha(1.0f);
            } else {
                tvHorizontalPrevOverscrollText.setText("Cap. " + prevNum + (rightToLeft ? " anterior ◀" : " anterior ▶"));
                tvHorizontalPrevOverscrollText.setTextColor(getResources().getColor(R.color.white));
                layoutHorizontalPrevOverscroll.setAlpha(Math.min(0.9f, 0.4f + (pullDistance / threshold) * 0.5f));
            }
        }
    }

    private void hideHorizontalPrevOverscrollIndicator() {
        if (layoutHorizontalPrevOverscroll != null && layoutHorizontalPrevOverscroll.getVisibility() == View.VISIBLE) {
            layoutHorizontalPrevOverscroll.animate()
                    .alpha(0f)
                    .setDuration(200)
                    .withEndAction(() -> {
                        layoutHorizontalPrevOverscroll.setVisibility(View.GONE);
                        layoutHorizontalPrevOverscroll.setTranslationX(0f);
                    })
                    .start();
        }
    }

    private void bounceBackHorizontal() {
        if (vpHorizontal != null) {
            vpHorizontal.animate()
                    .translationX(0f)
                    .setDuration(280)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }
        hideHorizontalOverscrollIndicator();
        hideHorizontalPrevOverscrollIndicator();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        captureVerticalPosition();
        super.onConfigurationChanged(newConfig);
        if (chapterPagesLoaded && currentMode == MangaProgressManager.MODE_VERTICAL) beginVerticalRestore();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        captureVerticalPosition();
        outState.putString("reader_chapter_id", chapterId);
        outState.putString("reader_chapter_number", chapterNumber);
        outState.putString("reader_chapter_url", chapterUrl);
        outState.putString("reader_chapter_source", chapterSource);
        outState.putBoolean("reader_english", isFallbackEnglish);
        outState.putInt("reader_page", currentPage);
        outState.putDouble("reader_offset", verticalPageOffset);
        outState.putInt("reader_mode", currentMode);
        outState.putBoolean("reader_start_at_last", startAtLastPage);
        super.onSaveInstanceState(outState);
    }

    @Override protected void onResume() {
        super.onResume();
        if (imagePreloader != null) imagePreloader.setActive(true);
    }

    @Override
    protected void onPause() {
        if (imagePreloader != null) imagePreloader.setActive(false);
        super.onPause();
        captureVerticalPosition();
        if (chapterPagesLoaded && totalPages > 0 && (currentPage >= totalPages || (totalPages > 3 && currentPage >= (totalPages - 1)))) {
            if (progressManager != null && mangaId != null && chapterId != null) {
                markCurrentChapterRead();
            }
        }
        saveCurrentProgress(true);
    }

    @Override
    protected void onDestroy() {
        chapterLoads.close(); pageLoadGeneration++;
        if (imagePreloader != null) imagePreloader.close();
        super.onDestroy();
        if (rvVertical != null && rvVertical.getViewTreeObserver().isAlive()) {
            rvVertical.getViewTreeObserver().removeOnPreDrawListener(positionRestoreListener);
        }
        autoHideHandler.removeCallbacks(autoHideRunnable);
    }
}
