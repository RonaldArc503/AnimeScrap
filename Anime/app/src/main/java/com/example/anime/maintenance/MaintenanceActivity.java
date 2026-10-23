package com.example.anime.maintenance;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.R;
import com.example.anime.activities.SplashActivity;

/** No content or back stack remains behind this screen. */
public final class MaintenanceActivity extends AppCompatActivity {
    private boolean leaving;
    private final Runnable observer = this::render;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getSupportActionBar() != null) getSupportActionBar().hide();
        setContentView(R.layout.activity_maintenance);
        findViewById(R.id.maintenanceRetry).setOnClickListener(v -> MaintenanceMonitor.get().retry());
        findViewById(R.id.maintenanceExit).setOnClickListener(v -> finishAndRemoveTask());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { finishAndRemoveTask(); }
        });
    }
    @Override protected void onResume() {
        super.onResume();
        MaintenanceMonitor.get().observe(observer);
    }
    @Override protected void onPause() {
        MaintenanceMonitor.get().removeObserver(observer);
        super.onPause();
    }
    private void render() {
        if (isFinishing() || isDestroyed() || leaving) return;
        MaintenanceMonitor monitor = MaintenanceMonitor.get();
        if (monitor.mayEnter()) {
            leaving = true;
            startActivity(new Intent(this, SplashActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        boolean active = monitor.enabled();
        ((TextView) findViewById(R.id.maintenanceTitle)).setText(active ? monitor.title()
                : getString(monitor.failed() ? R.string.maintenance_unavailable_title : R.string.maintenance_checking));
        ((TextView) findViewById(R.id.maintenanceMessage)).setText(active ? monitor.message()
                : getString(monitor.failed() ? R.string.maintenance_unavailable_message : R.string.maintenance_checking_message));
        findViewById(R.id.maintenanceProgress).setVisibility(!active && !monitor.failed() ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.maintenanceStatus)).setText(monitor.failed()
                ? R.string.maintenance_connection_error : R.string.maintenance_auto_resume);
    }
}
