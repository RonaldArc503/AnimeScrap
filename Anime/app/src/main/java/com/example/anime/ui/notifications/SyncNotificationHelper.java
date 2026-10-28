package com.example.anime.ui.notifications;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.util.Log;

import android.content.SharedPreferences;
import android.os.Build;
import android.content.Intent;
import android.app.PendingIntent;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.example.anime.R;
import com.example.anime.MainActivity;

/**
 * Helper para mostrar notificaciones sobre el estado de sincronización y nuevos episodios.
 */
public class SyncNotificationHelper {

    private static final String TAG = "SyncNotificationHelper";
    private static final String CHANNEL_ID = "sync_status";
    private static final String CHANNEL_NAME = "Sincronización";
    private static final String CHANNEL_DESC = "Notificaciones sobre el estado de sincronización con la nube";

    public static final String CHANNEL_ID_NEW_EPISODES = "new_episodes_channel";
    public static final String CHANNEL_NAME_NEW_EPISODES = "Nuevos Episodios";
    public static final String CHANNEL_DESC_NEW_EPISODES = "Avisos cuando se estrena un nuevo episodio de tus animes en seguimiento";
    public static final String PREF_KEY_NOTIFICATIONS_NEW_EPISODES = "notifications_new_episodes";

    private static final int NOTIFICATION_ID_SYNC_SUCCESS = 1001;
    private static final int NOTIFICATION_ID_SYNC_ERROR = 1002;
    private static final int NOTIFICATION_ID_SYNC_PROGRESS = 1003;
    private static final int NOTIFICATION_ID_NEW_EPISODES = 1004;

    private static volatile SyncNotificationHelper INSTANCE;
    private final Context context;
    private final NotificationManagerCompat notificationManager;
    private boolean channelCreated = false;

    private SyncNotificationHelper(Context context) {
        this.context = context.getApplicationContext();
        this.notificationManager = NotificationManagerCompat.from(context);
        createNotificationChannel();
    }

    public static SyncNotificationHelper getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (SyncNotificationHelper.class) {
                if (INSTANCE == null) {
                    INSTANCE = new SyncNotificationHelper(context);
                }
            }
        }
        return INSTANCE;
    }

    private void createNotificationChannel() {
        if (channelCreated) return;
        try {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) {
                // Canal de estado de sincronización
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID,
                        CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_LOW
                );
                channel.setDescription(CHANNEL_DESC);
                channel.setShowBadge(false);
                manager.createNotificationChannel(channel);

                // Canal de estreno de nuevos episodios
                NotificationChannel epChannel = new NotificationChannel(
                        CHANNEL_ID_NEW_EPISODES,
                        CHANNEL_NAME_NEW_EPISODES,
                        NotificationManager.IMPORTANCE_DEFAULT
                );
                epChannel.setDescription(CHANNEL_DESC_NEW_EPISODES);
                epChannel.setShowBadge(true);
                manager.createNotificationChannel(epChannel);

                channelCreated = true;
                Log.d(TAG, "Canales de notificaciones creados correctamente");
            }
        } catch (Exception e) {
            Log.w(TAG, "Error al crear canal de notificaciones: " + e.getMessage());
        }
    }

    /** Publica una sola tarjeta general por lote, actualizando la misma tarjeta si llega otro lote. */
    public boolean notifyNewEpisodes(int count) {
        if (count <= 0) return false;
        SharedPreferences prefs = context.getSharedPreferences("anime_settings", Context.MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(PREF_KEY_NOTIFICATIONS_NEW_EPISODES, false);
        if (!enabled) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Permiso POST_NOTIFICATIONS no concedido, omitiendo notificación");
                return false;
            }
        }
        if (!notificationManager.areNotificationsEnabled()) return false;
        NotificationManager channels = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = channels == null ? null : channels.getNotificationChannel(CHANNEL_ID_NEW_EPISODES);
        if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return false;

        try {
            Intent intent = new Intent(context, MainActivity.class);
            intent.putExtra(MainActivity.EXTRA_SHOW_NEW_EPISODES, true);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pendingIntent = PendingIntent.getActivity(
                    context, NOTIFICATION_ID_NEW_EPISODES, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID_NEW_EPISODES)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Nuevos episodios disponibles")
                    .setContentText("Hay nuevos episodios de tus animes en seguimiento")
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent);
            notificationManager.notify(NOTIFICATION_ID_NEW_EPISODES, builder.build());
            Log.d(TAG, "Notificación general de nuevos episodios actualizada; lote=" + count);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Error al mostrar notificación de nuevos episodios: " + e.getMessage());
            return false;
        }
    }

    public void dismissNewEpisodesNotification() {
        notificationManager.cancel(NOTIFICATION_ID_NEW_EPISODES);
    }

    private boolean postNotificationIfAllowed(int id, android.app.Notification notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        if (!notificationManager.areNotificationsEnabled()) return false;
        try {
            notificationManager.notify(id, notification);
            return true;
        } catch (SecurityException denied) {
            // Permission may be revoked between the check and publication.
            Log.d(TAG, "Notification permission changed; skipping id=" + id);
            return false;
        }
    }

    /**
     * Muestra una notificación de sincronización exitosa.
     */
    public void notifySyncSuccess(String message) {
        try {
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                    .setContentTitle("Sincronización completada")
                    .setContentText(message)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setAutoCancel(true)
                    .setTimeoutAfter(5000); // Auto-cancelar después de 5s

            if (!postNotificationIfAllowed(NOTIFICATION_ID_SYNC_SUCCESS, builder.build())) return;
            Log.d(TAG, "Notificación de éxito: " + message);
        } catch (Exception e) {
            Log.w(TAG, "Error al mostrar notificación de éxito: " + e.getMessage());
        }
    }

    /**
     * Muestra una notificación de error de sincronización.
     */
    public void notifySyncError(String message) {
        try {
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_warning)
                    .setContentTitle("Error de sincronización")
                    .setContentText(message)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true);

            if (!postNotificationIfAllowed(NOTIFICATION_ID_SYNC_ERROR, builder.build())) return;
            Log.d(TAG, "Notificación de error: " + message);
        } catch (Exception e) {
            Log.w(TAG, "Error al mostrar notificación de error: " + e.getMessage());
        }
    }

    /**
     * Muestra/actualiza una notificación de progreso de sincronización.
     */
    public void notifySyncProgress(String message, int progress, int max) {
        try {
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_upload)
                    .setContentTitle("Sincronizando...")
                    .setContentText(message)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setProgress(max, progress, false)
                    .setOngoing(true);

            postNotificationIfAllowed(NOTIFICATION_ID_SYNC_PROGRESS, builder.build());
        } catch (Exception e) {
            Log.w(TAG, "Error al mostrar notificación de progreso: " + e.getMessage());
        }
    }

    /**
     * Oculta la notificación de progreso.
     */
    public void dismissProgressNotification() {
        try {
            notificationManager.cancel(NOTIFICATION_ID_SYNC_PROGRESS);
        } catch (Exception e) {
            Log.w(TAG, "Error al ocultar notificación de progreso: " + e.getMessage());
        }
    }

    /**
     * Oculta todas las notificaciones de sync.
     */
    public void dismissAll() {
        try {
            notificationManager.cancel(NOTIFICATION_ID_SYNC_SUCCESS);
            notificationManager.cancel(NOTIFICATION_ID_SYNC_ERROR);
            notificationManager.cancel(NOTIFICATION_ID_SYNC_PROGRESS);
        } catch (Exception e) {
            Log.w(TAG, "Error al ocultar notificaciones: " + e.getMessage());
        }
    }
}
