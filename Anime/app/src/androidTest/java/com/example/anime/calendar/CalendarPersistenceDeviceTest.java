package com.example.anime.calendar;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.FutureTarget;
import com.example.anime.MainActivity;
import com.example.anime.R;
import com.example.anime.models.AnimeSchedule;
import com.google.android.material.tabs.TabLayout;
import java.io.File;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CalendarPersistenceDeviceTest {
    @Test(timeout = 120_000) public void returningToTuesdayUsesDurablePostersAndSharedWeek() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (CalendarDeviceHost scenario = CalendarDeviceHost.launch()) {
            scenario.onActivity(activity -> activity.findViewById(R.id.nav_calendar).performClick());
            long deadline = SystemClock.elapsedRealtime() + 80_000;
            Map<String, List<AnimeSchedule>> schedule;
            do {
                schedule = ScheduleRepository.peekMemory();
                if (schedule != null) break;
                SystemClock.sleep(200);
            } while (SystemClock.elapsedRealtime() < deadline);
            assertNotNull("Calendar never became available", schedule);
            scenario.onActivity(activity -> ((TabLayout) activity.findViewById(R.id.tabLayoutDays)).getTabAt(1).select());
            List<AnimeSchedule> tuesday = schedule.get("Martes");
            assertNotNull(tuesday); assertFalse(tuesday.isEmpty());
            String url = tuesday.get(0).imageUrl;
            CalendarPosterFiles reopened = new CalendarPosterFiles(new File(context.getNoBackupFilesDir(), "calendar_posters"));
            File poster;
            do {
                poster = reopened.find(url);
                if (poster != null) break;
                SystemClock.sleep(200);
            } while (SystemClock.elapsedRealtime() < deadline);
            assertNotNull("Tuesday poster was not saved durably", poster);
            long savedAt = poster.lastModified();
            scenario.onActivity(activity -> {
                TabLayout tabs = activity.findViewById(R.id.tabLayoutDays);
                tabs.getTabAt(2).select(); tabs.getTabAt(1).select();
            });
            // A new files-store instance and a File-only Glide request cannot fetch an HTTP URL.
            FutureTarget<Bitmap> decoded = Glide.with(context).asBitmap().load(reopened.find(url))
                    .diskCacheStrategy(DiskCacheStrategy.NONE).skipMemoryCache(true).submit(180, 252);
            try { assertTrue(decoded.get(15, java.util.concurrent.TimeUnit.SECONDS).getWidth() > 0); }
            finally { Glide.with(context).clear(decoded); }
            assertEquals("Returning to a day rewrote the poster", savedAt, reopened.find(url).lastModified());

            for (int day = 0; day < 7; day++) {
                final int index = day;
                scenario.onActivity(activity -> {
                    TabLayout tabs = activity.findViewById(R.id.tabLayoutDays);
                    tabs.getTabAt(index).select();
                    assertEquals(index, tabs.getSelectedTabPosition());
                    androidx.recyclerview.widget.RecyclerView list = activity.findViewById(R.id.rvCalendarDays);
                    String name = tabs.getTabAt(index).getText().toString().replace(" (Hoy)", "");
                    String subtitle = ((android.widget.TextView) activity.findViewById(R.id.tvCalendarSubtitle)).getText().toString();
                    assertTrue(subtitle, subtitle.startsWith(name));
                    assertEquals(list.getAdapter().getItemCount() > 0 ? android.view.View.VISIBLE : android.view.View.GONE,
                            list.getVisibility());
                });
            }
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.nav_home).performClick();
                activity.getSupportFragmentManager().executePendingTransactions();
                activity.findViewById(R.id.nav_calendar).performClick();
                activity.getSupportFragmentManager().executePendingTransactions();
                int today = (java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7;
                assertEquals(today, ((TabLayout) activity.findViewById(R.id.tabLayoutDays)).getSelectedTabPosition());
                ((TabLayout) activity.findViewById(R.id.tabLayoutDays)).getTabAt(1).select();
            });

            FirebaseScheduleService.Snapshot shared = null;
            do {
                try { shared = new FirebaseScheduleService().read(ZoneId.systemDefault(), System.currentTimeMillis()); }
                catch (Exception pending) { /* Repository may still be publishing its first shared week. */ }
                if (shared != null && shared.week != null && ScheduleWeek.isCurrent(shared.week,
                        System.currentTimeMillis(), ZoneId.systemDefault())) break;
                SystemClock.sleep(1000);
            } while (SystemClock.elapsedRealtime() < deadline);
            assertNotNull("Firebase calendar missing", shared);
            assertNotNull("Firebase payload missing", shared.week);
            assertTrue(ScheduleWeek.isCurrent(shared.week, System.currentTimeMillis(), ZoneId.systemDefault()));
            String hash = ScheduleSnapshot.fingerprint(shared.week);
            long attempt = context.getSharedPreferences("calendar_anilist_refresh", Context.MODE_PRIVATE).getLong("attempt_at", 0);
            ScheduleRepository.getInstance(context).refreshIfNeeded(null);
            SystemClock.sleep(1500);
            assertEquals("Fresh calendar made another request", attempt,
                    context.getSharedPreferences("calendar_anilist_refresh", Context.MODE_PRIVATE).getLong("attempt_at", 0));
            scenario.onActivity(activity -> {
                assertEquals(1, ((TabLayout) activity.findViewById(R.id.tabLayoutDays)).getSelectedTabPosition());
                assertTrue(((android.widget.TextView) activity.findViewById(R.id.tvCalendarSubtitle)).getText().toString().startsWith("Martes"));
                androidx.recyclerview.widget.RecyclerView list = activity.findViewById(R.id.rvCalendarDays);
                androidx.recyclerview.widget.RecyclerView.ViewHolder first = list.findViewHolderForAdapterPosition(0);
                assertNotNull("Tuesday's first card is not visible", first);
                assertEquals(tuesday.get(0).title, ((android.widget.TextView) first.itemView.findViewById(R.id.tvTitle)).getText().toString());
                android.widget.ImageView image = first.itemView.findViewById(R.id.ivThumbnail);
                assertTrue("Tuesday's visible poster is still a placeholder", image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable);
            });
            Bitmap screenshot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
            if (screenshot != null) {
                try (java.io.FileOutputStream output = new java.io.FileOutputStream(new File(context.getCacheDir(), "qa-calendar-persistence.png"))) {
                    screenshot.compress(Bitmap.CompressFormat.PNG, 100, output);
                } finally { screenshot.recycle(); }
            }
            android.os.Bundle metric = new android.os.Bundle();
            metric.putString("stream", "\nDurable Tuesday poster=" + poster.length() + " bytes; shared rows="
                    + shared.week.entries.size() + "; contentHash=" + hash + "; attempt unchanged\n");
            InstrumentationRegistry.getInstrumentation().sendStatus(0, metric);
        }
    }
}
