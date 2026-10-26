package com.example.anime.qa;

import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.MainActivity;
import com.example.anime.R;
import com.google.android.material.tabs.TabLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.Calendar;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CalendarWeekDeviceTest {
    @Test public void allSevenDaysAndTodayOnReturnRemainReachable() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(a -> a.findViewById(R.id.nav_calendar).performClick());
            AtomicBoolean ready = new AtomicBoolean(); long end = SystemClock.uptimeMillis() + 30000;
            while (SystemClock.uptimeMillis() < end) {
                scenario.onActivity(a -> {
                    TextView subtitle = a.findViewById(R.id.tvCalendarSubtitle);
                    ready.set(subtitle != null && subtitle.getText().toString().contains(" • "));
                });
                if (ready.get()) break;
                SystemClock.sleep(200);
            }
            assertTrue("Calendar schedule never became available", ready.get());
            for (int day = 0; day < 7; day++) {
                final int index = day;
                scenario.onActivity(a -> ((TabLayout) a.findViewById(R.id.tabLayoutDays)).getTabAt(index).select());
                SystemClock.sleep(350);
                scenario.onActivity(a -> {
                    TabLayout tabs = a.findViewById(R.id.tabLayoutDays);
                    assertEquals(index, tabs.getSelectedTabPosition());
                    String name = tabs.getTabAt(index).getText().toString().replace(" (Hoy)", "");
                    String subtitle = ((TextView) a.findViewById(R.id.tvCalendarSubtitle)).getText().toString();
                    assertTrue(subtitle, subtitle.startsWith(name));
                    RecyclerView list = a.findViewById(R.id.rvCalendarDays);
                    int count = list.getAdapter().getItemCount();
                    assertEquals(count > 0 ? View.VISIBLE : View.GONE, list.getVisibility());
                    android.os.Bundle metric = new android.os.Bundle();
                    metric.putString("stream", "\nCalendar " + subtitle + "; rows=" + count + "\n");
                    InstrumentationRegistry.getInstrumentation().sendStatus(0, metric);
                });
            }
            scenario.onActivity(a -> {
                a.findViewById(R.id.nav_home).performClick();
                a.findViewById(R.id.nav_calendar).performClick();
            });
            SystemClock.sleep(350);
            scenario.onActivity(a -> {
                int today = (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7;
                assertEquals(today, ((TabLayout) a.findViewById(R.id.tabLayoutDays)).getSelectedTabPosition());
            });
        }
    }
}
