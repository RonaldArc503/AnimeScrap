package com.example.anime.home;

import android.content.Context;
import android.os.Handler;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.LinearLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.filters.SdkSuppress;
import com.example.anime.HomeFragment;
import com.example.anime.R;
import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.LocalJsonCacheManager;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Isolated Home views: no provider requests or writes to the user's playback records. */
@RunWith(AndroidJUnit4.class)
public class HomeRecentsDeviceTest {
    @Test public void newEpisodeShowsFirstCardAndUnchangedFeedKeepsScrollPosition() {
        onMain(() -> {
            Context context = new ContextThemeWrapper(
                    InstrumentationRegistry.getInstrumentation().getTargetContext(), R.style.Theme_Anime);
            HomeFragment home = new HomeFragment();
            RecyclerView row = new RecyclerView(context);
            LinearLayoutManager layout = new LinearLayoutManager(context, RecyclerView.HORIZONTAL, false);
            List<AnimeItem> current = new ArrayList<>(), episodes = new ArrayList<>();
            for (int i = 30; i > 0; i--) episodes.add(episode(i));
            row.setLayoutManager(layout);
            row.setItemAnimator(null);
            AnimeAdapter adapter = new AnimeAdapter(context, current, null);
            row.setAdapter(adapter);
            set(home, "rvRecent", row);
            set(home, "listRecent", current);
            set(home, "adapterRecent", adapter);
            set(home, "sectionRecent", new LinearLayout(context));
            set(home, "recentUpdates", new HomeListUpdates());
            set(home, "homeTrackingActive", true);
            Method apply = HomeFragment.class.getDeclaredMethod("applyRecents", List.class);
            apply.setAccessible(true);
            try {
                apply.invoke(home, episodes);
                measure(row);
                layout.scrollToPositionWithOffset(10, 0);
                measure(row);
                assertEquals(10, layout.findFirstVisibleItemPosition());

                apply.invoke(home, new ArrayList<>(episodes));
                measure(row);
                assertEquals("Same feed must preserve browsing", 10, layout.findFirstVisibleItemPosition());

                List<AnimeItem> latest = new ArrayList<>(episodes);
                latest.add(0, episode(31));
                apply.invoke(home, latest);
                measure(row);
                assertEquals("New episode must become visible", 0, layout.findFirstVisibleItemPosition());
                View first = layout.findViewByPosition(0);
                int margin = ((RecyclerView.LayoutParams) first.getLayoutParams()).leftMargin;
                assertEquals(row.getPaddingLeft() + margin, layout.getDecoratedLeft(first));

                layout.scrollToPositionWithOffset(8, 0);
                measure(row);
                set(home, "homeTrackingActive", false);
                latest = new ArrayList<>(latest);
                latest.add(0, episode(32));
                apply.invoke(home, latest);
                assertEquals("Hidden row waits for visibility", "31", current.get(0).getEpisodio());
                assertNotNull(field(HomeFragment.class, "deferredRecents").get(home));
                set(home, "homeTrackingActive", true);
                apply.invoke(home, field(HomeFragment.class, "deferredRecents").get(home));
                measure(row);
                assertEquals("32", current.get(0).getEpisodio());
                assertEquals(0, layout.findFirstVisibleItemPosition());
            } finally {
                row.setAdapter(null);
                home.onDestroyView();
                home.onDestroy();
            }
        });
    }

    @Test @SdkSuppress(minSdkVersion = 29)
    public void visibleHomeChecksExpiredFeedAndHidingCancelsChecks() {
        onMain(() -> {
            HomeFragment home = new HomeFragment();
            Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            Field memory = field(HomeRecentsRepository.class, "memory");
            Object original = memory.get(null);
            List<Runnable> reads = new ArrayList<>();
            Handler handler = (Handler) field(HomeFragment.class, "mainHandler").get(home);
            Runnable check = (Runnable) field(HomeFragment.class, "recentsRefreshCheck").get(home);
            try {
                set(home, "recentsRepository", new HomeRecentsRepository(context, LocalJsonCacheManager.getInstance(context)));
                set(home, "recentsLoader", new HomeDataLoader<>(reads::add, reads::add, handler::post));
                set(home, "homeTrackingActive", true);
                memory.set(null, new HomeRecentsRepository.Cached(new ArrayList<>(), System.currentTimeMillis()));
                check.run();
                assertTrue("Fresh cache avoids provider work", reads.isEmpty());
                assertTrue(handler.hasCallbacks(check));
                handler.removeCallbacks(check);
                memory.set(null, new HomeRecentsRepository.Cached(new ArrayList<>(), 1));
                check.run();
                assertEquals("Visible stale feed queues a cache-first refresh", 1, reads.size());
                assertTrue(handler.hasCallbacks(check));
                home.onHiddenChanged(true);
                assertFalse("Hidden Home cancels its timer", handler.hasCallbacks(check));
                check.run();
                assertEquals(1, reads.size());
                assertFalse(handler.hasCallbacks(check));
            } finally {
                memory.set(null, original);
                home.onDestroyView();
                home.onDestroy();
            }
        });
    }

    private static AnimeItem episode(int number) {
        return new AnimeItem("QA Recents Fixture", String.valueOf(number), "",
                "https://example.invalid/qa-recents/" + number + "/", 0);
    }
    private static void measure(RecyclerView row) {
        row.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY));
        row.layout(0, 0, 1080, 600);
    }
    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
    private static void set(HomeFragment home, String name, Object value) throws Exception {
        field(HomeFragment.class, name).set(home, value);
    }
    private interface Work { void run() throws Exception; }
    private static void onMain(Work work) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try { work.run(); }
            catch (Exception error) { throw new AssertionError(error); }
        });
    }
}
