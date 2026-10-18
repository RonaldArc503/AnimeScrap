package com.ronaldcolocho.guerrerobarbershop;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public class ImageCache {

    private static final int MAX_MEMORY_CACHE_SIZE = (int) (Runtime.getRuntime().maxMemory() / 8);
    private static final long MAX_DISK_CACHE_SIZE = 50 * 1024 * 1024L;
    private static final String DISK_CACHE_DIR = "image_cache";

    private final LruCache<String, Bitmap> memoryCache;
    private final File diskCacheDir;

    public ImageCache(Context context) {
        memoryCache = new LruCache<String, Bitmap>(MAX_MEMORY_CACHE_SIZE) {
            @Override
            protected int sizeOf(String key, Bitmap bitmap) {
                return bitmap.getByteCount();
            }
        };
        diskCacheDir = new File(context.getCacheDir(), DISK_CACHE_DIR);
        if (!diskCacheDir.exists()) {
            diskCacheDir.mkdirs();
        }
    }

    public Bitmap get(String url) {
        if (url == null || url.trim().isEmpty()) {
            return null;
        }
        String key = hashKey(url);

        Bitmap cached = memoryCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }

        Bitmap diskCached = loadFromDisk(key);
        if (diskCached != null && !diskCached.isRecycled()) {
            memoryCache.put(key, diskCached);
            return diskCached;
        }

        return null;
    }

    public void put(String url, Bitmap bitmap) {
        if (url == null || url.trim().isEmpty() || bitmap == null || bitmap.isRecycled()) {
            return;
        }
        String key = hashKey(url);
        memoryCache.put(key, bitmap);
        saveToDisk(key, bitmap);
        evictDiskCacheIfNeeded();
    }

    public void clear() {
        memoryCache.evictAll();
        if (diskCacheDir.exists()) {
            File[] files = diskCacheDir.listFiles();
            if (files != null) {
                for (File file : files) {
                    file.delete();
                }
            }
        }
    }

    private Bitmap loadFromDisk(String key) {
        File file = new File(diskCacheDir, key);
        if (!file.exists()) {
            return null;
        }
        try (FileInputStream fis = new FileInputStream(file)) {
            return BitmapFactory.decodeStream(fis);
        } catch (IOException e) {
            file.delete();
            return null;
        }
    }

    private void saveToDisk(String key, Bitmap bitmap) {
        File file = new File(diskCacheDir, key);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, fos);
            fos.flush();
        } catch (IOException ignored) {
        }
    }

    private void evictDiskCacheIfNeeded() {
        File[] files = diskCacheDir.listFiles();
        if (files == null) {
            return;
        }
        long totalSize = 0;
        for (File file : files) {
            totalSize += file.length();
        }
        if (totalSize <= MAX_DISK_CACHE_SIZE) {
            return;
        }

        java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File file : files) {
            if (totalSize <= MAX_DISK_CACHE_SIZE * 0.8) {
                break;
            }
            long fileSize = file.length();
            if (file.delete()) {
                totalSize -= fileSize;
            }
        }
    }

    private static String hashKey(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes());
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            return String.valueOf(input.hashCode());
        }
    }
}