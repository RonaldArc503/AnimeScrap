# Correcciones de Inicio y reproducción — 2026-11-01

Cambios locales sobre `develop`, sin commit ni publicación. Se conserva el trabajo previo del repositorio, incluidos Doblajes, sus reglas R8 y los APK de `app/release`.

## Cambios aplicados

1. **Buffering nativo.** `isPlaying=false` ya no elimina la vigilancia cuando el Player conserva intención de reproducir y está en BUFFERING. Los cambios de intención/supresión se reconcilian desde `Player.onEvents`, incluso si `isPlaying` permanece falso al volver del background o al reanudar. El monitor usa tiempo monótono, invalida callbacks cancelados y suspende el control de posición durante buffering. Para pistas adaptativas escala a los 8/16/24 s; una fuente de calidad única pasa a una alternativa sin simular reducciones de bitrate. Pausa, supresión, background, READY y cambio de reproductor impiden actuar sobre una sesión antigua.
2. **Apertura del episodio.** Dos `ViewStub` sustituyen la inflación conjunta de PlayerView y WebView. Se crea la superficie solicitada y se actualizan las referencias de UI y fullscreen. La lectura/validación JSON de la caché, su invalidación y las consultas iniciales de precarga pasan a IO. El próximo episodio se precarga después del éxito de reproducción, con deduplicación y comprobaciones de generación.
3. **Tarjetas de Inicio.** Se elimina la medición con peso del título y una transformación redundante de esquinas del bitmap: el contenedor ya define la forma. La precarga y el bind usan las mismas dimensiones en píxeles derivadas de dp y las mismas opciones Glide. El adapter reutiliza RequestManager y libera la petición de imagen al reciclar la tarjeta. Las filas con datos ya no inflan las tarjetas del esqueleto de carga. La lista horizontal tiene altura fija de 272 dp, precarga inicial de tres tarjetas y pool compartido limitado a ocho. Recuperar una portada del carrusel envía un payload a las posiciones virtuales cercanas afectadas.
4. **Sincronización.** Una puerta por UID/generación agrupa peticiones concurrentes y completa todos sus callbacks. Una consulta exitosa conserva frescura durante 60 s; fallos e invalidaciones no la producen. Reconexión/cambio de cuenta/generación invalidan la ventana. Login y Home serializan la reconciliación de reproducción y reutilizan una reconciliación reciente.
5. **Calidad real.** La configuración muestra la resolución observada y explica cuándo la fuente tiene una sola calidad. Seleccionar un límite no se presenta como una transcodificación. Se registran decoder, primera imagen y cuadros de video descartados en `EpisodePlaybackPerf`. La UI nativa no anuncia éxito al seleccionar el servidor: espera a que el Player reproduzca.
6. **Red y cancelación.** El backoff respeta el próximo turno del host fuera del semáforo global; los cuerpos OkHttp reintentados se cierran. Cancelar una carga interrumpe trabajos pendientes, no permite iniciar fallback por una cancelación y evita guardar/entregar resultados obsoletos. Las solicitudes fresh no se unen a una consulta anterior no-fresh. Una mejora tardía web → nativo no reinicia una pausa explícita ni cambia el motor en background.
7. **Catálogo progresivo.** La resolución entrega lotes de cuatro tarjetas verificadas al Inicio sin esperar toda la lista. Se conservan identidad, normalización y orden. Solo la entrega completa se guarda como resultado final; los lotes viejos y los trabajos cancelados no actualizan la vista. Las precargas de Inicio pendientes se descartan al detectar reproducción activa.
8. **Arranque web.** Solo una evaluación enviada consume intento. Una puerta ocupada reprograma sin consumirlo, con un plazo independiente de 45 s y el timeout del servidor vigente. Cada adquisición JS tiene token: un callback tardío no libera al siguiente propietario. Un DOM cargado no basta para anular el timeout de reproducción. Un iframe no observable queda disponible como reproducción no confirmada, sin guardarlo como servidor exitoso. Se liberan los callbacks del helper al destruir la pantalla.
9. **Splash y temporizadores.** La sesión local válida accede a Inicio tras una transición breve y sincroniza en segundo plano. Se mantienen los monitores de acceso/mantenimiento. El reloj cambia texto solo al cambiar el segundo, la barra se actualiza con controles visibles y las comprobaciones funcionales de vistos/siguiente siguen activas. El detector de fin agenda el siguiente turno futuro sin recuperar ticks atrasados.

## Verificación de código

- Suite JVM completa: **908 casos, 0 fallos, 0 errores; 902 aprobados y 6 omitidos**.
- `assembleDebug`, `assembleDebugAndroidTest` y `assembleRelease`: correctos.
- `lintDebug`: correcto, 0 errores; conserva 876 advertencias del conjunto actual, sin tratarlas como corregidas por este trabajo.
- `scripts/test-dubbed-cache-r8.ps1`: correcto; conserva DTO, cursor, TTL y backoff con Gson tras R8.
- `git diff --check` de las rutas de código y pruebas: correcto.
- Pruebas nuevas cubren escalado/cancelación de buffering, READY→BUFFERING→isPlaying=false, coalescencia/frescura por cuenta, invalidación en vuelo, permisos JS obsoletos, intentos reales/deadline, cupos durante Retry-After, cancelación y entrega progresiva, caché en worker y pausa ante una mejora de motor.

## Comprobación en Redmi Note 9 Pro

Android 12/API 31; misma sesión y datos. Actualización con `adb install -r -t`, tras verificar igualdad del certificado debug. No se borró caché, sesión, favoritos ni historial.

Diez arranques fríos por proceso del APK anterior y diez del candidato final, con catálogo local conservado. Tiempo desde el START de Splash hasta `reportFullyDrawn` de MainActivity:

| Métrica | APK anterior | Candidato final |
|---|---:|---:|
| Mediana | 2681,5 ms | 2038 ms |
| p90 (rango más próximo) | 2785 ms | 2191 ms |
| Muestras válidas | 10 | 10 |

Reducción observada de mediana: **24,0 %**. Incluye las primeras muestras tras instalar; no se descartan outliers. Es una comparación de dos APK debug con la misma sesión, no un ensayo aislado de una única modificación ni una comparación de release sin caché. `reportFullyDrawn` representa el estado local inicial útil, no que todos los módulos remotos terminaron.

También se conservó una ronda intermedia de diez arranques (mediana 2016 ms) antes del último ajuste de inicialización; no se usa como el resultado del candidato final.

### Scroll de Inicio en debug

Diez recorridos iguales de ocho swipes, 400 ms por swipe, pausas de 1,2 s y dos segundos finales de asentamiento. Se usa el contador `Janky frames` de gfxinfo, igual que en el informe inicial.

Tras diferir los esqueletos: mediana **15,30 %**, rango **4,22–26,98 %**; p95 mediano **32 ms**, p99 mediano **57 ms**. La referencia anterior tuvo dos recorridos de **13,43/17,41 %**. La dispersión y los conjuntos de tamaño diferente **no permiten declarar que el scroll esté corregido ni que se haya alcanzado la meta de reducir tirones a la mitad**.

La traza intermedia conservó creación de filas de hasta 36 ms; motivó diferir la inflación de los esqueletos en filas con datos. La última pasada debug terminó en **257 763 KiB PSS**, 1 Activity y 0 WebViews. Ese dato no se atribuye exclusivamente al pool o a la inflación diferida.

### Variante minificada, sin depurador

Se compiló la variante existente `benchmark` (minificación/shrinking de release, `debuggable=false`, certificado debug compatible con la instalación) y se instaló con `-r`. No hizo falta desinstalar ni borrar la sesión.

Diez arranques: mediana **745 ms**, p90 **773 ms**, rango **717–1119 ms**. Estos valores se mantienen separados de la comparación debug: no hay un APK anterior no depurable equivalente para atribuir la diferencia exclusivamente a las correcciones.

Diez recorridos de scroll: mediana **18,52 %**, rango **3,90–28,66 %**, p95 mediano **32 ms** y p99 mediano **42 ms**. La cola de frames es más corta que en la ronda debug, pero el porcentaje de jank sigue variable: **no se declara cerrado el problema de fluidez**. PSS final **230 859 KiB** (~225 MiB), 1 Activity y 0 WebViews.

Después de estas mediciones se volvió a instalar el APK debug corregido. El último ajuste de intención nativa se validó con la suite JVM y el lote de eventos Android; no modifica el camino de Inicio medido. Los hashes de cada APK están en las evidencias para no confundir variantes.

### Reproducción y comprobaciones en dispositivo

- **5 pruebas instrumentadas aprobadas** en el teléfono: navegación con cambios de pestaña/recreación, inflación perezosa de ambas superficies en los dos órdenes y reloj con controles visibles/ocultos y restauración exacta de la posición horizontal después del reciclado forzado de una fila, sin inflar esqueletos en filas ya cargadas; además se comprueba el lote real `Player.Events` de intención/supresión sobre Android. La ruta de lanzamiento usa MainActivity mediante shell, como la prueba existente de navegación.
- El lote anterior con `ActivityScenario` y actividades exclusivas de debug se detuvo por bloqueo del lanzamiento en este Redmi. No se contabiliza como aprobado; el mensaje `Process crashed` de ese lote corresponde a detenerlo deliberadamente. No se usa como prueba de un crash de reproducción.
- Reproducción web HLS confirmada, salida de fullscreen y pausa. Se conserva la exclusión nativa de Zilla presente en el código actual: no se modifica esa política para igualar el APK antiguo.
- Cambio web → nativo con MP4Upload: vídeo AV1 1920×1080, decoder `c2.android.av1-dav1d.decoder`. Primera imagen nativa a los **13 511 ms** desde la creación del motor; el dato excluye la obtención previa del episodio/extracción y depende de la red.
- Durante un seek se observó por JDWP: `STATE_BUFFERING`, `playWhenReady=true`, `userPaused=false`, actividad activa y comprobador de buffering **no nulo**, frente al comprobador nulo de la auditoría anterior. Al pausar, el Player quedó READY, `playWhenReady=false`, `userPaused=true` y comprobador nulo. La inspección es secuencial, no una instantánea atómica ni una muestra para medir latencia.
- La pausa nativa conservó posición **952 884 ms** al ir a Home del sistema y abrir de nuevo la app. Tras reproducir manualmente, avanzó a **960 787 ms**, con intención activa. Se restauró el servidor HLS y se regresó a Inicio.
- La pantalla de configuración mostró la resolución observada y el texto de fuente de calidad única. Después de cerrar reproducción: **1 Activity, 0 WebViews**, PSS de **314 762 KiB** (~307 MiB). Es una muestra de liberación, no una prueba de ausencia de fugas.
- Una traza del candidato mostró `onCreate` del episodio de **507,61 ms** e inflación de **260,98 ms**, frente a **868,69/588,37 ms** del hallazgo inicial. Son aperturas puntuales de dos APK debug; no constituyen una mediana comparable del reproductor. La traza muestra WebView creada después de la inflación inicial y sin PlayerView hasta elegir el motor nativo.
- Los seeks actualizaron el progreso del episodio de prueba. Se desmarcó mediante la UI el episodio 3 al limpiar la prueba y reapareció pendiente; la reconciliación posterior volvió a mostrar el episodio 4 por el progreso alto registrado durante el seek; no se limpió el historial de la cuenta ni se alteraron episodios 1/2, favoritos o ajustes de autoplay.

### Sincronización y estado final

En seis recorridos Buscar → Inicio se registró **una reconciliación completada**, sin errores de SyncEngine, frente a las seis del recorrido inicial. El conteo corresponde a las reconciliaciones del cliente registradas en logcat, no a una facturación exacta de lecturas de Firestore.

Al terminar se dejó Inicio visible, con la sesión conservada: **239 661 KiB PSS**, 1 Activity y 0 WebViews. El SHA-256 del APK instalado coincide con el debug final local y está registrado en `final-validation.json`. Se retiraron el puerto JDWP temporal y las trazas temporales del dispositivo.

## Límites de la entrega

La cancelación de Future/esperas no equivale a cortar inmediatamente cada socket de todos los extractores Jsoup: una petición que ya está dentro de una operación no interrumpible puede consumir su timeout. Los resultados quedan invalidados y no generan un nuevo fallback por cancelación. Una migración de todos los extractores a llamadas cancelables requiere pruebas de compatibilidad por proveedor.

No se cambia automáticamente una fuente AV1 de calidad única solo por usar decoder de software: la auditoría no demostró cuadros de video perdidos por esa causa. Los nuevos registros permiten medirlo antes de modificar prioridades o bloquear formatos.

No se declara resuelta una fuga de memoria que no se reprodujo, ni se prometen tiempos de red de proveedores externos. Faltan una referencia anterior no depurable equivalente para comparar y cerrar la fluidez, la matriz de otros dispositivos/redes y calibración de presupuestos compartidos entre motores. El plazo independiente web no sustituye esa calibración.

Las evidencias y scripts de ADB están en `C:\Users\HP VICTUS\.codex\visualizations\2026\11\02\01a1999f-8353-7321-8120-3b107c4f0cf2\adb-audit`.

## Estado de cierre

Correcciones de código aplicadas y APK debug actualizado en el Redmi. La recuperación de buffering quedó comprobada con el motor real y con eventos/intención simulados sobre Android. Inicio tiene una mejora observada en arranque; no se considera cerrado el problema de scroll por la variación del contador y la falta de una referencia release equivalente. Tampoco se presenta como terminada la migración de todos los sockets de los extractores a cancelación inmediata.

No se ejecutó commit, push ni despliegue de servicios. La release está compilada; el APK instalado al terminar es el debug final. La variante minificada de medición precede al último ajuste de eventos nativos, que no cambia el camino de Inicio. La comparación debug más reciente es `delivered-debug-startup.json`; la minificada es `minified-final-startup.json`/`minified-final-scroll.json`. Los hashes, pruebas y etapa de cada artefacto están en `final-validation.json`.
