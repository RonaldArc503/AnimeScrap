package com.example.anime;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.example.anime.activities.LoginActivity;
import com.example.anime.auth.FirebaseAuthService;
import com.example.anime.player.WebViewPrewarmer;
import com.example.anime.ui.notifications.SyncNotificationHelper;
import com.example.anime.ui.settings.SettingsActivity;
import com.example.anime.feedback.AppFeedbackPrompt;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Main container activity with bottom navigation.
 * Keeps fragments alive with show/hide to avoid expensive reloads.
 * Contenedor principal de las pestañas de la aplicación.
 */
public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final String KEY_SELECTED_TAB = "selected_tab";
    private static final String TAG_HOME = "tab_home";
    private static final String TAG_SEARCH = "tab_search";
    private static final String TAG_CALENDAR = "tab_calendar";
    private static final String TAG_MANGA = "tab_manga";
    private static final String TAG_PROFILE = "tab_profile";
    public static final String EXTRA_SHOW_NEW_EPISODES = "show_new_episodes";
    public static final String EXTRA_SHOW_HOME = "show_home";

    private Fragment homeFragment;
    private Fragment searchFragment;
    private Fragment calendarFragment;
    private Fragment mangaFragment;
    private ProfileFragment profileFragment;
    private Fragment activeFragment;
    private BottomNavigationView bottomNav;

    private FirebaseAuthService authService;
    private com.example.anime.updates.AppUpdateController appUpdates;
    private AppFeedbackPrompt feedbackPrompt;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (com.example.anime.maintenance.MaintenanceMonitor.guard(this)) return;

        authService = FirebaseAuthService.getInstance(this);
        if (!authService.isLoggedIn()) {
            redirectToLoginAndClearStack();
            return;
        }

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        setContentView(R.layout.activity_main);
        setupNavigationInsets();
        appUpdates = new com.example.anime.updates.AppUpdateController(this, null);
        feedbackPrompt = new AppFeedbackPrompt(this, () -> appUpdates.isPresentingOrChecking());
        appUpdates.setPromptBlocked(() -> feedbackPrompt.isShowing());

        // Retirar avisos de estado de sincronización creados por versiones anteriores.
        SyncNotificationHelper.getInstance(this).dismissAll();

        // syncOnLogin is handled by SplashActivity

        bottomNav = findViewById(R.id.bottom_navigation);
        restoreFragments();

        if (savedInstanceState == null) {
            homeFragment = new HomeFragment();
            activeFragment = homeFragment;
            getSupportFragmentManager().beginTransaction()
                    .add(R.id.fragment_container, homeFragment, TAG_HOME)
                    .commit();
            bottomNav.setSelectedItemId(R.id.nav_home);
        } else {
            int selectedTab = savedInstanceState.getInt(KEY_SELECTED_TAB, R.id.nav_home);
            Fragment selectedFragment = getOrCreateFragment(selectedTab);
            if (selectedFragment != null) {
                switchToFragment(selectedFragment);
            }
            bottomNav.setSelectedItemId(selectedTab);
        }
        updateActionBar(activeFragment);

        bottomNav.setOnItemSelectedListener(item -> {
            Fragment target = getOrCreateFragment(item.getItemId());
            if (target == null) return false;
            switchToFragment(target);
            return true;
        });
        handleHomeIntent(getIntent());
        WebViewPrewarmer.prewarmOnIdle(this);
        bottomNav.postOnAnimation(() -> bottomNav.post(() -> {
            if (isFinishing() || isDestroyed() || activeFragment != homeFragment) return;
            getOrCreateProfile().preloadSections(getApplicationContext(), authService.getCurrentUser());
        }));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleHomeIntent(intent);
    }

    private void setupNavigationInsets() {
        View root = findViewById(R.id.main_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets navigation = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars());
            view.setPadding(navigation.left, 0, navigation.right, navigation.bottom);
            // Keep the system inset outside the rounded dock; headers still receive status insets.
            return new WindowInsetsCompat.Builder(windowInsets)
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.NONE)
                    .build();
        });
        ViewCompat.requestApplyInsets(root);
    }

    private void handleHomeIntent(Intent intent) {
        boolean newEpisodes = intent != null && intent.getBooleanExtra(EXTRA_SHOW_NEW_EPISODES, false);
        if (intent != null && bottomNav != null && (newEpisodes || intent.getBooleanExtra(EXTRA_SHOW_HOME, false))) {
            intent.removeExtra(EXTRA_SHOW_NEW_EPISODES);
            intent.removeExtra(EXTRA_SHOW_HOME);
            bottomNav.setSelectedItemId(R.id.nav_home);
            if (newEpisodes && homeFragment instanceof HomeFragment) {
                ((HomeFragment) homeFragment).refreshContinueWatchingFromNotification();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (appUpdates != null) appUpdates.onResume(true);
        if (feedbackPrompt != null) feedbackPrompt.onResume();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (authService == null) {
            authService = FirebaseAuthService.getInstance(this);
        }
        if (!authService.isLoggedIn()) {
            redirectToLoginAndClearStack();
        }
    }

    @Override
    protected void onPause() {
        if (feedbackPrompt != null) feedbackPrompt.onPause();
        if (appUpdates != null) appUpdates.onPause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (feedbackPrompt != null) feedbackPrompt.destroy();
        if (appUpdates != null) appUpdates.destroy();
        if (profileFragment != null && !profileFragment.isAdded()) {
            profileFragment.releasePreload(getApplicationContext());
        }
        super.onDestroy();
    }

    private void restoreFragments() {
        homeFragment = getSupportFragmentManager().findFragmentByTag(TAG_HOME);
        searchFragment = getSupportFragmentManager().findFragmentByTag(TAG_SEARCH);
        calendarFragment = getSupportFragmentManager().findFragmentByTag(TAG_CALENDAR);
        mangaFragment = getSupportFragmentManager().findFragmentByTag(TAG_MANGA);
        profileFragment = (ProfileFragment) getSupportFragmentManager().findFragmentByTag(TAG_PROFILE);

        if (activeFragment == null) {
            if (homeFragment != null && homeFragment.isVisible()) activeFragment = homeFragment;
            else if (searchFragment != null && searchFragment.isVisible()) activeFragment = searchFragment;
            else if (calendarFragment != null && calendarFragment.isVisible()) activeFragment = calendarFragment;
            else if (mangaFragment != null && mangaFragment.isVisible()) activeFragment = mangaFragment;
            else if (profileFragment != null && profileFragment.isVisible()) activeFragment = profileFragment;
        }
    }

    private Fragment getOrCreateFragment(int itemId) {
        if (itemId == R.id.nav_home) {
            if (homeFragment == null) homeFragment = new HomeFragment();
            return homeFragment;
        }
        if (itemId == R.id.nav_manga) {
            if (mangaFragment == null) mangaFragment = new com.example.anime.manga.ui.MangaFragment();
            return mangaFragment;
        }
        if (itemId == R.id.nav_search) {
            if (searchFragment == null) searchFragment = new SearchFragment();
            return searchFragment;
        }
        if (itemId == R.id.nav_calendar) {
            if (calendarFragment == null) calendarFragment = new CalendarFragment();
            return calendarFragment;
        }
        if (itemId == R.id.nav_profile) {
            return getOrCreateProfile();
        }
        return null;
    }

    private ProfileFragment getOrCreateProfile() {
        if (profileFragment == null) profileFragment = new ProfileFragment();
        return profileFragment;
    }

    private String getFragmentTag(Fragment fragment) {
        if (fragment == homeFragment) return TAG_HOME;
        if (fragment == mangaFragment) return TAG_MANGA;
        if (fragment == searchFragment) return TAG_SEARCH;
        if (fragment == calendarFragment) return TAG_CALENDAR;
        if (fragment == profileFragment) return TAG_PROFILE;
        return null;
    }

    private void switchToFragment(Fragment target) {
        // A second selection can arrive before the previous asynchronous commit runs.
        // activeFragment includes that pending selection; isAdded() alone does not.
        if (target == null || target == activeFragment) return;

        FragmentTransaction tx = getSupportFragmentManager().beginTransaction()
                .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out);

        if (activeFragment != null && activeFragment.isAdded() && activeFragment != target) {
            tx.hide(activeFragment);
        }

        String tag = getFragmentTag(target);
        if (target.isAdded()) {
            tx.show(target);
        } else {
            tx.add(R.id.fragment_container, target, tag);
        }

        tx.commit();
        activeFragment = target;
        updateActionBar(target);
    }

    private void updateActionBar(Fragment fragment) {
        ActionBar toolbar = getSupportActionBar();
        if (toolbar != null) {
            if (fragment instanceof HomeFragment) toolbar.hide();
            else toolbar.show();
        }
    }

    private void redirectToLoginAndClearStack() {
        if (isFinishing() || isDestroyed()) return;

        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.menu_downloads) {
            startActivity(new Intent(this, com.example.anime.offline.DownloadsActivity.class));
            return true;
        }
        if (item.getItemId() == R.id.menu_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (bottomNav != null) {
            outState.putInt(KEY_SELECTED_TAB, bottomNav.getSelectedItemId());
        }
    }
}
