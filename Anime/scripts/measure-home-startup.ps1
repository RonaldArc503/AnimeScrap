param(
    [Parameter(Mandatory=$true)][string]$Adb,
    [Parameter(Mandatory=$true)][string]$OutputDirectory,
    [int]$Iterations = 5,
    [int]$WarmupIterations = 1
)
$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Path $OutputDirectory -Force | Out-Null
& $Adb shell date | Set-Content "$OutputDirectory/device-date.txt"
& $Adb shell dumpsys battery | Set-Content "$OutputDirectory/battery-before.txt"
& $Adb shell dumpsys thermalservice | Set-Content "$OutputDirectory/thermal-before.txt"
& $Adb shell dumpsys display | Set-Content "$OutputDirectory/display.txt"
& $Adb shell dumpsys package com.example.anime | Set-Content "$OutputDirectory/package.txt"
# Same compiler policy for both batches; retains the user's app data and shader cache.
& $Adb shell am force-stop com.example.anime
& $Adb shell cmd package compile -m verify -f com.example.anime | Set-Content "$OutputDirectory/compile.txt"
if ($LASTEXITCODE -ne 0) { throw 'Compilation policy could not be set' }
for ($warmup = 1; $warmup -le $WarmupIterations; $warmup++) {
    & $Adb shell am force-stop com.example.anime
    & $Adb shell am start -W -n com.example.anime/.activities.SplashActivity | Set-Content "$OutputDirectory/warmup-$warmup.txt"
    if ($LASTEXITCODE -ne 0) { throw "Warmup $warmup failed" }
    Start-Sleep -Seconds 10
}
for ($run = 1; $run -le $Iterations; $run++) {
    & $Adb shell am force-stop com.example.anime
    & $Adb shell dumpsys gfxinfo com.example.anime reset | Out-Null
    $since = (& $Adb shell date +%s).Trim() + '.000'
    & $Adb shell am start -W -n com.example.anime/.activities.SplashActivity | Set-Content "$OutputDirectory/start-$run.txt"
    if ($LASTEXITCODE -ne 0) { throw "Launch $run failed" }
    Start-Sleep -Seconds 10
    & $Adb shell dumpsys gfxinfo com.example.anime framestats | Set-Content "$OutputDirectory/frames-$run.txt"
    & $Adb logcat -d -v threadtime -T $since | Set-Content "$OutputDirectory/logcat-$run.txt"
    if ($LASTEXITCODE -ne 0) { throw "Logcat capture $run failed" }
    & $Adb shell dumpsys activity activities | Select-String 'mResumedActivity' | Set-Content "$OutputDirectory/activity-$run.txt"
    & $Adb shell dumpsys meminfo com.example.anime | Set-Content "$OutputDirectory/memory-$run.txt"
    Write-Output "Completed fresh startup $run/$Iterations"
}
& $Adb shell dumpsys battery | Set-Content "$OutputDirectory/battery-after.txt"
& $Adb shell dumpsys thermalservice | Set-Content "$OutputDirectory/thermal-after.txt"
