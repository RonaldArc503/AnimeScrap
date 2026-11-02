param(
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$AndroidSdk = "$env:LOCALAPPDATA\Android\Sdk",
    [string]$GsonJar
)

# Exercises the actual cache DTOs through Gson AFTER R8, without a phone or Firebase.
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
if (-not $JavaHome) { $JavaHome = 'C:\Program Files\Android\Android Studio\jbr' }
if (-not $GsonJar) {
    $GsonJar = Get-ChildItem "$env:USERPROFILE\.gradle\caches\modules-2\files-2.1\com.google.code.gson\gson\2.10.1" -Recurse -Filter 'gson-2.10.1.jar' |
        Select-Object -First 1 -ExpandProperty FullName
}
$r8Jar = Get-ChildItem "$AndroidSdk\build-tools\*\lib\d8.jar" |
    Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
if (-not $GsonJar -or -not $r8Jar -or -not (Test-Path "$JavaHome\bin\javac.exe")) {
    throw 'Requires a JDK, Android build-tools and the cached Gson 2.10.1 dependency.'
}
$qaRoot = Join-Path $projectRoot "app\build\qa\dubbed-cache-r8\$([Guid]::NewGuid().ToString('N'))"
New-Item -ItemType Directory -Force "$qaRoot\src", "$qaRoot\classes" | Out-Null

# Extract the production DTOs instead of maintaining copies that could drift.
$repository = Get-Content "$projectRoot\app\src\main\java\com\example\anime\home\DubbedCatalogRepository.java" -Raw
$start = $repository.IndexOf('    public static final class Page')
$end = $repository.IndexOf('    interface Source')
if ($start -lt 0 -or $end -le $start) { throw 'Could not locate the production cache DTOs.' }
$dtoSource = "package com.example.anime.home;`nimport com.example.anime.models.AnimeItem;`nimport java.util.*;`npublic final class DubbedCatalogRepository {`n" +
    $repository.Substring($start, $end - $start) + "}`n"
[IO.File]::WriteAllText("$qaRoot\src\DubbedCatalogRepository.java", $dtoSource)
[IO.File]::WriteAllText("$qaRoot\src\CacheSmoke.java", @'
package com.example.anime.home;
import com.example.anime.models.AnimeItem;
import com.google.gson.Gson;
import java.util.*;
public class CacheSmoke {
    public static void main(String[] args) {
        Gson gson = new Gson();
        DubbedCatalogRepository.State saved = new DubbedCatalogRepository.State();
        AnimeItem card = new AnimeItem("Doblado", "", "poster", "https://animeav1.com/media/test", 0);
        card.setHasLatino(true);
        saved.page = new DubbedCatalogRepository.Page(Arrays.asList(card), "next_doc", true);
        saved.freshUntil = 123456L; saved.nextAttemptAt = 789L; saved.failures = 2;
        String json = gson.toJson(saved);
        DubbedCatalogRepository.State restored = gson.fromJson(json, DubbedCatalogRepository.State.class);
        if (!"Doblado".equals(restored.page.items.get(0).getTitulo())
                || !restored.page.items.get(0).isHasLatino()) throw new AssertionError("Card lost");
        if (!"next_doc".equals(restored.page.nextCursor) || !restored.page.hasMore
                || restored.freshUntil != 123456L || restored.nextAttemptAt != 789L
                || restored.failures != 2) throw new AssertionError("Cache metadata lost");
        if (!json.contains("\"items\"") || !json.contains("\"nextCursor\""))
            throw new AssertionError("Obfuscated cache keys");
        System.out.println("PASS: R8 + Gson preserves AnimeItem, cursor, TTL and backoff");
    }
}
'@)
$rules = (Get-Content "$projectRoot\app\proguard-rules.pro" -Raw) + @'

-keep class com.example.anime.home.CacheSmoke { public static void main(java.lang.String[]); }
-dontwarn sun.misc.**
'@
[IO.File]::WriteAllText("$qaRoot\smoke.pro", $rules)
$javaBin = "$JavaHome\bin"
& "$javaBin\javac.exe" --release 11 -cp $GsonJar -d "$qaRoot\classes" `
    "$qaRoot\src\DubbedCatalogRepository.java" "$qaRoot\src\CacheSmoke.java" `
    "$projectRoot\app\src\main\java\com\example\anime\models\AnimeItem.java"
if ($LASTEXITCODE -ne 0) { throw 'javac failed.' }
& "$javaBin\jar.exe" cf "$qaRoot\input.jar" -C "$qaRoot\classes" .
if ($LASTEXITCODE -ne 0) { throw 'jar failed.' }
$r8Log = & "$javaBin\java.exe" -cp $r8Jar com.android.tools.r8.R8 --classfile --release `
    --lib $JavaHome --lib $GsonJar --pg-conf "$qaRoot\smoke.pro" `
    --output "$qaRoot\minified.jar" "$qaRoot\input.jar" 2>&1
if ($LASTEXITCODE -ne 0) { throw "R8 failed: $r8Log" }
& "$javaBin\java.exe" -cp "$qaRoot\minified.jar;$GsonJar" com.example.anime.home.CacheSmoke
if ($LASTEXITCODE -ne 0) { throw 'Minified Gson cache regression.' }
