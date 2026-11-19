package com.example.anime.ui.profile;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Degradados del perfil: anillo con halo y borde de la insignia. */
public final class ProfileGradientDrawable extends Drawable {
    private static final int[] COLORS = {0xFFF43F5E, 0xFFD946EF, 0xFF8B5CF6, 0xFFF43F5E};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF outline = new RectF();
    private final Matrix matrix = new Matrix();
    private final float density;
    private final boolean avatar;
    private Shader gradient;
    private float progress;
    private int alpha = 255;

    public ProfileGradientDrawable(float density, boolean avatar) {
        this.density = density;
        this.avatar = avatar;
    }

    public void setProgress(float progress) {
        this.progress = progress;
        invalidateSelf();
    }

    @Override protected void onBoundsChange(@NonNull Rect bounds) {
        outline.set(bounds);
        if (bounds.isEmpty()) return;
        float inset = avatar ? 11.5f * density : 0.5f * density;
        outline.inset(inset, inset);
        gradient = avatar
                ? new SweepGradient(bounds.exactCenterX(), bounds.exactCenterY(), COLORS, null)
                : new LinearGradient(bounds.left, 0, bounds.right, 0, COLORS, null, Shader.TileMode.REPEAT);
    }

    @Override public void draw(@NonNull Canvas canvas) {
        if (gradient == null || getBounds().isEmpty()) return;
        if (avatar) {
            matrix.setRotate(360f * progress, outline.centerX(), outline.centerY());
        } else {
            // Un período completo conserva el mismo color al reiniciar, sin invertir la dirección.
            matrix.setTranslate(getBounds().width() * progress, 0);
        }
        gradient.setLocalMatrix(matrix);
        if (!avatar) {
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF261E3E);
            paint.setAlpha(alpha);
            canvas.drawRoundRect(outline, 14f * density, 14f * density, paint);
        }
        paint.setShader(gradient);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xFFFFFFFF);
        if (avatar) {
            float pulse = 0.9f - 0.1f * (float) Math.cos(progress * Math.PI * 2);
            // Capas pequeñas evitan desenfoques por software y reutilizan el shader del anillo.
            for (int layer = 10; layer >= 1; layer--) {
                paint.setStrokeWidth((3f + layer * 1.3f * pulse) * density);
                paint.setAlpha(Math.round(alpha * 0.014f * pulse));
                canvas.drawOval(outline, paint);
            }
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF0D0D1A);
            paint.setAlpha(Math.round(alpha * 0.86f));
            canvas.drawOval(outline, paint);
            paint.setShader(gradient);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(alpha);
            paint.setStrokeWidth(3f * density);
            canvas.drawOval(outline, paint);
        } else {
            paint.setAlpha(alpha);
            paint.setStrokeWidth(density);
            canvas.drawRoundRect(outline, 14f * density, 14f * density, paint);
        }
    }

    @Override public void setAlpha(int alpha) { this.alpha = alpha; invalidateSelf(); }
    @Override public void setColorFilter(@Nullable ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
