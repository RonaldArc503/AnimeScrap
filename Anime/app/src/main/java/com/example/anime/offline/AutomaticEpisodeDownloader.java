package com.example.anime.offline;

import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.offline.Downloader;
import androidx.media3.exoplayer.offline.DownloaderFactory;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.network.CancelableNetworkTask;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** One foreground-service job owns discovery, preparation and all server attempts. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class AutomaticEpisodeDownloader implements Downloader {
    interface Sources { List<Server> load(AnimeItem item, String language) throws IOException, InterruptedException; }
    interface Preparation {
        DownloadRequest prepare(String id, OfflineEpisode episode) throws IOException, InterruptedException;
        void cancel();
    }
    private final DownloadRequest job;
    private final OfflineRequestStore store;
    private final DownloaderFactory factory;
    private final Sources sources;
    private final Preparation preparation;
    private final BooleanSupplier maySwitch;
    private volatile Downloader active;
    private volatile CancelableNetworkTask task;
    private volatile boolean canceled;
    private boolean exhausted;

    AutomaticEpisodeDownloader(DownloadRequest job, OfflineRequestStore store, DownloaderFactory factory,
            Sources sources, Preparation preparation, BooleanSupplier maySwitch) {
        this.job = job; this.store = store; this.factory = factory; this.sources = sources;
        this.preparation = preparation; this.maySwitch = maySwitch;
    }

    @Override public void download(ProgressListener listener) throws IOException, InterruptedException {
        if (exhausted) throw new IOException("No downloadable server in the selected language");
        AtomicReference<Exception> failure = new AtomicReference<>();
        task = new CancelableNetworkTask(() -> {
            try { attemptServers(listener); }
            catch (IOException | InterruptedException error) { failure.set(error); }
        });
        if (canceled) throw new InterruptedException("Download canceled");
        task.run();
        try { task.get(); }
        catch (CancellationException error) { throw new InterruptedException("Download canceled"); }
        catch (ExecutionException error) { throw new IOException("Download preparation failed", error.getCause()); }
        if (failure.get() instanceof InterruptedException) throw (InterruptedException) failure.get();
        if (failure.get() != null) throw (IOException) failure.get();
    }

    private void attemptServers(ProgressListener listener) throws IOException, InterruptedException {
        DownloadRequest saved = store.get(job.id);
        OfflineEpisode original = OfflineEpisode.decode(job.data);
        OfflineEpisode episode = saved == null ? original : OfflineEpisode.decode(saved.data);
        if (original == null || episode == null || !original.owner.equals(episode.owner)
                || !original.language.equals(episode.language)) throw new IOException("Invalid download metadata");
        if (episode.candidates == null) episode.candidates = sources.load(episode.item, episode.language);
        episode.candidates = OfflineServerSelection.select(episode.candidates, episode.language);
        IOException last = null;
        for (int i = episode.serverIndex; i < episode.candidates.size(); i++) {
            if (canceled || Thread.currentThread().isInterrupted()) throw new InterruptedException("Download canceled");
            episode.serverIndex = i;
            Server server = episode.candidates.get(i);
            episode.serverUrl = server.getEmbedUrl(); episode.serverName = server.getNombre();
            active = null;
            try {
                DownloadRequest request = saved != null && i == OfflineEpisode.decode(saved.data).serverIndex
                        ? saved : preparation.prepare(job.id, episode);
                saved = null;
                if (canceled) throw new InterruptedException("Download canceled");
                store.save(request);
                active = factory.createDownloader(request);
                active.download(listener);
                return;
            } catch (IOException failed) {
                if (canceled || Thread.currentThread().isInterrupted()) throw new InterruptedException("Download canceled");
                if (!maySwitch.getAsBoolean()) throw failed;
                last = failed;
                if (active != null) active.remove();
                store.remove(job.id);
            }
        }
        exhausted = true;
        throw new IOException("No downloadable server in the selected language", last);
    }

    @Override public void cancel() {
        canceled = true;
        preparation.cancel();
        Downloader current = active;
        if (current != null) current.cancel();
        CancelableNetworkTask currentTask = task;
        if (currentTask != null) currentTask.cancel(true);
    }

    @Override public void remove() {
        DownloadRequest request = store.get(job.id);
        if (request != null) factory.createDownloader(request).remove();
        store.remove(job.id);
    }
}
