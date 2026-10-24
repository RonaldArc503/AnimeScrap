package com.example.anime.macrobenchmark;

import android.content.ComponentName;
import android.content.Intent;

import androidx.benchmark.macro.CompilationMode;
import androidx.benchmark.macro.FrameTimingMetric;
import androidx.benchmark.macro.StartupMode;
import androidx.benchmark.macro.StartupTimingMetric;
import androidx.benchmark.macro.junit4.MacrobenchmarkRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.Until;
import java.util.Arrays;
import kotlin.Unit;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Run on a signed, logged-in QA installation; never clears application data. */
@RunWith(AndroidJUnit4.class)
public class HomeStartupBenchmark {
    private static final String PACKAGE = "com.example.anime";
    @Rule public final MacrobenchmarkRule benchmark = new MacrobenchmarkRule();

    @Test public void coldStartWithLocalCatalog() {
        benchmark.measureRepeated(PACKAGE,
                Arrays.asList(new StartupTimingMetric(), new FrameTimingMetric()),
                new CompilationMode.None(), StartupMode.COLD, 10,
                scope -> { scope.pressHome(); return Unit.INSTANCE; },
                scope -> {
                    scope.startActivityAndWait(new Intent(Intent.ACTION_MAIN)
                            .addCategory(Intent.CATEGORY_LAUNCHER)
                            .setComponent(new ComponentName(PACKAGE, PACKAGE + ".activities.SplashActivity")));
                    if (!scope.getDevice().wait(Until.hasObject(By.res(PACKAGE, "nav_home")), 15_000)) {
                        throw new AssertionError("QA session must be logged in and Home must be reachable");
                    }
                    scope.getDevice().waitForIdle(2000);
                    return Unit.INSTANCE;
                });
    }
}
