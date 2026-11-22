package com.example.anime.offline;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.datasource.DataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.offline.DownloadHelper;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.source.TrackGroupArray;
import com.example.anime.network.DirectVideoStreamExtractor;
import com.example.anime.player.EpisodeMediaSourceHelper;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class OfflineRequestPreparer implements AutomaticEpisodeDownloader.Preparation {
    private final Context context;
    private final Function<OfflineEpisode, DataSource.Factory> network;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean canceled;
    private volatile DownloadHelper helper;
    private volatile CountDownLatch waiting;

    OfflineRequestPreparer(Context context, Function<OfflineEpisode, DataSource.Factory> network) {
        this.context = context; this.network = network;
    }

    @Override public DownloadRequest prepare(String id, OfflineEpisode episode) throws IOException, InterruptedException {
        if (canceled) throw new InterruptedException("Download canceled");
        String direct = DirectVideoStreamExtractor.toPlayableVideoUrl(episode.serverUrl);
        if (direct == null) direct = DirectVideoStreamExtractor.extractDirectVideoUrl(episode.serverUrl);
        if (!OfflineAccessPolicy.supportedUrl(direct)) throw new IOException("Unsupported download server");
        String resolved = direct;
        CountDownLatch done = new CountDownLatch(1);
        waiting = done;
        AtomicReference<DownloadRequest> request = new AtomicReference<>();
        AtomicReference<IOException> failure = new AtomicReference<>();
        main.post(() -> {
            if (canceled) { done.countDown(); return; }
            try {
                MediaItem.Builder media = new MediaItem.Builder().setUri(resolved);
                if (EpisodeMediaSourceHelper.isHls(resolved)) media.setMimeType(MimeTypes.APPLICATION_M3U8);
                TrackSelectionParameters parameters = new TrackSelectionParameters.Builder(context)
                        .setMaxVideoSize(Integer.MAX_VALUE, episode.maxHeight).setForceHighestSupportedBitrate(true)
                        .setPreferredAudioLanguage(episode.language).setPreferredTextLanguage("es").build();
                helper = DownloadHelper.forMediaItem(media.build(), parameters,
                        new DefaultRenderersFactory(context), network.apply(episode));
                helper.prepare(new DownloadHelper.Callback() {
                    @Override public void onPrepared(DownloadHelper prepared) {
                        try {
                            for (int period = 0; period < prepared.getPeriodCount(); period++) {
                                TrackGroupArray groups = prepared.getTrackGroups(period);
                                for (int group = 0; group < groups.length; group++) {
                                    for (int track = 0; track < groups.get(group).length; track++) {
                                        if (groups.get(group).getFormat(track).drmInitData != null)
                                            throw new IOException("Offline DRM is not available");
                                    }
                                }
                            }
                            request.set(prepared.getDownloadRequest(id, episode.encode()));
                        } catch (IOException | RuntimeException error) { failure.set(new IOException("Cannot prepare download", error)); }
                        finally { prepared.release(); helper = null; done.countDown(); }
                    }
                    @Override public void onPrepareError(DownloadHelper prepared, IOException error) {
                        failure.set(error); prepared.release(); helper = null; done.countDown();
                    }
                });
            } catch (RuntimeException error) { failure.set(new IOException("Cannot prepare download", error)); done.countDown(); }
        });
        try {
            // A broken host must not keep the automatic server search stuck indefinitely.
            if (!done.await(90, TimeUnit.SECONDS)) throw new IOException("Download preparation timed out");
            if (canceled) throw new InterruptedException("Download canceled");
            if (failure.get() != null) throw failure.get();
            if (request.get() == null) throw new IOException("No download request");
            return request.get();
        } finally {
            waiting = null;
            main.post(() -> { DownloadHelper pending = helper; if (pending != null) { pending.release(); helper = null; } });
        }
    }

    @Override public void cancel() {
        canceled = true;
        CountDownLatch pending = waiting;
        if (pending != null) pending.countDown();
        main.post(() -> { if (helper != null) { helper.release(); helper = null; } });
    }
}
