# Corrección del overlay de reproducción — 3 de noviembre de 2026

## Resultado

Se corrigió la espera innecesaria de «Probando servidor» confirmada en la [revisión anterior](revision-overlay-reproduccion-2026-11-03.md). La comprobación ahora distingue entre **poder mostrar la imagen en la posición restaurada** y **confirmar que el servidor reproduce con avance real**.

En la medición de la APK final en el Redmi, el video estaba listo tras restaurar el progreso a los **5,54 s** y la primera consulta con overlay oculto fue a los **5,79 s**. Antes del cambio, las dos aperturas medidas lo conservaban hasta aproximadamente **10,3 y 10,6 s**, pese a estar reproduciendo en la posición guardada desde **6,2 y 5,4 s**.

Las APK finales están instaladas en ambos teléfonos mediante actualización `-r`, conservando datos y caché. No se cambiaron buffers, códecs, calidad, orden de servidores ni la política de caché. Este resultado corrige el retraso visual comprobado; no demuestra que desaparezca todo el entrecortado de los primeros 30 s.

## Implementación

- `EpisodeWebViewSetupHelper`: comprobación pasiva cada **250 ms**, limitada a los primeros **12 s** del arranque. Usa la compuerta JavaScript existente y conserva su exclusión de evaluaciones en vuelo. Después vuelve a los intervalos habituales. Los intentos de autoplay conservan su cadencia y presupuesto originales; las lecturas rápidas no envían toques ni `play()` y no consumen esos intentos.
- `WebPlayerScriptProvider`: nueva lectura de imagen presentada mediante `requestVideoFrameCallback`, con respaldo de contadores de frames cuando esa API no está disponible. Comprueba datos de video, pausa, fin y seek; una imagen previa a un salto de posición no basta para revelar el video. Solo mantiene una solicitud de frame pendiente por elemento, sin bucle de frames permanente.
- `EpisodePlaybackState`: bootstrap y sonda comparten la evidencia de avance. Cada nueva superficie web reinicia esa prueba y captura la posición esperada. No se confirma el inicio con los segundos iniciales de un video que todavía debe restaurarse a otro minuto.
- `EpisodeWebPlaybackProbeCallback` / `WebPlaybackProbeController`: la sonda entrega sus muestras a esa misma prueba de avance. Se mantienen sus validaciones de cancelación, generación, foreground y pausa.
- `EpisodeServerUiCoordinator`: el éxito revela inmediatamente el reproductor. Ya no vuelve a poner el overlay visible ni añade otros 300 ms de espera. Repetir la notificación de éxito no vuelve a tapar la imagen.
- `EpisodeDetailActivity`: únicamente enlaza las notificaciones de imagen lista y revelado con el gestor visual existente; la lógica permanece en los componentes del reproductor.

La restauración de progreso conserva su inicialización diferida. Cuando el episodio no tiene progreso guardado, la preparación inicial del audio se programa de inmediato para evitar que llegue después del revelado rápido.

Los iframes opacos mantienen la política de superficie disponible **sin reproducción confirmada**. Mostrarla no guarda un falso éxito de servidor.

## Comparación en el Redmi

Mismo episodio y servidor: **Kanata kara, episodio 5**, HLS (Japonés Subtitulado). Se conservó la caché en todas las aperturas. El progreso avanzó normalmente entre pruebas, por lo que no se presentan como un benchmark de red ni de FPS.

| Apertura | Video listo tras restauración | Primera consulta con overlay oculto | Diferencia entre esas lecturas |
| --- | ---: | ---: | ---: |
| Antes, 1 | 6,19 s | 10,27 s | 4,08 s |
| Antes, 2 | 5,40 s | 10,58 s | 5,18 s |
| Corrección, 1 | 4,57 s | 5,42 s | 0,85 s |
| Corrección, 2 | 3,04 s | 3,37 s | 0,33 s |
| APK final | 5,54 s | 5,79 s | 0,25 s |

Se leyeron contadores y posición del video mediante CDP, junto con la visibilidad del overlay en la jerarquía nativa y capturas de pantalla. Las diferencias son entre lecturas muestreadas, no el instante exacto de presentación y ocultación. En la APK final la consulta que corroboró `GONE` terminó a los 6,03 s; por ello no se afirma una latencia exacta de 250 ms.

La captura `redmi-after-2` no entró al reproductor porque el toque coincidió con la transición de vuelta a Inicio; se descartó. En `redmi-final` falló una consulta ADB posterior a la muestra de 16,8 s. La ventana inicial con frames, restauración y overlay oculto quedó capturada antes de ese fallo; CDP y capturas siguieron disponibles. No se atribuye ese error de diagnóstico a la app.

## Comprobación en la release del Honor

**HONOR 400 P / LGN-NX3, Android 16/API 36**, release no debuggable. Entrada normal desde «Continuar viendo» a **Akujiki Reijou to Kyouketsu Koushaku, episodio 2**, con el servidor habitual HLS (Español Latino).

- La APK final pasó de overlay visible a oculto en la consulta de **5,17–5,35 s** desde la entrada al episodio; las capturas posteriores muestran video.
- En la comprobación funcional de esta corrección se pausó poco después del arranque: el contador permaneció en **04:16** durante la espera y después de ir a segundo plano y volver.
- La reanudación manual mostró el icono de pausa y posición **04:22**, con imagen de video visible. Las capturas con controles ocultos no se utilizan como lectura del contador.
- No se cuenta como validación la posterior secuencia automatizada de Recientes que terminó en otra pantalla de la app. No se afirma con esa secuencia que toda reanudación automática de cualquier fuente esté comprobada.

La pausa/reanudación funcional se comprobó antes del último ajuste de programación inicial sin progreso; la APK final volvió a comprobarse en carga y revelado con progreso conservado. Las regresiones de pausa, cambio de intento y callbacks tardíos también están cubiertas por la suite JVM.

La release no expone DevTools: la medición directa del desfase entre frames y overlay procede del Redmi debug. La comprobación del Honor valida la variante release, pero no proporciona una cifra de latencia de decodificación equivalente.

## Validación

```text
gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:lintDebug --offline --console=plain
```

- Build final: `BUILD SUCCESSFUL`, **1 min 24 s**.
- JVM: **975 casos; 969 aprobados, 6 omitidos, 0 fallos y 0 errores**. Ocho casos nuevos comprueban revelado sin falso éxito, restauración, evidencia compartida, rechazo de frames tardíos/pausados, presupuesto y cadencia de autoplay, vuelta al intervalo normal e idempotencia visual.
- JavaScript: **36 comprobaciones aprobadas**, ejecutando las cadenas reales de producción compiladas con fixtures de frame, seek, pausa, fin, contadores de respaldo, reproductor alternativo e iframe opaco.
- Android: **6 pruebas aprobadas** en el Redmi: superficies y eventos del reproductor, navegación y cancelación real del extractor contra un servidor local.
- Lint debug: **0 errores, 875 advertencias**; mismo total que la validación anterior. No se atribuyen esas advertencias a esta corrección.
- `git diff --check`: sin errores de espacios.

## APK y evidencia

| Artefacto | SHA-256 |
| --- | --- |
| `app/build/outputs/apk/release/app-release.apk`, instalado en Honor | `f0b5f56ec1139a998b19ca753c5d8460bceed2962a5add32344b161f930c2627` |
| `app/build/outputs/apk/debug/app-debug.apk`, instalado en Redmi | `76a994e86e7d8946c19ec64781ee2399d216e9414c80797e62d731eb7c048850` |

La release conserva versión 1.0.1/código 13 y el certificado de la entrega previa. El APK anterior en `app/release/app-release.apk` se conserva sin sobrescribir. No se creó commit ni se publicó código.

Evidencia: `C:\Users\HP VICTUS\.codex\visualizations\2026\11\02\01a1999f-8353-7321-8120-3b107c4f0cf2\overlay-fix-2026-11-03`: hashes de fuentes anteriores, APK de referencia, log de build, resultados JVM/Android/JavaScript, capturas, jerarquías y series temporales.

## Límites

La mejora está comprobada en los arranques HLS indicados. No se recorrieron todos los proveedores ni se hizo una medición directa de frames en la release del Honor. El entrecortado inicial y la hipótesis de caché siguen siendo un diagnóstico separado; no se consideran resueltos por esta corrección visual.
