package com.example.anime.calendar;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import com.example.anime.MainActivity;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** Shell launch avoids the reproducible startActivitySync stall on the physical MIUI test device. */
final class CalendarDeviceHost implements AutoCloseable {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private MainActivity activity;

    static CalendarDeviceHost launch() throws Exception {
        CalendarDeviceHost host = new CalendarDeviceHost();
        try (ParcelFileDescriptor command = host.instrumentation.getUiAutomation()
                .executeShellCommand("am start -n com.example.anime/.MainActivity");
             java.io.InputStream output = new ParcelFileDescriptor.AutoCloseInputStream(command)) {
            byte[] buffer = new byte[1024];
            while (output.read(buffer) != -1) { /* Drain shell result before inspecting lifecycle. */ }
        }
        long deadline = SystemClock.elapsedRealtime() + 30_000;
        AtomicReference<MainActivity> current = new AtomicReference<>();
        while (SystemClock.elapsedRealtime() < deadline) {
            host.instrumentation.runOnMainSync(() -> {
                for (Activity candidate : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                    if (candidate instanceof MainActivity) current.set((MainActivity) candidate);
                }
            });
            if (current.get() != null) { host.activity = current.get(); return host; }
            SystemClock.sleep(200);
        }
        throw new AssertionError("MainActivity did not resume; device must be unlocked with an active app session");
    }

    void onActivity(Consumer<MainActivity> action) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> {
            try { action.accept(activity); }
            catch (Throwable error) { failure.set(error); }
        });
        if (failure.get() != null) throw new AssertionError("Calendar UI check failed", failure.get());
    }

    @Override public void close() { /* Leave the user's app, session and data installed. */ }
}
