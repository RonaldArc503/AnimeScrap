# Home performance checks

`benchmark` uses the app's release optimization and package ID, is profileable,
and is signed with the local debug certificate. Confirm the installed certificate
before using `adb install -r`. Never uninstall a personal installation or clear
its data to run these tests. Use a separate QA device if signatures differ.

Build from the repository directory with Android Studio's JBR:

```powershell
./gradlew.bat :app:assembleBenchmark :macrobenchmark:assembleBenchmark
```

After installing both benchmark APKs on a logged-in QA session:

```powershell
adb shell am instrument -w -e class com.example.anime.macrobenchmark.HomeStartupBenchmark com.example.anime.macrobenchmark/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class com.example.anime.macrobenchmark.HomeNavigationRegressionTest com.example.anime.macrobenchmark/androidx.test.runner.AndroidJUnitRunner
```

The startup test repeats ten cold process starts with `CompilationMode.None`.
Startup timing includes the Splash activity; `reportFullyDrawn` in Home marks
the first local Recents result or its terminal state, without waiting for all
discovery sections. Inspect the trace to distinguish Splash from Home work.

Keep device, refresh rate, compilation mode, cache/data state and thermal state
consistent across comparisons. A cold process start retains application data.
Do not compare debug frame percentiles directly to optimized benchmark results.

On the connected HONOR device, the profile receiver's shader-cache command
returned 0 after a force-stop and 14 while the app was running. The optional
argument `-e androidx.benchmark.dropShaders.enable false` bypasses that operation
and measures cold processes with retained shader cache; label that protocol and
apply it to both versions. The second attempt on this device also stopped making
progress and was interrupted. Neither attempt is a passed Macrobenchmark.

Until instrumentation works on the device, retain the external ADB reference:
ten identical launch/scroll runs, `cmd package compile -m verify -f` before each
version's batch, battery/display/thermal snapshots and raw `gfxinfo framestats`.
This fallback measures the whole startup/first-scroll journey, not an isolated
warm-scroll frame budget. It does not replace the remaining acceptance matrix.
