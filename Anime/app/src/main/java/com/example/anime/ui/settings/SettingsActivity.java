package com.example.anime.ui.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.widget.RadioButton;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.anime.R;
import com.example.anime.video.VideoQualityManager;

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
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        
        // Inicializar
        qualityManager = new VideoQualityManager(this);
        sharedPreferences = getSharedPreferences("anime_settings", Context.MODE_PRIVATE);
        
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
        
        loadSettings();
        setupListeners();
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
        boolean preloadEnabled = sharedPreferences.getBoolean("enable_preload", true);
        preloadSwitch.setChecked(preloadEnabled);
        
        int preloadMB = sharedPreferences.getInt("preload_mb", 10);
        preloadSizeBar.setProgress(preloadMB - 5);  // Rango 5-50 MB
        updatePreloadText(preloadMB);

        // Notificaciones de nuevos episodios
        boolean notifEnabled = sharedPreferences.getBoolean(
                com.example.anime.ui.notifications.SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES,
                true
        );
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
            sharedPreferences.edit()
                    .putBoolean("enable_preload", isChecked)
                    .apply();
            preloadSizeBar.setEnabled(isChecked);
            Log.d(TAG, "Preload: " + (isChecked ? "enabled" : "disabled"));
        });

        // Notifications toggle
        if (notificationsSwitch != null) {
            notificationsSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                sharedPreferences.edit()
                        .putBoolean(
                                com.example.anime.ui.notifications.SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES,
                                isChecked
                        )
                        .apply();
                Log.d(TAG, "Notificaciones de nuevos episodios: " + (isChecked ? "enabled" : "disabled"));
            });
        }
        
        // Preload size
        preloadSizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int mb = progress + 5;  // 5 es el mínimo
                updatePreloadText(mb);
            }
            
            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}
            
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                int mb = seekBar.getProgress() + 5;
                sharedPreferences.edit()
                        .putInt("preload_mb", mb)
                        .apply();
                Log.d(TAG, "Preload size: " + mb + " MB");
            }
        });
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
        preloadSizeText.setText(mb + " MB");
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
        updateConnectionInfo();
    }
}
