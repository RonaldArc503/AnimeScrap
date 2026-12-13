package com.example.anime.home;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.FrameLayout;

import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.R;

/** Fixed Home controls and their backdrop, which fades in over the first 40dp of scroll. */
public final class HomeTopAppBar {
    private final RecyclerView rows;
    private final View hero;
    private final View scrim;
    private final View solid;
    private final int solidColor;
    private final int scrimAlpha;
    private final int fadeDistance;

    public HomeTopAppBar(View root, RecyclerView rows, View hero, Runnable openCommunity) {
        this.rows = rows;
        this.hero = hero;
        float density = root.getResources().getDisplayMetrics().density;
        fadeDistance = Math.round(40 * density);

        View bar = root.findViewById(R.id.homeTopAppBar);
        View content = bar.findViewById(R.id.homeTopAppBarContent);
        View controls = bar.findViewById(R.id.homeTopAppBarControls);
        scrim = bar.findViewById(R.id.homeStatusBarScrim);
        solid = bar.findViewById(R.id.homeTopAppBarSolid);
        solidColor = ((ColorDrawable) solid.getBackground()).getColor();
        scrimAlpha = Color.alpha(((ColorDrawable) scrim.getBackground()).getColor());
        bar.findViewById(R.id.homeCommunityButton).setOnClickListener(view -> openCommunity.run());

        int left = controls.getPaddingLeft();
        int right = controls.getPaddingRight();
        ViewCompat.setOnApplyWindowInsetsListener(bar, (view, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout());
            FrameLayout.LayoutParams contentLayout = (FrameLayout.LayoutParams) content.getLayoutParams();
            if (contentLayout.topMargin != safe.top) {
                contentLayout.topMargin = safe.top;
                content.setLayoutParams(contentLayout);
                FrameLayout.LayoutParams scrimLayout = (FrameLayout.LayoutParams) scrim.getLayoutParams();
                scrimLayout.height = safe.top;
                scrim.setLayoutParams(scrimLayout);
            }
            controls.setPadding(left + safe.left, 0, right + safe.right, 0);
            return insets;
        });
        bar.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { ViewCompat.requestApplyInsets(view); }
            @Override public void onViewDetachedFromWindow(View view) { }
        });
        if (bar.isAttachedToWindow()) ViewCompat.requestApplyInsets(bar);
    }

    public void updateScroll() {
        int distance = 0;
        if (rows.canScrollVertically(-1)) {
            View heroRow = rows.findContainingItemView(hero);
            // The banner's top is a pixel position. RecyclerView's scrollbar offset estimates row heights.
            distance = heroRow == null ? fadeDistance : Math.max(0, -heroRow.getTop());
        }
        float opacity = Math.min(1f, distance / (float) fadeDistance);
        if (opacity == solid.getAlpha()) return;
        solid.setAlpha(opacity);
        int alpha = Math.round(scrimAlpha + (255 - scrimAlpha) * opacity);
        scrim.setBackgroundColor(ColorUtils.setAlphaComponent(solidColor, alpha));
    }
}
