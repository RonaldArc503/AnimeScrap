package com.ronaldcolocho.guerrerobarbershop;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Simple image loader with memory cache support.
 * Works as a standalone class — pass an ImageCache instance.
 */
public final class ImageLoader {

    private final ExecutorService ioExecutor = Executors.newFixedThreadPool(4);
    private final ImageCache imageCache;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public ImageLoader(ImageCache imageCache) {
        this.imageCache = imageCache;
    }

    /** Load an image into the given ImageView. */
    public void load(String url, ImageView imageView) {
        imageView.setImageDrawable(null);
        if (url == null || url.trim().isEmpty()) {
            return;
        }
        String finalUrl = MainActivity.optimizedCloudinaryUrl(url);
        imageView.setTag(finalUrl);

        // Check memory cache
        Bitmap cached = imageCache.get(finalUrl);
        if (cached != null && !cached.isRecycled()) {
            imageView.setImageBitmap(cached);
            return;
        }

        ioExecutor.execute(() -> {
            try {
                Bitmap bitmap = BitmapFactory.decodeStream(new URL(finalUrl).openStream());
                if (bitmap != null) {
                    imageCache.put(finalUrl, bitmap);
                }
                Bitmap finalBitmap = bitmap;
                mainHandler.post(() -> {
                    Object tag = imageView.getTag();
                    if (finalUrl.equals(tag) && finalBitmap != null) {
                        imageView.setImageBitmap(finalBitmap);
                    }
                });
            } catch (Exception ignored) {
            }
        });
    }
}