package com.example.anime.ui.notifications;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.example.anime.R;

/**
 * Helper para mostrar notificaciones sobre el estado de sincronización.
 * 
 * Crea un canal de notificaciones y proporciona métodos para mostrar
 * notificaciones de éxito, error y progreso de sincronización.
 */
public class SyncNotificationHelper {

    private static final String TAG = "SyncNotificationHelper";
    private static final String CHANNEL_ID = "sync_status";
    private static final String CHANNEL_NAME = "Sincronización";
    private static final String CHANNEL_DESC = "Notificaciones sobre el estado de sincronización con la nube";
    private static final int NOTIFICATION_ID_SYNC_SUCCESS = 1001;
    private static final int NOTIFICATION_ID_SYNC_ERROR = 1002;
    private static final int NOTIFICATION_ID_SYNC_PROGRESS = 1003;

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
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription(CHANNEL_DESC);
            channel.setShowBadge(false);

            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
                channelCreated = true;
                Log.d(TAG, "Canal de notificaciones creado: " + CHANNEL_ID);
            }
        } catch (Exception e) {
            Log.w(TAG, "Error al crear canal de notificaciones: " + e.getMessage());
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

            notificationManager.notify(NOTIFICATION_ID_SYNC_SUCCESS, builder.build());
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

            notificationManager.notify(NOTIFICATION_ID_SYNC_ERROR, builder.build());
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

            notificationManager.notify(NOTIFICATION_ID_SYNC_PROGRESS, builder.build());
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