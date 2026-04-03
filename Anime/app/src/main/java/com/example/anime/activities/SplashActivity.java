package com.example.anime.activities;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.MainActivity;
import com.example.anime.R;
import com.example.anime.auth.FirebaseAuthService;

/**
 * Splash Screen Activity con Animación de Zoom
 * Muestra animación de zoom en el texto "Anime" mientras verifica autenticación
 */
public class SplashActivity extends AppCompatActivity {
    
    private static final String TAG = "SplashActivity";
    private static final long ANIMATION_DURATION_MS = 1500;  // 1.5 segundos animación zoom
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        
        // Iniciar animación de zoom en el título
        startZoomAnimation();
    }
    
    /**
     * Inicia animación de zoom para el texto "Anime"
     * Combo: escala + opacidad para efecto cinematic
     */
    private void startZoomAnimation() {
        TextView tvTitle = findViewById(R.id.splashTitle);
        
        if (tvTitle == null) return;
        
        // Empezar desde escala 0.3 (pequeño)
        tvTitle.setScaleX(0.3f);
        tvTitle.setScaleY(0.3f);
        tvTitle.setAlpha(0f);
        
        // Animación de escala X
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(tvTitle, "scaleX", 0.3f, 1.0f);
        scaleX.setDuration(ANIMATION_DURATION_MS);
        scaleX.setInterpolator(new DecelerateInterpolator());
        
        // Animación de escala Y
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(tvTitle, "scaleY", 0.3f, 1.0f);
        scaleY.setDuration(ANIMATION_DURATION_MS);
        scaleY.setInterpolator(new DecelerateInterpolator());
        
        // Animación de opacidad (fade in)
        ObjectAnimator alpha = ObjectAnimator.ofFloat(tvTitle, "alpha", 0f, 1f);
        alpha.setDuration(ANIMATION_DURATION_MS / 2);  // Más rápido que el zoom
        
        // Ejecutar animaciones en paralelo
        scaleX.start();
        scaleY.start();
        alpha.start();
        
        // Cuando termina la animación, verificar autenticación y navegar
        scaleX.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                checkAuthenticationAndNavigate();
            }
        });
    }
    
    /**
     * Verifica autenticación después de que termina la animación
     */
    private void checkAuthenticationAndNavigate() {
        FirebaseAuthService authService = FirebaseAuthService.getInstance(this);
        
        // Verificar si usuario está logeado
        if (authService.isLoggedIn()) {
            // Sincronizar datos en background (sin bloquear)
            authService.synchronizeUserData((success, message) -> {
                // Data sync complete
            });
            
            // Navegar a Home inmediatamente
            navigateToHome();
        } else {
            // No logeado - ir a Login
            navigateToLogin();
        }
    }
    
    private void navigateToHome() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
    
    private void navigateToLogin() {
        startActivity(new Intent(this, LoginActivity.class));
        finish();
    }
}
