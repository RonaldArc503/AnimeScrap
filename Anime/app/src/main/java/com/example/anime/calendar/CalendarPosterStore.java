package com.example.anime.calendar;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.bumptech.glide.Glide;
import com.bumptech.glide.request.FutureTarget;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Two downloads at most; duplicate cards share the same job, which survives day changes. */
public final class CalendarPosterStore {
    public interface Callback { void ready(File poster); }
    private static volatile CalendarPosterStore instance;
    private final Context context;
    private final CalendarPosterFiles files;
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, List<Callback>> pending = new HashMap<>();
    private final Map<String, Long> failures = new HashMap<>();

    private CalendarPosterStore(Context context) {
        this.context = context.getApplicationContext();
        files = new CalendarPosterFiles(new File(this.context.getNoBackupFilesDir(), "calendar_posters"));
    }

    public static CalendarPosterStore getInstance(Context context) {
        if (instance == null) synchronized (CalendarPosterStore.class) {
            if (instance == null) instance = new CalendarPosterStore(context);
        }
        return instance;
    }

    public synchronized void get(String url, Callback callback) {
        if (url == null || url.isEmpty()) { if (callback != null) callback.ready(null); return; }
        File saved = files.find(url);
        if (saved != null) { if (callback != null) callback.ready(saved); return; }
        Long failure = failures.get(url);
        if (failure != null && android.os.SystemClock.elapsedRealtime() - failure < 60_000) {
            if (callback != null) callback.ready(null);
            return;
        }
        List<Callback> waiting = pending.get(url);
        if (waiting != null) { if (callback != null) waiting.add(callback); return; }
        waiting = new ArrayList<>();
        if (callback != null) waiting.add(callback);
        pending.put(url, waiting);
        io.execute(() -> download(url));
    }

    private void download(String url) {
        File saved = null;
        FutureTarget<File> request = null;
        try {
            saved = files.find(url);
            if (saved == null) {
                // Reuses existing Glide source bytes during migration, before going to the network.
                request = Glide.with(context).downloadOnly().load(url).submit();
                File downloaded = request.get(25, TimeUnit.SECONDS);
                android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeFile(downloaded.getAbsolutePath(), bounds);
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new java.io.IOException("Invalid poster image");
                saved = files.save(url, downloaded);
            }
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
        } finally { if (request != null) Glide.with(context).clear(request); }
        final File result = saved;
        final List<Callback> callbacks;
        synchronized (this) {
            callbacks = pending.remove(url);
            if (saved == null) failures.put(url, android.os.SystemClock.elapsedRealtime());
            else failures.remove(url);
        }
        main.post(() -> { if (callbacks != null) for (Callback callback : callbacks) callback.ready(result); });
    }
}
