# Continuar viendo: orden por actividad, sin posiciones fijas

Fecha: 18 de noviembre de 2026, El Salvador.

Se corrigió la conservación de las fechas usadas para ordenar la fila. Un estreno puede entrar al inicio y una reproducción posterior puede desplazarlo, independientemente del tag «Nuevo».

| Acción | Orden de ejemplo |
| --- | --- |
| Se detecta un episodio nuevo de A | A, B, C |
| Se continúa B después | B, A, C |
| Se detecta un episodio nuevo de D | D, B, A, C |
| Se continúa C después | C, D, B, A |

**Causa corregida**

El comparador ya consideraba la fecha más reciente entre reproducción y estreno. Sin embargo, la selección de tarjetas y otras rutas de guardado podían asignar la hora actual a un estreno cuya fecha faltaba o renovar la fecha de uno ya detectado. Una tarjeta con tag «Nuevo» podía volver al principio al preparar la lista.

Los formatos de sincronización anteriores no incluyen la fecha del estreno directamente en la tarjeta. El seguimiento por episodio sí conserva esa fecha en su JSON. Ahora se recupera desde ese estado existente, sin añadir columnas a Room ni exigir cambios del backend.

**Cambios aplicados**

- `WatchTrackingSnapshot` y `WatchTrackingRepository` exponen las fechas originales del estreno y de última reproducción desde su proyección ya cargada. La fecha del estreno permanece disponible aunque su tag se haya consumido o vencido.
- `HomeContinueWatchingRepository` recupera la fecha original antes de seleccionar tarjetas y aprovecha la última reproducción registrada antes de ordenarlas.
- `ContinueWatchingSelection.compareActivity()` concentra el orden por `max(última reproducción, detección original del estreno)`, de mayor a menor. No utiliza el booleano del tag como prioridad.
- La selección, el puente de historial y el rastreador dejan de inventar o renovar fechas de estreno durante lecturas y reconciliaciones repetidas.
- `EpisodeProgressSnapshot` conserva la fecha del estreno al capturar y guardar progreso, mientras registra la fecha de reproducción nueva.
- La persistencia conserva una fecha existente cuando una escritura del mismo episodio no la trae. La resolución de conflictos conserva la primera fecha conocida del mismo episodio cuando gana una copia de nube anterior.
- La fecha de estreno de un episodio no se transfiere a otro episodio al combinar duplicados.

Se conservan las reglas de selección del episodio parcialmente visto, exclusión de vistos/completados/descartados y deduplicación por anime. El tag mantiene sus reglas actuales: umbral de 15 segundos de progreso guardado, consumo del evento y vigencia de 24 horas. Quitar el tag no genera una actividad nueva ni impone una posición.

**Verificación final**

- Suite JVM: 1.043 pruebas registradas, 0 fallos, 0 errores y 6 omitidas.
- Diez pruebas JVM nuevas cubren alternancia entre estrenos y reproducciones, independencia del tag, fechas desconocidas, duplicados, sincronización de formatos anteriores y conservación de la fecha al guardar progreso.
- Emulador Android API 35: 13 pruebas instrumentadas pasaron, incluida una nueva secuencia de estrenos/reproducciones y lecturas repetidas sobre el repositorio de Inicio. También pasaron las regresiones de notificaciones, persistencia y Recientes.
- `:app:lintDebug`: completado sin errores; permanecen advertencias del proyecto.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` y `:app:assembleRelease`: completados. Release incluye minificación R8 y la configuración de firma existente.
- `git diff --check`: sin errores.

Resultados JVM: `app/build/test-results/testDebugUnitTest/`. Ejecución instrumentada: `app/build/reports/continue-activity-order/emulator-instrumentation.txt`.

APK release: `app/build/outputs/apk/release/app-release.apk`. APK debug: `app/build/outputs/apk/debug/app-debug.apk`. Se conserva la versión configurada 1.0.1, código 13.

**Límites y entrega**

La secuencia de orden se comprobó con datos de prueba en memoria y almacenamiento del emulador. No se probó una reproducción física con una cuenta real ni una sincronización real entre dispositivos. Los cambios quedaron locales, sin instalación en el teléfono, publicación, commit ni push. Se preservó el trabajo previo del proyecto, incluida la corrección de precarga y notificaciones.
