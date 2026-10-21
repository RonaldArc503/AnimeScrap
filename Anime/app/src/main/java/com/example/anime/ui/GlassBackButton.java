package com.example.anime.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.TransitionDrawable;
import android.os.SystemClock;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import androidx.appcompat.widget.AppCompatImageButton;

import com.example.anime.R;

/** Cristal circular: desenfoca solo una muestra pequeña del banner, nunca la flecha. */
public final class GlassBackButton extends AppCompatImageButton {
    private static final int SAMPLE_SIZE = 32;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF circle = new RectF();
    private final Path clip = new Path();
    private final Bitmap sample = Bitmap.createBitmap(SAMPLE_SIZE, SAMPLE_SIZE, Bitmap.Config.ARGB_8888);
    private final Canvas sampleCanvas = new Canvas(sample);
    private final int[] pixels = new int[SAMPLE_SIZE * SAMPLE_SIZE];
    private final int[] scratch = new int[pixels.length];
    private final int[] sourcePosition = new int[2], buttonPosition = new int[2];
    private ImageView backdrop;
    private Drawable previousImage;
    private int previousX = Integer.MIN_VALUE, previousY = Integer.MIN_VALUE;
    private long imageChangedAt;
    private LinearGradient sheen;
    private final ViewTreeObserver.OnPreDrawListener backdropListener = () -> {
        if (backdrop != null) {
            backdrop.getLocationInWindow(sourcePosition);
            getLocationInWindow(buttonPosition);
            int x = sourcePosition[0] - buttonPosition[0];
            int y = sourcePosition[1] - buttonPosition[1];
            Drawable image = backdrop.getDrawable();
            if (image != previousImage) imageChangedAt = SystemClock.uptimeMillis();
            boolean fading = image instanceof TransitionDrawable
                    && SystemClock.uptimeMillis() - imageChangedAt < 500;
            if (image != previousImage || x != previousX || y != previousY || fading) invalidate();
            previousImage = image;
            previousX = x;
            previousY = y;
        }
        return true;
    };

    public GlassBackButton(Context context) {
        super(context);
        setBackground(null);
        setImageResource(R.drawable.ic_arrow_back);
        setImageTintList(ColorStateList.valueOf(Color.WHITE));
        setScaleType(ScaleType.CENTER_INSIDE);
        int padding = dp(12);
        setPadding(padding, padding, padding, padding);
        setContentDescription(context.getString(androidx.appcompat.R.string.abc_action_bar_up_description));
        setFocusable(true);
        setClickable(true);
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);
        setForeground(new RippleDrawable(ColorStateList.valueOf(0x38FFFFFF), null,
                new InsetDrawable(mask, dp(4))));
    }

    public void setBackdrop(ImageView image) {
        backdrop = image;
        previousImage = null;
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(backdropListener);
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(backdropListener);
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        float diameter = Math.min(dp(40), Math.min(w, h));
        circle.set((w - diameter) / 2f, (h - diameter) / 2f,
                (w + diameter) / 2f, (h + diameter) / 2f);
        clip.reset();
        clip.addOval(circle, Path.Direction.CW);
        sheen = new LinearGradient(0, circle.top, 0, circle.bottom,
                0x26FFFFFF, 0x14000000, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (circle.width() <= 0) { super.onDraw(canvas); return; }
        int save = canvas.save();
        canvas.clipPath(clip);
        // Fondo sólido de reserva mientras el banner todavía está cargando.
        canvas.drawColor(0xFF161B26);
        if (backdrop != null && backdrop.getDrawable() != null && backdrop.getWidth() > 0) {
            captureBlurredBackdrop();
            paint.setColor(Color.WHITE);
            canvas.drawBitmap(sample, null, circle, paint);
        }
        paint.setColor(0x80101824);
        canvas.drawOval(circle, paint);
        paint.setShader(sheen);
        paint.setAlpha(255);
        canvas.drawOval(circle, paint);
        paint.setShader(null);
        canvas.restoreToCount(save);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(0x55FFFFFF);
        canvas.drawOval(circle, paint);
        paint.setStyle(Paint.Style.FILL);
        // La flecha se dibuja después del cristal para conservar su nitidez.
        super.onDraw(canvas);
    }

    private void captureBlurredBackdrop() {
        backdrop.getLocationInWindow(sourcePosition);
        getLocationInWindow(buttonPosition);
        sample.eraseColor(0xFF161B26);
        int save = sampleCanvas.save();
        float scale = SAMPLE_SIZE / circle.width();
        sampleCanvas.scale(scale, scale);
        sampleCanvas.translate(sourcePosition[0] - buttonPosition[0] - circle.left,
                sourcePosition[1] - buttonPosition[1] - circle.top);
        backdrop.draw(sampleCanvas);
        sampleCanvas.restoreToCount(save);
        sample.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE);
        blurPass(pixels, scratch, true);
        blurPass(scratch, pixels, false);
        sample.setPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE);
    }

    private static void blurPass(int[] input, int[] output, boolean horizontal) {
        for (int y = 0; y < SAMPLE_SIZE; y++) {
            for (int x = 0; x < SAMPLE_SIZE; x++) {
                int red = 0, green = 0, blue = 0;
                for (int offset = -3; offset <= 3; offset++) {
                    int sx = horizontal ? Math.max(0, Math.min(SAMPLE_SIZE - 1, x + offset)) : x;
                    int sy = horizontal ? y : Math.max(0, Math.min(SAMPLE_SIZE - 1, y + offset));
                    int color = input[sy * SAMPLE_SIZE + sx];
                    red += Color.red(color); green += Color.green(color); blue += Color.blue(color);
                }
                output[y * SAMPLE_SIZE + x] = Color.rgb(red / 7, green / 7, blue / 7);
            }
        }
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
