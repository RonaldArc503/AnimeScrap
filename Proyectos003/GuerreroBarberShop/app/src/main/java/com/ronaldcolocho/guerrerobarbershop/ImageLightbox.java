package com.ronaldcolocho.guerrerobarbershop;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;

import androidx.core.content.ContextCompat;

public class ImageLightbox {

    private final Context context;
    private final ImageCache imageCache;
    private Dialog dialog;

    public ImageLightbox(Context context, ImageCache imageCache) {
        this.context = context;
        this.imageCache = imageCache;
    }

    public void show(String imageUrl, String title) {
        if (imageUrl == null || imageUrl.trim().isEmpty()) {
            return;
        }

        dialog = new Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        Window window = dialog.getWindow();
        if (window != null) {
            // Full immersive: fullscreen + hide navigation + layout behind system bars
            window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                    WindowManager.LayoutParams.FLAG_FULLSCREEN);
            window.setFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
            window.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
            window.setWindowAnimations(0);
        }

        FrameLayout root = new FrameLayout(context);
        root.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Dismiss listener on root FrameLayout — catches taps on background area
        root.setOnClickListener(v -> dismiss());

        // Image (FIT_CENTER maintains original aspect ratio, no distortion)
        ImageView imageView = new ImageView(context);
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        imageView.setAdjustViewBounds(true);
        // Consume touch events so the image tap does NOT propagate to root
        imageView.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                // Check if tap is within the actual drawn image bounds
                Drawable drawable = ((ImageView) v).getDrawable();
                if (drawable != null) {
                    RectF imageBounds = getImageBounds((ImageView) v, drawable);
                    if (!imageBounds.isEmpty() && !imageBounds.contains(event.getX(), event.getY())) {
                        // Tap is in the black margin area (outside image) → close
                        dismiss();
                    }
                    // If tap is on the image, do nothing
                } else if (v.getWidth() > 0 && v.getHeight() > 0) {
                    // No image loaded yet (progress bar visible) → close
                    dismiss();
                }
            }
            return true; // always consume the event, root never receives it
        });
        FrameLayout.LayoutParams imageParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(imageView, imageParams);

        // Loading indicator (hidden once image loads)
        ProgressBar progress = new ProgressBar(context);
        progress.getIndeterminateDrawable().setTint(ContextCompat.getColor(context, R.color.gold));
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(
                dp(48), dp(48));
        progressParams.gravity = android.view.Gravity.CENTER;
        root.addView(progress, progressParams);

        dialog.setContentView(root);

        // Close button (X) — top-right corner
        ImageView closeButton = new ImageView(context);
        closeButton.setImageResource(R.drawable.ic_close_white);
        closeButton.setBackgroundResource(R.drawable.bg_close_button);
        closeButton.setPadding(dp(8), dp(8), dp(8), dp(8));
        closeButton.setClickable(true);
        closeButton.setFocusable(true);
        closeButton.setOnClickListener(v -> dismiss());
        FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(dp(40), dp(40));
        closeParams.gravity = android.view.Gravity.TOP | android.view.Gravity.END;
        closeParams.setMargins(0, dp(40), dp(20), 0);
        root.addView(closeButton, closeParams);

        // Back button closes the viewer
        dialog.setOnKeyListener((dialogInterface, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                dismiss();
                return true;
            }
            return false;
        });

        // Entry animation: combined fade-in + scale-up (smooth, like Instagram/Google Photos)
        root.setAlpha(0f);
        root.setScaleX(0.85f);
        root.setScaleY(0.85f);

        ObjectAnimator fadeIn = ObjectAnimator.ofFloat(root, "alpha", 0f, 1f);
        ObjectAnimator scaleXIn = ObjectAnimator.ofFloat(root, "scaleX", 0.85f, 1f);
        ObjectAnimator scaleYIn = ObjectAnimator.ofFloat(root, "scaleY", 0.85f, 1f);

        AnimatorSet entryAnim = new AnimatorSet();
        entryAnim.playTogether(fadeIn, scaleXIn, scaleYIn);
        entryAnim.setDuration(300);
        entryAnim.setInterpolator(new DecelerateInterpolator());
        entryAnim.start();

        dialog.show();

        // Load image — cached first, download if needed
        String optimizedUrl = MainActivity.optimizedCloudinaryUrl(imageUrl);
        Bitmap cached = imageCache.get(optimizedUrl);
        if (cached != null && !cached.isRecycled()) {
            imageView.setImageBitmap(cached);
            progress.setVisibility(View.GONE);
        } else {
            new Thread(() -> {
                try {
                    Bitmap bitmap = android.graphics.BitmapFactory.decodeStream(
                            new java.net.URL(optimizedUrl).openStream());
                    if (bitmap != null) {
                        imageCache.put(optimizedUrl, bitmap);
                        imageView.post(() -> {
                            imageView.setImageBitmap(bitmap);
                            progress.setVisibility(View.GONE);
                        });
                    } else {
                        imageView.post(() -> progress.setVisibility(View.GONE));
                    }
                } catch (Exception e) {
                    imageView.post(() -> progress.setVisibility(View.GONE));
                }
            }).start();
        }
    }

    public void dismiss() {
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
    }

    public boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }

    /**
     * Calculates the actual bounding rectangle of a drawable rendered with
     * FIT_CENTER inside an ImageView, considering the view's current size.
     * Returns an empty RectF if there is no drawable or the layout is incomplete.
     */
    private RectF getImageBounds(ImageView imageView, Drawable drawable) {
        if (drawable == null || imageView.getWidth() == 0 || imageView.getHeight() == 0) {
            return new RectF();
        }
        int vw = imageView.getWidth() - imageView.getPaddingLeft() - imageView.getPaddingRight();
        int vh = imageView.getHeight() - imageView.getPaddingTop() - imageView.getPaddingBottom();
        int dw = drawable.getIntrinsicWidth();
        int dh = drawable.getIntrinsicHeight();
        if (dw <= 0 || dh <= 0 || vw <= 0 || vh <= 0) {
            return new RectF();
        }
        float scale = Math.min((float) vw / dw, (float) vh / dh);
        float w = dw * scale;
        float h = dh * scale;
        float left = (vw - w) / 2f + imageView.getPaddingLeft();
        float top = (vh - h) / 2f + imageView.getPaddingTop();
        return new RectF(left, top, left + w, top + h);
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
