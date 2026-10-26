# Diagnóstico y correcciones de arranque por ADB — 2026-10-25

Se reprodujo la carga de Inicio en el Redmi Note 9 Pro (Android 12, API 31).
Se corrigió el trabajo repetido del seguimiento en el hilo principal y la
reconstrucción redundante de preferencias. La primera pantalla sigue tardando
alrededor de 1,1 segundos; estas mediciones no demuestran una mejora global del
arranque ni del porcentaje de frames lentos.

## Hallazgos y cambios

- `WatchTrackingRepository.identity()` deserializaba el JSON completo de cada
  anime en cada búsqueda. `isNew()` volvía a deserializar el estado. Inicio
  repetía ambas operaciones al preparar las tarjetas de Continuar viendo.
  Ahora las cargas y guardados de Room preparan una proyección de lectura,
  conservando las reglas de novedad, consumo, caducidad y fuentes vinculadas.
  `state()` continúa devolviendo una copia mutable independiente. Una recarga
  publica el mapa completo y descarta su resultado si un guardado o borrado
  más reciente cambió la caché durante la lectura.
- `SyncManager.syncOnLogin()` reconstruía preferencias después de que
  `SyncEngine` ya lo hubiera hecho. La segunda reconstrucción se conserva
  solamente si se ejecutó la migración de datos antiguos.
- Una consulta de playback sin datos descargados ni cambios aplicados ya no
  recarga las cachés ni reconstruye preferencias. Si llegan datos de
  seguimiento se conserva la proyección, incluso cuando el historial local
  gana el conflicto. Se conservan las consultas remotas y los callbacks.
- La instalación de caché HTTP, programación periódica, migración local y
  limpieza arrancan en background después del primer frame. Los monitores de
  acceso y mantenimiento siguen instalándose antes de crear las actividades.

## Mediciones

Se usó el mismo protocolo: detener proceso, abrir Splash con `am start -W`,
esperar ocho segundos y guardar logcat y `dumpsys gfxinfo`. Las tres pasadas
de cada variante llegaron a `MainActivity`. Son arranques con proceso frío,
no reinicios del teléfono ni vaciados de la caché del sistema.

| Medida | Referencia | Candidato |
|---|---|---|
| Primera pantalla, pasada 1 | 1.440 ms | 1.120 ms |
| Primera pantalla, pasada 2 | 1.098 ms | 1.472 ms |
| Primera pantalla, pasada 3 | 1.107 ms | 1.079 ms |
| Mediana hasta primera pantalla | 1.107 ms | 1.120 ms |
| Reconstrucciones de preferencias por arranque | 4, 4, 4 | 2, 2, 2 |
| Frames lentos, pasada 1 | 33,33 % | 10,56 % |
| Frames lentos, pasada 2 | 11,51 % | 16,41 % |
| Frames lentos, pasada 3 | 12,41 % | 12,95 % |

Los porcentajes y tiempos varían: no se declara una mejora global de fluidez.
`am start -W` mide la primera pantalla de Splash, no Inicio completamente
cargado. Se conservó la secuencia visual de Splash.

Se hicieron además dos capturas de métodos con muestreo de 1.000 µs,
una por variante. Los PID del encabezado de cada traza coinciden con el
proceso observado y las dos llegaron a Inicio. Los tiempos siguientes son
**acumulados e inclusivos en el hilo principal durante la captura**, no
duraciones de un único bloqueo. No se suman entre sí.

| Método | Referencia | Candidato |
|---|---:|---:|
| `AnimeApp.onCreate` | 249,16 ms | 213,20 ms |
| `HomeFragment.renderContinueWatching` | 740,43 ms | 260,04 ms |
| `WatchTrackingRepository.identity` | 534,02 ms | 113,75 ms |
| `WatchTrackingRepository.isNew` | 547,06 ms | 124,96 ms |
| `WatchTrackingRepository.decode` | 440,07 ms | Sin muestras en el hilo principal |

La reducción acumulada de `renderContinueWatching` es de aproximadamente
65 %. Una sola traza por variante no es un benchmark estadístico. La ausencia
de muestras de `decode` no equivale a una medición exacta de cero tiempo.

## Validación

- Compilación debug y APK de pruebas: aprobadas con salidas aisladas. El primer
  intento con las salidas compartidas falló por una carpeta DEX bloqueada en
  Windows; se conserva el error, sin borrar ni detener compilaciones ajenas.
- 54 pruebas JVM de seguimiento, conflictos, historial y limpieza de episodios:
  cero fallos. Incluyen cinco pruebas nuevas de la proyección de seguimiento.
- `ExampleInstrumentedTest`: `OK (1 test)` antes y después de los cambios,
  ejecutado directamente con `am instrument`, sin limpieza automática.
  El fallo antiguo de `androidx.tracing.Trace` no se reprodujo; la dependencia
  se resuelve transitivamente a `androidx.tracing:tracing:1.0.0`. No se cambió.
- Después de la recuperación de la sesión, la copia local contiene exactamente
  los mismos recuentos y posiciones que la referencia: dos entradas de
  Continuar viendo, tres de historial y tres de seguimiento. Las posiciones
  de ambas entradas de Continuar viendo coinciden en milisegundos.
- Navegación por ADB: Buscar, Calendario, Mangas, Perfil y regreso a Inicio.
  Se verificaron la pestaña seleccionada y `MainActivity` en primer plano en
  los cinco pasos. Las capturas muestran contenido; Inicio conserva ambas
  tarjetas de Continuar viendo. El log de ese recorrido no contiene cierres,
  ANR ni instrumentación ajena. No se probó reproducción ni lectura completa.
- La actualización del candidato se hizo con firma compatible y `install -r`.
  No se publicó una versión ni se generó un APK release.

## Interferencias excluidas

La primera captura del candidato coincidió con una ejecución de
`connectedDebugAndroidTest` de otro chat, cuya limpieza desinstaló app y pruebas.
El registro contiene `deletePackageX` y `PACKAGE_FULLY_REMOVED`, no un cierre
causado por el candidato. La sesión se perdió; el usuario volvió a iniciar
sesión con su cuenta habitual y los datos locales quedaron recuperados.

Una primera traza posterior también coincidió con instrumentación ajena y
produjo un archivo vacío. Ambas capturas quedan excluidas. Con autorización
explícita del usuario se coordinó la reserva del Redmi con el otro chat y se
obtuvo la traza válida `after-profile-reserved/1.trace`.

## Evidencia local

Directorio:
`C:\Users\HP VICTUS\.codex\visualizations\2026\10\26\01a175ed-dbf2-7fc3-a612-7f5a7afafe6b\adb-startup`

- Referencia: `before/`, `before-profile/`, `before-data/` y
  `before-installed.apk`.
- Candidato válido: `after-reserved/`, `after-profile-reserved/`, `after-data/`,
  `candidate-debug.apk` y `after-instrumentation.txt`.
- `build/app/test-results/testDebugUnitTest/`: resultados XML de las 54 pruebas.
- `navigation/`: jerarquías, capturas, logcat y resultado de las cinco pestañas.
- SHA-256 del APK de referencia:
  `688f191bb0ade9b6e18462c35fe327217a671cef9cb0533125826bfd6f6a76db`.
- SHA-256 del candidato:
  `701f4f80984c410acfca91d7cc170d7bf032a7bfc4faed57ff1523d60fbbce10`.
- Certificado compartido SHA-256:
  `b79668a056d22962f92e3943051f3a59bfbc4c7d721724c13bd64dea203f4805`.
