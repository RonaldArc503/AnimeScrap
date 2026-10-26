package com.example.anime.ui.scroll;

import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.LinearInterpolator;
import android.widget.OverScroller;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.R;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ScrollPhysicsDeviceTest {
    private Intent fixture(String kind, boolean standard, boolean horizontal) {
        return new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), ScrollTestActivity.class)
                .putExtra("kind", kind).putExtra("native", standard).putExtra("horizontal", horizontal);
    }

    @Test public void reducedFrictionKeepsInitialVelocityAndNativeLimitsOnBothAxes() {
        for (boolean horizontal : new boolean[]{false, true}) {
            float[] reference = release("list", true, horizontal, false);
            float[] candidate = release("list", false, horizontal, false);
            report("Recycler " + (horizontal ? "horizontal" : "vertical"), reference, candidate);
            float ratio = candidate[0] / reference[0];
            assertEquals("Both runs receive the same measured release", reference[2], candidate[2], 0f);
            assertEquals("No input velocity gain", candidate[2], candidate[1], 1f);
            assertEquals("Distance reflects lower friction, not a velocity multiplier", 1.179f, ratio, .02f);
            float[] afterSmoothScroll = release("list", false, horizontal, true);
            assertEquals(candidate[0], afterSmoothScroll[0], 1f);
        }
    }

    @Test public void nestedContainersUseTheSamePhysicalFriction() {
        float[] reference = release("nested", true, false, false);
        float[] candidate = release("nested", false, false, false);
        report("NestedScrollView", reference, candidate);
        assertEquals(reference[2], candidate[2], 0f);
        assertEquals(candidate[2], candidate[1], 1f);
        assertEquals(1.179f, candidate[0] / reference[0], .02f);
    }

    @Test public void actualFlingFramesDecelerateAndReachTheCalculatedDistance() {
        AtomicInteger target = new AtomicInteger(), released = new AtomicInteger();
        try (ActivityScenario<ScrollTestActivity> scenario = ActivityScenario.launch(fixture("list", false, false))) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(a -> {
                a.distance = 0; released.set(a.dp(1800)); a.list.fling(0, released.get());
                target.set(engine(a.list).getFinalY());
            });
            SystemClock.sleep(180);
            scenario.onActivity(a -> {
                assertTrue(a.distance > 0 && a.distance < target.get());
                assertTrue(engine(a.list).getCurrVelocity() > 0 && engine(a.list).getCurrVelocity() < released.get());
            });
            SystemClock.sleep(1200);
            scenario.onActivity(a -> { assertEquals(target.get(), a.distance); assertEquals(RecyclerView.SCROLL_STATE_IDLE, a.list.getScrollState()); });
        }
    }

    @Test public void ordinarySmoothScrollKeepsThePlatformCurveAndDuration() {
        AtomicReference<OverScroller> standard = new AtomicReference<>(), candidate = new AtomicReference<>();
        try (ActivityScenario<ScrollTestActivity> scenario = ActivityScenario.launch(fixture("list", false, false))) {
            scenario.onActivity(a -> {
                standard.set(new OverScroller(a));
                candidate.set(new NaturalOverScroller(a, (android.view.animation.Interpolator) null, ScrollPhysics.friction()));
                standard.get().startScroll(0, 0, 1000, 0, 420); candidate.get().startScroll(0, 0, 1000, 0, 420);
            });
            SystemClock.sleep(100);
            scenario.onActivity(a -> {
                standard.get().computeScrollOffset(); candidate.get().computeScrollOffset();
                assertFalse(standard.get().isFinished()); assertFalse(candidate.get().isFinished());
                assertEquals(standard.get().getCurrX(), candidate.get().getCurrX(), 15);
            });
            SystemClock.sleep(400);
            scenario.onActivity(a -> {
                standard.get().computeScrollOffset(); candidate.get().computeScrollOffset();
                assertTrue(standard.get().isFinished()); assertTrue(candidate.get().isFinished());
                assertEquals(1000, candidate.get().getCurrX());
            });
        }
    }

    private float[] release(String kind, boolean standard, boolean horizontal, boolean afterSmoothScroll) {
        AtomicReference<float[]> result = new AtomicReference<>();
        try (ActivityScenario<ScrollTestActivity> scenario = ActivityScenario.launch(fixture(kind, standard, horizontal))) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(a -> {
                int velocity = a.dp(1800);
                if (a.list != null) {
                    if (afterSmoothScroll) a.list.smoothScrollBy(horizontal ? 400 : 0, horizontal ? 0 : 400, new LinearInterpolator(), 900);
                    assertTrue(a.list.fling(horizontal ? velocity : 0, horizontal ? 0 : velocity));
                } else a.scroll.fling(velocity);
                OverScroller engine = engine(a.list != null ? a.list : a.scroll);
                result.set(new float[]{horizontal ? engine.getFinalX() : engine.getFinalY(), engine.getCurrVelocity(), velocity});
                if (a.list != null) a.list.stopScroll(); else a.scroll.fling(0);
            });
        }
        return result.get();
    }

    @Test public void tinyReleaseAndSuppressedLayoutDoNotStartAReboundOrFling() {
        try (ActivityScenario<ScrollTestActivity> scenario = ActivityScenario.launch(fixture("list", false, false))) {
            scenario.onActivity(a -> {
                assertFalse(a.list.fling(0, a.list.getMinFlingVelocity() - 1));
                a.list.suppressLayout(true); assertFalse(a.list.fling(0, a.dp(1800)));
                a.list.suppressLayout(false);
                assertTrue(a.list.fling(0, Integer.MAX_VALUE));
                OverScroller reference = new OverScroller(a);
                reference.fling(0, 0, 0, a.list.getMaxFlingVelocity(), Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE);
                assertEquals(new FlingProfile(reference.getFinalY(), a.list.getMaxFlingVelocity(), ScrollPhysics.FRICTION_SCALE).distance,
                        engine(a.list).getFinalY());
                assertEquals(a.list.getMaxFlingVelocity(), engine(a.list).getCurrVelocity(), 1f); a.list.stopScroll();
            });
        }
    }

    @Test public void snapListenerStillOwnsFling() {
        try (ActivityScenario<ScrollTestActivity> scenario = ActivityScenario.launch(fixture("list", false, true))) {
            scenario.onActivity(a -> {
                AtomicInteger calls = new AtomicInteger();
                a.list.setOnFlingListener(new RecyclerView.OnFlingListener() {
                    @Override public boolean onFling(int x, int y) { calls.incrementAndGet(); return true; }
                });
                assertTrue(a.list.fling(a.dp(1800), 0)); assertEquals(1, calls.get());
                assertEquals(RecyclerView.SCROLL_STATE_IDLE, a.list.getScrollState());
            });
        }
    }

    @Test public void parentCanConsumeFlingWithoutReplacingAnActiveSmoothScroll() {
        try (ActivityScenario<ScrollTestActivity> scenario = ActivityScenario.launch(fixture("list", false, false))) {
            scenario.onActivity(a -> {
                RecyclerView list = a.list;
                ((android.view.ViewGroup) list.getParent()).removeView(list);
                NestedScrollView parent = new NestedScrollView(a) {
                    @Override public boolean onNestedPreFling(View target, float x, float y) { return true; }
                };
                parent.addView(list); a.setContentView(parent);
                assertTrue(list.startNestedScroll(androidx.core.view.ViewCompat.SCROLL_AXIS_VERTICAL));
                list.smoothScrollBy(0, 400, new LinearInterpolator(), 900);
                OverScroller before = engine(list);
                assertFalse(list.fling(0, a.dp(1800)));
                assertSame("A consuming parent must leave the running scroller intact", before, engine(list));
                list.stopScroll();
            });
        }
    }

    @Test public void pagerRespondsAtTheNormalAndroidThresholdAndKeepsPageSnapping() {
        for (boolean standard : new boolean[]{true, false}) {
            try (ActivityScenario<ScrollTestActivity> scenario = ActivityScenario.launch(fixture("pager", standard, true))) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(a -> {
                    long now = SystemClock.uptimeMillis(); float x = a.pager.getWidth() * .6f, y = a.pager.getHeight() / 2f;
                    int threshold = ViewConfiguration.get(a).getScaledTouchSlop();
                    touch(a.pager, now, now, MotionEvent.ACTION_DOWN, x, y);
                    touch(a.pager, now, now + 16, MotionEvent.ACTION_MOVE, x - threshold * 1.5f, y);
                    assertEquals(standard ? androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_IDLE
                            : androidx.viewpager2.widget.ViewPager2.SCROLL_STATE_DRAGGING, a.pager.getScrollState());
                    touch(a.pager, now, now + 32, MotionEvent.ACTION_CANCEL, x - threshold * 1.5f, y);
                    a.pager.setCurrentItem(2, true);
                });
                SystemClock.sleep(650);
                scenario.onActivity(a -> { assertEquals(2, a.pager.getCurrentItem()); assertEquals(0, a.pager.getScrollState()); });
            }
        }
    }

    @Test public void convertedScreensAndDialogsInflateWithTheirExistingControls() {
        int[] layouts = {R.layout.activity_settings, R.layout.activity_login, R.layout.activity_episode_detail,
                R.layout.activity_terms_privacy, R.layout.activity_app_update, R.layout.activity_maintenance,
                R.layout.activity_account_restricted, R.layout.fragment_home, R.layout.fragment_search,
                R.layout.fragment_profile, R.layout.fragment_calendar, R.layout.fragment_manga,
                R.layout.activity_manga_search, R.layout.activity_genero_anime, R.layout.activity_manga_reader,
                R.layout.dialog_video_settings, R.layout.dialog_language_selector, R.layout.bottom_sheet_reader_chapters};
        try (ActivityScenario<ScrollTestActivity> scenario = ActivityScenario.launch(fixture("list", false, false))) {
            scenario.onActivity(a -> {
                for (int layout : layouts) assertNotNull(a.getLayoutInflater().inflate(layout, new android.widget.FrameLayout(a), false));
            });
        }
    }

    @Test public void fingerMovementIsImmediateAndOneToOneAndTapStopsInertia() {
        try (ActivityScenario<ScrollTestActivity> scenario = ActivityScenario.launch(fixture("list", false, false))) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(a -> {
                long now = SystemClock.uptimeMillis(); float x = a.list.getWidth() / 2f, y = a.list.getHeight() / 2f;
                touch(a.list, now, now, MotionEvent.ACTION_DOWN, x, y);
                touch(a.list, now, now + 16, MotionEvent.ACTION_MOVE, x, y - a.dp(24));
                touch(a.list, now, now + 32, MotionEvent.ACTION_MOVE, x, y - a.dp(44));
                assertTrue("Scroll must happen before lifting the finger", a.distance > 0);
                int before = a.distance;
                touch(a.list, now, now + 48, MotionEvent.ACTION_MOVE, x, y - a.dp(64));
                assertEquals("No drag multiplier", a.dp(20), a.distance - before, 1);
                touch(a.list, now, now + 64, MotionEvent.ACTION_CANCEL, x, y - a.dp(64));
                assertEquals(0, a.clicks);
                a.list.fling(0, a.dp(1800));
            });
            SystemClock.sleep(100);
            AtomicInteger stopped = new AtomicInteger();
            scenario.onActivity(a -> {
                long now = SystemClock.uptimeMillis(); float x = a.list.getWidth() / 2f, y = a.list.getHeight() / 2f;
                touch(a.list, now, now, MotionEvent.ACTION_DOWN, x, y);
                touch(a.list, now, now + 20, MotionEvent.ACTION_UP, x, y); stopped.set(a.distance);
            });
            SystemClock.sleep(160);
            scenario.onActivity(a -> assertEquals("Touch must cancel the old fling", stopped.get(), a.distance));
        }
    }

    @Test public void nestedDragKeepsRefreshAtTheTopAndScrollsContentAwayFromIt() {
        try (ActivityScenario<ScrollTestActivity> scenario = ActivityScenario.launch(fixture("nested", false, false))) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(a -> {
                a.scroll.scrollTo(0, a.dp(300)); int before = a.scroll.getScrollY();
                long now = SystemClock.uptimeMillis(); float x = a.refresh.getWidth() / 2f, y = a.refresh.getHeight() / 2f;
                touch(a.refresh, now, now, MotionEvent.ACTION_DOWN, x, y);
                touch(a.refresh, now, now + 20, MotionEvent.ACTION_MOVE, x, y + a.dp(25));
                touch(a.refresh, now, now + 40, MotionEvent.ACTION_MOVE, x, y + a.dp(50));
                touch(a.refresh, now, now + 60, MotionEvent.ACTION_UP, x, y + a.dp(50));
                assertTrue(a.scroll.getScrollY() < before); assertEquals(0, a.refreshes);
                a.scroll.fling(0); a.scroll.scrollTo(0, 0);
                now += 100;
                touch(a.refresh, now, now, MotionEvent.ACTION_DOWN, x, y);
                touch(a.refresh, now, now + 20, MotionEvent.ACTION_MOVE, x, y + a.dp(30));
                touch(a.refresh, now, now + 40, MotionEvent.ACTION_MOVE, x, y + a.dp(220));
                touch(a.refresh, now, now + 60, MotionEvent.ACTION_UP, x, y + a.dp(220));
            });
            SystemClock.sleep(600);
            scenario.onActivity(a -> assertEquals("Pull to refresh must still work", 1, a.refreshes));
        }
    }

    @Test public void thousandsOfMangaChaptersStayRecycledAndKeepIdentityAndHeader() {
        try (ActivityScenario<ScrollTestActivity> scenario = ActivityScenario.launch(fixture("manga", false, false))) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(a -> {
                assertTrue(a.list instanceof NaturalRecyclerView);
                assertTrue(a.list.getChildCount() < 35);
                assertEquals(5000 + a.header.getItemCount(), a.list.getAdapter().getItemCount());
                a.header.findView(R.id.btnStartReading).performClick(); assertEquals(1, a.clicks);
                ((LinearLayoutManager) a.list.getLayoutManager()).scrollToPositionWithOffset(a.header.getItemCount() + 4500, 0);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(a -> {
                assertTrue("Only visible chapter rows may be attached", a.list.getChildCount() < 35);
                RecyclerView.ViewHolder holder = a.list.findViewHolderForAdapterPosition(a.header.getItemCount() + 4500);
                assertNotNull(holder); holder.itemView.performClick(); assertEquals("chapter-4500", a.clickedChapter);
                ((LinearLayoutManager) a.list.getLayoutManager()).scrollToPositionWithOffset(0, 0);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(a -> {
                assertEquals("Scroll QA", a.header.<android.widget.TextView>findView(R.id.tvDetailTitle).getText().toString());
                assertTrue(a.header.findView(R.id.btnStartReading).isEnabled());
            });
        }
    }

    private static void touch(View view, long down, long time, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, time, action, x, y, 0);
        view.dispatchTouchEvent(event); event.recycle();
    }
    private static Object field(Object target, Class<?> owner, String name) {
        try { Field field = owner.getDeclaredField(name); field.setAccessible(true); return field.get(target); }
        catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static OverScroller engine(View view) {
        if (view instanceof RecyclerView) {
            Object flinger = field(view, RecyclerView.class, "mViewFlinger");
            return (OverScroller) field(flinger, flinger.getClass(), "mOverScroller");
        }
        return (OverScroller) field(view, NestedScrollView.class, "mScroller");
    }
    private static void report(String name, float[] before, float[] after) {
        Bundle result = new Bundle(); result.putString("stream", "\n" + name + ": default=" + java.util.Arrays.toString(before) + "; tuned=" + java.util.Arrays.toString(after) + "\n");
        InstrumentationRegistry.getInstrumentation().sendStatus(0, result);
    }
}
