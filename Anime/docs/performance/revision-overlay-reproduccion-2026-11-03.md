# Revisión de «Probando servidor» — 3 de noviembre de 2026

## Resultado

**Problema confirmado:** en las pruebas del Redmi, el video ya decodificaba frames y avanzaba en la posición restaurada mientras el overlay nativo `loadingOverlay` seguía visible. No se trataba únicamente de que el proveedor tardase en iniciar: la app continuaba tapando reproducción que ya estaba en marcha.

La comprobación más estricta de arranque incorporada en la entrega anterior contribuye al retraso. Exigir avance real protege contra falsos positivos, pero esa confirmación sigue acoplada al retiro del overlay y utiliza intervalos largos. Esta demora visual no quedó cubierta por las pruebas de corrección anteriores.

Esta revisión es de análisis: no se modificó `app/src`, no se instaló otro APK y no se borraron caché ni datos. Solo se añadió este reporte y se guardó evidencia fuera del proyecto. Las reproducciones actualizaron el progreso por el funcionamiento normal de la app.

## Prueba en dispositivos

Se verificó que ambos APK instalados coinciden con los compilados en la entrega anterior:

| Dispositivo | Variante | SHA-256 |
| --- | --- | --- |
| HONOR 400 P / LGN-NX3, Android 16 | Release 1.0.1/código 13, sin debuggable | `6b46105f2fc8b9120f6adf17ee39f08153b1d4424b78c385b5354455cddf8729` |
| Redmi Note 9 Pro, Android 12 | Debug 1.0.1/código 13 | `d2f5983733527cfe9f3680d8e99ef748ccab7cbd8d9453e0ca627b46151cb51e` |

También se compararon los hashes de los **830 archivos de `app/src`** con el snapshot de validación anterior: no hay diferencias.

### Redmi: coincidencia temporal de video y overlay

Entrada normal desde «Continuar viendo»: **Kanata kara, episodio 5**, HLS (Japonés Subtitulado). Se hicieron dos aperturas, conservando la caché. Los tiempos se cuentan desde el toque de entrada al episodio.

Se leyeron contadores reales del elemento de video mediante CDP, sin modificar DOM, reproducción ni configuración. En paralelo se consultó la jerarquía nativa y se tomaron capturas de pantalla. Así se comprobó que `loadingOverlay` conservaba visibilidad `VISIBLE` mientras aumentaban posición y frames decodificados.

| Observación | Apertura 1 | Apertura 2 |
| --- | ---: | ---: |
| Primer video observado con frames decodificados y sin pausa | 4,11 s | 2,78 s |
| Video listo tras restaurar la posición, sin seek ni pausa | 6,19 s | 5,40 s |
| Última consulta con overlay visible | 9,63–9,77 s | 9,94–10,07 s |
| Primera consulta con overlay oculto (`GONE`) | 10,27–10,43 s | 10,58–10,74 s |

En la primera apertura, la posición avanzó de **178,75 s a 182,33 s** y los frames decodificados de **19 a 105** entre aproximadamente 6,19 s y 9,81 s. La captura tomada entre 8,41 y 8,83 s todavía muestra «Probando: HLS (Japonés Subtitulado)…» sobre fondo negro.

En la segunda apertura, la posición restaurada volvió a avanzar desde unos 273,72 s; a los 9,89 s ya estaba en 278,00 s con 120 frames decodificados y el overlay seguía visible en la consulta nativa inmediatamente posterior.

**Conclusión práctica:** en estas dos aperturas hubo aproximadamente **4–5 s de espera visual adicional después de que la reproducción ya estaba lista en la posición guardada**. Los primeros frames previos al seek no se usan para exigir un revelado inmediato: hacerlo podría mostrar el comienzo del episodio antes de restaurar el progreso.

Las consultas son instrumentadas y muestreadas; sus tiempos se presentan como ventanas, no como una medición exacta de cada transición ni como un benchmark sin sobrecarga.

### Honor: comprobación de la release

Se abrió desde «Continuar viendo» **Akujiki Reijou to Kyouketsu Koushaku, episodio 2**, conservando el servidor habitual. El overlay permanecía visible en la consulta de 5,47–5,57 s y estaba oculto en la de 6,08–6,17 s; las capturas posteriores muestran el video.

La release no expone DevTools. Por ello **no se atribuye al Honor una duración exacta de reproducción oculta**: la evidencia directa de frames debajo del overlay procede del Redmi debug. Ambos usan el mismo código de coordinación y se verificó el hash de cada variante.

Ambos teléfonos quedaron de nuevo en Inicio de la app. El forward temporal de CDP fue retirado.

## Causa en el código

1. `WebPlaybackProbeController.java:25,144–151` toma muestras cada **2.400 ms** en modo ultra estable y confirma arranque solo cuando su `WebPlaybackStartTracker` ve avance entre dos muestras.
2. `EpisodeWebViewSetupHelper.java:305–364` mantiene **otro tracker independiente** para el bootstrap. Su intervalo ultra estable es de **2.000 ms**, definido en `EpisodeWebTimingCoordinator.java:36`.
3. Ambos comparten `WebJsExecutionGate`. El intervalo mínimo ultra estable es de **1.200 ms** (`EpisodeWebTimingCoordinator.java:42`). Si no consiguen turno, vuelven a esperar su intervalo completo. Las dos rutas no comparten la muestra de avance, de modo que un turno útil de una ruta no completa la evidencia de la otra.
4. El retiro de la pantalla está ligado a `onServerLoadSuccess()`. `EpisodeServerUiCoordinator.java:181–198` incluso vuelve a establecer `loadingOverlay` como visible y programa el revelado **300 ms después**. Esos 300 ms añaden espera, pero no explican por sí solos los varios segundos medidos.

La espera de dos muestras tiene un propósito correcto. El defecto es usar ese proceso periódico de confirmación como única señal para dejar ver la imagen que ya está reproduciéndose. No hace falta cambiar buffers, códecs, servidores ni borrar caché para abordar este problema.

## Corrección recomendada

- Detectar la primera imagen válida del **intento vigente**, después de completar cualquier restauración de posición. En WebView observable, usar una señal de frame/presentación cuando esté disponible, con una comprobación breve y acotada como respaldo. Mantener las validaciones de generación, superficie, foreground, seek y pausa manual.
- Retirar el overlay en ese punto. Mantener la confirmación del servidor y su preferencia ligada al avance real, para conservar la corrección R1.
- Compartir la evidencia de arranque entre bootstrap y sonda, o dejar una sola ruta responsable de confirmarlo, evitando esperas entre trackers independientes. La detección breve de arranque debe coordinarse con la compuerta; no basta con reducir un `postDelayed` si la compuerta sigue bloqueándolo.
- Hacer que el éxito sea idempotente y no vuelva a cubrir un video ya revelado. Eliminar la espera fija de 300 ms donde ya exista una señal válida de imagen.
- Conservar una política explícita para iframes opacos: mostrar su superficie como disponible no debe contabilizarse como reproducción confirmada.

Antes de entregar esa corrección, comprobar: primer arranque, progreso restaurado, pausa temprana, cambio rápido de servidor y respuesta tardía del intento anterior. En dispositivo, medir conjuntamente primer frame válido tras seek y desaparición del overlay; una prueba que solo verifica avance de contador no cubre este defecto.

## Evidencia y límites

Evidencia local: `C:\Users\HP VICTUS\.codex\visualizations\2026\11\02\01a1999f-8353-7321-8120-3b107c4f0cf2\playback-overlay-2026-11-03`.

Contiene snapshots de APK, lecturas CDP, jerarquías nativas con tiempos, capturas de pantalla y `summary.json`. No se ejecutó una suite de compilación porque no se modificó la app. Esta revisión confirma el retraso del overlay; no resuelve ni reevalúa por completo el entrecortado de los primeros 30 s ni demuestra causalidad de caché.
