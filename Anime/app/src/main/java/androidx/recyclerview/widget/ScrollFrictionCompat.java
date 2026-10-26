package androidx.recyclerview.widget;

import com.example.anime.ui.scroll.NaturalOverScroller;
import android.view.ViewConfiguration;
import android.widget.OverScroller;

/**
 * Small, compile-checked bridge for the pinned RecyclerView 1.3.2 implementation.
 * RecyclerView exposes no friction setter. Keep its own ViewFlinger, nested-scroll
 * dispatch, edge effects, prefetch, state callbacks and cancellation intact.
 * Recheck this bridge when upgrading RecyclerView.
 */
public final class ScrollFrictionCompat {
    private ScrollFrictionCompat() { }

    public static void prepare(RecyclerView view, float friction) {
        RecyclerView.ViewFlinger flinger = view.mViewFlinger;
        if (Float.compare(friction, ViewConfiguration.getScrollFriction()) == 0) {
            if (flinger.mInterpolator != RecyclerView.sQuinticInterpolator
                    || flinger.mOverScroller instanceof NaturalOverScroller) {
                flinger.mInterpolator = RecyclerView.sQuinticInterpolator;
                flinger.mOverScroller = new OverScroller(view.getContext(), flinger.mInterpolator);
            }
            return;
        }
        // ViewFlinger.fling recreates its scroller after a custom smooth-scroll
        // interpolator. Do the same reset here, before applying friction.
        if (flinger.mInterpolator != RecyclerView.sQuinticInterpolator
                || !(flinger.mOverScroller instanceof NaturalOverScroller)) {
            flinger.mInterpolator = RecyclerView.sQuinticInterpolator;
            flinger.mOverScroller = new NaturalOverScroller(view.getContext(), flinger.mInterpolator, friction);
        }
        ((NaturalOverScroller) flinger.mOverScroller).configureFriction(friction);
    }
}
