package com.example.anime.activities;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.R;
import com.example.anime.utils.NetworkUtils;

public class NoInternetActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_no_internet);

        Button btnRetry = findViewById(R.id.btnRetry);
        if (btnRetry != null) {
            btnRetry.setOnClickListener(v -> tryReconnect());
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (NetworkUtils.isInternetAvailable(NoInternetActivity.this)) {
                    onConnectionRestored();
                } else {
                    moveTaskToBack(true);
                }
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (NetworkUtils.isInternetAvailable(this)) {
            onConnectionRestored();
        } else {
            com.example.anime.offline.OfflineDownloads downloads = com.example.anime.offline.OfflineDownloads.get(this);
            downloads.whenReady(() -> {
                if (isFinishing() || isDestroyed() || !downloads.hasPlayable()) return;
                startActivity(new Intent(this, com.example.anime.offline.DownloadsActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                finish();
            });
        }
    }

    private void tryReconnect() {
        if (NetworkUtils.isInternetAvailable(this)) {
            onConnectionRestored();
        } else {
            Toast.makeText(this, R.string.no_internet_still_offline, Toast.LENGTH_SHORT).show();
        }
    }

    private void onConnectionRestored() {
        if (!isTaskRoot()) {
            finish();
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        } else {
            navigateToSplash();
        }
    }

    private void navigateToSplash() {
        Intent intent = new Intent(this, SplashActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }
}
