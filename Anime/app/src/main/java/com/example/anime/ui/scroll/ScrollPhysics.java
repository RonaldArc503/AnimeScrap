package com.example.anime.ui.scroll;

import android.view.ViewConfiguration;
import android.view.View;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

/** Shared physical tuning: keep the measured release velocity and Android's spline. */
public final class ScrollPhysics {
    // 20% less friction gives about 18% more travel, with no drag/velocity multiplier.
    public static final float FRICTION_SCALE = 0.80f;

    private ScrollPhysics() { }

    public static float friction() {
        return ViewConfiguration.getScrollFriction() * FRICTION_SCALE;
    }

    /** Use Android's normal drag threshold instead of ViewPager2's larger paging threshold. */
    public static void configurePagerTouch(ViewPager2 pager) {
        View content = pager.getChildAt(0);
        if (content instanceof RecyclerView) {
            ((RecyclerView) content).setScrollingTouchSlop(RecyclerView.TOUCH_SLOP_DEFAULT);
        }
    }
}
