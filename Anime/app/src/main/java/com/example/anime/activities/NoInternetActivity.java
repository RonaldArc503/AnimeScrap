package com.example.anime.activities;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Toast;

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
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (NetworkUtils.isInternetAvailable(this)) {
            navigateToSplash();
        }
    }

    private void tryReconnect() {
        if (NetworkUtils.isInternetAvailable(this)) {
            navigateToSplash();
        } else {
            Toast.makeText(this, R.string.no_internet_still_offline, Toast.LENGTH_SHORT).show();
        }
    }

    private void navigateToSplash() {
        Intent intent = new Intent(this, SplashActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
