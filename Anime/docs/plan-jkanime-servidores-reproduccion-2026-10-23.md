# Plan de JKAnime: servidores, reproducción y mantenimiento

Fecha: 2026-10-23, America/El_Salvador.
Estado: fases 0 y 1 ejecutadas; extracción validada con pruebas y dos páginas reales.
Comprobación Android posterior: muestra AV1 -> Desu -> Magi -> AV1 validada por ADB.
Pendiente: resto de compatibilidad y fases de arranque/autoplay/buffer.
Resultado: [Entrega de fase 1](jkanime-fase1-servidores-2026-10-23.md).
Ampliación pedida después: [botón + JKAnime y recorrido ADB](jkanime-servidores-adicionales-adb-2026-10-23.md).
Proyecto: `C:\Users\HP VICTUS\AndroidStudioProjects\Anime`.

## 1. Objetivo y alcance autorizado

Preparar mejoras de JKAnime con contexto suficiente para retomar el trabajo sin
repetir el diagnóstico ni volver a concentrar responsabilidades en
`EpisodeDetailActivity`. La entrega inicial creó únicamente este documento.
Posteriormente el usuario autorizó proceder cuidando la reproducción de AnimeAV1;
se ejecutaron las fases 0 y 1 como primera entrega. Esto no autoriza publicar una APK.

Orden: corregir la lista y sus nombres, verificar servidores, controlar el
arranque y después evaluar autoplay y estabilidad con evidencia.
AnimeAV1 sigue siendo la fuente primaria. No cambiar su prioridad, selección,
arranque ni recuperación como efecto secundario de una mejora de JKAnime.
Los componentes compartidos sí requieren pruebas de regresión.

Fuera de alcance: manga, Inicio, catálogo, perfil, calendario, layouts,
orientación, Room/Firebase, reglas de visto, notificaciones y nuevos proveedores.
No empaquetar, instalar, hacer commits, push ni modificar el sitio externo sin
una instrucción que amplíe el alcance.

## 2. Contexto que debe conservar quien implemente

### 2.1 Desacoplamiento anterior y estado actual

Leer antes de implementar:

- [Plan de desacoplamiento](refactoring/episode-detail-plan.md).
- [Propiedad de selección y servidores](refactoring/episode-detail-servers.md).
- [Propiedad de progreso y persistencia](refactoring/episode-detail-progress.md).

El plan anterior documenta una reducción de 2.520 a 1.931 líneas de Activity.
La inspección actual registra lo siguiente; son conteos físicos, no medidas de
rendimiento ni prueba de que cada línea adicional esté mal ubicada:

| Archivo | Líneas al preparar este documento |
|---|---:|
| `activities/EpisodeDetailActivity.java` | 2.073 |
| `network/JKAnimeScraper.java` | 2.123 |
| `network/DirectVideoStreamExtractor.java` | 278 |
| `player/EpisodePlaybackOrchestrator.java` | 488 |

La diferencia de la Activity es +142 líneas frente al cierre documentado.
No se investigó la autoría ni la causa de ese crecimiento. Este plan no autoriza
una limpieza general para recuperar un número histórico.

Hay cambios de manga y otros archivos sin seguimiento ajenos a esta tarea.
No agregarlos a una entrega de JKAnime ni modificarlos o revertirlos.

### 2.2 Hechos del análisis de JKAnime

Página consultada durante este análisis:
[Yowaki Max, episodio 1](https://jkanime.net/yowaki-max-reijou-nanoni-ratsuwan-konyakusha-sama-no-kake-ni-notte-shimatta/1/).

- Los botones iniciales son Desu y Magi con `data-id`, no `data-server`.
- `video[0]` usa `/jkplayer/um`; `video[1]` usa `/jkplayer/umv`.
- `var servers` contiene 11 entradas con `remote` en Base64, nombre e idioma.
- El JavaScript del sitio agrega los externos al selector mediante
  `/jkplayer/c1?u=...&s=...`; no basta mirar los dos botones del HTML inicial.
- Mediafire y 1Fichier se ofrecen como descargas y no se agregan al reproductor.
- Mega sí se agrega al reproductor del sitio. Excluirlo sería política de la app.
- Los nombres no equivalen a los dominios: Streamwish usa `hgcloud.to`, Vidhide
  `vidhidevip.com`, Filemoon `bysekoze.com` y Doodstream `dsvplay.com` en la muestra.
- Desu usa DPlayer y Magi Video.js. Ambos entregaron el mismo enlace HLS de
  `nika.playmudos.com` en la consulta; no representan necesariamente CDNs distintos.
- El manifiesto respondió HTTP 200 y contenía 304 segmentos: aproximadamente
  0,96–10,43 segundos, media 4,67 segundos. No son todos de 10,13 segundos.

Estos datos son una muestra fechada. Antes de implementar, volver a consultar
el HTML y los embeds: los hosts, firmas y servidores pueden cambiar.
No guardar ni fijar URLs firmadas como enlaces permanentes o fixtures.
Encontrar un enlace o recibir HTTP 200 no demuestra reproducción en Android.

### 2.3 Hechos del código actual

Referencias relativas a `app/src/main/java/com/example/anime/`;
las líneas corresponden a esta inspección y deben localizarse por método después.

| Componente y referencia | Comportamiento confirmado |
|---|---|
| `network/JKAnimeScraper.java:370–410` | Extrae `video[N]`; las estrategias siguientes dependen de lista vacía; no integra `var servers`. |
| `network/JKAnimeScraper.java:465` | Busca nombres con `data-server`; no lee los botones actuales `data-id`. |
| `network/JKAnimeScraper.java:1849` | Al no obtener el nombre DOM, los dos embeds actuales se identifican como `JKAnime Player (Sub)`. |
| `network/JKAnimeScraper.java:1890` | La deduplicación elimina la query para comparar URLs; puede confundir embeds distintos si comparten ruta. |
| `player/EpisodePlaybackOrchestrator.java:234–275` | URL directa va a ExoPlayer; embed abre WebView y extracción paralela; cambia a Exo si aún no figura reproduciendo. |
| `player/EpisodeServerResolver.java:174` | `isFastStartPreferredServer` no decide la rama anterior: sus referencias actuales son la definición y su pasarela. |
| `network/DirectVideoStreamExtractor.java:41` | Ya concentra extracción directa, con rutas específicas de Filemoon y Mp4upload. |
| `player/EpisodePlaybackEngineCoordinator.java:245` | Todos los inicios nativos usan `BufferOptimizer.createOptimalLoadControl()`. |
| `utils/BufferOptimizer.java:20–24` | Mínimo 2.500 ms, máximo 25.000 ms, arranque 1.000 ms, rebuffer 2.000 ms. |
| `player/ExoPlayerStallMonitor.java:178–243` | Aplica niveles de estabilidad; buffering prolongado JK-like acaba en WebView. |
| `player/EpisodeExoPlaybackController.java:206–222` | Ya cambia de servidor para determinados errores definitivos de JKAnime; no todo error recarga WebView. |
| `player/EpisodePlaybackEngineCoordinator.java:170–199` | Programa gestos centrales y autoplay, incluidos intentos de JKAnime. |
| `player/EpisodeWebViewSetupHelper.java:312–384` | Bootstrap con intentos, scripts y posibles clics centrales. |
| `player/WebPlayerScriptProvider.java:348–369` | El autoplay específico no invoca explícitamente `dp.play()`; el general también dispara clics sobre botones. |
| `player/EpisodeWebPolicyManager.java:119–134` | Permite lista, host actual y excepciones; faltar en la lista no demuestra bloqueo total. |
| `player/EpisodeSourceSelector.java` | Reutiliza selección de fuentes, disponibilidad e intentos compartidos; mantener AnimeAV1 primero. |

### 2.4 Afirmaciones que no deben convertirse en requisitos

- No se ha medido un cambio de motor a los 800 ms: no hay ese temporizador fijo
  en la rama analizada; depende de la extracción y del estado de reproducción.
- El umbral de arranque de un segundo no limita el buffer a un segundo.
- No se confirmó el bitrate de 1,25 Mbps ni que limitar a 900 kbps congele el vídeo.
  Media3 1.3.1 permite exceder restricciones de vídeo si no hay otra selección.
- No está probado que los clics causen la pausa concreta observada en dispositivo.
- No hay garantía de inicio instantáneo o compatibilidad de todos los externos.
- `!isCurrentEpisodeAv1Playback()` no significa exclusivamente JKAnime.

Referencias técnicas consultadas en el diagnóstico:
[LoadControl](https://developer.android.com/reference/androidx/media3/exoplayer/DefaultLoadControl.Builder)
y [selector de Media3 1.3.1](https://github.com/androidx/media/blob/1.3.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/trackselection/DefaultTrackSelector.java).

## 3. Reglas de oro obligatorias para esta implementación

1. **No agregar módulos completos a `EpisodeDetailActivity`.** Prohibido introducir
   parsing, regex, Base64, resolución de hosts, estrategias de motor, colas de
   reintentos, políticas de buffer o bucles de autoplay dentro de la Activity.
   La funcionalidad debe nacer en su componente responsable, no copiarse allí
   con la intención de desacoplarla después.
2. **La Activity integra Android y delega.** Puede conservar creación y conexión
   mínima de dependencias, ciclo de vida, vistas y navegación. Un callback nuevo
   solo conecta un evento; no contiene un algoritmo de reproducción disfrazado.
3. **Reutilizar antes de crear.** Orquestador, extractor, timeout, estado y progreso
   existentes conservan su función. No crear otro coordinador que duplique uno.
4. **Una responsabilidad por componente.** Un parser nuevo, si hace falta, recibe
   HTML/Document y devuelve datos; no recibe Activity, vistas, WebView ni executors.
   Un parser no realiza peticiones ni extrae los vídeos de todos los servidores.
5. **Evitar trasladar el problema a otro archivo enorme.** No agregar todo al
   scraper ni construir un helper genérico con múltiples responsabilidades.
   Tampoco fragmentar cada condición en una clase sin un límite funcional útil.
6. **Estado y decisiones con dueño único.** Selección e intentos siguen en el
   orquestador/Selection; estado de reproducción en EpisodePlaybackState;
   persistencia en sus coordinadores. No duplicar campos en la Activity.
7. **Identificar la fuente efectiva.** Una URL original de JKAnime puede terminar
   reproduciendo datos AV1 y viceversa. No inferir fuente solo por pantalla,
   `AnimeItem`, nombre del servidor o negación de una bandera AV1.
8. **Preservar AnimeAV1 y otras fuentes por comportamiento.** Las nuevas ramas
   deben activarse solo para datos efectivos JKAnime. Evitar cambios globales en
   scrapers compartidos, constantes, dominios o autoplay por conveniencia.
9. **No agregar red al hilo principal ni extracciones masivas.** Resolver el
   servidor seleccionado con los executors existentes y límites de espera claros.
10. **Respetar cancelación, generaciones y pausa manual.** Un resultado viejo
    no cambia episodio, motor, selección o progreso; salir/fondo no revive tareas.
11. **No alterar URLs con reglas genéricas destructivas.** Validar esquema y host;
    no quitar queries que identifican un vídeo. No usar `contains` como prueba
    de pertenencia de dominio. No registrar firmas, cookies o tokens completos.
12. **Cambios pequeños y comprobables.** No mezclar extracción, arranque y buffer
    en una sola entrega. Cada fase tiene alcance, pruebas y criterio de cierre.
13. **Medir mantenibilidad, no maquillar conteos.** Registrar líneas, métodos,
    callbacks, dependencias y responsabilidades antes/después. No compactar código,
    borrar comentarios ni mover bloques arbitrarios para cumplir un número.
14. **Cero lógica funcional nueva en la Activity como criterio de revisión.** La
    expectativa de la fase de extracción es cero cambios en ella. En otras fases,
    cualquier cambio de conexión debe explicarse; si requiere una decisión o un
    callback extenso, revisar el diseño antes de continuar. No se fija un máximo
    universal de líneas que fuerce abstracciones artificiales.
15. **Verificación honesta.** Distinguir parser probado, compilación, pruebas
    unitarias, enlace accesible y reproducción real. No reutilizar un conteo
    histórico de tests como si se hubiera ejecutado ahora.

## 4. Mapa de responsabilidades propuesto

| Necesidad | Propietario | Límite |
|---|---|---|
| Pedir la página y caché del episodio | `JKAnimeScraper` | Integra el resultado del parser; no orquesta motores. |
| Leer nombres, `video[N]`, `var servers`, idioma y duplicados | Parser JKAnime acotado en `network` | Nombre propuesto `JKAnimeEpisodeServerParser`; confirmar que no exista equivalente. Determinista y sin Android/UI/red. |
| Obtener enlace directo | `DirectVideoStreamExtractor` y extractores específicos | Resolver seleccionado; preservar enlace original y contexto necesario. |
| Elegir secuencia directo/web, siguiente intento y cancelación | `EpisodePlaybackOrchestrator` | Reutilizar generaciones, scheduler y timeout existentes. |
| Validar proveedor/host del intento | Resolutores existentes y procedencia de datos de carga | Un criterio central; no dispersar expresiones JKAnime por todos los callbacks. |
| Construir y liberar los motores | `EpisodePlaybackEngineCoordinator` | Ejecuta la decisión, sin repetir la política. |
| Autoplay y observación web | Setup/probe/scripts existentes | Sin temporizadores paralelos nuevos en la Activity. |
| Navegaciones y recursos WebView | `EpisodeWebPolicyManager`/`WebPlayerScriptProvider` | Excepciones concretas basadas en trazas, no lista abierta. |
| Buffer y recuperación | `BufferOptimizer`/`ExoPlayerStallMonitor` | Solo con evidencia posterior; preservar valores AV1. |
| Progreso y transiciones | Coordinadores de progreso/sesión existentes | Conservar identidad saliente, posición, pausa y preferencias. |

No es una orden de crear todas estas piezas: casi todas ya existen.
El parser es la única separación nueva propuesta inicialmente; extraer solo
el bloque de servidores necesario y no todo el scraper.

## 5. Fases y criterios de aceptación

### Fase 0 — Revalidar antes de cambiar producción

1. Leer este documento y los contratos del desacoplamiento anterior.
2. Revisar estado Git y diffs del alcance; registrar superposiciones sin tocar
   trabajo ajeno. Si hay una superposición ambigua, aclararla antes de editar.
3. Recontar archivos y mapear consumidores de los métodos que se cambiarán.
4. Consultar la página de muestra y al menos otro episodio; crear fixtures
   mínimos y sanitizados, sin publicidad, firmas reales ni páginas completas.
5. Registrar cómo la carga y las cachés distinguen fuente original y efectiva.
6. Inspeccionar configuración de pruebas y capturar la línea base ejecutable.

Cierre: contexto actualizado, lista de archivos previstos y línea base real.
No llamar fallo nuevo a un test que ya fallaba antes.

### Fase 1 — Lista de servidores y nombres; sin cambiar motores

1. Crear el parser acotado si se confirma la necesidad; aprovechar métodos y
   modelos existentes sin duplicar sus decisiones en dos implementaciones.
2. Leer `data-id` exclusivamente dentro de controles de servidor conocidos;
   conservar compatibilidad con `data-server`. No usar `[data-id]` global.
3. Asociar índices de `video[N]` con nombres DOM y sufijo de idioma sin duplicarlo.
4. Leer `var servers` aunque ya existan entradas internas. Tolerar datos opcionales
   o una entrada inválida sin descartar las demás. Base64 inválido no cierra la UI.
5. Respetar `lang` y orden/`append` cuando proceda; no asumir subtítulos para una
   entrada desconocida solo porque la muestra tiene `lang=1`.
6. Excluir Mediafire/1Fichier del reproductor. Política propuesta heredada del texto
   inicial: excluir Mega solo en JKAnime; documentar que es decisión funcional
   de esta propuesta y no una restricción del sitio ni un cambio global AV1.
7. Establecer la representación de cada servidor antes de deduplicar: URL remota
   decodificada o wrapper del sitio según compatibilidad comprobada. No confundir
   el embed HTTP con una URL directa de vídeo ni habilitar descargas como streams.
8. Si se preserva `/jkplayer/c1`, comparar sus parámetros de identidad: dos valores
   distintos de `u` no son duplicados por compartir la ruta. Evitar cambiar la
   deduplicación de otras fuentes accidentalmente.
9. Conectar el parser al scraper. No agregar nuevas extracciones de red por cada
   servidor durante el parseo. Mantener los fallbacks anteriores si no hay datos
   válidos y evitar que un error del bloque externo borre los internos.
10. Revisar caché y preferencia de servidor guardado: no persistir firmas como
    identificadores ni interpretar automáticamente un índice viejo como otro
    servidor tras cambiar la lista. Reutilizar la identidad existente si es segura.

Pruebas: Desu/Magi con `data-id`, compatibilidad `data-server`, internos más externos,
JSON/Base64 inválidos, campos ausentes, idioma, duplicados exactos, dos wrappers
con queries distintas, filtros y orden. Pruebas del parser sin red.

Cierre: la lista refleja datos válidos publicados para el episodio, con nombres
reales, sin conteo fijo de 8–10 como requisito; Activity intacta y motores intactos.
Esto no declara funcionales todos los servidores añadidos.

### Fase 2 — Compatibilidad real de los externos

1. Revisar dominios observados frente a identificación, extractor, navegación,
   recursos WebView y cabeceras. Nombre visible y host son datos diferentes.
2. Resolver bajo selección, conservando embed original para recuperación y
   evitando sobrescribirlo irreversiblemente con un enlace temporal.
3. Preferir rutas existentes. Una adaptación de alias debe vivir donde se resuelve
   esa familia, no en condiciones repetidas dentro de Activity/orquestador/scripts.
4. Comparar el acceso remoto directo y el wrapper cuando exista una diferencia
   concreta de cookies, redirección, Referer u Origin. No saltarse el wrapper solo
   por haber decodificado Base64 ni añadir dominios masivamente a la lista permitida.
5. Distinguir eliminado, inaccesible, solo web y extraíble. No borrar de la lista
   un servidor porque una regex no encontró `.m3u8`.

Pruebas: identificación de alias, selección manual y siguiente servidor después
de fallo; evidencia HTTP y de reproducción se reportan por separado.

Cierre: registrar por servidor qué se comprobó, con qué motor y qué sigue pendiente.
Los hosts inaccesibles no justifican cambiar AV1 ni todo el sistema de anuncios.

### Fase 3 — Arranque secuencial exclusivo de JKAnime

1. Fijar y probar el criterio de fuente efectiva con carga inicial, respaldo y
   caché. El resultado actual solo expone `usedAnimeAv1`; evaluar si permite una
   distinción fiable antes de ampliar mínimamente un contrato existente.
2. Si hace falta procedencia explícita, transportarla junto a los datos de carga
   y caché, no mantener otra bandera suelta que deba sincronizarse en la Activity.
   No introducir una jerarquía de proveedores para resolver esta sola condición.
3. En el orquestador: enlace directo reproducible -> ExoPlayer; embed JKAnime ->
   extracción acotada en segundo plano -> ExoPlayer si funciona, WebView si no.
4. Fijar el presupuesto de espera tras medir la extracción y revisar el timeout
   existente; una extracción lenta no debe provocar dos arranques concurrentes.
5. Al abrir WebView por fallo o agotamiento de espera, un resultado tardío no
   puede cambiar luego a ExoPlayer dentro de ese intento. No repetir el upgrade
   como efecto de un callback que ya salió de la cola.
6. Mantener una sola decisión terminal de arranque por intento con la generación
   existente. Cambiar servidor/episodio o salir invalida cualquier resultado.
7. Conservar exactamente la ruta anterior para AV1, AnimeV1 y LatinoYT.
   Cambiar `isFastStartPreferredServer` por sí solo no implementa esta fase.

Pruebas deterministas de orquestador: extracción válida, vacía, excepción, lenta,
resultado posterior a WebView, selección A->B->A, episodio nuevo con mismo índice,
fondo/retorno, release y respaldo AV1->JK con URL original AV1; también regresión
del arranque híbrido AV1 y de los otros proveedores.

Cierre: un solo motor inicia por intento JKAnime, con espera limitada y resultados
viejos descartados. No hay lógica de selección nueva en la Activity.

### Fase 4 — Autoplay sin gestos repetidos innecesarios

1. Inventariar todos los productores de clics: engine, setup, probe y scripts.
2. Consultar el estado real del vídeo; reproducción, buffering, pausa manual y
   ausencia de vídeo no deben producir la misma reacción de autoplay.
3. Para los embeds JKAnime comprobados, priorizar APIs de reproducción y eliminar
   solo los gestos redundantes demostrados. Revisar `video.play()`, Video.js y
   DPlayer según el reproductor real; no asumir `dp.play()` en el script actual.
4. Si queda un gesto necesario, limitarlo al intento activo y cancelarlo cuando
   la reproducción arranca o el usuario pausa. No crear otro bucle equivalente.
5. Mantener la estrategia de proveedores ajenos a JKAnime y sus guardas de sesión.

Pruebas: un callback atrasado no pausa un vídeo iniciado, pausa manual respetada,
limpieza de tareas, cambio rápido de servidor y regresión web de otras fuentes.
Verificar Desu/Magi físicamente antes de afirmar que desaparecieron las pausas.

Cierre: cada mecanismo de arranque conserva un propósito y un dueño; no se
considera resuelto suprimiendo una sola llamada de las múltiples existentes.

### Fase 5 — Estabilidad y buffer, condicionada a mediciones

Esta fase es opcional: no se modifica buffer por cumplir el plan si el flujo
corregido funciona. Medir primero tiempo a primer frame, rebuffer, buffer real,
peticiones HTTP fallidas y motivo de cambio de motor/servidor.

1. Reproducir bajo condiciones conocidas y distinguir red, enlace vencido,
   autenticación, decodificación y falta de variantes de calidad.
2. Evaluar una configuración JKAnime en BufferOptimizer solo si los datos lo
   justifican, pasando contexto efectivo al motor sin nuevas decisiones en Activity.
3. Los valores 12/45/3,5/5 segundos del texto inicial son una hipótesis de ensayo,
   no parámetros ya aprobados ni una solución garantizada. Comparar arranque,
   memoria y pausas antes/después; conservar el método actual para AV1.
4. Revisar 1,5 Mbps/900 kbps con las pistas reales. El selector no transcodifica ni
   crea una calidad inexistente. No suprimir restricciones globales por una
   explicación de congelamiento no reproducida.
5. Diferenciar error definitivo de buffering prolongado. Reutilizar los fallbacks
   actuales y prevenir ciclos del mismo servidor; no eliminar reintentos útiles
   para fallos transitorios o de autenticación sin evidencia.

Cierre: mantener solo cambios con mejora comprobable y sin regresión relevante.
Si no hay medición suficiente, dejar esta fase pendiente y explicar el límite.

## 6. Verificación, puntos de control y reversión

### 6.1 Comprobación automática

- Parser: tests de datos y formatos con fixtures sanitizados.
- Orquestador: scheduler y extractor sustituibles, sin esperas reales ni red.
- Ejecutar regresiones existentes de selección, timeout, ciclo de vida, sesión,
  progreso y fuentes según los componentes cambiados.
- Compilar las fuentes de producción realmente modificadas. El script
  `docs/refactoring/scripts/verify-player.ps1` compila `player`, Activity y algunos
  modelos; puede tomar scrapers/otros módulos de clases previas. Por ello, no
  basta para validar un cambio del scraper o de un parser nuevo.
- Cuando el entorno lo permita, usar `./gradlew.bat :app:compileDebugJavaWithJavac`
  y `:app:testDebugUnitTest` con filtros pertinentes. No ejecutar `assembleDebug`.
- Si el entorno falla por SDK/dependencias o hay fallos previos, registrar el
  alcance de compilación directa; no presentar esa alternativa como build Android.
- No añadir pruebas que solo repitan constantes o estructura. Cubrir riesgos
  observables: pérdidas de entradas, identidad, doble arranque y resultados tardíos.

Al crear el documento no se ejecutaron builds ni pruebas funcionales. La primera
implementación tiene su verificación y límites en el informe enlazado al inicio.

### 6.2 Matriz de comprobación en dispositivo

| Caso | Resultado esperado |
|---|---|
| JKAnime desde carga y desde caché | Lista coherente, nombres reales, sin firmas caducadas persistidas como identidad. |
| Desu y Magi | Arranque reproducible, controles y progreso correctos; distinguir motor de stream compartido. |
| Externo extraíble | Se usa vídeo directo al seleccionarlo y se conserva contexto para recuperación. |
| Externo solo web | WebView estable, sin upgrade tardío ni gestos que reviertan el estado. |
| Servidor fallido | Siguiente intento acotado, sin volver indefinidamente al mismo. |
| Cambio rápido A->B->A/otro episodio | Ninguna respuesta vieja modifica la selección nueva. |
| Pausa, fondo y retorno | Respeta pausa manual; no duplica audio, motores o temporizadores. |
| Salida y reapertura | Se conserva identidad y posición; revisar Continuar viendo. |
| AV1 normal y AV1->JK->recuperación | AV1 conserva prioridad y flujo; cada intento usa la fuente efectiva correcta. |
| AnimeV1 y LatinoYT | No reciben políticas exclusivas de JKAnime. |

La validación física se coordina cuando exista una build autorizada por el
usuario; no instalar ni generar una automáticamente como consecuencia del plan.
No declarar validada una fase de reproducción solo por compilar.

### 6.3 Revisión de arquitectura antes de cerrar cada fase

- ¿Se agregó lógica funcional a Activity? Si sí, devolverla al componente dueño.
- ¿Se creó un equivalente de un coordinador existente? Integrar en el existente.
- ¿Se duplicó procedencia, estado, timeout, executor o regla de host? Unificar.
- ¿El nuevo parser realiza red o depende de Android? Corregir el límite.
- ¿Un archivo creció mezclando responsabilidades? Separar por responsabilidad
  durante la misma fase, sin dejar una deuda de desacoplamiento para después.
- ¿Se tocaron contratos ajenos o parámetros AV1? Revisar el alcance y regresiones.
- ¿Se compararon líneas, métodos y dependencias sin alterar artificialmente formato?
- ¿Se probaron los casos de fallo y cancelación, además del camino correcto?

Cada entrega registra: archivos, responsabilidad, líneas antes/después, pruebas
ejecutadas, comprobación manual, pendientes y estado de la siguiente fase.
El cierre del punto de control informa el resultado; no abre automáticamente
otra fase de alto riesgo. Mantener el esquema de validación y respaldo del usuario
acordado para cambios de reproducción. Una autorización posterior más amplia del
usuario prevalece sobre este calendario de entregas.

Si aparece una regresión, aislar el cambio propio de la fase y revertir solo sus
hunks tras revisar el diff. No usar resets globales, sobrescribir archivos con
trabajo ajeno ni borrar cachés/datos de usuario para ocultar el problema.

## 7. Orden para retomar y registro de avance

1. Confirmar el alcance que el usuario haya autorizado en la conversación.
2. Ejecutar Fase 0 y después Fase 1 como primera entrega si están autorizadas.
3. Cerrar lista/nombres y revisar compatibilidad antes de cambiar el arranque.
4. Abordar Fases 3–4 como entregas separadas, conservando puntos de control.
5. Abrir Fase 5 únicamente si las mediciones lo justifican.

| Fase | Estado al crear el plan | Evidencia pendiente |
|---|---|---|
| 0. Línea base de implementación | Ejecutada | Dos páginas reconsultadas; base Java directa: 259 pruebas correctas. Gradle bloqueado por loopback de Java. |
| 1. Lista y nombres | Implementada; muestra Android comprobada después | Extracción de 10 y 12 entradas; posterior carga aditiva de 5 a 15 en dispositivo. |
| 2. Compatibilidad | Parcial | AV1, Desu y Magi con vídeo avanzando e ida/vuelta; externos restantes pendientes. Botón + JKAnime solicitado como ampliación. |
| 3. Arranque secuencial JKAnime | Pendiente | Fuente efectiva, cancelación y regresión. |
| 4. Autoplay | Pendiente | Inventario completo y prueba física. |
| 5. Estabilidad | Condicional | Mediciones que justifiquen cambiar parámetros. |

Actualizar este registro con resultados reales al ejecutar. Este documento
sustituye el texto pegado como propuesta de trabajo para esta intervención;
no convierte sus hipótesis en hechos ni modifica reglas globales del repositorio.
