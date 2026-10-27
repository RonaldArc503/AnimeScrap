package com.example.anime.manga.adapters;
import android.graphics.drawable.Drawable;
import android.view.View;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy;
import com.bumptech.glide.request.target.Target;

/** Identical provider model/headers for visible pages and encoded-file prefetch. */
public final class MangaImageRequests {
    private MangaImageRequests() { }
    public static int pageWidth(View view) { return Math.max(1, view.getWidth() > 0 ? view.getWidth() : view.getResources().getDisplayMetrics().widthPixels); }
    public static RequestBuilder<Drawable> page(RequestManager images, String url, View viewport) {
        return images.load(model(url)).diskCacheStrategy(DiskCacheStrategy.ALL)
                .override(pageWidth(viewport), Target.SIZE_ORIGINAL).dontTransform().downsample(DownsampleStrategy.FIT_CENTER);
    }
    public static Object model(String url) {
        if (url != null && (url.contains("mfcdn") || url.contains("mangafire.to"))) {
            return new com.bumptech.glide.load.model.GlideUrl(url, new com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://mangafire.to/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                    .build());
        }
        if (url != null && (url.contains("cloudfront.net") || url.contains("onfmangas"))) {
            return new com.bumptech.glide.load.model.GlideUrl(url, new com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://onfmangas.com/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                    .build());
        }
        if (url != null && (url.contains("ikigaicomics") || url.contains("zerocomics") || url.contains("lector-mangas"))) {
            return new com.bumptech.glide.load.model.GlideUrl(url, new com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://lector-mangas.lat/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                    .build());
        }
        if (url != null && (url.contains("repelishd.onl") || url.contains("lectortmo") || url.contains("zonatmo"))) {
            return new com.bumptech.glide.load.model.GlideUrl(url, new com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://lectortmo.vip/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                    .build());
        }
        if (url != null && (url.contains("manhuatop") || url.contains("manhuaplus") || url.contains("wp-content"))) {
            return new com.bumptech.glide.load.model.GlideUrl(url, new com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://manhuatop.org/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                    .build());
        }
        return url;
    }

}
