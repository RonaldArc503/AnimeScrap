package com.example.anime.activities;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.MainActivity;
import com.example.anime.R;
import com.example.anime.auth.FirebaseAuthService;
import com.example.anime.auth.LocalAccountData;
import com.example.anime.data.sync.SyncManager;
import com.example.anime.utils.NetworkUtils;

public class SplashActivity extends AppCompatActivity {

    private static final long PHASE1_DURATION = 600L;
    private static final long PHASE2_DURATION = 450L;
    private static final long PHASE3_DURATION = 350L;
    private static final long HOLD_DURATION   = 300L;
    private static final long EXIT_DURATION   = 300L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ObjectAnimator pulseAnimator;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (com.example.anime.maintenance.MaintenanceMonitor.guard(this)) return;
        LocalAccountData.whenReady(this, this::startSplash);
    }

    private void startSplash() {
        if (isFinishing() || isDestroyed()) return;
        if (!NetworkUtils.isInternetAvailable(this)) {
            navigateOffline();
            return;
        }

        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        );
        setContentView(R.layout.activity_splash);
        if (FirebaseAuthService.getInstance(this).isLoggedIn()) {
            // Local content can open while cloud synchronization continues.
            if (NetworkUtils.isInternetAvailable(this)) {
                android.content.Context appContext = getApplicationContext();
                getWindow().getDecorView().postOnAnimation(() ->
                        com.example.anime.AnimeApp.APP_IO.execute(() -> SyncManager.getInstance(appContext).syncOnLogin(null)));
            }
            handler.postDelayed(this::navigateToHome, EXIT_DURATION);
            return;
        }
        startSequence();
    }

    private void startSequence() {
        View logo          = findViewById(R.id.splashLogo);
        View glowRing      = findViewById(R.id.splashGlowRing);
        TextView tvTitle   = findViewById(R.id.splashTitle);
        View accentLine    = findViewById(R.id.splashAccentLine);
        TextView tvSub     = findViewById(R.id.splashSubtitle);
        View dotsContainer = findViewById(R.id.splashDotsContainer);
        View particle1     = findViewById(R.id.particle1);
        View particle2     = findViewById(R.id.particle2);
        View particle3     = findViewById(R.id.particle3);

        // Estado inicial: todo invisible
        if (logo != null)          { logo.setAlpha(0f);       logo.setScaleX(0f);       logo.setScaleY(0f); }
        if (glowRing != null)      { glowRing.setAlpha(0f);   glowRing.setScaleX(0.5f); glowRing.setScaleY(0.5f); }
        if (tvTitle != null)       { tvTitle.setAlpha(0f);    tvTitle.setTranslationY(60f); }
        if (accentLine != null)    { accentLine.setAlpha(0f); accentLine.setScaleX(0f); }
        if (tvSub != null)         { tvSub.setAlpha(0f);      tvSub.setTranslationY(20f); }
        if (dotsContainer != null) { dotsContainer.setAlpha(0f); }
        if (particle1 != null)     { particle1.setAlpha(0f); }
        if (particle2 != null)     { particle2.setAlpha(0f); }
        if (particle3 != null)     { particle3.setAlpha(0f); }

        // FASE 1: Logo pop con overshoot + onda de choque
        handler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;

            if (logo != null) {
                ObjectAnimator scaleX = ObjectAnimator.ofFloat(logo, "scaleX", 0f, 1.15f, 1.0f);
                ObjectAnimator scaleY = ObjectAnimator.ofFloat(logo, "scaleY", 0f, 1.15f, 1.0f);
                ObjectAnimator alphaL = ObjectAnimator.ofFloat(logo, "alpha", 0f, 1f);
                scaleX.setDuration(PHASE1_DURATION);
                scaleY.setDuration(PHASE1_DURATION);
                alphaL.setDuration(PHASE1_DURATION / 2);
                scaleX.setInterpolator(new OvershootInterpolator(2.0f));
                scaleY.setInterpolator(new OvershootInterpolator(2.0f));
                AnimatorSet logoSet = new AnimatorSet();
                logoSet.playTogether(scaleX, scaleY, alphaL);
                logoSet.start();
            }

            // Onda de choque 1
            if (glowRing != null) {
                ObjectAnimator gs1  = ObjectAnimator.ofFloat(glowRing, "scaleX", 0.4f, 2.2f);
                ObjectAnimator gs1y = ObjectAnimator.ofFloat(glowRing, "scaleY", 0.4f, 2.2f);
                ObjectAnimator ga1  = ObjectAnimator.ofFloat(glowRing, "alpha",  0.8f, 0f);
                gs1.setDuration(PHASE1_DURATION + 200);
                gs1y.setDuration(PHASE1_DURATION + 200);
                ga1.setDuration(PHASE1_DURATION + 200);
                gs1.setInterpolator(new DecelerateInterpolator(1.5f));
                gs1y.setInterpolator(new DecelerateInterpolator(1.5f));
                AnimatorSet wave1 = new AnimatorSet();
                wave1.playTogether(gs1, gs1y, ga1);
                wave1.start();

                // Onda de choque 2 (más tarde, misma vista)
                final View ring = glowRing;
                handler.postDelayed(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    ring.setScaleX(0.4f);
                    ring.setScaleY(0.4f);
                    ring.setAlpha(0.4f);
                    ObjectAnimator gs2  = ObjectAnimator.ofFloat(ring, "scaleX", 0.4f, 1.8f);
                    ObjectAnimator gs2y = ObjectAnimator.ofFloat(ring, "scaleY", 0.4f, 1.8f);
                    ObjectAnimator ga2  = ObjectAnimator.ofFloat(ring, "alpha",  0.4f, 0f);
                    gs2.setDuration(600);
                    gs2y.setDuration(600);
                    ga2.setDuration(600);
                    AnimatorSet wave2 = new AnimatorSet();
                    wave2.playTogether(gs2, gs2y, ga2);
                    wave2.start();
                }, 350);
            }

            animateParticle(particle1, -80f, -60f, 300L);
            animateParticle(particle2,  80f, -40f, 450L);
            animateParticle(particle3, -40f,  80f, 600L);

        }, 100);

        // FASE 2: Título sube con slide + fade
        handler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (tvTitle != null) {
                ObjectAnimator slideUp = ObjectAnimator.ofFloat(tvTitle, "translationY", 60f, 0f);
                ObjectAnimator fadeIn  = ObjectAnimator.ofFloat(tvTitle, "alpha", 0f, 1f);
                slideUp.setDuration(PHASE2_DURATION);
                fadeIn.setDuration(PHASE2_DURATION);
                slideUp.setInterpolator(new DecelerateInterpolator(2f));
                AnimatorSet titleSet = new AnimatorSet();
                titleSet.playTogether(slideUp, fadeIn);
                titleSet.start();
            }
        }, PHASE1_DURATION - 100);

        // FASE 3: Línea acento + subtítulo + dots
        handler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;

            if (accentLine != null) {
                ObjectAnimator lineScale = ObjectAnimator.ofFloat(accentLine, "scaleX", 0f, 1f);
                ObjectAnimator lineAlpha = ObjectAnimator.ofFloat(accentLine, "alpha", 0f, 1f);
                lineScale.setDuration(PHASE3_DURATION);
                lineAlpha.setDuration(PHASE3_DURATION / 2);
                lineScale.setInterpolator(new DecelerateInterpolator());
                AnimatorSet lineSet = new AnimatorSet();
                lineSet.playTogether(lineScale, lineAlpha);
                lineSet.start();
            }

            final TextView finalSub = tvSub;
            handler.postDelayed(() -> {
                if (isFinishing() || isDestroyed() || finalSub == null) return;
                ObjectAnimator subSlide = ObjectAnimator.ofFloat(finalSub, "translationY", 20f, 0f);
                ObjectAnimator subAlpha = ObjectAnimator.ofFloat(finalSub, "alpha", 0f, 1f);
                subSlide.setDuration(400);
                subAlpha.setDuration(400);
                AnimatorSet subSet = new AnimatorSet();
                subSet.playTogether(subSlide, subAlpha);
                subSet.start();
            }, 150);

            final View finalDots = dotsContainer;
            handler.postDelayed(() -> {
                if (isFinishing() || isDestroyed() || finalDots == null) return;
                ObjectAnimator dotsAlpha = ObjectAnimator.ofFloat(finalDots, "alpha", 0f, 1f);
                dotsAlpha.setDuration(400);
                dotsAlpha.start();
                startPulsingDots(finalDots);
            }, 300);

        }, PHASE1_DURATION + PHASE2_DURATION - 150);

        // FASE 4: Verificar auth + salida
        long totalAnim = PHASE1_DURATION + PHASE2_DURATION + PHASE3_DURATION + HOLD_DURATION;
        handler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            checkAuthAndExit(logo, tvTitle, accentLine, tvSub, dotsContainer);
        }, totalAnim);
    }

    private void animateParticle(View particle, float endX, float endY, long delay) {
        if (particle == null) return;
        handler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            particle.setAlpha(0f);
            particle.setTranslationX(0f);
            particle.setTranslationY(0f);
            particle.setScaleX(0f);
            particle.setScaleY(0f);

            ObjectAnimator pAlpha  = ObjectAnimator.ofFloat(particle, "alpha", 0f, 1f, 0f);
            ObjectAnimator pX      = ObjectAnimator.ofFloat(particle, "translationX", 0f, endX);
            ObjectAnimator pY      = ObjectAnimator.ofFloat(particle, "translationY", 0f, endY);
            ObjectAnimator pScaleX = ObjectAnimator.ofFloat(particle, "scaleX", 0f, 1.5f, 0f);
            ObjectAnimator pScaleY = ObjectAnimator.ofFloat(particle, "scaleY", 0f, 1.5f, 0f);
            pAlpha.setDuration(700);
            pX.setDuration(700);
            pY.setDuration(700);
            pScaleX.setDuration(700);
            pScaleY.setDuration(700);
            pX.setInterpolator(new DecelerateInterpolator());
            pY.setInterpolator(new DecelerateInterpolator());

            AnimatorSet set = new AnimatorSet();
            set.playTogether(pAlpha, pX, pY, pScaleX, pScaleY);
            set.start();
        }, delay);
    }

    private void startPulsingDots(View container) {
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
        }
        pulseAnimator = ObjectAnimator.ofFloat(container, "alpha", 1f, 0.4f, 1f);
        pulseAnimator.setDuration(900);
        pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        pulseAnimator.start();
    }

    private void checkAuthAndExit(View... views) {
        boolean online = NetworkUtils.isInternetAvailable(this);
        FirebaseAuthService authService = FirebaseAuthService.getInstance(this);
        boolean loggedIn = authService.isLoggedIn();
        if (!online) {
            navigateOffline();
            return;
        }

        for (View v : views) {
            if (v == null) continue;
            ObjectAnimator slideOut = ObjectAnimator.ofFloat(v, "translationY", 0f, -120f);
            ObjectAnimator fadeOut  = ObjectAnimator.ofFloat(v, "alpha", v.getAlpha(), 0f);
            slideOut.setDuration(EXIT_DURATION);
            fadeOut.setDuration(EXIT_DURATION);
            fadeOut.setInterpolator(new AccelerateDecelerateInterpolator());
            AnimatorSet exitSet = new AnimatorSet();
            exitSet.playTogether(slideOut, fadeOut);
            exitSet.start();
        }

        if (loggedIn) {
            if (!online) {
                handler.postDelayed(this::navigateToHome, EXIT_DURATION);
                return;
            }
            // Sincronizar datos en background con timeout corto para no retener al usuario en Splash
            final java.util.concurrent.atomic.AtomicBoolean navigated = new java.util.concurrent.atomic.AtomicBoolean(false);
            Runnable goToHome = () -> {
                if (navigated.compareAndSet(false, true)) {
                    handler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        navigateToHome();
                    });
                }
            };
            handler.postDelayed(goToHome, 1200L);
            SyncManager.getInstance(getApplicationContext()).syncOnLogin(goToHome);
        } else {
            handler.postDelayed(() -> {
                if (isFinishing() || isDestroyed()) return;
                navigateToLogin();
            }, EXIT_DURATION + 50);
        }
    }

    private void navigateToHome() {
        startActivity(new Intent(this, MainActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private void navigateToLogin() {
        startActivity(new Intent(this, LoginActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private void navigateToNoInternet() {
        Intent intent = new Intent(this, NoInternetActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private void navigateOffline() {
        com.example.anime.offline.OfflineDownloads downloads = com.example.anime.offline.OfflineDownloads.get(this);
        downloads.whenReady(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (NetworkUtils.isInternetAvailable(this)) { recreate(); return; }
            if (!com.example.anime.offline.OfflineAccessPolicy.openDownloads(false, downloads.hasPlayable())) {
                navigateToNoInternet(); return;
            }
            startActivity(new Intent(this, com.example.anime.offline.DownloadsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
        });
    }

    @Override
    protected void onDestroy() {
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
