package com.example.anime.ui.settings;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.example.anime.R;
import com.example.anime.ui.notifications.SyncNotificationHelper;
import com.example.anime.video.NativeBufferPolicy;
import com.example.anime.video.VideoQualityManager;

import java.io.File;
import java.util.Locale;

/**
 * Configuración de Calidad de Video, Precarga, Notificaciones y Opciones Generales.
 */
public class SettingsActivity extends AppCompatActivity {

    private static final String TAG = "SettingsActivity";
    private static final String PREF_KEY_NOTIFICATION_PERMISSION_REQUESTED = "notification_permission_requested";

    // Vistas de calidad (Tarjetas modernas)
    private View cardQualityAuto;
    private View cardQuality420p;
    private View cardQuality720p;
    private View cardQuality1080p;

    private ImageView badgeCheckAuto;
    private ImageView badgeCheck420p;
    private ImageView badgeCheck720p;
    private ImageView badgeCheck1080p;

    // RadioButtons antiguos mantenidos por compatibilidad
    private RadioButton radioAuto;
    private RadioButton radio420p;
    private RadioButton radio720p;
    private RadioButton radio1080p;

    private Switch preloadSwitch;
    private Switch notificationsSwitch;
    private SeekBar preloadSizeBar;
    private TextView preloadSizeText;
    private TextView connectionTypeText;
    private TextView connectionStatusText;
    private TextView connectionStatusDot;
    private TextView autoQualityText;

    // Más opciones
    private TextView textCurrentLanguage;
    private TextView textCacheSize;

    private VideoQualityManager qualityManager;
    private SharedPreferences sharedPreferences;
    private boolean updatingNotificationsSwitch;
    private boolean awaitingSystemNotificationSettings;
    private com.example.anime.updates.AppUpdateController appUpdates;
    private AccountDeletionController accountDeletion;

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
        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }
        setContentView(R.layout.activity_settings);
        findViewById(R.id.settingsDownloads).setOnClickListener(view ->
                startActivity(new Intent(this, com.example.anime.offline.DownloadsActivity.class)));
        updateOfflineRetention();
        findViewById(R.id.settingsOfflineRetention).setOnClickListener(view -> {
            com.example.anime.offline.OfflineDownloads downloads = com.example.anime.offline.OfflineDownloads.get(this);
            com.example.anime.offline.OfflineRetentionDialog.show(this, downloads.retentionDays(), days -> {
                downloads.setRetentionDays(days);
                updateOfflineRetention();
                Toast.makeText(this, R.string.offline_retention_saved, Toast.LENGTH_LONG).show();
            });
        });

        // Inicializar Managers
        qualityManager = new VideoQualityManager(this);
        sharedPreferences = getSharedPreferences("anime_settings", Context.MODE_PRIVATE);
        if (savedInstanceState != null) {
            awaitingSystemNotificationSettings = savedInstanceState.getBoolean("awaiting_notification_settings", false);
        }

        // Header
        View btnBack = findViewById(R.id.btn_back);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        // Referencias UI Tarjetas de Calidad
        cardQualityAuto = findViewById(R.id.card_quality_auto);
        cardQuality420p = findViewById(R.id.card_quality_420p);
        cardQuality720p = findViewById(R.id.card_quality_720p);
        cardQuality1080p = findViewById(R.id.card_quality_1080p);

        badgeCheckAuto = findViewById(R.id.badge_check_auto);
        badgeCheck420p = findViewById(R.id.badge_check_420p);
        badgeCheck720p = findViewById(R.id.badge_check_720p);
        badgeCheck1080p = findViewById(R.id.badge_check_1080p);

        // RadioButtons antiguos
        radioAuto = findViewById(R.id.radio_auto);
        radio420p = findViewById(R.id.radio_420p);
        radio720p = findViewById(R.id.radio_720p);
        radio1080p = findViewById(R.id.radio_1080p);

        // Controles de Precarga y Notificaciones
        preloadSwitch = findViewById(R.id.preload_switch);
        notificationsSwitch = findViewById(R.id.switch_notifications_new_episodes);
        preloadSizeBar = findViewById(R.id.preload_size_bar);
        preloadSizeText = findViewById(R.id.preload_size_text);
        connectionTypeText = findViewById(R.id.connection_type_text);
        connectionStatusText = findViewById(R.id.connection_status_text);
        connectionStatusDot = findViewById(R.id.connection_status_dot);
        autoQualityText = findViewById(R.id.auto_quality_text);

        accountDeletion = new AccountDeletionController(this);

        // Privacidad
        View btnPrivacy = findViewById(R.id.openTermsPrivacy);
        if (btnPrivacy != null) {
            btnPrivacy.setOnClickListener(v -> startActivity(
                    new Intent(this, com.example.anime.activities.TermsPrivacyActivity.class)));
        }

        // Actualizaciones
        android.widget.Button checkUpdates = findViewById(R.id.checkAppUpdates);
        TextView updateStatus = findViewById(R.id.appUpdateStatus);
        appUpdates = new com.example.anime.updates.AppUpdateController(this, (checking, message) -> {
            if (checkUpdates != null) {
                checkUpdates.setEnabled(!checking);
                checkUpdates.setText(checking ? "Comprobando…" : getString(R.string.settings_updates_btn_search));
            }
            if (updateStatus != null) {
                updateStatus.setText(message);
                updateStatus.setVisibility((message != null && !message.isEmpty()) ? View.VISIBLE : View.GONE);
            }
        });
        TextView installedVersion = findViewById(R.id.installedAppVersion);
        if (installedVersion != null) {
            installedVersion.setText(appUpdates.installedLabel());
        }
        if (checkUpdates != null) {
            checkUpdates.setOnClickListener(v -> appUpdates.checkManually());
        }

        loadSettings();
        setupListeners();
        setupMoreOptions();
        setupDonationFooter();
        updateConnectionInfo();
    }

    /**
     * Carga configuración guardada
     */
    private void loadSettings() {
        String selectedQuality = sharedPreferences.getString("selected_quality", "auto");

        switch (selectedQuality.toLowerCase(Locale.US)) {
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
        if (preloadSwitch != null) {
            preloadSwitch.setChecked(preloadEnabled);
        }
        if (preloadSizeBar != null) {
            preloadSizeBar.setEnabled(preloadEnabled);
            int preloadMB = qualityManager.getPreloadMB();
            preloadSizeBar.setMax(NativeBufferPolicy.MAX_PRELOAD_MB - NativeBufferPolicy.MIN_PRELOAD_MB);
            preloadSizeBar.setProgress(preloadMB - NativeBufferPolicy.MIN_PRELOAD_MB);
            updatePreloadText(preloadMB);
        }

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
        // Clicks en las 4 tarjetas modernas de calidad
        if (cardQualityAuto != null) {
            cardQualityAuto.setOnClickListener(v -> onQualitySelected(R.id.radio_auto));
        }
        if (cardQuality420p != null) {
            cardQuality420p.setOnClickListener(v -> onQualitySelected(R.id.radio_420p));
        }
        if (cardQuality720p != null) {
            cardQuality720p.setOnClickListener(v -> onQualitySelected(R.id.radio_720p));
        }
        if (cardQuality1080p != null) {
            cardQuality1080p.setOnClickListener(v -> onQualitySelected(R.id.radio_1080p));
        }

        // Fallbacks de radio buttons si estuviesen presentes
        if (radioAuto != null) radioAuto.setOnClickListener(v -> onQualitySelected(R.id.radio_auto));
        if (radio420p != null) radio420p.setOnClickListener(v -> onQualitySelected(R.id.radio_420p));
        if (radio720p != null) radio720p.setOnClickListener(v -> onQualitySelected(R.id.radio_720p));
        if (radio1080p != null) radio1080p.setOnClickListener(v -> onQualitySelected(R.id.radio_1080p));

        // Preload toggle
        if (preloadSwitch != null) {
            preloadSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                qualityManager.setPreloadEnabled(isChecked);
                if (preloadSizeBar != null) {
                    preloadSizeBar.setEnabled(isChecked);
                }
                Log.d(TAG, "Preload: " + (isChecked ? "enabled" : "disabled"));
            });
        }

        // Notifications toggle
        if (notificationsSwitch != null) {
            notificationsSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (updatingNotificationsSwitch) return;
                if (isChecked) requestEnableNotifications();
                else setNotificationsEnabled(false);
            });
        }

        // Preload size
        if (preloadSizeBar != null) {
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

        // Clic en la tarjeta de conexión para refrescar estado
        View cardConnection = findViewById(R.id.card_connection);
        if (cardConnection != null) {
            cardConnection.setOnClickListener(v -> {
                updateConnectionInfo();
                Toast.makeText(this, "Conexión: " + getConnectionType(), Toast.LENGTH_SHORT).show();
            });
        }
    }

    /**
     * Configura opciones adicionales: Selector de idioma y Limpiador de caché
     */
    private void setupMoreOptions() {
        textCurrentLanguage = findViewById(R.id.text_current_language);
        textCacheSize = findViewById(R.id.text_cache_size);

        String currentLang = sharedPreferences.getString("app_language_name", "Español");
        if (textCurrentLanguage != null) {
            textCurrentLanguage.setText(currentLang);
        }

        View btnLanguage = findViewById(R.id.btn_option_language);
        if (btnLanguage != null) {
            btnLanguage.setOnClickListener(v -> showLanguageDialog());
        }

        View btnClearCache = findViewById(R.id.btn_option_clear_cache);
        if (btnClearCache != null) {
            btnClearCache.setOnClickListener(v -> showClearCacheDialog());
        }

        calculateCacheSize();
    }

    private void showLanguageDialog() {
        final String[] languages = new String[]{"Español", "English", "Português", "日本語"};
        String currentLang = sharedPreferences.getString("app_language_name", "Español");
        int selectedIndex = 0;
        for (int i = 0; i < languages.length; i++) {
            if (languages[i].equalsIgnoreCase(currentLang)) {
                selectedIndex = i;
                break;
            }
        }
        new AlertDialog.Builder(this, com.google.android.material.R.style.Theme_Material3_Dark_Dialog_Alert)
                .setTitle(R.string.settings_language_label)
                .setSingleChoiceItems(languages, selectedIndex, (dialog, which) -> {
                    String chosen = languages[which];
                    sharedPreferences.edit().putString("app_language_name", chosen).apply();
                    if (textCurrentLanguage != null) {
                        textCurrentLanguage.setText(chosen);
                    }
                    Toast.makeText(this, "Idioma establecido: " + chosen, Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.btn_close, null)
                .show();
    }

    private void calculateCacheSize() {
        new Thread(() -> {
            long size = 0;
            try {
                size += getFolderSize(getCacheDir());
                File ext = getExternalCacheDir();
                if (ext != null) size += getFolderSize(ext);
            } catch (Exception e) {
                Log.e(TAG, "Error calculating cache", e);
            }
            final String formatted = formatSize(size);
            runOnUiThread(() -> {
                if (textCacheSize != null) {
                    textCacheSize.setText(formatted);
                }
            });
        }).start();
    }

    private long getFolderSize(File file) {
        long size = 0;
        if (file == null || !file.exists()) return 0;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory()) {
                    size += getFolderSize(child);
                } else {
                    size += child.length();
                }
            }
        } else {
            size = file.length();
        }
        return size;
    }

    private String formatSize(long bytes) {
        if (bytes <= 0) return "0 MB";
        double mb = bytes / (1024.0 * 1024.0);
        if (mb < 0.1) return "< 1 MB";
        return String.format(Locale.US, "%.1f MB", mb);
    }

    private void showClearCacheDialog() {
        new AlertDialog.Builder(this, com.google.android.material.R.style.Theme_Material3_Dark_Dialog_Alert)
                .setTitle(R.string.settings_clear_cache_label)
                .setMessage("¿Deseas liberar espacio borrando los archivos temporales de caché?")
                .setPositiveButton("Limpiar", (dialog, which) -> clearAppCache())
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void clearAppCache() {
        new Thread(() -> {
            try {
                deleteFolder(getCacheDir());
                File ext = getExternalCacheDir();
                if (ext != null) deleteFolder(ext);
                com.bumptech.glide.Glide.get(getApplicationContext()).clearDiskCache();
            } catch (Exception e) {
                Log.e(TAG, "Error clearing cache", e);
            }
            runOnUiThread(() -> {
                calculateCacheSize();
                Toast.makeText(this, R.string.settings_cache_cleared, Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    private boolean deleteFolder(File file) {
        if (file == null || !file.exists()) return true;
        boolean success = true;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    success &= deleteFolder(child);
                }
            }
        }
        return file.delete() && success;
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
        com.example.anime.ui.notifications.EpisodePushRegistration.schedule(this);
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
     * Fuerza selección única entre las 4 opciones de calidad y actualiza tanto tarjetas como radiobuttons.
     */
    private void setCheckedQuality(int radioId) {
        if (radioAuto != null) radioAuto.setChecked(radioId == R.id.radio_auto);
        if (radio420p != null) radio420p.setChecked(radioId == R.id.radio_420p);
        if (radio720p != null) radio720p.setChecked(radioId == R.id.radio_720p);
        if (radio1080p != null) radio1080p.setChecked(radioId == R.id.radio_1080p);

        String quality = getSelectedQuality(radioId);
        updateQualityCardsUi(quality);
    }

    /**
     * Actualiza el diseño de las 4 tarjetas (fondo resaltado y checkmark)
     */
    private void updateQualityCardsUi(String quality) {
        boolean isAuto = "auto".equalsIgnoreCase(quality);
        boolean is420p = "420p".equalsIgnoreCase(quality);
        boolean is720p = "720p".equalsIgnoreCase(quality);
        boolean is1080p = "1080p".equalsIgnoreCase(quality);

        if (cardQualityAuto != null) {
            cardQualityAuto.setBackgroundResource(isAuto ? R.drawable.bg_quality_card_selected : R.drawable.bg_quality_card_unselected);
        }
        if (badgeCheckAuto != null) {
            badgeCheckAuto.setVisibility(isAuto ? View.VISIBLE : View.GONE);
        }

        if (cardQuality420p != null) {
            cardQuality420p.setBackgroundResource(is420p ? R.drawable.bg_quality_card_selected : R.drawable.bg_quality_card_unselected);
        }
        if (badgeCheck420p != null) {
            badgeCheck420p.setVisibility(is420p ? View.VISIBLE : View.GONE);
        }

        if (cardQuality720p != null) {
            cardQuality720p.setBackgroundResource(is720p ? R.drawable.bg_quality_card_selected : R.drawable.bg_quality_card_unselected);
        }
        if (badgeCheck720p != null) {
            badgeCheck720p.setVisibility(is720p ? View.VISIBLE : View.GONE);
        }

        if (cardQuality1080p != null) {
            cardQuality1080p.setBackgroundResource(is1080p ? R.drawable.bg_quality_card_selected : R.drawable.bg_quality_card_unselected);
        }
        if (badgeCheck1080p != null) {
            badgeCheck1080p.setVisibility(is1080p ? View.VISIBLE : View.GONE);
        }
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
        if (preloadSizeText != null) {
            preloadSizeText.setText(getString(R.string.settings_preload_amount, mb));
        }
    }

    /**
     * Actualiza información de conexión
     */
    private void updateConnectionInfo() {
        String connectionType = getConnectionType();
        if (connectionTypeText != null) {
            connectionTypeText.setText(connectionType);
        }
        boolean isConnected = !connectionType.equalsIgnoreCase("Sin conexión")
                && !connectionType.equalsIgnoreCase("Desconocida");
        if (connectionStatusText != null) {
            connectionStatusText.setText(isConnected ? R.string.settings_connected_status : R.string.settings_disconnected_status);
            connectionStatusText.setTextColor(isConnected ? Color.parseColor("#00E676") : Color.parseColor("#FF5252"));
        }
        if (connectionStatusDot != null) {
            connectionStatusDot.setTextColor(isConnected ? Color.parseColor("#00E676") : Color.parseColor("#FF5252"));
        }
        updateAutoQualityInfo();
    }

    /**
     * Actualiza info de calidad automática
     */
    private void updateAutoQualityInfo() {
        if (autoQualityText == null) return;
        String selectedQuality = sharedPreferences.getString("selected_quality", "auto");

        if (selectedQuality.equalsIgnoreCase("auto")) {
            VideoQualityManager.Quality autoQuality = qualityManager.detectQualityByConnection();
            autoQualityText.setText("Auto ajustará a: " + autoQuality.label);
            autoQualityText.setVisibility(View.VISIBLE);
        } else {
            autoQualityText.setVisibility(View.GONE);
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
                return "Celular";
            } else if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                return "Ethernet";
            }
        }

        return "Desconocida";
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateOfflineRetention();
        if (appUpdates != null) appUpdates.onResume(false);
        updateConnectionInfo();
        calculateCacheSize();
        if (awaitingSystemNotificationSettings) {
            awaitingSystemNotificationSettings = false;
            setNotificationsEnabled(canPostNotifications());
        } else if (sharedPreferences.getBoolean(SyncNotificationHelper.PREF_KEY_NOTIFICATIONS_NEW_EPISODES, false)
                && !canPostNotifications()) {
            setNotificationsEnabled(false);
        }
    }

    private void updateOfflineRetention() {
        android.widget.TextView button = findViewById(R.id.settingsOfflineRetention);
        if (button == null) return;
        int days = com.example.anime.offline.OfflineDownloads.get(this).retentionDays();
        button.setText(getString(R.string.offline_retention_setting,
                getString(days == 7 ? R.string.offline_one_week : R.string.offline_two_weeks)));
    }

    @Override
    protected void onPause() {
        if (appUpdates != null) appUpdates.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (accountDeletion != null) accountDeletion.destroy();
        if (appUpdates != null) appUpdates.destroy();
        super.onDestroy();
    }
}
