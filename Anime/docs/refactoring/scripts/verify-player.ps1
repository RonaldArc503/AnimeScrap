param([string]$JdkRoot = 'C:\Program Files\Java\jdk-17')
$ErrorActionPreference = 'Stop'
$validationRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..\..')).Path
Set-Location -LiteralPath $validationRoot
$validationClasses = Join-Path $validationRoot 'build\episode-module3-check'
New-Item -ItemType Directory -Force -Path $validationClasses | Out-Null
$gradleModules = Join-Path $env:USERPROFILE '.gradle\caches\modules-2\files-2.1'
$apiJars = @(rg --files (Join-Path $env:USERPROFILE '.gradle\caches\8.13\transforms') -g '*-api.jar') |
    Where-Object { [IO.Path]::GetFileName($_) -match '^(coordinatorlayout-|viewpager2-|shimmer-|fragment-|activity-|appcompat-|lifecycle-|savedstate-|core-|collection-|loader-|customview-|media3-|recyclerview-|material-|swiperefreshlayout-|firebase-|play-services-|constraintlayout-|room-|work-|cardview-|glide-|vectordrawable-|versionedparcelable-|drawerlayout-|annotation-experimental-)' } |
    Group-Object { [IO.Path]::GetFileName($_) } | ForEach-Object { $_.Group[0] }
$moduleJars = @(rg --files $gradleModules -g 'lifecycle-common-2.6.2.jar' -g 'kotlin-stdlib-2.0.21.jar' -g 'jsoup-1.17.2.jar' -g 'okhttp-4.12.0.jar' -g 'okio-jvm-3.6.0.jar' -g 'gson-2.10.1.jar' -g 'guava-*.jar' -g 'listenablefuture-*.jar' -g 'failureaccess-*.jar' -g 'annotation-jvm-1.9.1.jar' -g 'junit-4.13.2.jar' -g 'hamcrest-core-1.3.jar' -g '!*-sources.jar' -g '!*-javadoc.jar')
$sdkJar = Join-Path $env:USERPROFILE 'AppData\Local\Android\Sdk\platforms\android-36\android.jar'
if (-not (Test-Path -LiteralPath $sdkJar)) { throw "Android SDK no disponible: $sdkJar" }
$validationClasspath = (@($validationClasses, 'build\discovery-fix-check',
    'app\build\intermediates\javac\debug\compileDebugJavaWithJavac\classes',
    'app\build\intermediates\compile_and_runtime_not_namespaced_r_class_jar\debug\processDebugResources\R.jar',
    $sdkJar) + $apiJars + $moduleJars) -join ';'
$sources = @(rg --files app/src/main/java/com/example/anime/player -g '*.java') + @(
    'app/src/main/java/com/example/anime/activities/EpisodeDetailActivity.java',
    'app/src/main/java/com/example/anime/models/AnimeItem.java',
    'app/src/main/java/com/example/anime/models/Server.java',
    'app/src/main/java/com/example/anime/models/AudioLanguage.java')
& (Join-Path $JdkRoot 'bin\javac.exe') -encoding UTF-8 --release 11 -proc:none -implicit:none -cp $validationClasspath -d $validationClasses @sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$testSources = @(rg --files app/src/test/java/com/example/anime/player app/src/test/java/com/example/anime/home app/src/test/java/com/example/anime/network -g '*.java')
& (Join-Path $JdkRoot 'bin\javac.exe') -encoding UTF-8 --release 11 -proc:none -implicit:none -cp $validationClasspath -d $validationClasses @testSources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$testClasses = $testSources | Where-Object { $_ -match 'Test\.java$' } | ForEach-Object {
    ($_ -replace '^app[\\/]src[\\/]test[\\/]java[\\/]', '' -replace '[\\/]', '.' -replace '\.java$', '')
}
& (Join-Path $JdkRoot 'bin\java.exe') -cp $validationClasspath org.junit.runner.JUnitCore @testClasses
exit $LASTEXITCODE
