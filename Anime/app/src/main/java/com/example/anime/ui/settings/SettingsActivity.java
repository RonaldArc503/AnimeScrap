package com.example.anime.ui.settings;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.widget.RadioButton;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.example.anime.R;
import com.example.anime.ui.notifications.SyncNotificationHelper;
import com.example.anime.video.VideoQualityManager;
import com.example.anime.video.NativeBufferPolicy;

/**
 * Configuración de Calidad de Video
 * 
 * Usuario puede:
 * - Seleccionar calidad: 420p, 720p, 1080p, Auto
 * - Habilitar/deshabilitar preloading
 * - Ajustar tamaño de preloading (5-50 MB)
 * - Ver tipo de conexión actual
 */
public class SettingsActivity extends AppCompatActivity {
    
    private static final String TAG = "SettingsActivity";
    private static final String PREF_KEY_NOTIFICATION_PERMISSION_REQUESTED = "notification_permission_requested";
    
    private RadioButton radioAuto;
    private RadioButton radio420p;
    private RadioButton radio720p;
    private RadioButton radio1080p;
    private Switch preloadSwitch;
    private Switch notificationsSwitch;
    private SeekBar preloadSizeBar;
    private TextView preloadSizeText;
    private TextView connectionTypeText;
    private TextView autoQualityText;
    
    private VideoQualityManager qualityManager;
    private SharedPreferences sharedPreferences;
    private boolean updatingNotificationsSwitch;
    private boolean awaitingSystemNotificationSettings;
    private com.example.anime.updates.AppUpdateController appUpdates;
    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted && NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                    setNotificationsEnabled(true);
                } else {
                    setNotificationsEnabled(false);
                    Toast.makeText(this, "Permiso de notificaciones no concedido", Toast.LENGTH_SHORT).show();
                }
            });
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        
        // Inicializar
        qualityManager = new VideoQualityManager(this);
        sharedPreferences = getSharedPreferences("anime_settings", Context.MODE_PRIVATE);
        if (savedInstanceState != null) {
            awaitingSystemNotificationSettings = savedInstanceState.getBoolean("awaiting_notification_settings", false);
        }
        
        // Referencias UI
        radioAuto = findViewById(R.id.radio_auto);
        radio420p = findViewById(R.id.radio_420p);
        radio720p = findViewById(R.id.radio_720p);
        radio1080p = findViewById(R.id.radio_1080p);
        preloadSwitch = findViewById(R.id.preload_switch);
        notificationsSwitch = findViewById(R.id.switch_notifications_new_episodes);
        preloadSizeBar = findViewById(R.id.preload_size_bar);
        preloadSizeText = findViewById(R.id.preload_size_text);
        connectionTypeText = findViewById(R.id.connection_type_text);
        autoQualityText = findViewById(R.id.auto_quality_text);
        findViewById(R.id.openTermsPrivacy).setOnClickListener(v -> startActivity(
                new Intent(this, com.example.anime.activities.TermsPrivacyActivity.class)));
        android.widget.Button checkUpdates = findViewById(R.id.checkAppUpdates);
        TextView updateStatus = findViewById(R.id.appUpdateStatus);
        appUpdates = new com.example.anime.updates.AppUpdateController(this, (checking, message) -> {
            checkUpdates.setEnabled(!checking);
            checkUpdates.setText(checking ? "Comprobando…" : "Buscar actualizaciones");
            updateStatus.setText(message);
        });
        ((TextView) findViewById(R.id.installedAppVersion)).setText(appUpdates.installedLabel());
        checkUpdates.setOnClickListener(v -> appUpdates.checkManually());
        
        loadSettings();
        setupListeners();
        setupDonationFooter();
        updateConnectionInfo();
    }
    
    /**
     * Carga configuración guardada
     */
    private void loadSettings() {
        String selectedQuality = sharedPreferences.getString("selected_quality", "auto");
        
        // Seleccionar radio button según preferencia guardada
        // NO usamos clearCheck() porque dispara el listener innecesariamente
        switch (selectedQuality.toLowerCase()) {
            case "quality_420p":
            case "420p":
                setCheckedQuality(R.id.radio_420p);
                break;
            case "quality_1080p":
            case "1080p":
                setCheckedQuality(R.id.radio_1080p);
                break;
            case "quality_720p":
            case "720p":
                setCheckedQuality(R.id.radio_720p);
                break;
            default:  // "auto" o desconocido
                setCheckedQuality(R.id.radio_auto);
                break;
        }

        // Preload
        boolean preloadEnabled = qualityManager.isPreloadEnabled();
        preloadSwitch.setChecked(preloadEnabled);
        preloadSizeBar.setEnabled(preloadEnabled);
        
        int preloadMB = qualityManager.getPreloadMB();
        preloadSizeBar.setMax(NativeBufferPolicy.MAX_PRELOAD_MB - NativeBufferPolicy.MIN_PRELOAD_MB);
        preloadSizeBar.setProgress(preloadMB - NativeBufferPolicy.MIN_PRELOAD_MB);
        updatePreloadText(preloadMB);

        // Notificaciones de nuevos episodios
        boolean notifEnabled = sharedPreferences.getBoolean(
                SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES,
                false
        );
        if (notifEnabled && !canPostNotifications()) {
            notifEnabled = false;
            sharedPreferences.edit().putBoolean(SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES, false).apply();
        }
        if (notificationsSwitch != null) {
            notificationsSwitch.setChecked(notifEnabled);
        }
    }
    
    /**
     * Configura listeners para cambios
     */
    private void setupListeners() {
        // Quality radio buttons.
        // Como los RadioButton están anidados dentro de layouts, forzamos la selección
        // exclusiva y persistimos manualmente en cada click.
        radioAuto.setOnClickListener(v -> onQualitySelected(R.id.radio_auto));
        radio420p.setOnClickListener(v -> onQualitySelected(R.id.radio_420p));
        radio720p.setOnClickListener(v -> onQualitySelected(R.id.radio_720p));
        radio1080p.setOnClickListener(v -> onQualitySelected(R.id.radio_1080p));
        
        // Preload toggle
        preloadSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            qualityManager.setPreloadEnabled(isChecked);
            preloadSizeBar.setEnabled(isChecked);
            Log.d(TAG, "Preload: " + (isChecked ? "enabled" : "disabled"));
        });

        // Notifications toggle
        if (notificationsSwitch != null) {
            notificationsSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (updatingNotificationsSwitch) return;
                if (isChecked) requestEnableNotifications();
                else setNotificationsEnabled(false);
            });
        }
        
        // Preload size
        preloadSizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int mb = progress + NativeBufferPolicy.MIN_PRELOAD_MB;
                updatePreloadText(mb);
            }
            
            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}
            
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                int mb = seekBar.getProgress() + NativeBufferPolicy.MIN_PRELOAD_MB;
                qualityManager.setPreloadMB(mb);
                Log.d(TAG, "Preload size: " + mb + " MB");
            }
        });
    }

    /**
     * Configura el footer de donaciones con soporte para copiar la dirección BTC al portapapeles
     */
    private void setupDonationFooter() {
        View btcContainer = findViewById(R.id.container_btc_donation);
        View btnCopy = findViewById(R.id.btn_copy_btc);
        ImageView iconCopy = findViewById(R.id.icon_copy_btc);
        TextView textCopy = findViewById(R.id.text_copy_btc);

        View.OnClickListener copyListener = v -> {
            String btcAddress = getString(R.string.donation_btc_address);
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                ClipData clip = ClipData.newPlainText("BTC Address", btcAddress);
                clipboard.setPrimaryClip(clip);
                Toast.makeText(this, R.string.donation_btc_copied, Toast.LENGTH_SHORT).show();

                if (iconCopy != null && textCopy != null) {
                    iconCopy.setImageResource(R.drawable.ic_check);
                    textCopy.setText(R.string.donation_copied);
                    iconCopy.postDelayed(() -> {
                        iconCopy.setImageResource(R.drawable.ic_copy);
                        textCopy.setText(R.string.donation_btn_copy);
                    }, 2000);
                }
            }
        };

        if (btcContainer != null) {
            btcContainer.setOnClickListener(copyListener);
        }
        if (btnCopy != null) {
            btnCopy.setOnClickListener(copyListener);
        }
    }

    private boolean canPostNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return false;
        return NotificationManagerCompat.from(this).areNotificationsEnabled();
    }

    private void requestEnableNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            setNotificationsEnabled(false);
            if (sharedPreferences.getBoolean(PREF_KEY_NOTIFICATION_PERMISSION_REQUESTED, false)
                    && !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.POST_NOTIFICATIONS)) {
                openSystemNotificationSettings();
                return;
            }
            sharedPreferences.edit().putBoolean(PREF_KEY_NOTIFICATION_PERMISSION_REQUESTED, true).apply();
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            setNotificationsEnabled(false);
            openSystemNotificationSettings();
            return;
        }
        setNotificationsEnabled(true);
    }

    private void openSystemNotificationSettings() {
        awaitingSystemNotificationSettings = true;
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        startActivity(intent);
    }

    private void setNotificationsEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES, enabled).apply();
        if (notificationsSwitch != null) {
            updatingNotificationsSwitch = true;
            notificationsSwitch.setChecked(enabled);
            updatingNotificationsSwitch = false;
        }
        if (!enabled) SyncNotificationHelper.getInstance(this).dismissNewEpisodesNotification();
        Log.d(TAG, "Notificaciones de nuevos episodios: " + (enabled ? "enabled" : "disabled"));
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean("awaiting_notification_settings", awaitingSystemNotificationSettings);
        super.onSaveInstanceState(outState);
    }

    /**
     * Aplica selección exclusiva de calidad y la persiste.
     */
    private void onQualitySelected(int radioId) {
        setCheckedQuality(radioId);

        String quality = getSelectedQuality(radioId);
        sharedPreferences.edit()
                .putString("selected_quality", quality)
                .apply();

        VideoQualityManager.Quality qualityEnum = parseQuality(quality);
        qualityManager.setQuality(qualityEnum);
        Log.d(TAG, "Quality changed to: " + quality + " (Saved in VideoQualityManager)");
        updateAutoQualityInfo();
    }

    /**
     * Fuerza selección única entre las 4 opciones de calidad.
     */
    private void setCheckedQuality(int radioId) {
        radioAuto.setChecked(radioId == R.id.radio_auto);
        radio420p.setChecked(radioId == R.id.radio_420p);
        radio720p.setChecked(radioId == R.id.radio_720p);
        radio1080p.setChecked(radioId == R.id.radio_1080p);
    }
    
    /**
     * Obtiene calidad seleccionada
     */
    private String getSelectedQuality(int radioId) {
        if (radioId == R.id.radio_420p) return "420p";
        if (radioId == R.id.radio_720p) return "720p";
        if (radioId == R.id.radio_1080p) return "1080p";
        return "auto";  // default
    }
    
    /**
     * Convierte string a enum Quality
     */
    private VideoQualityManager.Quality parseQuality(String quality) {
        if (quality.equalsIgnoreCase("420p")) return VideoQualityManager.Quality.QUALITY_420P;
        if (quality.equalsIgnoreCase("1080p")) return VideoQualityManager.Quality.QUALITY_1080P;
        if (quality.equalsIgnoreCase("auto")) return VideoQualityManager.Quality.QUALITY_AUTO;
        return VideoQualityManager.Quality.QUALITY_720P;
    }
    
    /**
     * Actualiza texto de tamaño de preload
     */
    private void updatePreloadText(int mb) {
        preloadSizeText.setText(getString(R.string.settings_preload_amount, mb));
    }
    
    /**
     * Actualiza información de conexión
     */
    private void updateConnectionInfo() {
        String connectionType = getConnectionType();
        connectionTypeText.setText("Conexión actual: " + connectionType);
        updateAutoQualityInfo();
    }
    
    /**
     * Actualiza info de calidad automática
     */
    private void updateAutoQualityInfo() {
        String selectedQuality = sharedPreferences.getString("selected_quality", "auto");
        
        if (selectedQuality.equalsIgnoreCase("auto")) {
            VideoQualityManager.Quality autoQuality = qualityManager.detectQualityByConnection();
            autoQualityText.setText("Auto ajustará a: " + autoQuality.label);
            autoQualityText.setVisibility(TextView.VISIBLE);
        } else {
            autoQualityText.setVisibility(TextView.GONE);
        }
    }
    
    /**
     * Obtiene tipo de conexión actual
     */
    private String getConnectionType() {
        ConnectivityManager connectivityManager = 
                (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        
        if (connectivityManager == null) {
            return "Desconocida";
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.net.Network network = connectivityManager.getActiveNetwork();
            if (network == null) return "Sin conexión";
            
            NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
            if (capabilities == null) return "Desconocida";
            
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                return "WiFi";
            } else if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                // Detectar tipo de celular (5G, 4G, 3G)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                        return "Celular (4G/5G)";
                    }
                }
                return "Celular (3G)";
            } else if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                return "Ethernet";
            }
        }
        
        return "Desconocida";
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        if (appUpdates != null) appUpdates.onResume(false);
        updateConnectionInfo();
        if (awaitingSystemNotificationSettings) {
            awaitingSystemNotificationSettings = false;
            setNotificationsEnabled(canPostNotifications());
        } else if (sharedPreferences.getBoolean(SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES, false)
                && !canPostNotifications()) {
            setNotificationsEnabled(false);
        }
    }
    @Override protected void onPause() {
        if (appUpdates != null) appUpdates.onPause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (appUpdates != null) appUpdates.destroy();
        super.onDestroy();
    }
}
