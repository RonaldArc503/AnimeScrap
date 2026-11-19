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
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.activities.LoginActivity;
import com.example.anime.adapters.FavoritesAdapter;
import com.example.anime.adapters.WatchedHistoryAdapter;
import com.example.anime.auth.FirebaseAuthService;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.EpisodeHistoryEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.sync.SyncEngine;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.User;
import com.example.anime.repository.CacheRepository;
import com.example.anime.ui.settings.SettingsActivity;
import com.example.anime.utils.ProfilePosterStore;
import com.example.anime.utils.UnifiedCacheManager;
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
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Perfil del usuario: estadísticas, favoritos, historial y autenticación.
 */
public class ProfileFragment extends Fragment implements FavoritesAdapter.OnFavoriteActionListener {

    private static final int SECTION_HISTORIAL = 0;
    private static final int SECTION_FAVORITOS = 1;
    private static final int SECTION_TERMINADOS = 2;
    private static final long LOAD_DEBOUNCE_MS = 100L;
    private static final int POSTER_PRIORITY_COUNT = 32;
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
    private LinearLayout sectionHistorial, sectionFavoritos, sectionTerminados;
    private int activeSection = SECTION_HISTORIAL;

    // ─── Datos ───
    private final List<AnimeItem> favoritesList = new ArrayList<>();
    private final List<WatchedHistoryAdapter.Card> watchedHistoryList = new ArrayList<>();
    private final List<AnimeItem> finishedList  = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final SyncEngine.OnSyncCompleteListener historySyncListener =
            () -> mainHandler.post(this::scheduleLoad);
    private Runnable pendingLoad;
    private long loadGeneration;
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
                    cancelPendingLoad();
                    WatchedHistoryManager.removeWatchedEpisode(requireContext(), entry.detailUrl, entry.title);
                    LocalPersistenceManager.getInstance(requireContext()).hideEpisodeHistory(entry.detailUrl, entry.title);
                    watchedHistoryList.remove(position);
                    watchedHistoryAdapter.notifyItemRemoved(position);
                    emptyHistory.setVisibility(watchedHistoryList.isEmpty() ? View.VISIBLE : View.GONE);
                    updateActiveListVisibility();
                    scheduleLoad();
                    android.widget.Toast.makeText(requireContext(), "Episodio quitado del historial", android.widget.Toast.LENGTH_SHORT).show();
                }
            }
        });
        profileItemsRecycler.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        profileItemsRecycler.setItemAnimator(null);
        profileItemsRecycler.setAdapter(watchedHistoryAdapter);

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

        // Limpiar historial
        tvClearHistory.setOnClickListener(v -> clearHistory());
        LocalPersistenceManager.getInstance(requireContext()).getWatchHistoryLive().observe(getViewLifecycleOwner(), history -> {
            scheduleLoad();
        });
        LocalPersistenceManager.getInstance(requireContext()).getWatchedEpisodesLive().observe(getViewLifecycleOwner(), episodes -> {
            scheduleLoad();
        });
        LocalPersistenceManager.getInstance(requireContext()).getEpisodeHistoryLive().observe(getViewLifecycleOwner(), episodes -> {
            scheduleLoad();
        });
        SyncEngine.getInstance(requireContext()).addSyncCompleteListener(historySyncListener);
    }

    @Override
    public void onResume() {
        super.onResume();
        updateAuthenticationUI();
        if (authService.isLoggedIn()) {
            scheduleLoad();
            setActiveSection(activeSection);
        } else {
            resetProfileDataViews();
        }
    }

    @Override public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            updateAuthenticationUI();
            scheduleLoad();
        }
        updateProfileGradientAnimation();
    }

    @Override public void onPause() {
        if (profileGradientAnimator != null && profileGradientAnimator.isStarted()) {
            profileGradientAnimator.pause();
        }
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        SyncEngine.getInstance(requireContext()).removeSyncCompleteListener(historySyncListener);
        cancelPendingLoad();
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
            showLoggedInState();
            bindUserFallback(firebaseUser);

            User cachedUser = authService.getCachedUserProfile(firebaseUser.getUid());
            if (cachedUser != null) {
                bindUserData(com.example.anime.auth.UsernamePolicy.isValid(cachedUser.username) ? cachedUser.username : cachedUser.displayName,
                        cachedUser.email, cachedUser.profileImageUrl, cachedUser.bannerUrl);
            }

            if (!authService.isUserProfileCacheFresh(firebaseUser.getUid(), FirebaseAuthService.USER_PROFILE_CACHE_TTL_MS)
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

    private void bindUserData(String name, String email) {
        bindUserData(name, email, currentAvatarUrl, currentBannerUrl);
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
        currentBannerUrl = bannerUrl;
        if (bannerUrl == null || bannerUrl.trim().isEmpty()) {
            List<ProfileMediaItem> banners = ProfileMediaRepository.getInstance(requireContext()).getBanners();
            if (!banners.isEmpty()) {
                bannerUrl = banners.get(0).getOptimizedUrl();
                currentBannerUrl = bannerUrl;
            }
        }
        if (bannerUrl != null && !bannerUrl.trim().isEmpty()) {
            Glide.with(this)
                    .load(bannerUrl)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .transition(DrawableTransitionOptions.withCrossFade())
                    .centerCrop()
                    .into(ivProfileBanner);
        }
    }

    private void renderAvatar(@Nullable String avatarUrl, @NonNull String safeName) {
        if (!isAdded()) return;
        currentAvatarUrl = avatarUrl;
        String initial = safeName.substring(0, 1).toUpperCase();
        if (tvAvatarInitial != null) {
            tvAvatarInitial.setText(initial);
        }

        if (avatarUrl != null && !avatarUrl.trim().isEmpty()) {
            if (ivUserAvatar != null) {
                ivUserAvatar.setVisibility(View.VISIBLE);
                Glide.with(this)
                        .load(avatarUrl)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .circleCrop()
                        .transition(DrawableTransitionOptions.withCrossFade())
                        .into(ivUserAvatar);
            }
            if (tvAvatarInitial != null) {
                tvAvatarInitial.setVisibility(View.GONE);
            }
        } else {
            if (ivUserAvatar != null) {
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
            currentBannerUrl = banner.getOptimizedUrl();
            renderBanner(currentBannerUrl);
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
            currentAvatarUrl = newAvatarUrl;
            renderAvatar(currentAvatarUrl, tvUserName != null ? tvUserName.getText().toString() : "Usuario");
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
                    cancelPendingLoad();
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

    private void scheduleLoad() {
        if (!isAdded() || getView() == null || isHidden() || authService == null) return;
        FirebaseUser user = authService.getCurrentUser();
        if (user == null) return;
        long generation = ++loadGeneration;
        if (pendingLoad != null) mainHandler.removeCallbacks(pendingLoad);
        String uid = user.getUid();
        pendingLoad = () -> {
            pendingLoad = null;
            loadData(generation, uid);
        };
        mainHandler.postDelayed(pendingLoad, LOAD_DEBOUNCE_MS);
    }

    private void cancelPendingLoad() {
        loadGeneration++;
        if (pendingLoad != null) mainHandler.removeCallbacks(pendingLoad);
        pendingLoad = null;
    }

    /** Room and legacy data are prepared on the serial persistence executor. */
    private void loadData(long generation, String uid) {
        if (!isAdded() || getView() == null) return;
        Context context = requireContext().getApplicationContext();
        LocalPersistenceManager persistence = LocalPersistenceManager.getInstance(context);
        persistence.executeAsync(() -> {
            long startedAt = SystemClock.uptimeMillis();
            ProfileSnapshot snapshot;
            Trace.beginSection("Profile.prepare");
            try {
                snapshot = buildSnapshot(context, persistence, uid);
            } catch (RuntimeException e) {
                Log.e(PERF_TAG, "Profile data preparation failed", e);
                return;
            } finally {
                Trace.endSection();
            }
            long preparedAt = SystemClock.uptimeMillis();
            mainHandler.post(() -> {
                FirebaseUser currentUser = authService != null ? authService.getCurrentUser() : null;
                if (generation != loadGeneration || !isAdded() || getView() == null || isHidden()
                        || currentUser == null || !Objects.equals(uid, currentUser.getUid())) return;
                Trace.beginSection("Profile.apply");
                long applyStartedAt = SystemClock.uptimeMillis();
                try {
                    applySnapshot(snapshot);
                } finally {
                    Trace.endSection();
                }
                Log.d(PERF_TAG, "prepare=" + (preparedAt - startedAt) + "ms apply="
                        + (SystemClock.uptimeMillis() - applyStartedAt) + "ms history="
                        + snapshot.history.size() + " favorites=" + snapshot.favorites.size());
            });
        });
    }

    private static final class ProfileSnapshot {
        final List<AnimeItem> favorites;
        final List<WatchedHistoryAdapter.Card> history;
        final List<AnimeItem> finished;
        final Map<String, File> localPosters;
        final List<String> posterUrls;
        final ProfilePosterStore posterStore;

        ProfileSnapshot(List<AnimeItem> favorites, List<WatchedHistoryAdapter.Card> history,
                        List<AnimeItem> finished, Map<String, File> localPosters,
                        List<String> posterUrls, ProfilePosterStore posterStore) {
            this.favorites = Collections.unmodifiableList(favorites);
            this.history = Collections.unmodifiableList(history);
            this.finished = Collections.unmodifiableList(finished);
            this.localPosters = Collections.unmodifiableMap(localPosters);
            this.posterUrls = Collections.unmodifiableList(posterUrls);
            this.posterStore = posterStore;
        }
    }

    private static ProfileSnapshot buildSnapshot(Context context, LocalPersistenceManager persistence, String uid) {
        persistence.migrateLegacyEpisodeHistory(uid);
        ProfilePosterStore posterStore = new ProfilePosterStore(context, uid);
        List<FavoriteAnimeEntity> roomFavorites = persistence.getFavorites();
        List<WatchHistoryEntity> roomHistory = persistence.getWatchHistory();
        List<WatchedEpisodeEntity> roomWatchedEpisodes = persistence.getWatchedEpisodes();
        List<EpisodeHistoryEntity> episodeHistory = persistence.getEpisodeHistory();
        List<WatchedHistoryManager.WatchedEntry> spHistory = WatchedHistoryManager.getWatchedHistory(context);
        List<AnimeItem> completed = new ArrayList<>();
        for (WatchHistoryEntity row : roomHistory) {
            if (!CompletedManager.hasValidatedCompletion(context, row)) continue;
            AnimeItem item = new AnimeItem(row.getTitulo(), "Completado", row.getImagenUrl(), row.getDetailUrl(), 0);
            item.setFuente(row.getFuente());
            item.setAnime(true);
            completed.add(item);
        }

        List<AnimeItem> favorites = new ArrayList<>();
        if (roomFavorites != null) {
            for (FavoriteAnimeEntity entry : roomFavorites) {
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
        }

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
                        : (existing != null ? existing.progressMs : ContinueWatchingManager.getSavedProgressMs(context, clean));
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
        List<WatchedHistoryAdapter.Card> history = new ArrayList<>(historyEntries.size());
        for (WatchedHistoryManager.WatchedEntry entry : historyEntries) {
            history.add(WatchedHistoryAdapter.Card.prepare(context, entry, posterStore));
        }
        List<AnimeItem> finished = completed != null ? new ArrayList<>(completed) : new ArrayList<>();
        LinkedHashSet<String> posterUrls = new LinkedHashSet<>();
        for (int i = 0; i < Math.min(POSTER_PRIORITY_COUNT, history.size()); i++) {
            if (history.get(i).imageUrl != null) posterUrls.add(history.get(i).imageUrl);
            if (history.get(i).fallbackUrl != null) posterUrls.add(history.get(i).fallbackUrl);
        }
        for (AnimeItem item : favorites) {
            if (item.getImagenUrl() != null && !item.getImagenUrl().isEmpty()) posterUrls.add(item.getImagenUrl());
        }
        for (AnimeItem item : finished) {
            if (item.getImagenUrl() != null && !item.getImagenUrl().isEmpty()) posterUrls.add(item.getImagenUrl());
        }
        for (int i = POSTER_PRIORITY_COUNT; i < history.size(); i++) {
            if (history.get(i).imageUrl != null) posterUrls.add(history.get(i).imageUrl);
            if (history.get(i).fallbackUrl != null) posterUrls.add(history.get(i).fallbackUrl);
        }
        Map<String, File> localPosters = new HashMap<>();
        for (String url : posterUrls) {
            File file = posterStore.find(url);
            if (file != null) localPosters.put(url, file);
        }
        return new ProfileSnapshot(favorites, history, finished, localPosters,
                new ArrayList<>(posterUrls), posterStore);
    }

    private void applySnapshot(ProfileSnapshot snapshot) {
        favoritesAdapter.setLocalPosters(snapshot.localPosters);
        finishedAdapter.setLocalPosters(snapshot.localPosters);
        favoritesList.clear();
        favoritesList.addAll(snapshot.favorites);
        favoritesAdapter.notifyDataSetChanged();
        emptyFavorites.setVisibility(favoritesList.isEmpty() ? View.VISIBLE : View.GONE);

        watchedHistoryAdapter.submitCards(snapshot.history);
        emptyHistory.setVisibility(watchedHistoryList.isEmpty() ? View.VISIBLE : View.GONE);

        finishedList.clear();
        finishedList.addAll(snapshot.finished);
        finishedAdapter.notifyDataSetChanged();
        emptyFinished.setVisibility(finishedList.isEmpty() ? View.VISIBLE : View.GONE);
        updateActiveListVisibility();
        snapshot.posterStore.prefetch(requireContext(), snapshot.posterUrls);
        CompletedManager.refreshCandidates(requireContext());
    }

    private void resetProfileDataViews() {
        if (favoritesAdapter != null) favoritesAdapter.setLocalPosters(Collections.emptyMap());
        if (finishedAdapter != null) finishedAdapter.setLocalPosters(Collections.emptyMap());
        favoritesList.clear();
        watchedHistoryList.clear();
        finishedList.clear();

        if (favoritesAdapter != null) favoritesAdapter.notifyDataSetChanged();
        if (watchedHistoryAdapter != null) watchedHistoryAdapter.notifyDataSetChanged();
        if (finishedAdapter != null) finishedAdapter.notifyDataSetChanged();

        emptyFavorites.setVisibility(View.VISIBLE);
        emptyHistory.setVisibility(View.VISIBLE);
        emptyFinished.setVisibility(View.VISIBLE);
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
        tvClearHistory.setEnabled(false);
        cancelPendingLoad();
        LocalPersistenceManager.getInstance(context).resetPlaybackHistory(success ->
                mainHandler.post(() -> {
                    if (!isAdded() || getView() == null) return;
                    tvClearHistory.setEnabled(true);
                    if (!success) {
                        Toast.makeText(context, "No se pudo limpiar el historial", Toast.LENGTH_LONG).show();
                        scheduleLoad();
                        return;
                    }
                    watchedHistoryList.clear();
                    finishedList.clear();
                    if (favoritesAdapter != null) favoritesAdapter.notifyDataSetChanged();
                    if (watchedHistoryAdapter != null) watchedHistoryAdapter.notifyDataSetChanged();
                    if (finishedAdapter != null) finishedAdapter.notifyDataSetChanged();
                    emptyHistory.setVisibility(View.VISIBLE);
                    emptyFinished.setVisibility(View.VISIBLE);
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
        int favCount = favoritesList.size();
        if (favCount == 0) {
            emptyFavorites.setVisibility(View.VISIBLE);
        }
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
    }

    private void updateActiveListVisibility() {
        if (profileItemsRecycler == null || authService == null) return;
        int count = activeSection == SECTION_FAVORITOS ? favoritesList.size()
                : activeSection == SECTION_TERMINADOS ? finishedList.size()
                : watchedHistoryList.size();
        profileItemsRecycler.setVisibility(authService.isLoggedIn() && count > 0
                ? View.VISIBLE : View.GONE);
    }

}

