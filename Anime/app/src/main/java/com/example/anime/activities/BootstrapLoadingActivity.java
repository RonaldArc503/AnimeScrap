package com.example.anime.activities;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.MainActivity;
import com.example.anime.R;
import com.example.anime.data.bootstrap.HomeDataBootstrapper;

/**
 * Pantalla animada que se muestra tras el Login o Registro.
 * Ofrece retroalimentación visual al usuario mientras descarga y pre-cachea
 * en segundo plano los datos e imágenes indispensables para que el Home abra al instante.
 */
public class BootstrapLoadingActivity extends AppCompatActivity {

    private View loadingGlowRing;
    private View loadingLogoBox;
    private TextView tvLoadingStatus;
    private TextView tvLoadingPercent;
    private ProgressBar progressBar;
    private AnimatorSet pulseAnimation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Ocultar barras del sistema para efecto inmersivo
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        );

        setContentView(R.layout.activity_bootstrap_loading);

        initViews();
        startLogoPulseAnimation();
        startBootstrapping();
    }

    private void initViews() {
        loadingGlowRing = findViewById(R.id.loadingGlowRing);
        loadingLogoBox = findViewById(R.id.loadingLogoBox);
        tvLoadingStatus = findViewById(R.id.tvLoadingStatus);
        tvLoadingPercent = findViewById(R.id.tvLoadingPercent);
        progressBar = findViewById(R.id.progressBarBootstrap);
    }

    private void startLogoPulseAnimation() {
        if (loadingLogoBox == null || loadingGlowRing == null) return;

        // Pulso suave del cuadro del logo
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(loadingLogoBox, "scaleX", 1.0f, 1.08f, 1.0f);
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(loadingLogoBox, "scaleY", 1.0f, 1.08f, 1.0f);
        scaleX.setRepeatCount(ValueAnimator.INFINITE);
        scaleY.setRepeatCount(ValueAnimator.INFINITE);
        scaleX.setDuration(1600);
        scaleY.setDuration(1600);
        scaleX.setInterpolator(new AccelerateDecelerateInterpolator());
        scaleY.setInterpolator(new AccelerateDecelerateInterpolator());

        // Pulso expansivo del aro de brillo
        ObjectAnimator ringScaleX = ObjectAnimator.ofFloat(loadingGlowRing, "scaleX", 0.9f, 1.35f, 0.9f);
        ObjectAnimator ringScaleY = ObjectAnimator.ofFloat(loadingGlowRing, "scaleY", 0.9f, 1.35f, 0.9f);
        ObjectAnimator ringAlpha = ObjectAnimator.ofFloat(loadingGlowRing, "alpha", 0.4f, 0.1f, 0.4f);
        ringScaleX.setRepeatCount(ValueAnimator.INFINITE);
        ringScaleY.setRepeatCount(ValueAnimator.INFINITE);
        ringAlpha.setRepeatCount(ValueAnimator.INFINITE);
        ringScaleX.setDuration(1600);
        ringScaleY.setDuration(1600);
        ringAlpha.setDuration(1600);

        pulseAnimation = new AnimatorSet();
        pulseAnimation.playTogether(scaleX, scaleY, ringScaleX, ringScaleY, ringAlpha);
        pulseAnimation.start();
    }

    private void startBootstrapping() {
        HomeDataBootstrapper.start(this, new HomeDataBootstrapper.BootstrapListener() {
            @Override
            public void onProgress(int progressPercent, String statusMessage) {
                if (isFinishing() || isDestroyed()) return;

                if (progressBar != null) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                        progressBar.setProgress(progressPercent, true);
                    } else {
                        progressBar.setProgress(progressPercent);
                    }
                }
                if (tvLoadingPercent != null) {
                    tvLoadingPercent.setText(progressPercent + "%");
                }
                if (tvLoadingStatus != null && statusMessage != null) {
                    tvLoadingStatus.setText(statusMessage);
                }
            }

            @Override
            public void onComplete() {
                if (isFinishing() || isDestroyed()) return;
                navigateToHome();
            }
        });
    }

    private void navigateToHome() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (pulseAnimation != null) {
            pulseAnimation.cancel();
        }
        super.onDestroy();
    }
}
