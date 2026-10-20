package com.example.anime.utils;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.FutureTarget;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** User-scoped poster copies kept under filesDir, outside Glide's evictable cache. */
public final class ProfilePosterStore {
    private static final String TAG = "ProfilePosterStore";
    private static final long MAX_POSTER_BYTES = 10L * 1024L * 1024L;
    private static final ExecutorService PREFETCH = Executors.newSingleThreadExecutor();

    private final File directory;

    public ProfilePosterStore(Context context, String uid) {
        directory = new File(new File(context.getApplicationContext().getFilesDir(), "profile_posters"), hash(uid));
    }

    /** Call while preparing the profile snapshot on a worker thread. */
    @Nullable
    public File find(String url) {
        if (url == null || url.trim().isEmpty()) return null;
        File file = new File(directory, hash(url));
        return file.isFile() && file.length() > 0L ? file : null;
    }

    /** Prefetches unique posters without delaying Room reads or UI updates. */
    public void prefetch(Context context, List<String> urls) {
        if (urls == null || urls.isEmpty()) return;
        Context appContext = context.getApplicationContext();
        LinkedHashSet<String> uniqueUrls = new LinkedHashSet<>(urls);
        PREFETCH.execute(() -> {
            if (!NetworkUtils.isInternetAvailable(appContext)) return;
            if (!directory.isDirectory() && !directory.mkdirs()) return;
            for (String url : uniqueUrls) {
                if (url == null || url.trim().isEmpty() || find(url) != null) continue;
                FutureTarget<File> target = null;
                File temporary = new File(directory, hash(url) + ".tmp");
                try {
                    target = Glide.with(appContext).downloadOnly().load(url).submit();
                    File source = target.get(20L, TimeUnit.SECONDS);
                    if (source == null || source.length() <= 0L || source.length() > MAX_POSTER_BYTES) continue;
                    copy(source, temporary);
                    File destination = new File(directory, hash(url));
                    if (!temporary.renameTo(destination)) {
                        Log.w(TAG, "Could not store poster locally");
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Poster prefetch failed", e);
                } finally {
                    if (target != null) target.cancel(true);
                    if (temporary.exists() && !temporary.delete()) Log.w(TAG, "Could not remove temporary poster");
                }
            }
        });
    }

    private static void copy(File source, File destination) throws IOException {
        try (FileInputStream input = new FileInputStream(source);
             FileOutputStream output = new FileOutputStream(destination)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
        }
    }

    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder(digest.length * 2);
            for (byte b : digest) key.append(String.format(java.util.Locale.US, "%02x", b & 0xff));
            return key.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
