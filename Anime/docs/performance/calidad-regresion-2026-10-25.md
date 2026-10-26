# Fase 7: calidad, rendimiento y regresión

Las correcciones de Lint y la regresión local están implementadas: **0 errores
Lint, 769 unitarias aprobadas y 27 pruebas instrumentadas aprobadas** en el HONOR
LGN-NX3. Quedan **832 advertencias revisadas** y pendientes concretos de integración.
**La regresión integral no se considera cerrada:** falló la obtención de la fuente
adicional F2 en dos ejecuciones reales, Macrobenchmark no completó y falta la
matriz de otros dispositivos y dos sesiones QA.

La continuación en el **Redmi Note 9 Pro, Android 12**, autorizada después de la
desconexión del HONOR, tiene [un registro separado](redmi-validacion-2026-10-25.md).
Los primeros intentos encontraron restricciones de MIUI e interferencia entre
dos chats que usaban el mismo teléfono. Después de reservar el equipo se repitió
la comparación: el primer desplazamiento mejoró, pero **el scroll caliente
empeoró en el Redmi**. Ese resultado impide aprobar la fluidez de forma global.
No se suman los intentos instrumentados del Redmi a los 27 casos del HONOR.
Durante esa continuación se detectaron cambios adicionales en las fuentes,
incluido el desplazamiento. **Los resultados de este informe corresponden al
APK identificado por su hash; no validan automáticamente esas fuentes nuevas.**

## Correcciones aplicadas

- [SyncNotificationHelper](../../app/src/main/java/com/example/anime/ui/notifications/SyncNotificationHelper.java)
  comprueba permiso de notificaciones y habilitación del sistema antes de publicar
  éxito, error o progreso. Captura también una revocación entre comprobación y
  publicación. No solicita permisos desde una sincronización en segundo plano.
- Los usos de APIs inestables de Media3 declaran opt-in en sus consumidores:
  `AudioTrackHelper`, `EpisodeMediaSourceHelper`, la reaplicación de fullscreen,
  la apertura de episodios y la precarga de Continuar viendo. No se actualizó la
  dependencia para resolver esos diagnósticos.
- [EpisodeBackCallback](../../app/src/main/java/com/example/anime/player/EpisodeBackCallback.java)
  se registra con el dispatcher y lifecycle de `EpisodeDetailActivity`.
  Conserva el orden: cerrar primero la vista HTML fullscreen; en el siguiente
  Atrás guardar progreso y salir. Sustituye el override antiguo y su supresión.
- **39 tintes de imágenes en 12 layouts** usan `app:tint` con namespace correcto.
  Se verificó la resolución de sus tintes al inflar las pantallas con AppCompat.
- [AnimeApp](../../app/src/main/java/com/example/anime/AnimeApp.java) programa la
  limpieza periódica con seis horas de retardo tras finalizar la anterior.
  Evita acumular ejecuciones de frecuencia fija al descongelar el proceso.
  Es una prevención; no se demostró que esa tarea de seis horas causara el lag
  de arranque observado.

No se añadió baseline ni supresión global de Lint. Los dos errores históricos
de posiciones RecyclerView ya estaban resueltos en las fases anteriores; no se
reescribieron adapters para atribuirles una corrección nueva.

## Compilación y pruebas

| Comprobación | Resultado |
|---|---|
| Unitarias debug | **769**, cero fallos, errores u omitidas |
| `assembleDebug`, `assembleDebugAndroidTest` | Aprobados |
| `assembleBenchmark` y módulo de instrumentación benchmark | Aprobados |
| `lintDebug` | **0 errores, 832 advertencias** |
| `lintBenchmark` | **0 errores, 832 advertencias** |
| Instrumentación local del teléfono | **27 aprobadas**, 98,835 s |
| Fuente adicional real, Yowaki | **No aprobada**, 68,668 s |
| Fuente adicional real, Naruto | **No aprobada**, 69,482 s |
| Ensayo de navegación del módulo benchmark | Interrumpido al límite de 150 s |
| Macrobenchmark de arranque | Interrumpido al límite de 150 s |

Las 27 instrumentadas incluyen los casos existentes de lifecycle, lectura,
precarga, catálogos largos y tarjetas de Perfil. Se añaden seis casos: permisos
denegados, tintes, Atrás fullscreen, Calendario y las dos políticas de siguiente
episodio. La cuenta no representa 27 recorridos completos de toda la aplicación.

Se verificaron el dispatcher real y el controlador fullscreen con una vista
custom; el primer Atrás la elimina y el segundo invoca guardado/salida.
El permiso denegado se inyecta mediante un ContextWrapper: las tres notificaciones
consultan el permiso y no muestran un diálogo. No se revocó el permiso personal
del teléfono para ejecutar esa comprobación.

En la línea temporal determinista, el overlay manual y el marcado visto usan
**90 %**. El avance automático a **90 segundos restantes** exige preferencia
activada, reproducción avanzando y siguiente episodio disponible; no se duplica
el disparo. Se comprobó el overlay Android y sus callbacks, sin guardar historial
personal. Esto no equivale a reproducir un episodio público hasta el final y
validar toda la navegación de su proveedor.

La navegación de episodios cubre 0, 1, 24, 25 y 220 elementos, salto al 100,
recreación y handlers vigentes de temporadas. Las tarjetas compartidas de Perfil
se prueban con 0, 1 y 4 elementos en anchos de 320, 360 y 393 dp. Los vídeos
locales usan ExoPlayer y Chromium reales; las interrupciones de red del vídeo
controlado no desconectan el ADB inalámbrico.

## Recorridos de la app instalada

- **Calendario:** se seleccionaron los siete días, con 7, 13, 10, 12, 21, 27 y
  26 filas respectivamente. Volver desde Inicio seleccionó hoy. Son los datos
  disponibles en esta sesión, no un catálogo fijo para futuras ejecuciones.
- **Perfil real:** Historial mostró 3 entradas; Favoritos y Terminados mostraron
  sus estados vacíos. Las tres secciones se pudieron seleccionar.
- **Favoritos real:** partiendo de cero se agregó Naruto desde su detalle,
  apareció en Perfil y se eliminó desde el detalle abierto por esa tarjeta.
  El contador volvió a **0** y reapareció el estado vacío. El favorito temporal
  quedó retirado. La persistencia entre dos dispositivos no se verificó.
- **Actualizador:** la consulta manual terminó con «No hay actualizaciones
  disponibles». No se abrió el instalador. No se validó una actualización real
  entre dos APK oficiales de versiones distintas.
- **Manga real:** búsqueda Naruto, detalle y lectura. Abrió el capítulo/volumen 1
  con **180 páginas**, avanzó al 2 con **194 páginas** y volvió al 1. Se inspeccionaron
  visualmente ambas portadas cargadas. La navegación manual guarda progreso;
  no se afirma que volver al capítulo anterior preserve la página inicial de
  esta prueba. Las pruebas de ancla exacta se verifican aparte con el fixture y
  la evidencia de la fase 5.

Las reproducciones reales de Naruto y Yowaki y la lectura de Naruto pueden
actualizar sus entradas normales de progreso/historial en esta sesión. No se
cerró sesión ni se borraron listas o datos de la aplicación. Los fixtures de
vídeo, tarjetas y línea temporal no escriben esos datos personales.

### Hallazgo pendiente: fuente adicional F2

AnimeAV1 inició vídeo y se comprobó avance de tiempo en ambos títulos.
La incorporación de JKAnime/Desu no terminó con una entrada seleccionable.
En Naruto se registraron **14 servidores AV1**, ninguno identificado como
adicional JK, y el botón quedó en **«Reintentar Servidor F2»**.

Por tanto, **no aprobaron la selección de F2 ni el retorno desde F2 a AV1**.
No se rebajó la aserción para convertir esa ausencia en éxito. El test conserva
su título original y admite un segundo contenido QA por argumento, además de
registrar los nombres y procedencia de las entradas recibidas.

No se determinó aquí si la causa exacta está en la búsqueda/correspondencia del
título, en la respuesta del proveedor o en su extracción. No se atribuye un HTTP
403 ni una caída del sitio sin esa evidencia. El siguiente diagnóstico debe
seguir `EpisodeCrossSourceResolver.resolveJkEpisodeUrlForAv1Episode` y la obtención
de episodios/servidores, preservando el motor que ya reproduce.

## Comparación de fluidez

La tabla utiliza el **segundo lote emparejado**, realizado después de los recorridos
que actualizaban datos QA. Misma sesión y teléfono, variante benchmark optimizada,
firma compatible, datos conservados y `cmd package compile -m verify -f` antes de
cada versión. Referencia: APK optimizado anterior a la fase 1; candidato: cambios
acumulados de las fases 1–7. Los resultados no se atribuyen sólo a corregir Lint.

Diez arranques de proceso por versión, esperando tres segundos antes del mismo
primer swipe y otros dos antes de capturar gfxinfo. El scroll caliente se mide
aparte: precalentar tres desplazamientos y regresar, reiniciar contadores y repetir
el mismo recorrido diez veces. Se conservan caché, red y catálogo reales.

Los P95/P99 son **medianas de percentiles por pasada**, no percentiles agrupados.
Las tasas suman los cuadros de las diez pasadas.

| Métrica | Referencia | Candidato |
|---|---:|---:|
| Arranque + primer scroll: P95 mediano | 53 ms | **15,5 ms** |
| Arranque + primer scroll: P99 mediano | 97 ms | 93 ms |
| Cuadros fuera de plazo en ese recorrido | 6,77 % · 253/3739 | **4,07 % · 115/2827** |
| Cantidad mediana de esos cuadros | 25 | 11,5 |
| Primer cuadro de Splash, mediana | 310,5 ms | 310,5 ms |
| Scroll caliente: P95 mediano | 9 ms | 9 ms |
| Scroll caliente: P99 mediano | **12 ms** | **16 ms** |
| Scroll caliente: cuadros fuera de plazo | 1,24 % · 33/2663 | 1,30 % · 34/2623 |
| PSS al finalizar lote de arranque | 204,5 MiB | 146,7 MiB |
| Vistas adjuntas al finalizar ese lote | 817 | 268 |
| PSS al finalizar lote caliente | 165,6 MiB | 125,6 MiB |
| Vistas adjuntas al finalizar lote caliente | 831 | 133 |

Se confirma la mejora de cuadros lentos en arranque/primer desplazamiento.
**La cola del scroll caliente es más lenta en esta muestra:** P99 sube 4 ms y la
tasa fuera de plazo sube aproximadamente 0,06 puntos porcentuales. Ambos cumplen
las metas propuestas de P95 ≤16,7 ms y P99 ≤33 ms a 60 Hz, pero esto no demuestra
equivalencia ni ausencia de regresiones. Esa diferencia queda abierta a perfilado.

Los histogramas contabilizan los **11 852 cuadros** de este lote y no registran
cuadros en intervalos de 700 ms o más. El dispositivo no entregó registros
detallados de framestats utilizables; no se dispone de una traza completa de
estos recorridos. El primer cuadro de Splash no mide contenido de Inicio
utilizable: ese criterio no se considera demostrado por esta tabla.

El modo de pantalla observado fue 60 Hz. Temperatura de batería de referencia:
33,8→34,9 °C al arrancar y 34,9→35,2 °C en caliente; candidato: 35,2 °C al inicio
y final de ambos lotes. Estado térmico reportado: 0. La batería no mide temperatura
de CPU/GPU, ni se mantuvo temperatura idéntica mediante control externo.

El primer lote `perf-*` también queda conservado: P95 de arranque 31→15 ms,
P99 caliente 11→16 ms y fotos de PSS de arranque 133,3→194,8 MiB. Entre sus
versiones cambiaron el historial QA y la temperatura, por lo que se repitió el
protocolo en `matched-*`. No se mezclan ni se ocultan esas muestras. La variabilidad
de PSS impide concluir una reducción garantizada de memoria o ausencia de fugas
a partir de fotos finales. Se conserva también el recorrido de 20 ciclos de
lectura de la fase 5 como evidencia acotada, no como prueba universal de fugas.

### Instrumentación de benchmark

Se construyó e instaló el módulo y se intentaron navegación y arranque con un
límite de 150 segundos por caso. Ambos se interrumpieron sin resultado aprobado.
El arranque retuvo shader cache para omitir la operación que había fallado antes.
El registro «Process crashed» aparece al detener el runner tras el límite; no
se usa como prueba de un cierre de Otaku Verso. El proceso del runner observado
no estaba congelado. La causa de la falta de finalización no quedó determinada.

Las cifras anteriores proceden del protocolo ADB, **no de un Macrobenchmark
aprobado**. Quedan pendientes completar esa instrumentación, trazas y comparación
de tiempo hasta contenido utilizable.

### Perfiles de compilación

El perfil fusionado de la variante benchmark contiene 1.891 líneas y ninguna
regla del paquete `Lcom/example/anime/`. El APK incluye
`assets/dexopt/baseline.prof` y `baseline.profm`, procedentes del perfil fusionado
de dependencias. No se generó ni validó un perfil propio de los recorridos de
Otaku Verso. Queda pendiente hacerlo cuando la instrumentación complete sus
recorridos de forma estable; la presencia de esos archivos no demuestra esa
cobertura. El detalle está en `baseline-profile-review.json`.

## Incidencias de la propia automatización

El primer lote de pruebas no se contó como aprobado: el registrador Windows
falló al escribir un carácter Unicode, y el test de salto buscaba el EditText en
la raíz equivocada durante la apertura del diálogo. El toque registrado llegaba
al botón. Se corrigieron UTF-8, espera de ventana lista y selección explícita
`inRoot(isDialog())`; después aprobaron el lote enfocado y los 27 casos completos.
Los probes temporales de toques se retiraron del host debug.

El ejecutor abre la app real tras terminar cada lote y detiene su instrumentación
si falla el registrador. Ver el escritorio o una pantalla detrás de las actividades
de QA no se atribuye al uso del teléfono por el usuario. Al aparecer un segundo
equipo en ADB se fijó explícitamente el serial del HONOR. Al desconectarse ese
equipo, el usuario autorizó continuar en el Redmi; sus comandos se fijaron al
serial de ese teléfono y su evidencia se guardó en `redmi/`.

## Estado y próximos pasos

| Área | Estado |
|---|---|
| Errores Lint, compilaciones y unitarias | Aprobados en el alcance descrito |
| Regresión instrumentada local | 27 casos aprobados |
| Inicio / primer desplazamiento | Mejora reproducida en dos lotes; falta tiempo hasta contenido |
| Scroll caliente | HONOR dentro de la meta descrita, con P99 mayor; Redmi con empeoramiento observado y perfilado pendiente |
| Listas, lectura y navegación | Casos locales/recorridos descritos aprobados; no cubren toda combinación |
| Fuente adicional F2 y retorno entre fuentes | No aprobados en las dos ejecuciones reales |
| Macrobenchmark y trazas completas | Pendientes por falta de finalización del runner |
| Sincronización entre dos sesiones QA | No ejecutada entre dos sesiones coordinadas |
| TV, otros dispositivos y versiones Android | Matriz pendiente; continuación Redmi documentada por separado; anchos de tarjetas no sustituyen esa matriz |
| Login/logout, instalación de actualización y episodios públicos hasta el final | No ejecutados de extremo a extremo en esta entrega |

Las [832 advertencias revisadas](advertencias-lint-2026-10-25.md) tienen inventario
y acción por diagnóstico. Entre ellas se identifica la confianza TLS permisiva
del cliente multimedia como riesgo que debe corregirse con validación de
proveedores; obtener cero errores Lint no resuelve ese riesgo.

Prioridad siguiente: perfilar y corregir el empeoramiento caliente reproducido
en el Redmi; después, diagnosticar F2 con evidencia de búsqueda y respuesta y
completar la instrumentación. La sincronización requiere dos sesiones coordinadas
y no se ejecutó en esta entrega; tampoco se completó la matriz restante.
**No se declara terminada la auditoría integral ni cerrado todo el plan.**

## Evidencia local y candidato instalado

`C:\Users\HP VICTUS\.codex\visualizations\2026\10\24\01a16f5d-fa71-7532-839d-47161d778530\phase7`

- `before-source.zip`, `before-hashes.json`, `git-before.txt`, `before-installed.apk`.
- `final-candidate-build.log`, `final-source-validation.log`, `lint-final-*.xml`,
  `lint-summary-*.json`, `unit-validation.json` y `validation.json`.
- `final-core-device-tests.log`, ejecuciones enfocadas y logs intermedios fallidos.
- `live-providers-test.log`, `live-naruto-providers-test.log` y sus resultados JSON.
- `matched-*/`: 40 pasadas de la comparación principal, metadatos de pantalla,
  batería, estado térmico, memoria y contadores. `matched-performance-summary.json`
  consolida sus cifras; `perf-*` conserva el primer lote diagnóstico.
- `profile-real-result.json`, `favorite-qa-state.json`, `updater-result.json`,
  `manga-chapter-result.json` y capturas de los capítulos cargados.
- `macro-results.json` y `macro-*.log`: intentos no aprobados y límites de tiempo.
- `source-comparison.json`, `final-source-hashes.json`, `installed-receipt.json`
  y `final-manga-visible.png`: alcance e instalación verificable.

Referencia original optimizada, SHA-256:
`62d03cb38c4ff106600fcb283d5ea40d3cb20581c02267aebb8cb125a927eca6`.
APK candidato final, SHA-256:
`507e68d182850b4faba19c7dabaf11f7b671d8c7558126556c3a5a7b5f3ee200`.

Se instala con `adb install -r`, firma compatible y sin borrar datos. El HONOR
se desconectó después de los recorridos documentados; su estado final no se
volvió a verificar. La instalación final y el estado observado del Redmi se
registran por separado en `redmi/installed-receipt.json`. No se realizaron commit,
push, publicación ni cambios de reglas o esquema Firebase. Permanecen los cambios
preexistentes de otras fases y los archivos ajenos al alcance. Los cambios de
fuentes detectados durante la continuación requieren una validación nueva.
