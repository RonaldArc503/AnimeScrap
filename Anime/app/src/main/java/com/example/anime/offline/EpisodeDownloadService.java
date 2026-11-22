package com.example.anime.offline;

import android.app.Notification;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadService;
import androidx.media3.exoplayer.scheduler.PlatformScheduler;
import androidx.media3.exoplayer.scheduler.Scheduler;
import androidx.media3.exoplayer.offline.DownloadNotificationHelper;
import com.example.anime.R;
import java.util.List;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class EpisodeDownloadService extends DownloadService {
    private DownloadNotificationHelper notifications;
    public EpisodeDownloadService() { super(2301, 1000, "episode_downloads", R.string.offline_downloads, 0); }
    @Override protected DownloadManager getDownloadManager() { return OfflineDownloads.get(this).manager(); }
    @Override protected Scheduler getScheduler() { return new PlatformScheduler(this, 2302); }
    @Override protected Notification getForegroundNotification(List<Download> downloads, int requirements) {
        if (notifications == null) notifications = new DownloadNotificationHelper(this, "episode_downloads");
        android.content.Intent intent = new android.content.Intent(this, DownloadsActivity.class);
        android.app.PendingIntent pending = android.app.PendingIntent.getActivity(this, 0, intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
        String progress = downloads.isEmpty() ? null : OfflineDownloads.get(this).packageProgress(downloads.get(0).request.id);
        return notifications.buildProgressNotification(this, R.drawable.ic_download, pending, progress, downloads, requirements);
    }
    @Override public void onTimeout(int startId, int fgsType) {
        OfflineDownloads.get(this).manager().pauseDownloads();
        stopSelf();
    }
}
