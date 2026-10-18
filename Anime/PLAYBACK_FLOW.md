# Video Playback Flow — Reference

> Basado en commit `50703cd` ("fix card void") — **último estado sin lag**.

## Arquitectura General

```
EpisodeDetailActivity (orquestador principal)
  ├── playWithExoPlayer()   → ExoPlayer nativo (HLS/DASH/direct media)
  ├── playWithWebView()     → WebView (embebidos JWPlayer, Video.js, etc.)
  └── PlayerActivity        → Legacy (no usado activamente)
```

## Archivos Clave

| Archivo | Rol |
|---------|-----|
| `EpisodeDetailActivity.java` | Orquestador principal (~4394 líneas) |
| `utils/BufferOptimizer.java` | Configuración activa de buffers ExoPlayer |
| `utils/AudioOptimizer.java` | Audio focus |
| `video/VideoQualityManager.java` | Presets de calidad + auto-select por conexión |
| `player/AudioTrackHelper.java` | Selección de pista de audio |
| `player/PlayerLanguageManager.java` | Preferencia idioma (es/ja) con sync cloud |
| `network/TrustAllOkHttpClient.java` | OkHttp permisivo para ExoPlayer |
| `ContinueWatchingManager.java` | Persistencia de progreso + reanudación |
| `ContinueWatchingTracker.java` | Detección de next-episodios en background |
| `WebPlayerController.java` | WebView inline setup |
| `utils/NextEpisodeValidator.java` | Validación de existencia de next-episodio |

## Flujo de Reproducción

### 1. Entry Point: `playServer(position)`

```
URL tiene .m3u8/.mp4/.webm/.mkv/.mpd?
  ├── Sí → ExoPlayer directo
  ├── AV1 fast-start (HLS/zilla)
  │     └── WebView primero → upgrade asíncrono a ExoPlayer
  └── No → WebView
```

### 2. `playWithExoPlayer(url)` — Inicialización

1. Resetear contadores de buffering y stall
2. `audioOptimizer.requestAudioFocus()`
3. Leer calidad de `VideoQualityManager`:
   - **AUTO** → max 3000 kbps, 1280×720
   - **420p** → max 1200 kbps, 854×480
   - **720p** → max 2200 kbps, 1280×720
   - **1080p** → max 3500 kbps, 1920×1080
4. `BufferOptimizer.createOptimalLoadControl()`
5. `DefaultTrackSelector` con audio preferido + bitrate cap
6. `OkHttpDataSource.Factory` (SSL permisivo, connect 8s, read 20s)
7. `HlsMediaSource.Factory` o `ProgressiveMediaSource.Factory`
8. Posición: restaurada desde SharedPreferences si > 500ms
9. `setupExoPlayerAutoNext()` — listener de estados
10. `startTimeout()` — timeout adaptivo (18s–65s)
11. `startProgressAutoSave()` — cada 8–10s

### 3. Manejo de Estados (ExoPlayer)

| Estado | Acción |
|--------|--------|
| `STATE_BUFFERING` | Registra inicio. Cuenta eventos en ventana 20s. Si ≥2 → fallback L1. Programa check de buffering largo (8s). |
| `STATE_READY` | Cancela check largo. Calcula duración buffering. Inicia stall monitor + end checker. |
| `STATE_ENDED` | Detiene stall monitor. Marca visto. Auto-next. |
| `onPlayerError` | Fallback a WebView o siguiente servidor. |
| `onIsPlayingChanged` | Inicia/detiene stall monitor. Actualiza ícono. |

## Configuración de Buffers (BufferOptimizer.java)

| Parámetro | Valor | Descripción |
|-----------|-------|-------------|
| `MIN_BUFFER_MS` | 5 000 ms | Buffer mínimo antes de reproducir |
| `MAX_BUFFER_MS` | 30 000 ms | Buffer máximo |
| `BUFFER_FOR_PLAYBACK_MS` | 2 500 ms | Buffer para iniciar playback |
| `BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS` | 4 000 ms | Buffer para reanudar tras rebuffer |
| `BACK_BUFFER_MS` | 15 000 ms | Buffer hacia atrás para seek |
| `setPrioritizeTimeOverSizeThresholds` | `true` | Prioriza tiempo sobre tamaño |
| `setTargetBufferBytes` | `-1` | Auto (ExoPlayer escala según pistas) |

## Mecanismos de Estabilidad

| Mecanismo | Descripción |
|-----------|-------------|
| **Fallback L1** | ≥2 buffereos en 20s → `setMaxVideoBitrate(1_500_000)` |
| **Fallback L2** | ≥4 buffereos o >8s continuo → `setForceLowestBitrate(true)`, max 900 kbps |
| **Stall Monitor** | Cada 2s verifica avance ≥ 80ms en 5s. Si stall → seek + fallback. |
| **Long Buffering** | 8s → fallback. 16s + L2 → cambiar servidor. |
| **Timeout Adaptivo** | 18s–65s según servidor (mayor para Moon/Filemoon/HLS). |
| **Server Retry** | `tryNextServer()` prioriza HLS → language-match → primero disponible. |
| **ExoPlayer → WebView** | `fallbackToWebView()` si ExoPlayer falla. |
| **WebView → Next Server** | `onServerLoadFailed()` si WebView falla. |

## Auto-detection de Calidad (VideoQualityManager)

| Conexión | Calidad |
|----------|---------|
| WiFi | 1080p |
| 4G/5G | 720p |
| 3G | 420p |
| Sin conexión | 420p |

## Persistencia de Progreso

Tres mecanismos concurrentes:

1. **Auto-save** (`startProgressAutoSave`): cada 8–10s escribe a SharedPreferences si está reproduciendo.
2. **Snapshot** (`saveCurrentProgressSnapshot`): en `onPause()`, `onStop()`, `persistProgressAndFinish()`. Escribe a SharedPreferences + Room.
3. **Cloud sync** (`syncCloudPlaybackProgress`): solo en pause/destroy/back. Debounce 15s. Firestore vía SyncManager.

## Diferencias con cambios posteriores que rompieron el playback

| Commit `50703cd` (funciona) | Commits posteriores (lags) |
|-----------------------------|---------------------------|
| Sin `PlaybackState.java` | `PlaybackState` con `AtomicInteger` + `activeCount` |
| Room writes sincrónicas | `Bridge deferred` difería writes condicionalmente |
| `ContinueWatchingTracker` sin guard | Check `shouldHoldBackgroundWork()` antes de HTTP/Room |
| Scan intervals: pendientes 60s, watched 60s | Pendientes 120s, watched 300s |
| Sin `onEpisodeDetailResumed/Paused` | Lifecycle hooks en PlaybackState |

**Por qué funcionaba sin esos cambios**: el decoder software `c2.android.av1-dav1d` no necesita contención de hilos. Las writes a SharedPreferences (`.apply()`) son asíncronas y no bloquean. El fallback L1/L2 existente ya manejaba el buffering real bajando bitrate automáticamente.

## Reglas para cambios futuros

1. **No agregar `AtomicInteger` / `synchronized`** para tracking de playback — el decoder no necesita contención.
2. **No diferir writes a Room** durante playback — las writes sincrónicas en este commit no causan lag.
3. **Si agregas background work**, usa el fallback L1/L2 existente como defensa, no un semáforo nuevo.
4. **Buffers que se pueden tocar** (solo mejora, no fix de lag): `BACK_BUFFER_MS` → 0, `MAX_BUFFER_MS` → 15000.
5. **El verdadero fix** para AV1 en dispositivos lentos es **quality cap forzado a 720p** desde el inicio, no esperar que ExoPlayer haga fallback tras 20s de buffering.
