package com.example.anime.ui;

import android.graphics.Typeface;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.TransitionDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.widget.AppCompatTextView;
import androidx.appcompat.widget.Toolbar;

/** Coordina la barra sin reemplazar los listeners del scroll ni alterar márgenes. */
public final class DetailStickyHeader implements AutoCloseable {
    private final Toolbar header;
    private final ImageView banner;
    private final View heroContainer;
    private final View scrollViewport;
    private final Rect contentClip = new Rect();
    private final TextView originalTitle, compactTitle;
    private final GlassHeaderDrawable glass;
    private final DetailHeaderState state = new DetailHeaderState();
    private final int[] headerPosition = new int[2], bannerPosition = new int[2], titlePosition = new int[2];
    private final int[] heroPosition = new int[2];
    private final int[] contentPosition = new int[2];
    private final ViewTreeObserver.OnPreDrawListener listener = this::update;
    private boolean titleShown;
    private boolean contentClipped;
    private Drawable previousImage;
    private long imageChangedAt;
    private int previousBannerTop = Integer.MIN_VALUE, previousBannerWidth;

    public DetailStickyHeader(Toolbar header, ImageView banner, TextView originalTitle,
            View heroContainer, View scrollViewport) {
        this.header = header;
        this.banner = banner;
        this.heroContainer = heroContainer;
        this.scrollViewport = scrollViewport;
        this.originalTitle = originalTitle;
        compactTitle = new AppCompatTextView(header.getContext());
        compactTitle.setTextColor(0xFFF0EEFF);
        compactTitle.setTextSize(16);
        compactTitle.setTypeface(compactTitle.getTypeface(), Typeface.BOLD);
        compactTitle.setSingleLine(true);
        compactTitle.setEllipsize(TextUtils.TruncateAt.END);
        compactTitle.setGravity(Gravity.CENTER_VERTICAL);
        compactTitle.setAlpha(0f);
        compactTitle.setTranslationY(dp(4));
        compactTitle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Toolbar.LayoutParams titleLayout = new Toolbar.LayoutParams(
                Toolbar.LayoutParams.MATCH_PARENT, Toolbar.LayoutParams.MATCH_PARENT,
                Gravity.START | Gravity.CENTER_VERTICAL);
        titleLayout.setMarginStart(dp(18));
        header.addView(compactTitle, titleLayout);
        glass = new GlassHeaderDrawable(header, banner);
        header.setBackground(glass);
        header.getViewTreeObserver().addOnPreDrawListener(listener);
    }

    private boolean update() {
        if (header.getHeight() == 0) return true;
        header.getLocationInWindow(headerPosition);
        banner.getLocationInWindow(bannerPosition);
        heroContainer.getLocationInWindow(heroPosition);
        if (originalTitle.isAttachedToWindow()) originalTitle.getLocationInWindow(titlePosition);
        int headerBottom = headerPosition[1] + header.getHeight();
        // El parallax prolonga los límites de la imagen fuera del área visible del AppBar.
        int visibleBannerBottom = Math.min(bannerPosition[1] + banner.getHeight(),
                heroPosition[1] + heroContainer.getHeight());
        float surface = DetailHeaderState.surfaceProgress(visibleBannerBottom, headerBottom, dp(24));
        glass.setReveal(surface);
        // Conserva la superposición inicial del póster. Después, recorta sin mover ni redimensionar contenido.
        if (surface >= 1f) {
            scrollViewport.getLocationInWindow(contentPosition);
            contentClip.set(0, Math.max(0, headerBottom - contentPosition[1]),
                    scrollViewport.getWidth(), scrollViewport.getHeight());
            scrollViewport.setClipBounds(contentClip);
            contentClipped = true;
        } else if (contentClipped) {
            scrollViewport.setClipBounds(null);
            contentClipped = false;
        }

        Drawable image = banner.getDrawable();
        if (image != previousImage) imageChangedAt = SystemClock.uptimeMillis();
        if (image != previousImage || bannerPosition[1] != previousBannerTop
                || banner.getWidth() != previousBannerWidth
                || (image instanceof TransitionDrawable && SystemClock.uptimeMillis() - imageChangedAt < 500)) {
            glass.invalidateSelf();
        }
        previousImage = image;
        previousBannerTop = bannerPosition[1];
        previousBannerWidth = banner.getWidth();

        CharSequence title = originalTitle.getText();
        if (!TextUtils.equals(title, compactTitle.getText())) compactTitle.setText(title);
        int originalBottom = originalTitle.isAttachedToWindow() ? titlePosition[1] + originalTitle.getHeight() : Integer.MIN_VALUE;
        boolean show = state.updateTitle(originalBottom, headerBottom, dp(6))
                && !TextUtils.isEmpty(title);
        if (show != titleShown) {
            titleShown = show;
            compactTitle.animate().cancel();
            compactTitle.setImportantForAccessibility(show
                    ? View.IMPORTANT_FOR_ACCESSIBILITY_YES : View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            compactTitle.animate().alpha(show ? 1f : 0f).translationY(show ? 0f : dp(4))
                    .setDuration(180).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        return true;
    }

    @Override public void close() {
        compactTitle.animate().cancel();
        if (contentClipped) scrollViewport.setClipBounds(null);
        if (header.getViewTreeObserver().isAlive()) header.getViewTreeObserver().removeOnPreDrawListener(listener);
    }

    private int dp(int value) { return Math.round(value * header.getResources().getDisplayMetrics().density); }
}
