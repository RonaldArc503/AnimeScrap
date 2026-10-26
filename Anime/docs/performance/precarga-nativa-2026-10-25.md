# Fase 6: preferencia efectiva de precarga nativa

La preferencia de precarga ahora interviene en el LoadControl que crea el motor
nativo. Antes sólo se guardaba en Ajustes: el motor siempre recibía la misma
política automática. Se conserva el valor por defecto de 10 MB y el rango 5–50 MB.
Esta entrega continúa sobre la fase 5 sin publicar ni hacer commit de los cambios.

## Comportamiento implementado

[NativeBufferPolicy](../../app/src/main/java/com/example/anime/video/NativeBufferPolicy.java)
es una copia inmutable de las preferencias para cada nueva reproducción nativa.
[VideoQualityManager](../../app/src/main/java/com/example/anime/video/VideoQualityManager.java)
comparte la lectura y escritura de esos valores con Ajustes y limita tamaños
fuera de rango, incluidos valores extremos de preferencias antiguas.

[BufferOptimizer](../../app/src/main/java/com/example/anime/utils/BufferOptimizer.java)
consume la política al crear el LoadControl desde
[EpisodePlaybackEngineCoordinator](../../app/src/main/java/com/example/anime/player/EpisodePlaybackEngineCoordinator.java).
El registro de diagnóstico se emite con la política realmente creada, en lugar
de anunciar parámetros fijos desde la actividad antes de crear el motor.

| Parámetro | Precarga desactivada | Precarga activada |
|---|---:|---:|
| Búfer mínimo | 2500 ms | 2500 ms |
| Umbral de inicio/seek | 1000 ms | 1000 ms |
| Umbral tras agotamiento de búfer | 2000 ms | 2000 ms |
| Máximo temporal de carga anticipada | 2500 ms | 25000 ms |
| Objetivo en bytes | Automático de Media3 | Valor elegido × 1024 × 1024 |
| Búfer previo para retroceder | 10000 ms | 10000 ms |
| Prioridad temporal | Activada | Activada |

Se verificó que la dependencia resuelta es Media3 **1.3.1**, incluida su fuente
local. En esa versión la prioridad temporal protege el mínimo; una vez cubierto,
alcanzar el objetivo de bytes detiene la carga adicional. También mantiene los
umbrales temporales de inicio y recuperación aunque el objetivo en bytes ya
esté lleno. Véase el [LoadControl oficial de esa versión](https://github.com/androidx/media/blob/1.3.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/DefaultLoadControl.java).

El margen máximo de 25 segundos se conserva como protección. Por ello elegir
50 MB no obliga a anticipar exactamente 50 MB: puede alcanzarse antes ese margen
temporal. La reserva mínima prevalece sobre un objetivo pequeño en vídeos de
bitrate alto. Los bytes contabilizados por el allocator incluyen datos retenidos
para retroceder; no equivalen exactamente a bytes futuros descargados.
Tampoco limitan toda la memoria, el tráfico de red o los buffers del decodificador.
Se mantiene la etiqueta MB existente; la conversión interna utiliza unidades de
1024² bytes.

Las preferencias se leen al crear el motor. Guardar un cambio no instala un
listener que libere, reinicie o reconfigure una reproducción activa. Se mantiene
la selección de calidad y el código existente de restauración de posición.

[Ajustes](../../app/src/main/java/com/example/anime/ui/settings/SettingsActivity.java)
usa el texto «Precarga adicional nativa», explica la reserva mínima y el alcance
en WebView. El tamaño se presenta como objetivo y se indica que el cambio se
aplica al volver a abrir la reproducción. El slider también queda deshabilitado
al abrir Ajustes cuando la precarga ya estaba apagada, además de al tocar el
interruptor. Los textos nuevos se encuentran en recursos de strings.

WebView conserva el búfer que controla su proveedor. No se convirtió el valor
de MB en una promesa de precarga para los iframes externos.

## Validación

Dispositivo: HONOR LGN-NX3, Android 16, 720 × 1610, conectado por ADB inalámbrico.
El teléfono se reconectó antes de ejecutar las pruebas. No se apagó su conexión
de red para simular cortes.

- **769 unitarias**, cero fallos, errores u omitidas. Tres nuevas cubren reserva
  sin precarga, objetivos activados y valores fuera de rango.
- `assembleDebug`, `assembleDebugAndroidTest` y `assembleBenchmark` aprobados en
  la ejecución final, junto con las unitarias.
- **16 pruebas instrumentadas aprobadas en 79,782 s**: seis de esta fase y diez
  de regresión de la fase 5. Estas últimas vuelven a cubrir lifecycle nativo/Web,
  pausas explícitas, foco nativo, rotación, imagen larga, posición y Manga oculta.
- El allocator real de Media3 se llenó hasta los objetivos de 5, 10 y 50 MB. Se
  verificaron sus decisiones de carga y los umbrales exactos de 1000/2000 ms,
  conservados incluso al alcanzar el objetivo de bytes.
- Se verificaron preferencias persistidas, extremos del slider, recreación de
  Ajustes, estado deshabilitado y ausencia de mutación de un LoadControl existente
  al cambiar las preferencias que utilizará el siguiente.

Para comprobar el motor real se añadió una actividad **sólo debug**, no exportada,
que usa el coordinador de producción sin guardar progreso personal. Un servidor
temporal en `127.0.0.1:8876`, accesible por `adb reverse`, sirvió vídeo propio H.264
de 640 × 360, 45 segundos y unos 15,93 Mbps. Se controlaron velocidad y pausas
desde ese servidor; no se alteró el cliente ni el proveedor de producción.
El archivo de aproximadamente 90 MB queda en la evidencia local, fuera del APK.

Con la reproducción pausada después de iniciar y la carga estabilizada, se
registró `getTotalBufferedDuration()`:

| Preferencia | Duración de búfer observada |
|---|---:|
| Desactivada | 2603 ms |
| Activada, 5 MB | 2577 ms |
| Activada, 10 MB | 5292 ms |
| Activada, 50 MB | 25339 ms |

Es una muestra funcional por valor en un vídeo de bitrate alto, no una media de
rendimiento. El objetivo de 5 MB queda cerca de la reserva mínima en este vídeo;
la diferencia con desactivado no demuestra mejora ni regresión. El valor de
50 MB alcanza el margen temporal y puede sobrepasarlo ligeramente por muestras
y bloques de carga. No son mediciones de tráfico descargado, PSS, FPS ni tiempo
hasta el primer cuadro.

El mismo motor inició, agotó su reserva durante una interrupción controlada,
recuperó reproducción y buscó hasta el segundo 32 con precarga activada y
desactivada. Cambiar preferencias mantuvo la instancia y posición del reproductor
activo. El vídeo HTML real en WebView siguió avanzando al cambiar las preferencias
nativas, sin crear ExoPlayer. La calidad observada del fixture siguió siendo
640 × 360; esto no sustituye una matriz adaptativa HLS con múltiples calidades.

Los intentos intermedios se conservan como fallidos: se corrigieron supuestos de
las pruebas sobre la histéresis inicial de carga, latencia al confirmar una pausa
y estabilidad de la muestra de búfer. No se cuentan esos intentos como aprobados
ni se cambió la política de producción para satisfacer esas suposiciones.

Las pruebas guardan y restauran las dos preferencias de precarga, sin borrar
otras. Al comenzar no existían sus claves; al terminar continuaban ausentes,
con los valores efectivos por defecto. La revisión de Ajustes en el APK
optimizado comprobó 10 MB, precarga activada, slider habilitado y explicación
del alcance web. No se cambió la preferencia personal durante esa revisión.

## Lint y límites pendientes

Lint **no aprueba**: 73 errores y 834 advertencias, frente a 80 y 838 de la fase 5.
La comparación de los XML, ignorando desplazamientos de línea, no muestra errores
nuevos. La anotación `UnstableApi` del helper Media3 resuelve sus siete errores
de opt-in; sustituir textos por recursos reduce avisos de texto literal. Se añade
un aviso `SetJavaScriptEnabled` en la actividad debug que ejecuta el fixture Web.
No se añadió una baseline ni supresión global.

Quedan para la fase 7 los errores Lint restantes y la matriz integral: otros
dispositivos/TV, todos los proveedores, calidades adaptativas, sincronización y
condiciones de red prolongadas. No se afirma que la precarga adicional elimine
todos los cortes ni que haga más rápida toda la aplicación. El búfer pequeño
puede reducir la tolerancia a cortes largos, según bitrate y red; los umbrales
de inicio y recuperación se conservaron para limitar el cambio.

## Evidencia local

`C:\Users\HP VICTUS\.codex\visualizations\2026\10\24\01a16f5d-fa71-7532-839d-47161d778530\phase6`

- `before-source.zip`, `before-hashes.json`, `baseline.apk`: referencia al comenzar.
- `DefaultLoadControl-1.3.1.java` y `device-build-final.log`: fuente local y
  dependencia resuelta, además de la compilación del fixture.
- `final-build.log`, `final-device-tests.log`, `final-lint-benchmark-build.log`,
  `lint-results-debug.xml`, `lint-comparison.json`, `validation.json`.
- `controlled_server.py`, `controlled-video.mp4` y `controlled-http.jsonl`:
  origen y condiciones del recorrido controlado.
- `settings-final-preload.png`, `settings-optimized-result.json`,
  `installed-receipt.json`, `final-manga-visible.png` y `source-comparison.json`:
  revisión visual, APK instalado y alcance frente a la copia previa.

APK final optimizado: `final.apk`, SHA-256
`e1b8751779aa7af27ea40b7fa78bbee8022d503bfade8646d9063239e234801f`.
La instalación usa `adb install -r`, firma compatible y conserva la sesión y los
datos. Al terminar se deja la app abierta en Manga, con la rotación original.
El servidor de pruebas y su `adb reverse` se retiran tras la validación.
No se hacen commit, push, publicación ni cambios de reglas/esquema Firebase.

El siguiente bloque es la **fase 7: resolver Lint y ampliar la regresión integral**.
