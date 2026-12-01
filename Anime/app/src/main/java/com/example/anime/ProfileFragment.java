package com.example.anime;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Trace;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStub;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.room.InvalidationTracker;

import com.example.anime.activities.LoginActivity;
import com.example.anime.adapters.FavoritesAdapter;
import com.example.anime.adapters.WatchedHistoryAdapter;
import com.example.anime.auth.FirebaseAuthService;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.EpisodeHistoryEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.User;
import com.example.anime.repository.CacheRepository;
import com.example.anime.ui.settings.SettingsActivity;
import com.example.anime.utils.ProfilePosterStore;
import com.example.anime.utils.UnifiedCacheManager;
import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseUser;
import android.widget.FrameLayout;
import android.widget.ImageView;
import androidx.core.content.ContextCompat;
import android.graphics.Color;
import android.graphics.Typeface;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.example.anime.data.repository.ProfileMediaRepository;
import com.example.anime.models.ProfileMediaItem;
import com.example.anime.ui.profile.ProfileBannerPickerBottomSheet;
import com.example.anime.ui.profile.ProfileAvatarPickerBottomSheet;
import com.example.anime.ui.profile.ProfileGradientDrawable;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Perfil del usuario: estadísticas, favoritos, historial y autenticación.
 */
public class ProfileFragment extends Fragment implements FavoritesAdapter.OnFavoriteActionListener {

    private static final int SECTION_HISTORIAL = 0;
    private static final int SECTION_FAVORITOS = 1;
    private static final int SECTION_TERMINADOS = 2;
    private static final long LOAD_DEBOUNCE_MS = 100L;
    private static final int HISTORY_PAGE_SIZE = 24;
    private static final int POSTER_PREFETCH_CARDS = 4;
    private static final String PERF_TAG = "ProfilePerf";

    // ─── Authentication ───
    private FirebaseAuthService authService;

    // ─── Login Section Views ───
    private LinearLayout loginSection;
    private View userProfileSection;
    private LinearLayout profileContentSection;
    private Button btnLoginSignup;
    private ImageButton btnLogout;
    private TextView tvUserEmail;
    private TextView tvUserName;
    private TextView tvAvatarInitial;

    // ─── Banner & Avatar Views ───
    private ImageView ivProfileBanner;
    private ImageView ivUserAvatar;
    private FrameLayout btnChangeBanner;
    private FrameLayout layoutAvatarContainer;
    private FrameLayout btnEditAvatar;
    private String currentAvatarUrl;
    private String currentBannerUrl;
    private ValueAnimator profileGradientAnimator;

    // ─── Tabs UI ───
    private LinearLayout tabBtnHistorial, tabBtnFavoritos, tabBtnTerminados;
    private ImageView tabIconHistorial, tabIconFavoritos, tabIconTerminados;
    private TextView tabTextHistorial, tabTextFavoritos, tabTextTerminados;

    // ─── UI ───
    private TextView tvClearHistory;
    private RecyclerView profileItemsRecycler;
    private View emptyFavorites, emptyHistory, emptyFinished;
    private ViewStub profileSkeletonStub;
    private ShimmerFrameLayout profileSkeleton;
    private View profileListError;
    private LinearLayout sectionHistorial, sectionFavoritos, sectionTerminados;
    private int activeSection = SECTION_HISTORIAL;

    // ─── Datos ───
    private final List<AnimeItem> favoritesList = new ArrayList<>();
    private final List<WatchedHistoryAdapter.Card> watchedHistoryList = new ArrayList<>();
    private final List<AnimeItem> finishedList  = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshPendingSections = this::loadPendingSections;
    private final long[] sectionVersions = new long[3];
    private final boolean[] dirtySections = {true, true, true};
    private final long[] sectionJobs = {-1, -1, -1};
    private final boolean[] loadedSections = new boolean[3];
    private final boolean[] failedSections = new boolean[3];
    private final int[] posterPrefetchEnds = new int[3];
    private Context applicationContext;
    private String dataUid;
    private Map<String, File> favoritesPosters = Collections.emptyMap();
    private Map<String, File> finishedPosters = Collections.emptyMap();
    private List<WatchedHistoryManager.WatchedEntry> historyEntries = Collections.emptyList();
    private int historyOffset;
    private boolean loadingMoreHistory;
    private String migrationUid;
    private boolean requestedCompletionRefresh;
    private InvalidationTracker.Observer profileObserver;
    private String profileRequestUid;
    private FavoritesAdapter favoritesAdapter;
    private WatchedHistoryAdapter watchedHistoryAdapter;
    private FavoritesAdapter finishedAdapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        authService = FirebaseAuthService.getInstance(requireContext());
        applicationContext = requireContext().getApplicationContext();

        // ── Ajuste de margen superior seguro (Status Bar / Recorte de cámara) ──
        View layoutProfileHeader = view.findViewById(R.id.layoutProfileHeader);
        if (layoutProfileHeader != null) {
            final int basePaddingTop = layoutProfileHeader.getPaddingTop();
            final int basePaddingStart = layoutProfileHeader.getPaddingStart();
            final int basePaddingEnd = layoutProfileHeader.getPaddingEnd();
            final int basePaddingBottom = layoutProfileHeader.getPaddingBottom();

            ViewCompat.setOnApplyWindowInsetsListener(layoutProfileHeader, (v, windowInsets) -> {
                Insets topInsets = windowInsets.getInsets(
                        WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout()
                );
                v.setPaddingRelative(
                        basePaddingStart,
                        basePaddingTop + topInsets.top,
                        basePaddingEnd,
                        basePaddingBottom
                );
                return windowInsets;
            });
            ViewCompat.requestApplyInsets(layoutProfileHeader);
        }

        // Bind login section views
        loginSection = view.findViewById(R.id.loginSection);
        userProfileSection = view.findViewById(R.id.userProfileSection);
        profileContentSection = view.findViewById(R.id.profileContentSection);
        btnLoginSignup = view.findViewById(R.id.btnLoginSignup);
        btnLogout = view.findViewById(R.id.btnLogout);
        tvUserEmail = view.findViewById(R.id.tvUserEmail);
        tvUserName = view.findViewById(R.id.tvUserName);
        tvUserName.setOnClickListener(v -> {
            if (authService.isLoggedIn() && getParentFragmentManager().findFragmentByTag("edit_username") == null)
                new com.example.anime.ui.profile.UsernameEditBottomSheet().show(getParentFragmentManager(), "edit_username");
        });
        getParentFragmentManager().setFragmentResultListener(com.example.anime.ui.profile.UsernameEditBottomSheet.RESULT,
                getViewLifecycleOwner(), (key, result) -> {
                    FirebaseUser current = authService.getCurrentUser();
                    if (current != null && current.getUid().equals(result.getString("uid"))) updateAuthenticationUI();
                });
        tvAvatarInitial = view.findViewById(R.id.tvAvatarInitial);

        ivProfileBanner = view.findViewById(R.id.ivProfileBanner);
        ivUserAvatar = view.findViewById(R.id.ivUserAvatar);
        btnChangeBanner = view.findViewById(R.id.btnChangeBanner);
        layoutAvatarContainer = view.findViewById(R.id.layoutAvatarContainer);
        btnEditAvatar = view.findViewById(R.id.btnEditAvatar);
        setupProfileGradientAnimation(view);

        if (btnChangeBanner != null) {
            btnChangeBanner.setOnClickListener(v -> openBannerPicker());
        }
        if (ivProfileBanner != null) {
            ivProfileBanner.setOnClickListener(v -> openBannerPicker());
        }
        if (layoutAvatarContainer != null) {
            layoutAvatarContainer.setOnClickListener(v -> openAvatarPicker());
        }
        if (btnEditAvatar != null) {
            btnEditAvatar.setOnClickListener(v -> openAvatarPicker());
        }

        tabBtnHistorial = view.findViewById(R.id.tabBtnHistorial);
        tabBtnFavoritos = view.findViewById(R.id.tabBtnFavoritos);
        tabBtnTerminados = view.findViewById(R.id.tabBtnTerminados);
        tabIconHistorial = view.findViewById(R.id.tabIconHistorial);
        tabIconFavoritos = view.findViewById(R.id.tabIconFavoritos);
        tabIconTerminados = view.findViewById(R.id.tabIconTerminados);
        tabTextHistorial = view.findViewById(R.id.tabTextHistorial);
        tabTextFavoritos = view.findViewById(R.id.tabTextFavoritos);
        tabTextTerminados = view.findViewById(R.id.tabTextTerminados);

        if (tabBtnHistorial != null) {
            tabBtnHistorial.setOnClickListener(v -> setActiveSection(SECTION_HISTORIAL));
        }
        if (tabBtnFavoritos != null) {
            tabBtnFavoritos.setOnClickListener(v -> setActiveSection(SECTION_FAVORITOS));
        }
        if (tabBtnTerminados != null) {
            tabBtnTerminados.setOnClickListener(v -> setActiveSection(SECTION_TERMINADOS));
        }

        // Bind other views
        profileItemsRecycler = view.findViewById(R.id.profileItemsRecycler);
        tvClearHistory   = view.findViewById(R.id.tvClearHistory);
        emptyFavorites   = view.findViewById(R.id.emptyFavorites);
        emptyHistory     = view.findViewById(R.id.emptyHistory);
        emptyFinished    = view.findViewById(R.id.emptyFinished);
        profileSkeletonStub = view.findViewById(R.id.profileSkeletonStub);
        profileListError = view.findViewById(R.id.profileListError);
        view.findViewById(R.id.profileRetryList).setOnClickListener(v -> {
            failedSections[activeSection] = false;
            updateActiveListVisibility();
            loadPendingSections();
        });

        sectionHistorial   = view.findViewById(R.id.sectionHistorial);
        sectionFavoritos   = view.findViewById(R.id.sectionFavoritos);
        sectionTerminados  = view.findViewById(R.id.sectionTerminados);

        // ─── Setup Login Listeners ───
        btnLoginSignup.setOnClickListener(v -> navigateToLogin());
        if (btnLogout != null) {
            btnLogout.setOnClickListener(v -> handleLogout());
        }
        
        // ─── Settings Button ───
        ImageButton btnSettingsProfile = view.findViewById(R.id.btnSettingsProfile);
        btnSettingsProfile.setOnClickListener(v -> navigateToSettings());

        // One bounded RecyclerView recycles cards across all three sections.
        favoritesAdapter = new FavoritesAdapter(requireContext(), favoritesList, this);
        favoritesAdapter.setLocalPosters(favoritesPosters);

        // ─── Historial de vistos (grilla 2 columnas estilo Crunchyroll) ───
        watchedHistoryAdapter = new WatchedHistoryAdapter(requireContext(), watchedHistoryList);
        watchedHistoryAdapter.setOnHistoryActionListener(new WatchedHistoryAdapter.OnHistoryActionListener() {
            @Override
            public void onItemClick(WatchedHistoryManager.WatchedEntry entry) {
                watchedHistoryAdapter.openEpisode(entry);
            }

            @Override
            public void onRemove(WatchedHistoryManager.WatchedEntry entry, int position) {
                if (position >= 0 && position < watchedHistoryList.size()
                        && watchedHistoryList.get(position).entry == entry) {
                    invalidateSection(SECTION_HISTORIAL);
                    WatchedHistoryManager.removeWatchedEpisode(requireContext(), entry.detailUrl, entry.title);
                    LocalPersistenceManager.getInstance(requireContext()).hideEpisodeHistory(entry.detailUrl, entry.title);
                    watchedHistoryList.remove(position);
                    watchedHistoryAdapter.notifyItemRemoved(position);
                    updateActiveListVisibility();
                    android.widget.Toast.makeText(requireContext(), "Episodio quitado del historial", android.widget.Toast.LENGTH_SHORT).show();
                }
            }
        });
        profileItemsRecycler.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        profileItemsRecycler.setItemAnimator(null);
        profileItemsRecycler.setAdapter(watchedHistoryAdapter);
        profileItemsRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy >= 0) maybeLoadNextHistoryPage();
                prefetchVisiblePosters();
            }
        });

        // ─── Finished RecyclerView (grid 2 columnas) ───
        finishedAdapter = new FavoritesAdapter(requireContext(), finishedList, new FavoritesAdapter.OnFavoriteActionListener() {
            @Override public void onItemClick(AnimeItem item) {
            Intent intent = new Intent(requireContext(), AnimeDetailActivity.class);
            intent.putExtra("detailUrl", item.getDetailUrl());
            intent.putExtra("animeItem", item);
            if (item.getFuente() != null) intent.putExtra("fuente", item.getFuente());
            startActivity(intent);
            }
            @Override public void onRemove(AnimeItem item, int position) { }
        }, FavoritesAdapter.Mode.COMPLETED);
        finishedAdapter.setLocalPosters(finishedPosters);

        // Limpiar historial
        tvClearHistory.setOnClickListener(v -> clearHistory());
        observeProfileChanges(applicationContext);
    }

    @Override
    public void onResume() {
        super.onResume();
        updateAuthenticationUI();
    }

    @Override public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            updateAuthenticationUI();
        }
        updateProfileGradientAnimation();
        updateSkeletonAnimation();
    }

    @Override public void onPause() {
        if (profileSkeleton != null) profileSkeleton.stopShimmer();
        if (profileGradientAnimator != null && profileGradientAnimator.isStarted()) {
            profileGradientAnimator.pause();
        }
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        releasePreload(requireContext().getApplicationContext());
        resetProfileDataViews();
        if (profileSkeleton != null) profileSkeleton.stopShimmer();
        profileSkeleton = null;
        profileSkeletonStub = null;
        profileListError = null;
        profileItemsRecycler = null;
        watchedHistoryAdapter = null;
        favoritesAdapter = null;
        finishedAdapter = null;
        currentAvatarUrl = null;
        currentBannerUrl = null;
        if (profileGradientAnimator != null) {
            profileGradientAnimator.cancel();
            profileGradientAnimator.removeAllUpdateListeners();
            profileGradientAnimator = null;
        }
        super.onDestroyView();
    }

    private void setupProfileGradientAnimation(View view) {
        float density = getResources().getDisplayMetrics().density;
        ProfileGradientDrawable avatar = new ProfileGradientDrawable(density, true);
        ProfileGradientDrawable member = new ProfileGradientDrawable(density, false);
        view.findViewById(R.id.viewAvatarBg).setBackground(avatar);
        view.findViewById(R.id.badgeMember).setBackground(member);
        profileGradientAnimator = ValueAnimator.ofFloat(0f, 1f);
        profileGradientAnimator.setDuration(6000L);
        profileGradientAnimator.setInterpolator(new LinearInterpolator());
        profileGradientAnimator.setRepeatCount(ValueAnimator.INFINITE);
        profileGradientAnimator.setRepeatMode(ValueAnimator.RESTART);
        profileGradientAnimator.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            avatar.setProgress(progress);
            member.setProgress(progress);
        });
    }

    private void updateProfileGradientAnimation() {
        if (profileGradientAnimator == null) return;
        if (isResumed() && !isHidden() && authService.isLoggedIn() && ValueAnimator.areAnimatorsEnabled()) {
            if (profileGradientAnimator.isPaused()) profileGradientAnimator.resume();
            else if (!profileGradientAnimator.isStarted()) profileGradientAnimator.start();
        } else if (profileGradientAnimator.isStarted()) {
            profileGradientAnimator.pause();
        }
    }

    /**
     * Update UI based on authentication state
     */
    private void updateAuthenticationUI() {
        FirebaseUser firebaseUser = authService.getCurrentUser();
        if (firebaseUser != null) {
            if (!firebaseUser.getUid().equals(dataUid)) {
                clearSectionState(firebaseUser.getUid());
                resetProfileDataViews();
                tvUserEmail.setText("");
            }
            showLoggedInState();

            User cachedUser = authService.getCachedUserProfile(firebaseUser.getUid());
            if (cachedUser != null) {
                bindUserData(com.example.anime.auth.UsernamePolicy.isValid(cachedUser.username) ? cachedUser.username : cachedUser.displayName,
                        cachedUser.email, cachedUser.profileImageUrl, cachedUser.bannerUrl);
            } else {
                bindUserFallback(firebaseUser);
            }

            if (!authService.isUserProfileCacheFresh(firebaseUser.getUid(), cachedUser)
                    && !firebaseUser.getUid().equals(profileRequestUid)) {
                // Load user data from Firebase only when local cache is stale.
                profileRequestUid = firebaseUser.getUid();
                authService.loadUserFromDatabase(firebaseUser.getUid(), new FirebaseAuthService.OnAuthCompleteListener() {
                    @Override
                    public void onSuccess(User user) {
                        if (firebaseUser.getUid().equals(profileRequestUid)) profileRequestUid = null;
                        FirebaseUser current = authService.getCurrentUser();
                        if (!isAdded() || getView() == null || current == null
                                || !firebaseUser.getUid().equals(current.getUid())) return;
                        if (user != null) {
                            bindUserData(com.example.anime.auth.UsernamePolicy.isValid(user.username) ? user.username : user.displayName,
                                    user.email, user.profileImageUrl, user.bannerUrl);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        if (firebaseUser.getUid().equals(profileRequestUid)) profileRequestUid = null;
                        FirebaseUser current = authService.getCurrentUser();
                        if (!isAdded() || getView() == null || cachedUser != null || current == null
                                || !firebaseUser.getUid().equals(current.getUid())) return;
                        Toast.makeText(requireContext(), "No se pudo actualizar el perfil", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        } else {
            clearSectionState(null);
            resetProfileDataViews();
            showLoggedOutState();
        }
    }

    private void showLoggedInState() {
        loginSection.setVisibility(View.GONE);
        userProfileSection.setVisibility(View.VISIBLE);
        profileContentSection.setVisibility(View.VISIBLE);
        setActiveSection(activeSection);
        updateProfileGradientAnimation();
    }

    private void showLoggedOutState() {
        activeSection = SECTION_HISTORIAL;
        loginSection.setVisibility(View.VISIBLE);
        userProfileSection.setVisibility(View.GONE);
        profileContentSection.setVisibility(View.GONE);
        if (profileItemsRecycler != null) profileItemsRecycler.setVisibility(View.GONE);
        if (tvUserEmail != null) tvUserEmail.setText("");
        if (tvUserName != null) tvUserName.setText("Usuario");
        updateProfileGradientAnimation();
    }

    private void bindUserFallback(FirebaseUser firebaseUser) {
        String fallbackName = firebaseUser.getDisplayName();
        if (fallbackName == null || fallbackName.trim().isEmpty()) {
            fallbackName = "Usuario";
        }
        String fallbackEmail = firebaseUser.getEmail() != null ? firebaseUser.getEmail() : "";
        String fallbackPhoto = firebaseUser.getPhotoUrl() != null ? firebaseUser.getPhotoUrl().toString() : null;
        bindUserData(fallbackName, fallbackEmail, fallbackPhoto, null);
    }

    private void bindUserData(String name, String email, @Nullable String avatarUrl, @Nullable String bannerUrl) {
        String safeName = (name == null || name.trim().isEmpty()) ? "Usuario" : name.trim();

        // Resolución segura de correo:
        // 1. Prioriza el email entrante si no está vacío.
        // 2. Si viene nulo/vacío, recurre a FirebaseUser autenticado.
        // 3. Si aún no está disponible pero tvUserEmail ya mostraba un correo válido, lo conserva.
        String safeEmail = (email != null && !email.trim().isEmpty()) ? email.trim() : null;
        if (safeEmail == null && authService != null) {
            FirebaseUser current = authService.getCurrentUser();
            if (current != null && current.getEmail() != null && !current.getEmail().trim().isEmpty()) {
                safeEmail = current.getEmail().trim();
            }
        }
        if (safeEmail == null && tvUserEmail != null && tvUserEmail.getText() != null) {
            String currentText = tvUserEmail.getText().toString().trim();
            if (currentText.contains("@")) {
                safeEmail = currentText;
            }
        }

        if (tvUserName != null) tvUserName.setText(safeName);
        if (tvUserEmail != null) {
            if (safeEmail != null && !safeEmail.isEmpty()) {
                tvUserEmail.setText(safeEmail);
                tvUserEmail.setVisibility(View.VISIBLE);
            }
        }

        renderAvatar(avatarUrl, safeName);
        renderBanner(bannerUrl);
    }

    private void renderBanner(@Nullable String bannerUrl) {
        if (!isAdded() || ivProfileBanner == null) return;
        if (bannerUrl == null || bannerUrl.trim().isEmpty()) {
            List<ProfileMediaItem> banners = ProfileMediaRepository.getInstance(requireContext()).getBanners();
            if (!banners.isEmpty()) {
                bannerUrl = banners.get(0).getOptimizedUrl();
            }
        }
        if (Objects.equals(currentBannerUrl, bannerUrl) && ivProfileBanner.getDrawable() != null) return;
        currentBannerUrl = bannerUrl;
        if (bannerUrl != null && !bannerUrl.trim().isEmpty()) {
            Glide.with(this)
                    .load(bannerUrl)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .transition(DrawableTransitionOptions.withCrossFade())
                    .centerCrop()
                    .into(ivProfileBanner);
        } else {
            Glide.with(this).clear(ivProfileBanner);
        }
    }

    private void renderAvatar(@Nullable String avatarUrl, @NonNull String safeName) {
        if (!isAdded()) return;
        boolean sameUrl = Objects.equals(currentAvatarUrl, avatarUrl);
        currentAvatarUrl = avatarUrl;
        String initial = safeName.substring(0, 1).toUpperCase();
        if (tvAvatarInitial != null) {
            tvAvatarInitial.setText(initial);
        }

        if (avatarUrl != null && !avatarUrl.trim().isEmpty()) {
            if (ivUserAvatar != null) {
                ivUserAvatar.setVisibility(View.VISIBLE);
                if (!sameUrl || ivUserAvatar.getDrawable() == null) {
                    Glide.with(this)
                            .load(avatarUrl)
                            .diskCacheStrategy(DiskCacheStrategy.ALL)
                            .circleCrop()
                            .transition(DrawableTransitionOptions.withCrossFade())
                            .into(ivUserAvatar);
                }
            }
            if (tvAvatarInitial != null) {
                tvAvatarInitial.setVisibility(View.GONE);
            }
        } else {
            if (ivUserAvatar != null) {
                Glide.with(this).clear(ivUserAvatar);
                ivUserAvatar.setVisibility(View.GONE);
            }
            if (tvAvatarInitial != null) {
                tvAvatarInitial.setVisibility(View.VISIBLE);
            }
        }
    }

    private void openBannerPicker() {
        if (!isAdded()) return;
        ProfileBannerPickerBottomSheet sheet = ProfileBannerPickerBottomSheet.newInstance(currentBannerUrl);
        sheet.setOnBannerSelectedListener(banner -> {
            if (banner == null) return;
            renderBanner(banner.getOptimizedUrl());
            authService.updateUserBanner(currentBannerUrl, success -> {
                if (isAdded() && success) {
                    Toast.makeText(requireContext(), "Portada actualizada", Toast.LENGTH_SHORT).show();
                }
            });
        });
        sheet.show(getChildFragmentManager(), "banner_picker");
    }

    private void openAvatarPicker() {
        if (!isAdded()) return;
        String initial = tvUserName != null && tvUserName.getText() != null && tvUserName.getText().length() > 0
                ? tvUserName.getText().toString().substring(0, 1).toUpperCase() : "U";
        ProfileAvatarPickerBottomSheet sheet = ProfileAvatarPickerBottomSheet.newInstance(currentAvatarUrl, initial);
        sheet.setOnAvatarSelectedListener(avatar -> {
            String newAvatarUrl = avatar != null ? avatar.getOptimizedUrl() : null;
            renderAvatar(newAvatarUrl, tvUserName != null ? tvUserName.getText().toString() : "Usuario");
            authService.updateUserAvatar(newAvatarUrl != null ? newAvatarUrl : "", success -> {
                if (isAdded() && success) {
                    Toast.makeText(requireContext(), "Avatar actualizado", Toast.LENGTH_SHORT).show();
                }
            });
        });
        sheet.show(getChildFragmentManager(), "avatar_picker");
    }

    private void updateTabUI(int section) {
        if (!isAdded() || tabBtnHistorial == null || tabBtnFavoritos == null || tabBtnTerminados == null) return;

        int activeColor = Color.WHITE;
        int inactiveColor = ContextCompat.getColor(requireContext(), R.color.text_secondary);

        tabBtnHistorial.setBackgroundResource(section == SECTION_HISTORIAL ? R.drawable.bg_tab_pill_active : 0);
        tabBtnFavoritos.setBackgroundResource(section == SECTION_FAVORITOS ? R.drawable.bg_tab_pill_active : 0);
        tabBtnTerminados.setBackgroundResource(section == SECTION_TERMINADOS ? R.drawable.bg_tab_pill_active : 0);

        if (tabIconHistorial != null) tabIconHistorial.setColorFilter(section == SECTION_HISTORIAL ? activeColor : inactiveColor);
        if (tabTextHistorial != null) {
            tabTextHistorial.setTextColor(section == SECTION_HISTORIAL ? activeColor : inactiveColor);
            tabTextHistorial.setTypeface(null, section == SECTION_HISTORIAL ? Typeface.BOLD : Typeface.NORMAL);
        }

        if (tabIconFavoritos != null) tabIconFavoritos.setColorFilter(section == SECTION_FAVORITOS ? activeColor : inactiveColor);
        if (tabTextFavoritos != null) {
            tabTextFavoritos.setTextColor(section == SECTION_FAVORITOS ? activeColor : inactiveColor);
            tabTextFavoritos.setTypeface(null, section == SECTION_FAVORITOS ? Typeface.BOLD : Typeface.NORMAL);
        }

        if (tabIconTerminados != null) tabIconTerminados.setColorFilter(section == SECTION_TERMINADOS ? activeColor : inactiveColor);
        if (tabTextTerminados != null) {
            tabTextTerminados.setTextColor(section == SECTION_TERMINADOS ? activeColor : inactiveColor);
            tabTextTerminados.setTypeface(null, section == SECTION_TERMINADOS ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private void navigateToLogin() {
        Intent intent = new Intent(requireActivity(), LoginActivity.class);
        startActivity(intent);
    }

    private void navigateToSettings() {
        Intent intent = new Intent(requireActivity(), SettingsActivity.class);
        startActivity(intent);
    }

    private void handleLogout() {
        if (!isAdded()) return;
        final Context appContext = requireContext().getApplicationContext();
        final androidx.fragment.app.FragmentActivity hostActivity = getActivity();

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Cerrar sesion")
                .setMessage("Se cerrara tu sesion en este dispositivo.\n\nPuedes volver a entrar cuando quieras.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Cerrar sesion", (dialog, which) -> {
                     clearSectionState(null);
                    authService.logout();
                    showLoggedOutState();
                    resetProfileDataViews();

                    AnimeApp.APP_IO.execute(() -> {
                        // 1. Room: user data tables
                        LocalPersistenceManager.getInstance(appContext).clearAllUserData();

                        // 2. Room: network cache tables
                        CacheRepository.getInstance(appContext).clearAllCache();

                        // 3. SharedPreferences: all user-specific prefs
                        String[] prefNames = {
                            "anime_favorites", "anime_completed", "watched_episodes",
                            "watched_history", "watch_history", "continue_watching_new_episodes",
                            "video_progress", "episode_progress", "episode_position",
                            "watch_progress", "pending_next_episodes", "local_json_cache",
                            "anime_settings"
                        };
                        for (String name : prefNames) {
                            appContext.getSharedPreferences(name, Context.MODE_PRIVATE)
                                .edit().clear().apply();
                        }

                        // 4. In-memory cache
                        try {
                            UnifiedCacheManager.getInstance(appContext).clearAllMemoryCache();
                        } catch (Exception ignored) {}

                        new Handler(Looper.getMainLooper()).post(() -> {
                            Toast.makeText(appContext, "Sesion cerrada", Toast.LENGTH_SHORT).show();
                            Intent intent = new Intent(appContext, LoginActivity.class);
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            appContext.startActivity(intent);
                            if (hostActivity != null && !hostActivity.isFinishing()) {
                                hostActivity.finish();
                            }
                        });
                    });
                })
                .show();
    }

    void preloadSections(Context context, @Nullable FirebaseUser user) {
        if (user == null || getView() != null || dataUid != null) return;
        applicationContext = context;
        dataUid = user.getUid();
        observeProfileChanges(context);
        loadPendingSections();
    }

    private void observeProfileChanges(Context context) {
        if (profileObserver != null) return;
        LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(context);
        InvalidationTracker tracker = persistence.getDatabase().getInvalidationTracker();
        InvalidationTracker.Observer observer = new InvalidationTracker.Observer(
                "watch_history", "watched_episodes", "episode_history", "favorite_anime") {
            @Override public void onInvalidated(@NonNull Set<String> tables) {
                mainHandler.post(() -> {
                    if (profileObserver != this) return;
                    if (tables.contains("watch_history") || tables.contains("watched_episodes")
                            || tables.contains("episode_history")) invalidateSection(SECTION_HISTORIAL);
                    if (tables.contains("watch_history")) invalidateSection(SECTION_TERMINADOS);
                    if (tables.contains("favorite_anime")) invalidateSection(SECTION_FAVORITOS);
                });
            }
        };
        profileObserver = observer;
        persistence.executeAsync(() -> tracker.addObserver(observer));
    }

    void releasePreload(Context context) {
        clearSectionState(null);
        InvalidationTracker.Observer observer = profileObserver;
        profileObserver = null;
        if (observer == null) return;
        LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(context);
        persistence.executeAsync(() -> persistence.getDatabase().getInvalidationTracker().removeObserver(observer));
    }

    private void clearSectionState(@Nullable String uid) {
        mainHandler.removeCallbacks(refreshPendingSections);
        for (int section = 0; section < sectionVersions.length; section++) sectionVersions[section]++;
        Arrays.fill(sectionJobs, -1L);
        Arrays.fill(dirtySections, true);
        Arrays.fill(loadedSections, false);
        Arrays.fill(failedSections, false);
        Arrays.fill(posterPrefetchEnds, 0);
        historyEntries = Collections.emptyList();
        historyOffset = 0;
        loadingMoreHistory = false;
        requestedCompletionRefresh = false;
        dataUid = uid;
    }

    private void invalidateSection(int section) {
        sectionVersions[section]++;
        dirtySections[section] = true;
        failedSections[section] = false;
        if (section == SECTION_HISTORIAL) loadingMoreHistory = false;
        if (!loadedSections[section] || (activeSection == section && isResumed() && !isHidden())) {
            scheduleRefresh();
        }
    }

    private void scheduleRefresh() {
        if (dataUid == null) return;
        mainHandler.removeCallbacks(refreshPendingSections);
        mainHandler.postDelayed(refreshPendingSections, LOAD_DEBOUNCE_MS);
    }

    private void loadPendingSections() {
        if (dataUid == null || !isCurrentAccount(applicationContext, dataUid)) return;
        for (long job : sectionJobs) {
            if (job >= 0) return;
        }
        int visibleSection = isResumed() && !isHidden() ? activeSection : -1;
        int section = nextSectionToLoad(visibleSection, dirtySections, loadedSections, failedSections);
        if (section >= 0) loadSection(applicationContext, section);
    }

    static int nextSectionToLoad(int visibleSection, boolean[] dirty, boolean[] loaded, boolean[] failed) {
        if (visibleSection >= 0 && dirty[visibleSection] && !failed[visibleSection]) return visibleSection;
        for (int section = 0; section < dirty.length; section++) {
            if (dirty[section] && !loaded[section] && !failed[section]) return section;
        }
        return -1;
    }

    private static boolean isCurrentAccount(Context context, String uid) {
        FirebaseUser user = FirebaseAuthService.getInstance(context).getCurrentUser();
        return user != null && uid.equals(user.getUid());
    }

    private void loadSection(Context context, int section) {
        String uid = dataUid;
        long version = sectionVersions[section];
        int historyLimit = Math.max(HISTORY_PAGE_SIZE, historyOffset);
        List<WatchedHistoryAdapter.Card> displayedHistory = section == SECTION_HISTORIAL
                ? new ArrayList<>(watchedHistoryList) : Collections.emptyList();
        sectionJobs[section] = version;
        LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(context);
        long requestedAt = SystemClock.uptimeMillis();
        persistence.executeAsync(() -> {
            Runnable apply = null;
            long startedAt = SystemClock.uptimeMillis();
            Trace.beginSection("Profile.prepare");
            try {
                if (isCurrentAccount(context, uid)) {
                    ProfilePosterStore posters = new ProfilePosterStore(context, uid);
                    if (section == SECTION_HISTORIAL) {
                        HistoryPage page = prepareHistoryPage(context, posters, readHistory(context, persistence),
                                0, historyLimit);
                        DiffUtil.DiffResult diff = WatchedHistoryAdapter.diffCards(displayedHistory, page.cards);
                        apply = () -> applyHistoryPage(page, diff);
                    } else {
                        List<AnimeItem> items = section == SECTION_FAVORITOS
                                ? readFavorites(persistence) : readFinished(context, persistence);
                        Map<String, File> localPosters = new HashMap<>();
                        Set<String> checkedPosters = new LinkedHashSet<>();
                        for (AnimeItem item : items) {
                            String url = item.getImagenUrl();
                            if (url == null || url.isEmpty() || !checkedPosters.add(url)) continue;
                            File file = posters.find(url);
                            if (file != null) localPosters.put(url, file);
                        }
                        apply = () -> applyAnimeSection(section, items, localPosters);
                    }
                }
            } catch (RuntimeException e) {
                Log.e(PERF_TAG, "Profile data preparation failed", e);
            } finally {
                Trace.endSection();
            }
            Runnable result = apply;
            long preparedAt = SystemClock.uptimeMillis();
            mainHandler.post(() -> {
                if (sectionJobs[section] != version) return;
                sectionJobs[section] = -1;
                if (!uid.equals(dataUid) || !isCurrentAccount(context, uid)) return;
                if (version != sectionVersions[section]) {
                    scheduleRefresh();
                    return;
                }
                failedSections[section] = result == null;
                if (result != null) {
                    dirtySections[section] = false;
                    Trace.beginSection("Profile.apply");
                    long applyStartedAt = SystemClock.uptimeMillis();
                    try {
                        result.run();
                        posterPrefetchEnds[section] = 0;
                        prefetchSectionPosters(section, 0, POSTER_PREFETCH_CARDS);
                    } finally {
                        Trace.endSection();
                    }
                    Log.d(PERF_TAG, "section=" + section + " queue=" + (startedAt - requestedAt)
                            + "ms prepare=" + (preparedAt - startedAt)
                            + "ms apply=" + (SystemClock.uptimeMillis() - applyStartedAt) + "ms");
                }
                updateActiveListVisibility();
                loadPendingSections();
                if (activeSection == section) runSectionMaintenance();
            });
        });
    }

    private void loadMoreHistory() {
        if (dataUid == null || loadingMoreHistory || dirtySections[SECTION_HISTORIAL]
                || historyOffset >= historyEntries.size()) return;
        loadingMoreHistory = true;
        Context context = requireContext().getApplicationContext();
        String uid = dataUid;
        long version = sectionVersions[SECTION_HISTORIAL];
        List<WatchedHistoryManager.WatchedEntry> entries = historyEntries;
        int offset = historyOffset;
        LocalPersistenceManager.getInstance(context).executeAsync(() -> {
            HistoryPage page;
            try {
                page = prepareHistoryPage(context, new ProfilePosterStore(context, uid), entries,
                        offset, HISTORY_PAGE_SIZE);
            } catch (RuntimeException e) {
                Log.e(PERF_TAG, "History page preparation failed", e);
                page = null;
            }
            HistoryPage result = page;
            mainHandler.post(() -> {
                if (version != sectionVersions[SECTION_HISTORIAL]) return;
                loadingMoreHistory = false;
                if (result != null && getView() != null && uid.equals(dataUid) && isCurrentAccount(context, uid)) {
                    applyHistoryPage(result, null);
                }
            });
        });
    }

    private void maybeLoadNextHistoryPage() {
        if (profileItemsRecycler == null || isHidden() || activeSection != SECTION_HISTORIAL) return;
        GridLayoutManager layout = (GridLayoutManager) profileItemsRecycler.getLayoutManager();
        if (layout != null && layout.findLastVisibleItemPosition() >= watchedHistoryList.size() - 8) {
            loadMoreHistory();
        }
    }

    private static List<AnimeItem> readFinished(Context context, LocalPersistenceManager persistence) {
        List<AnimeItem> finished = new ArrayList<>();
        for (WatchHistoryEntity row : persistence.getWatchHistory()) {
            if (!CompletedManager.hasValidatedCompletion(context, row)) continue;
            AnimeItem item = new AnimeItem(row.getTitulo(), "Completado", row.getImagenUrl(), row.getDetailUrl(), 0);
            item.setFuente(row.getFuente());
            item.setAnime(true);
            finished.add(item);
        }
        return finished;
    }

    private static List<AnimeItem> readFavorites(LocalPersistenceManager persistence) {
        List<AnimeItem> favorites = new ArrayList<>();
        for (FavoriteAnimeEntity entry : persistence.getFavorites()) {
            if (entry == null) continue;
            AnimeItem item = new AnimeItem(entry.getTitulo(), entry.getEpisodio(),
                    entry.getImagenUrl(), entry.getDetailUrl(), 0);
            item.setSinopsis(entry.getSinopsis());
            item.setAnime(true);
            boolean exists = false;
            for (AnimeItem favorite : favorites) {
                if (com.example.anime.utils.CanonicalAnimeUtil.isSameAnime(
                        favorite.getTitulo(), favorite.getDetailUrl(), item.getTitulo(), item.getDetailUrl())) {
                    exists = true;
                    break;
                }
            }
            if (!exists) favorites.add(item);
        }
        return favorites;
    }

    private static List<WatchedHistoryManager.WatchedEntry> readHistory(
            Context context, LocalPersistenceManager persistence) {
        List<WatchHistoryEntity> roomHistory = persistence.getWatchHistory();
        List<WatchedEpisodeEntity> roomWatchedEpisodes = persistence.getWatchedEpisodes();
        List<EpisodeHistoryEntity> episodeHistory = persistence.getEpisodeHistory();
        List<WatchedHistoryManager.WatchedEntry> spHistory = WatchedHistoryManager.getWatchedHistory(context);
        Map<String, WatchedHistoryManager.WatchedEntry> entryMap = new LinkedHashMap<>();
        if (spHistory != null) {
            for (WatchedHistoryManager.WatchedEntry entry : spHistory) {
                if (entry == null || entry.detailUrl == null) continue;
                String clean = WatchedManager.cleanUrl(entry.detailUrl);
                if (!clean.isEmpty()) entryMap.put(clean, entry);
            }
        }

        Map<String, WatchHistoryEntity> animeMeta = new HashMap<>();
        if (roomHistory != null) {
            for (WatchHistoryEntity h : roomHistory) {
                if (h == null) continue;
                if (h.getAnimeId() != null) animeMeta.put(h.getAnimeId(), h);
                if (h.getDetailUrl() != null) animeMeta.put(WatchedManager.cleanUrl(h.getDetailUrl()), h);
            }
        }

        if (roomWatchedEpisodes != null) {
            for (WatchedEpisodeEntity ep : roomWatchedEpisodes) {
                if (ep == null || ep.getEpisodeUrl() == null) continue;
                String clean = WatchedManager.cleanUrl(ep.getEpisodeUrl());
                if (clean.isEmpty()) continue;

                WatchedHistoryManager.WatchedEntry existing = entryMap.get(clean);
                String title = ep.getAnimeTitle() != null && !ep.getAnimeTitle().trim().isEmpty()
                        ? ep.getAnimeTitle() : (existing != null && existing.title != null ? existing.title : "");
                String image = ep.getImageUrl() != null && !ep.getImageUrl().trim().isEmpty()
                        ? ep.getImageUrl() : (existing != null && existing.imageUrl != null ? existing.imageUrl : "");
                String fuente = existing != null && existing.fuente != null ? existing.fuente : "";
                if ((title.isEmpty() || image.isEmpty()) && ep.getAnimeDetailUrl() != null) {
                    WatchHistoryEntity meta = animeMeta.get(WatchedManager.cleanUrl(ep.getAnimeDetailUrl()));
                    if (meta != null) {
                        if (title.isEmpty() && meta.getTitulo() != null) title = meta.getTitulo();
                        if (image.isEmpty() && meta.getImagenUrl() != null) image = meta.getImagenUrl();
                        if (fuente.isEmpty() && meta.getFuente() != null) fuente = meta.getFuente();
                    }
                }
                if (fuente.isEmpty()) fuente = clean.contains("animeav1.com") ? "AnimeOnlineNinja" : "JKAnime";
                int epNum = ep.getEpisodeNumber() > 0 ? ep.getEpisodeNumber() : WatchedManager.extractEpisodeNumber(clean);
                String epLabel = epNum > 0 ? "Episodio " + epNum : (existing != null ? existing.episode : "Episodio");
                long watchedAt = ep.getWatchedAt() > 0 ? ep.getWatchedAt()
                        : (existing != null && existing.watchedAt > 0 ? existing.watchedAt : System.currentTimeMillis());
                long progressMs = ep.getProgressMs() > 0 ? ep.getProgressMs()
                        : (existing != null ? existing.progressMs : 0L);
                entryMap.put(clean, new WatchedHistoryManager.WatchedEntry(
                        title, epLabel, image, clean, fuente, progressMs, watchedAt));
            }
        }

        if (roomHistory != null) {
            for (WatchHistoryEntity h : roomHistory) {
                if (h == null) continue;
                String epUrl = h.getLastEpisodeUrl() != null && !h.getLastEpisodeUrl().trim().isEmpty()
                        ? h.getLastEpisodeUrl() : h.getDetailUrl();
                if (epUrl == null) continue;
                String clean = WatchedManager.cleanUrl(epUrl);
                if (!clean.isEmpty() && !entryMap.containsKey(clean)) {
                    int epNum = h.getEpisodeNumber() > 0 ? h.getEpisodeNumber() : WatchedManager.extractEpisodeNumber(clean);
                    String epLabel = epNum > 0 ? "Episodio " + epNum : "Episodio";
                    entryMap.put(clean, new WatchedHistoryManager.WatchedEntry(
                            h.getTitulo(), epLabel, h.getImagenUrl(), clean, h.getFuente(), h.getProgressMs(), h.getWatchedAt()));
                }
            }
        }

        if (episodeHistory != null) {
            for (EpisodeHistoryEntity ep : episodeHistory) {
                if (ep == null || ep.episodeUrl == null) continue;
                String clean = WatchedManager.cleanUrl(ep.episodeUrl);
                if (clean.isEmpty()) continue;
                if (!ep.visible) {
                    entryMap.remove(clean);
                    continue;
                }
                WatchedHistoryManager.WatchedEntry existing = entryMap.get(clean);
                String preview = com.example.anime.utils.EpisodeImageUrls.normalize(ep.thumbnailUrl, clean);
                String poster = com.example.anime.utils.EpisodeImageUrls.normalize(ep.posterUrl, clean);
                if (poster.isEmpty() && existing != null) {
                    poster = com.example.anime.utils.EpisodeImageUrls.normalize(existing.posterUrl, clean);
                }
                if (poster.isEmpty()) {
                    WatchHistoryEntity meta = animeMeta.get(ep.animeId);
                    if (meta != null) poster = com.example.anime.utils.EpisodeImageUrls.normalize(
                            meta.getImagenUrl(), clean);
                }
                String image = !preview.isEmpty() ? preview : !poster.isEmpty() ? poster
                        : (existing != null ? existing.imageUrl : "");
                String title = ep.animeTitle != null && !ep.animeTitle.isEmpty() ? ep.animeTitle
                        : existing != null ? existing.title : "";
                String label = ep.episodeLabel != null && !ep.episodeLabel.isEmpty() ? ep.episodeLabel
                        : existing != null ? existing.episode : "Episodio";
                String source = ep.source != null && !ep.source.isEmpty() ? ep.source
                        : existing != null ? existing.fuente : "";
                long progress = ep.progressMs > 0 ? ep.progressMs : existing != null ? existing.progressMs : 0L;
                long viewedAt = ep.lastViewedAt > 0 ? ep.lastViewedAt
                        : existing != null ? existing.watchedAt : 0L;
                entryMap.put(clean, new WatchedHistoryManager.WatchedEntry(
                        title, label, image, preview, poster, clean, source, progress, viewedAt));
            }
        }

        List<WatchedHistoryManager.WatchedEntry> historyEntries = new ArrayList<>(entryMap.values());
        historyEntries.sort((a, b) -> Long.compare(b.watchedAt, a.watchedAt));
        return historyEntries;
    }

    private static final class HistoryPage {
        final List<WatchedHistoryManager.WatchedEntry> entries;
        final List<WatchedHistoryAdapter.Card> cards;
        final int end;

        HistoryPage(List<WatchedHistoryManager.WatchedEntry> entries, List<WatchedHistoryAdapter.Card> cards,
                    int end) {
            this.entries = entries;
            this.cards = cards;
            this.end = end;
        }
    }

    private static HistoryPage prepareHistoryPage(Context context, ProfilePosterStore posters,
            List<WatchedHistoryManager.WatchedEntry> entries, int offset, int limit) {
        int end = Math.min(entries.size(), offset + limit);
        List<WatchedHistoryAdapter.Card> cards = new ArrayList<>(end - offset);
        for (int i = offset; i < end; i++) {
            cards.add(WatchedHistoryAdapter.Card.prepare(context, entries.get(i), posters));
        }
        return new HistoryPage(entries, cards, end);
    }

    private void applyHistoryPage(HistoryPage page, @Nullable DiffUtil.DiffResult diff) {
        historyEntries = page.entries;
        historyOffset = page.end;
        if (diff != null) {
            if (watchedHistoryAdapter == null) {
                watchedHistoryList.clear();
                watchedHistoryList.addAll(page.cards);
            } else {
                watchedHistoryAdapter.submitCards(page.cards, diff);
                profileItemsRecycler.post(this::maybeLoadNextHistoryPage);
            }
        } else {
            int start = watchedHistoryList.size();
            watchedHistoryList.addAll(page.cards);
            watchedHistoryAdapter.notifyItemRangeInserted(start, page.cards.size());
        }
        loadedSections[SECTION_HISTORIAL] = true;
    }

    private void prefetchVisiblePosters() {
        if (profileItemsRecycler == null || isHidden() || !loadedSections[activeSection]) return;
        GridLayoutManager layout = (GridLayoutManager) profileItemsRecycler.getLayoutManager();
        int firstVisible = layout.findFirstVisibleItemPosition();
        if (firstVisible == RecyclerView.NO_POSITION) return;
        prefetchSectionPosters(activeSection, firstVisible,
                layout.findLastVisibleItemPosition() + 1 + POSTER_PREFETCH_CARDS);
    }

    private void prefetchSectionPosters(int section, int start, int limit) {
        if (dataUid == null) return;
        boolean history = section == SECTION_HISTORIAL;
        boolean favorites = section == SECTION_FAVORITOS;
        List<AnimeItem> items = favorites ? favoritesList : finishedList;
        Map<String, File> localPosters = favorites ? favoritesPosters : finishedPosters;
        int end = Math.min(limit, history ? watchedHistoryList.size() : items.size());
        start = Math.max(start, posterPrefetchEnds[section]);
        if (start >= end) return;
        posterPrefetchEnds[section] = end;
        List<String> urls = new ArrayList<>();
        for (int index = start; index < end; index++) {
            if (history) {
                WatchedHistoryAdapter.Card card = watchedHistoryList.get(index);
                if (card.localPoster == null) urls.add(card.imageUrl);
                if (card.localFallback == null) urls.add(card.fallbackUrl);
            } else {
                String url = items.get(index).getImagenUrl();
                if (url != null && !localPosters.containsKey(url)) urls.add(url);
            }
        }
        if (!urls.isEmpty()) new ProfilePosterStore(applicationContext, dataUid).prefetch(applicationContext, urls);
    }

    private void runSectionMaintenance() {
        if (!isResumed() || isHidden() || !loadedSections[activeSection]) return;
        if (activeSection == SECTION_HISTORIAL && !Objects.equals(migrationUid, dataUid)) {
            migrationUid = dataUid;
            Context context = applicationContext;
            String uid = dataUid;
            LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(context);
            persistence.executeAsync(() -> {
                if (isCurrentAccount(context, uid)) persistence.migrateLegacyEpisodeHistory(uid);
            });
        } else if (activeSection == SECTION_TERMINADOS && !requestedCompletionRefresh) {
            requestedCompletionRefresh = true;
            CompletedManager.refreshCandidates(applicationContext);
        }
    }

    private void applyAnimeSection(int section, List<AnimeItem> items, Map<String, File> localPosters) {
        boolean favorites = section == SECTION_FAVORITOS;
        if (favorites) favoritesPosters = localPosters;
        else finishedPosters = localPosters;
        List<AnimeItem> list = favorites ? favoritesList : finishedList;
        FavoritesAdapter adapter = favorites ? favoritesAdapter : finishedAdapter;
        list.clear();
        list.addAll(items);
        if (adapter != null) {
            adapter.setLocalPosters(localPosters);
            adapter.notifyDataSetChanged();
        }
        loadedSections[section] = true;
    }

    private void resetProfileDataViews() {
        favoritesPosters = Collections.emptyMap();
        finishedPosters = Collections.emptyMap();
        if (favoritesAdapter != null) favoritesAdapter.setLocalPosters(favoritesPosters);
        if (finishedAdapter != null) finishedAdapter.setLocalPosters(finishedPosters);
        favoritesList.clear();
        watchedHistoryList.clear();
        finishedList.clear();

        if (favoritesAdapter != null) favoritesAdapter.notifyDataSetChanged();
        if (watchedHistoryAdapter != null) watchedHistoryAdapter.notifyDataSetChanged();
        if (finishedAdapter != null) finishedAdapter.notifyDataSetChanged();

        updateActiveListVisibility();
    }

    /** Resets all playback activity for this account while retaining favorites. */
    private void clearHistory() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Limpiar todo el historial")
                .setMessage("Se borrarán el historial, los episodios vistos, el progreso y los animes terminados de este dispositivo y de tu cuenta. Los favoritos se conservarán.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Limpiar todo", (dialog, which) -> performClearHistory())
                .show();
    }

    private void performClearHistory() {
        Context context = requireContext().getApplicationContext();
        String uid = dataUid;
        tvClearHistory.setEnabled(false);
        invalidateSection(SECTION_HISTORIAL);
        invalidateSection(SECTION_TERMINADOS);
        LocalPersistenceManager.getInstance(context).resetPlaybackHistory(success ->
                mainHandler.post(() -> {
                    if (!isAdded() || getView() == null || uid == null || !uid.equals(dataUid)
                            || !isCurrentAccount(context, uid)) return;
                    tvClearHistory.setEnabled(true);
                    if (!success) {
                        Toast.makeText(context, "No se pudo limpiar el historial", Toast.LENGTH_LONG).show();
                        scheduleRefresh();
                        return;
                    }
                    watchedHistoryList.clear();
                    finishedList.clear();
                    historyEntries = Collections.emptyList();
                    historyOffset = 0;
                    invalidateSection(SECTION_HISTORIAL);
                    invalidateSection(SECTION_TERMINADOS);
                    if (watchedHistoryAdapter != null) watchedHistoryAdapter.notifyDataSetChanged();
                    if (finishedAdapter != null) finishedAdapter.notifyDataSetChanged();
                    updateActiveListVisibility();
                    Toast.makeText(context, "Historial local limpiado. Sincronización pendiente si no hay conexión.", Toast.LENGTH_LONG).show();
                }));
    }

    // ─── FavoritesAdapter.OnFavoriteActionListener ───

    @Override
    public void onItemClick(AnimeItem item) {
        Intent intent = new Intent(requireContext(), AnimeDetailActivity.class);
        intent.putExtra("detailUrl", item.getDetailUrl());
        intent.putExtra("animeItem", item);
        if (item.getFuente() != null) intent.putExtra("fuente", item.getFuente());
        startActivity(intent);
    }

    @Override
    public void onRemove(AnimeItem item, int position) {
        invalidateSection(SECTION_FAVORITOS);
        updateActiveListVisibility();
        Toast.makeText(requireContext(), "Quitado de favoritos", Toast.LENGTH_SHORT).show();
    }

    private void setActiveSection(int section) {
        activeSection = section;
        if (sectionHistorial != null) {
            sectionHistorial.setVisibility(section == SECTION_HISTORIAL ? View.VISIBLE : View.GONE);
        }
        if (sectionFavoritos != null) {
            sectionFavoritos.setVisibility(section == SECTION_FAVORITOS ? View.VISIBLE : View.GONE);
        }
        if (sectionTerminados != null) {
            sectionTerminados.setVisibility(section == SECTION_TERMINADOS ? View.VISIBLE : View.GONE);
        }
        updateTabUI(section);
        if (profileItemsRecycler == null || watchedHistoryAdapter == null
                || favoritesAdapter == null || finishedAdapter == null) return;
        RecyclerView.Adapter<?> adapter = section == SECTION_FAVORITOS ? favoritesAdapter
                : section == SECTION_TERMINADOS ? finishedAdapter : watchedHistoryAdapter;
        if (profileItemsRecycler.getAdapter() != adapter) {
            profileItemsRecycler.setAdapter(null);
            profileItemsRecycler.getRecycledViewPool().clear();
            profileItemsRecycler.setAdapter(adapter);
            profileItemsRecycler.scrollToPosition(0);
        }
        updateActiveListVisibility();
        if (loadedSections[section]) failedSections[section] = false;
        loadPendingSections();
        runSectionMaintenance();
    }

    private void updateActiveListVisibility() {
        if (profileItemsRecycler == null || authService == null) return;
        boolean signedIn = dataUid != null && isCurrentAccount(applicationContext, dataUid);
        emptyHistory.setVisibility(signedIn && loadedSections[SECTION_HISTORIAL] && watchedHistoryList.isEmpty()
                ? View.VISIBLE : View.GONE);
        emptyFavorites.setVisibility(signedIn && loadedSections[SECTION_FAVORITOS] && favoritesList.isEmpty()
                ? View.VISIBLE : View.GONE);
        emptyFinished.setVisibility(signedIn && loadedSections[SECTION_TERMINADOS] && finishedList.isEmpty()
                ? View.VISIBLE : View.GONE);
        int count = activeSection == SECTION_FAVORITOS ? favoritesList.size()
                : activeSection == SECTION_TERMINADOS ? finishedList.size()
                : watchedHistoryList.size();
        profileItemsRecycler.setVisibility(signedIn && count > 0 ? View.VISIBLE : View.GONE);
        boolean awaitingFirstResult = signedIn && !loadedSections[activeSection];
        profileListError.setVisibility(awaitingFirstResult && failedSections[activeSection] ? View.VISIBLE : View.GONE);
        showSkeleton(awaitingFirstResult && !failedSections[activeSection] && !isHidden());
    }

    private void showSkeleton(boolean visible) {
        if (visible) {
            if (profileSkeleton == null) profileSkeleton = (ShimmerFrameLayout) profileSkeletonStub.inflate();
            LinearLayout rows = profileSkeleton.findViewById(R.id.profileSkeletonRows);
            int coverHeight = activeSection == SECTION_HISTORIAL ? 0
                    : getResources().getDimensionPixelSize(R.dimen.profile_anime_cover_height);
            for (int rowIndex = 0; rowIndex < rows.getChildCount(); rowIndex++) {
                LinearLayout row = (LinearLayout) rows.getChildAt(rowIndex);
                for (int column = 0; column < row.getChildCount(); column++) {
                    View card = row.getChildAt(column);
                    View cover = card.findViewById(R.id.profileSkeletonCover);
                    ConstraintLayout.LayoutParams params = (ConstraintLayout.LayoutParams) cover.getLayoutParams();
                    if (params.height != coverHeight) {
                        params.height = coverHeight;
                        cover.setLayoutParams(params);
                    }
                    card.findViewById(R.id.profileSkeletonEpisodeInfo)
                            .setVisibility(coverHeight == 0 ? View.VISIBLE : View.GONE);
                }
            }
        }
        if (profileSkeleton == null) return;
        profileSkeleton.setVisibility(visible ? View.VISIBLE : View.GONE);
        updateSkeletonAnimation();
    }

    private void updateSkeletonAnimation() {
        if (profileSkeleton == null) return;
        if (profileSkeleton.getVisibility() == View.VISIBLE && isResumed() && !isHidden()
                && ValueAnimator.areAnimatorsEnabled()) {
            profileSkeleton.startShimmer();
        } else {
            profileSkeleton.stopShimmer();
        }
    }

}

