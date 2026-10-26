# Fase 5: ciclo de vida de manga, imágenes y reproducción

Fecha de cierre: 25 de octubre de 2026. Cambios implementados sobre la fase 4
(`119a0c1`) y verificados en el HONOR LGN-NX3 conectado por ADB, Android 16,
720 × 1610. El plan completo continúa abierto: siguen las fases 6 y 7.

## Resultado

Se corrigió la pérdida de intención de reproducción entre `onPause` y `onStop`,
reproducida primero con un decodificador ExoPlayer real. Manga ahora invalida
respuestas de vistas cerradas y difiere la presentación de pestañas ocultas.
La precarga del lector anticipa un solo archivo sin decodificar bitmaps
especulativos; Calendario limita dimensiones y presupuesto del lote de pósters.

La validación final aprobó 766 unitarias y 10 pruebas instrumentadas en el
teléfono. También se completaron 20 ciclos de navegación en el APK optimizado.
Lint sigue sin aprobar: 80 errores y 838 advertencias. No se dispone de una
comparación A/B de fluidez para esta fase; no se atribuye una reducción porcentual
del lag a estos cambios.

## Manga: respuestas vigentes y trabajo visible

- [MangaLoadSession](../../app/src/main/java/com/example/anime/manga/ui/MangaLoadSession.java)
  mantiene la generación de vista/carga y la última presentación pendiente por
  sección. Cerrar la vista o iniciar una carga nueva vuelve inocuas las anteriores.
- [MangaDetailActivity](../../app/src/main/java/com/example/anime/manga/ui/MangaDetailActivity.java)
  aplica esa comprobación al detalle y capítulos, junto con `isFinishing` y
  `isDestroyed`. Pausar detiene el shimmer; regresar aplica los resultados
  vigentes y conserva el estado de carga. Destruir desconecta el adapter.
- [MangaFragment](../../app/src/main/java/com/example/anime/manga/ui/MangaFragment.java)
  combina lifecycle y `onHiddenChanged`: detiene shimmer y solicitudes de su
  propio gestor Glide mientras está oculto. Conserva los últimos resultados
  pendientes y actualiza Continuar leyendo/favoritos al volver. Destruir la vista
  invalida callbacks, desconecta adapters y elimina referencias a vistas.
- [HybridMangaRepository](../../app/src/main/java/com/example/anime/manga/network/HybridMangaRepository.java)
  consulta `isCurrent()` antes de continuar fallbacks y antes de entregar en el
  hilo principal. El lector protege también la carga de capítulos y descarta
  entregas a un selector de capítulos ya cerrado.

La cancelación es cooperativa: las APIs existentes de repositorio devuelven
`void`. No se garantiza interrumpir una conexión HTTP que ya esté en vuelo.
Sí se evita su presentación obsoleta y continuar fallbacks cuando el propietario
de la petición dejó de ser vigente. Una pestaña oculta no implica descargar
todos sus datos de memoria ni cancelar peticiones ajenas.

## Imágenes y memoria

[MangaImageRequests](../../app/src/main/java/com/example/anime/manga/adapters/MangaImageRequests.java)
centraliza los mismos modelos y cabeceras de proveedor para imagen visible y
precarga. La imagen visible solicita ancho de lectura y altura original con
proporción conservada. No se recorta ni se limita la altura al viewport.

[ReaderPagePreloader](../../app/src/main/java/com/example/anime/manga/ui/ReaderPagePreloader.java)
sustituye las precargas por holder de ambos adapters: conserva como máximo un
target de archivo codificado, anticipando la página lógica adyacente según el
movimiento. Usa caché de datos, omite caché de memoria para esa solicitud y limpia
el target al cambiar, pausar o cerrar. El presupuesto de bitmaps especulativos
es cero; las imágenes visibles y la caché normal de Glide siguen consumiendo
memoria. Esto no constituye un límite de memoria total ni de tamaño de descarga.

Los holders conservan el RequestManager con el que se crearon para limpiar
solicitudes al reciclarse. Esto evita pedir un gestor nuevo a una actividad ya
destruida, caso encontrado durante las pruebas. Se aplicó a adapters del lector,
tarjetas, banner y Continuar leyendo.

[CalendarPosterPreloadPolicy](../../app/src/main/java/com/example/anime/calendar/CalendarPosterPreloadPolicy.java)
calcula cuántos pósters caben en una estimación ARGB de 4 MiB por lote, con máximo
12. La ruta activa de Calendario usa ancho de celda, altura de tarjeta y las
transformaciones del adapter; elimina los targets al cambiar día, ocultar,
pausar o destruir. El presupuesto estima bitmaps retenidos del lote, no el pico
del decodificador ni el PSS del proceso. La antigua utilidad estática
`preloadAllWeekPosters`, sin llamadas actuales, no se modificó.

La decodificación por regiones de webtoons extremos queda para una entrega
posterior si un caso real supera los límites. No se añadió un recorte que pierda
contenido para reducir memoria.

## Reproducción: conservar play y pausa explícita

[EpisodePlaybackLifecycleCoordinator](../../app/src/main/java/com/example/anime/player/EpisodePlaybackLifecycleCoordinator.java)
captura la intención antes de la primera pausa del sistema. `onStop` guarda la
posición pero no sustituye esa intención por el estado ya pausado. En nativo
se usa `getPlayWhenReady` para conservar también la intención durante buffering;
la pausa explícita del usuario sigue prevaleciendo.

En WebView se retiene la intención durante el retraso de reanudación. Un segundo
paso rápido a segundo plano cancela el runnable anterior sin perder esa intención.
El runnable comprueba generación, actividad, vista visible y adjunta, además de
una pausa explícita posterior del usuario. Se cancela al pausar, detener y cerrar.
El estado guardado conserva la diferencia entre pausa del sistema y del usuario.

[EpisodeWebTimingCoordinator](../../app/src/main/java/com/example/anime/player/EpisodeWebTimingCoordinator.java)
separa la generación de monitores de la del contenido. Detener monitores invalida
sus callbacks y evita que se reactiven en segundo plano. El guardado final de
progreso sigue siendo válido para el mismo episodio; cambiar contenido sí lo
invalida.

## Validación y alcance

| Comprobación final | Resultado |
|---|---|
| `:app:testDebugUnitTest` | 766 pruebas, cero fallos, errores u omitidas |
| `:app:assembleDebug` y `:app:assembleDebugAndroidTest` | Compilación correcta |
| `:app:assembleBenchmark` | Compilación correcta |
| Instrumentación del teléfono | 10 pruebas aprobadas, 41,891 s |
| Navegación real en benchmark | 20 ciclos aprobados |
| APK extraído del teléfono | SHA-256 idéntico al candidato final |
| Fuentes actuales `app/src` | Coinciden con los hashes de la compilación final |
| `:app:lintDebug` | No aprobado: 80 errores, 838 advertencias |

Las 14 unitarias nuevas netas cubren generaciones/visibilidad, selección de
precarga, presupuesto de Calendario, intención nativa y callbacks de monitores.
La respuesta lenta/fuera de orden y cierre de propietario se validan con pruebas
deterministas de sesión; no se afirma haber limitado artificialmente la red real
de todos los proveedores.

Las diez pruebas instrumentadas utilizan actividades de debug con el coordinador
y los adapters de producción. Reproducen vídeo local con ExoPlayer y HTML video
en Chromium WebView reales. Cubren pausa/fondo/retorno, pausa explícita,
recreación, rotación por motor, pérdida y recuperación transitoria del foco de
audio nativo, reanudación Web rápida, pausa durante el retraso, progreso Web
final, imagen larga, dirección de lectura y pestaña Manga oculta.

La imagen de prueba de 1200 × 9600 conserva proporción 8:1 y su franja inferior,
incluidos recreación y giro con offset 0,55. Las actividades de pruebas no
guardan historial/progreso personal. Sus imágenes y vídeo están en `src/debug`:
se comprobó que los assets `phase5-*` no están en el APK benchmark final.
No se realizó una llamada telefónica real ni se validaron todos los iframes de
reproductores externos. La prueba de foco nativo no sustituye esa matriz.

En la app real se abrió «Dimension Break: Between Worlds», capítulo 1, con
46 páginas. Se comprobaron modos vertical/paginado y taps LTR/RTL. Después de
un desplazamiento real se guardó página 2 y offset `0.7976424361493124`; ambos
coincidieron al volver desde el detalle y tras girar a horizontal y vertical.
La preferencia final quedó en vertical y LTR. Esta lectura normal añadió o
actualizó la entrada de ese título en Continuar leyendo; no se borró progreso.

Los 20 ciclos posteriores abrieron ese lector, regresaron a Manga y alternaron
Inicio/Manga. El PSS se tomó con `dumpsys meminfo` dentro del lector tras cada
apertura; no se forzó GC. Calentamiento: 147,51 MiB. En las 20 muestras:
mínimo 127,98 MiB, mediana 133,77 MiB y máximo/final 134,81 MiB. Tras el ajuste
inicial, la serie oscila en una franja pequeña; no prueba ausencia de una fuga
lenta. No se observó cierre durante ese recorrido. No se utilizó esta serie como
benchmark de FPS ni como comparación contra la versión anterior.

Lint anterior registraba 82 errores y 837 advertencias. El resultado actual
contiene 3 `MissingPermission`, 1 `MissingSuperCall`, 37 `UnsafeOptInUsageError`
y 39 `UseAppTint`. Las líneas de código señaladas ya existían en la copia previa;
el log anterior sólo conserva el primer diagnóstico y no permite una comparación
completa por diagnóstico. La nueva actividad de prueba Web aporta una advertencia
`SetJavaScriptEnabled`, necesaria para ejecutar su HTML local. No se añadió una
supresión global ni baseline. La deuda se aborda en la fase 7.

## Evidencia y siguiente bloque

Carpeta local de evidencia:

`C:\Users\HP VICTUS\.codex\visualizations\2026\10\24\01a16f5d-fa71-7532-839d-47161d778530\phase5`

- `before-source.zip`, `before-hashes.json` y `git-before.txt`: referencia previa.
- `native-before-device-test.log`: fallo original con ExoPlayer real;
  `native-after-device-test.log`: mismo caso aprobado después de corregirlo.
- `final-debug-build.log`, `final-benchmark-build.log`, `final-device-tests.log`,
  `lint-final.log`, `lint-results-debug.xml` y `validation.json`: resultados finales.
  Los logs intermedios conservan también fallos encontrados durante el desarrollo;
  no se cuentan como aprobados.
- `live-reader-result.json`, `reader-offset-result.json` y
  `reader-rotation-offset-result.json`: lectura real y posición conservada.
- `navigation-cycles.json`, `cycle-*-memory.txt`, capturas y estado de batería:
  recorrido de 20 ciclos.
- `installed-receipt.json`, `installed-final-visible.png` y
  `source-comparison.json`: APK instalado, pestaña Manga visible, rotación original
  `0` y alcance de fuentes sin eliminaciones.

APK final `final.apk`, variante benchmark, SHA-256:
`1b168e41baaf15fdd94f41de9b2a581d919509b3396de4ce79ce34988d996a30`.
Se instaló con `adb install -r`, firma compatible y sin borrar los datos.
No se hicieron commit, push, publicación ni cambios de reglas/esquema Firebase.
Los cambios preexistentes de `.idea` y proyectos hermanos permanecen ajenos.

El siguiente bloque es la **fase 6: hacer efectiva y verificable la preferencia
de precarga del reproductor nativo**, conservando posición, calidad y recuperación.
La fase 7 amplía proveedores, dispositivos/TV, errores de red, sincronización y
regresión integral, además de resolver Lint. Esta entrega no cierra esa auditoría.
