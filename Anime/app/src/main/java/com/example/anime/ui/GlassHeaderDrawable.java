package com.example.anime.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Desenfoque acotado al banner: buffers pequeños reutilizados, sin capturar toda la pantalla. */
final class GlassHeaderDrawable extends Drawable {
    private static final int WIDTH = 96, HEIGHT = 16;
    private final View header;
    private final ImageView banner;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Bitmap sample = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
    private final Canvas sampleCanvas = new Canvas(sample);
    private final int[] pixels = new int[WIDTH * HEIGHT], scratch = new int[WIDTH * HEIGHT];
    private final int[] sourcePosition = new int[2], headerPosition = new int[2];
    private float reveal;
    private int drawableAlpha = 255;

    GlassHeaderDrawable(View header, ImageView banner) { this.header = header; this.banner = banner; }

    void setReveal(float value) {
        if (Float.compare(reveal, value) == 0) return;
        reveal = value;
        invalidateSelf();
    }

    @Override public void draw(@NonNull Canvas canvas) {
        if (reveal <= 0 || getBounds().isEmpty()) return;
        int save = canvas.saveLayerAlpha(getBounds().left, getBounds().top,
                getBounds().right, getBounds().bottom, Math.round(reveal * drawableAlpha));
        banner.getLocationInWindow(sourcePosition);
        header.getLocationInWindow(headerPosition);
        // Fuera del banner queda solo la superficie oscura: el contenido no se replica en la barra.
        if (banner.getDrawable() != null && sourcePosition[1] + banner.getHeight() > headerPosition[1]) {
            sample.eraseColor(Color.TRANSPARENT);
            int sampleSave = sampleCanvas.save();
            sampleCanvas.scale(WIDTH / (float) header.getWidth(), HEIGHT / (float) header.getHeight());
            sampleCanvas.translate(sourcePosition[0] - headerPosition[0], sourcePosition[1] - headerPosition[1]);
            banner.draw(sampleCanvas);
            sampleCanvas.restoreToCount(sampleSave);
            sample.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
            blur(pixels, scratch, true);
            blur(scratch, pixels, false);
            sample.setPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
            paint.setColor(Color.WHITE);
            canvas.drawBitmap(sample, null, getBounds(), paint);
        }
        paint.setColor(0xED0D0D12);
        canvas.drawRect(getBounds(), paint);
        paint.setColor(0x26FFFFFF);
        float line = header.getResources().getDisplayMetrics().density;
        canvas.drawRect(getBounds().left, getBounds().bottom - line,
                getBounds().right, getBounds().bottom, paint);
        canvas.restoreToCount(save);
    }

    private static void blur(int[] input, int[] output, boolean horizontal) {
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int alpha = 0, red = 0, green = 0, blue = 0;
                for (int offset = -2; offset <= 2; offset++) {
                    int sx = horizontal ? Math.max(0, Math.min(WIDTH - 1, x + offset)) : x;
                    int sy = horizontal ? y : Math.max(0, Math.min(HEIGHT - 1, y + offset));
                    int color = input[sy * WIDTH + sx];
                    alpha += Color.alpha(color); red += Color.red(color);
                    green += Color.green(color); blue += Color.blue(color);
                }
                output[y * WIDTH + x] = Color.argb(alpha / 5, red / 5, green / 5, blue / 5);
            }
        }
    }

    @Override public void setAlpha(int alpha) { drawableAlpha = alpha; invalidateSelf(); }
    @Override public void setColorFilter(@Nullable ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
