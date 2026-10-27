# Rendimiento de Inicio — 26 de octubre de 2026

## Alcance y referencia

Se reconstruyó la referencia desde el código local del día, incluyendo los cambios
de Perfil que ya estaban en el árbol de trabajo. No se usaron cifras de sesiones
anteriores ni el log pegado como referencia cuantitativa de esta intervención.

Dispositivo: Redmi Note 9 Pro, Android/MIUI, sesión existente conservada.
Las actualizaciones se instalaron con `adb install -r -t`, tras comprobar que el
certificado de la referencia coincidía con el instalado. No se desinstaló la app
ni se borraron datos. No se publicó una versión.

## Cambios

- `HomeContinueWatchingRepository` prepara tarjetas en un trabajador: lee Room,
  conserva la lectura de historial antiguo, filtra vistos/descartados, resuelve
  identidades y calcula insignias antes de publicar una lista separada de los datos persistidos.
- `HomeSnapshotLoader` permite una preparación simultánea y agrupa solicitudes
  pendientes. Descarta respuestas anteriores a una nueva solicitud, a ocultar
  la pantalla, a limpiar la lista o a destruir la vista. Se valida también la cuenta al aplicar.
- Se conservan la prioridad del episodio parcialmente visto, el retorno a un
  episodio anterior por reproducción reciente, el arte y la duración al fusionar
  duplicados, y la separación del progreso entre episodios.
- Preparar las tarjetas deja de guardar progreso, duración e historial. Los getters
  habituales conservan su comportamiento; Home usa sus variantes de lectura.
  Migración, reproducción y sincronización conservan sus escrituras.
- La sincronización de reproducción evita reconstruir proyecciones por recibir
  documentos idénticos. Los cambios de seguimiento/insignias invalidan las
  proyecciones aunque gane el progreso local; las eliminaciones también cuentan.
- Una restauración de preferencias reutiliza las listas ya leídas en lugar de
  consultar varias veces el mismo historial y las mismas tarjetas.
- WebView usa el arranque asíncrono de AndroidX WebKit 1.16.0. Se elimina el
  WebView temporal creado y destruido por la precarga anterior. El proveedor aún
  puede ejecutar parte del arranque en el hilo principal; el tiempo total registrado
  incluye trabajo en segundo plano y no equivale a tiempo de bloqueo de interfaz.

Referencias de la API: [inicio asíncrono de WebView](https://developer.android.com/develop/ui/views/layout/webapps/optimize-webview-startup)
y [WebViewCompat](https://developer.android.com/reference/androidx/webkit/WebViewCompat).

## Protocolo de comparación

Ambas APK usan `benchmark`: optimizaciones de release, mismo paquete y firma debug.
Se aplica `cmd package compile -m verify -f`, se conserva la caché de shaders,
se realiza un arranque de calentamiento sin contabilizar y luego cinco arranques
de proceso en frío. Cada captura espera diez segundos después de `am start -W`.
Se guardan Logcat, `gfxinfo framestats`, memoria, actividad activa, batería y estado térmico.

`scripts/measure-home-startup.ps1` reproduce la captura;
`scripts/summarize-home-startup.py` calcula los resúmenes. Las carpetas válidas de
esta comparación son `baseline-final` y `optimized-final-v2` bajo
`C:\Users\HP VICTUS\.codex\tmp\anime-perf-2026-10-26`.

Los percentiles de gfxinfo son valores de intervalos de su histograma. La cifra
de una tanda es la mediana de los percentiles de sus cinco ejecuciones, no un
percentil calculado sobre todos los frames juntos. El porcentaje de frames tardíos
sí pondera el total de frames capturados. Los datos globales mezclan Splash e Inicio;
se informa también la ventana de MainActivity por separado. `am start -W` mide
Splash, no el tiempo hasta tener todo Inicio utilizable.

Se rechazó instalar el paquete adicional de Macrobenchmark por una restricción
de MIUI. No hay un Macrobenchmark aprobado ni trazas Perfetto de esa prueba.
Las pruebas instrumentadas propias de la app usan su paquete de pruebas existente.
La primera captura tuvo un error en el filtro temporal de Logcat y se excluyó.
Las tandas exploratorias sin calentamiento tampoco se usan como comparación final.

## Resultados de la comparación final

Cinco ejecuciones medidas por APK, después de un calentamiento por tanda:

| Métrica | Referencia del día | Versión modificada |
| --- | ---: | ---: |
| P95 de MainActivity, mediana de la tanda | 200 ms | 97 ms |
| P99 de MainActivity, mediana de la tanda | 200 ms | 200 ms |
| Frames tardíos de MainActivity, ponderados | 18,68 % (34/182) | 15,41 % (43/279) |
| P95 global de Splash + Inicio, mediana de la tanda | 150 ms | 53 ms |
| Frames tardíos globales, ponderados | 10,81 % | 13,98 % |
| `am start -W` hasta Splash, mediana | 337 ms | 324 ms |
| PSS del proceso, mediana | 259.049 KB | 252.708 KB |
| Recolecciones GC registradas, mediana | 4 | 1 |
| Refrescos iniciales de caché, mediana | 3 | 3 |

La nueva preparación de las cinco tarjetas tarda 46–249 ms en segundo plano.
La aplicación de la lista tarda 0–12 ms en el hilo principal. Estos tiempos no
incluyen el layout y dibujo posteriores, que siguen reflejados en gfxinfo.
En todos los arranques medidos MainActivity quedó activa y no se registró una
excepción fatal del proceso.

Los resultados apoyan una mejora localizada de Inicio: baja su P95 y la fracción
de frames tardíos de esa ventana. No demuestran una mejora general del arranque:
el P99 permanece igual y la fracción global de frames tardíos sube. El cambio de
`am start -W` es pequeño y no se considera una mejora sustancial. El número de
frames de MainActivity también cambia al dejar de bloquear su animación; se
comparan proporciones, además de duraciones, en lugar de solo contar frames malos.

La temperatura de batería pasó de 37,0 a 37,4 °C en la referencia y de 37,4 a
37,9 °C en la versión modificada; el estado térmico reportado fue 0 en ambas.
El equipo estaba cargando. No se fijaron frecuencias de CPU/GPU. Estas condiciones,
las peticiones asíncronas y el tamaño de muestra limitan las conclusiones. El
porcentaje global requiere una traza separada de Splash para atribuir su variación.

Los aproximadamente 200 ms del P99 y las tres reconstrucciones iniciales de caché
siguen siendo puntos de investigación. La reducción observada de GC/PSS no es
una prueba de ausencia de fugas ni una garantía de menor consumo en otras sesiones.

## Validación

Comando de compilación y pruebas:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleBenchmark :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
```

Las pruebas de controlador cubren solicitudes simultáneas, respuestas antiguas,
ocultar/reabrir, destrucción, invalidación por acciones locales y recuperación
de errores. Las de selección cubren reanudación, sucesores y duplicados entre
proveedores. Las de seguimiento comprueban que un estado duplicado tiene la
misma representación y que consumir una insignia cambia la proyección.

Las pruebas en dispositivo verifican que preparar tarjetas no escriba preferencias
de progreso/historial, que el hilo principal rechace la preparación y que Inicio
siga disponible después de alternar pestañas y recrear la actividad.

Resultado: **802 pruebas JVM aprobadas**, sin errores ni omisiones, y **cuatro
pruebas en el Redmi aprobadas**. Una de estas últimas suministra en memoria un
episodio y un historial antiguo con progreso deliberadamente diferente: Room
prevalece sin insertar ni modificar ese caso de prueba en los datos del usuario.

El primer intento de navegación mediante ActivityScenario no avanzó y se
interrumpió. La prueba final inicia MainActivity mediante el shell de UiAutomation
y espera su estado RESUMED, evitando la espera previa de inactividad del primer
mecanismo. Esa ejecución completó las cuatro pruebas en aproximadamente siete segundos.

## Límites

Esta intervención mide arranque y carga inicial con los datos existentes de una
sesión. No representa el primer acceso sin caché, redes lentas, otra cuenta,
otros teléfonos, reproducción completa ni una comprobación de sincronización
entre dos dispositivos. Una comparación corta no demuestra por sí sola una
mejora general de fluidez o ausencia de fugas de memoria.
