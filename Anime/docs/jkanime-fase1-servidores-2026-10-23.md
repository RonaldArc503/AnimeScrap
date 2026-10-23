# JKAnime: entrega 1 de servidores y nombres

Fecha: 2026-10-23. Alcance: fases 0 y 1 del
[plan](plan-jkanime-servidores-reproduccion-2026-10-23.md).
Estado: implementación y comprobación de extracción terminadas; reproducción
Android pendiente. No se iniciaron las fases de arranque, autoplay o buffer.

Nota posterior: este informe conserva la evidencia de la primera entrega. La
ampliación solicitada después, el build Gradle ya operativo, la instalación y la
prueba física están en [servidores adicionales y ADB](jkanime-servidores-adicionales-adb-2026-10-23.md).

## Cambios

- `network/JKAnimeEpisodeServerParser.java` concentra nombres DOM y metadatos
  de servidores externos, sin peticiones de red, Activity ni vistas.
- `JKAnimeScraper` lo integra en su lectura existente de `video[N]`, conserva los
  fallbacks previos y agrega `var servers` aunque haya encontrado Desu/Magi.
- Los controles actuales `data-id` se leen solo dentro de elementos de servidor
  y solo en páginas del host JKAnime. Se conserva la lectura antigua `data-server`.
- Se decodifica `remote`, se valida HTTP/HTTPS, se conserva la URL completa y se
  usan nombres e idioma publicados. Un código de idioma desconocido no se etiqueta
  automáticamente como subtitulado. `append=1` respeta el orden del sitio.
- Se excluyen Mega, Mediafire y 1Fichier en JKAnime, por nombre o host. La exclusión
  de Mega es política del plan, no una limitación del sitio. No se aplica a AV1.
- Las entradas inválidas no descartan los reproductores internos ni las válidas.
- La deduplicación conserva queries distintas de `/jkplayer/`: One Piece publica
  cinco variantes internas y no deben colapsarse por compartir `/um` o `/umv`.
- Los embeds nuevos de JKAnime conservan las URLs remotas decodificadas. No se
  construyen wrappers `c1` compartiendo ruta: la preferencia existente normaliza
  URLs quitando la query y podría confundir esos wrappers entre sí.
- En JKAnime se evita la extracción anticipada masiva de Filemoon/Mp4upload;
  se resuelven al seleccionar mediante el extractor ya existente. Se mantiene el
  procesamiento anticipado anterior para otros sitios que pasan por este scraper.

La lectura de `video[N]` existente no se duplicó en el nuevo parser. Sigue siendo
la misma rutina usada también por los fallbacks AJAX del scraper.

## Protección de AnimeAV1 y arquitectura

No se modificaron `AnimeAV1Scraper`, `EpisodeDetailActivity`, los componentes de
`player`, `BufferOptimizer`, preferencias, modelos, esquemas ni scripts WebView.
Se verificó que esos archivos no tienen diff de esta intervención.
La prioridad de fuentes y la carrera de arranque AV1 permanecen en su código
existente. Las nuevas reglas de metadatos externos comprueban el host de la
página; una URL con `jkanime.net` como substring no activa esas reglas.

| Archivo | Antes | Después | Responsabilidad |
|---|---:|---:|---|
| EpisodeDetailActivity | 2.073 | 2.073 | Sin conexiones, métodos o campos nuevos. |
| JKAnimeScraper | 2.123 | 2.094 | Integración y extracción previa de vídeo; lectura de nombres trasladada. |
| JKAnimeEpisodeServerParser | 0 | 172 | Nombres, JSON, filtros y validación de metadatos. |
| JKAnimeEpisodeServerParserTest | 0 | 200 | 19 casos de datos y regresión de integración. |

El bloque de producción crece 143 líneas netas para la función nueva. No se
compactó formato para disimularlo ni se concentró lógica en Activity. No se creó
otro orquestador, estado, executor o temporizador. El parser usa modelos existentes,
Jsoup, Gson y biblioteca estándar; no tiene APIs de ciclo de vida Android.

## Verificación ejecutada

1. Antes de editar producción: compilación Java directa del scraper, todos los
   componentes `player`, Activity y modelos indicados por el verificador; **259
   pruebas correctas** de player y `JKAnimeDetailFallbackTest`.
2. Después: las mismas fuentes, más el parser nuevo y sus tests; **278 pruebas
   correctas**, 19 nuevas. Incluyen fuente primaria AV1, recuperación AV1/JK,
   selección guardada, timeout, ciclo de vida, progreso y cancelación existentes.
3. Los tests nuevos verifican nombres, formatos anterior/actual, JSON/Base64
   inválidos, filtros, queries, orden, idioma y que AV1/AnimeV1/LatinoYT no consumen
   los nuevos metadatos exclusivos de JKAnime. Ejecutan también la rutina real
   `extractVideoArrayServers` mediante una entrada de prueba sin red.
4. Un probe JVM ejecutó el método real `JKAnimeScraper.getEpisodeData` contra:

| Página consultada | Entradas devueltas | Detalle |
|---|---:|---|
| [Yowaki Max, episodio 1](https://jkanime.net/yowaki-max-reijou-nanoni-ratsuwan-konyakusha-sama-no-kake-ni-notte-shimatta/1/) | 10 | Desu/Magi y ocho externos; Mega/descargas excluidos. |
| [One Piece, episodio 1](https://jkanime.net/one-piece/1/) | 12 | Cinco internos y siete externos; se conservan variantes con distinta query. |

En ambas muestras la segunda llamada devolvió el mismo EpisodeData desde la
caché existente. No se descargaron vídeos ni se ejecutó un motor Android.
Los resultados corresponden a esta consulta y pueden variar al cambiar el sitio.

El runner y el probe locales están en `build/jkanime-phase1-check/`; no son fuentes
de producción ni fixtures con enlaces firmados. Comando local ejecutado:
`& build/jkanime-phase1-check/verify.ps1` (JDK 17, compilación Java 11).
El classpath se adaptó al script existente con NavigationEvent y el Android
mockable local; depende de artefactos de dependencias/recursos ya disponibles.

El verificador anterior sin esa adaptación no proporcionaba una base utilizable:
faltaba NavigationEvent y ciertas pruebas de Inicio enlazaban clases compiladas
antiguas. La base acotada de 259 se estableció después de ajustar el classpath,
antes de editar producción; no se modificó código de Inicio para este trabajo.

Gradle se intentó antes y después; falla antes de compilar por
`java.io.IOException: Unable to establish loopback connection`, también usando
JDK 17 e IPv4. **La compilación Java directa no equivale a un build completo de
Android.** En un entorno Gradle operativo, ejecutar compileDebugJavaWithJavac y
testDebugUnitTest con las suites de parser y player. No ejecutar assembleDebug
ni instalar una APK sin autorización para empaquetar/probar físicamente.

`git diff --check` del scraper no reportó errores de whitespace. Los cambios de
manga y versionCode preexistentes se conservaron sin intervención.

## Pendientes y límites

- No se afirma que todos los externos se reproduzcan: esta fase verifica lista,
  nombres y extracción de datos, no compatibilidad audiovisual ni fluidez.
- La verificación de extracción en red y los tests lógicos no prueban reproducción
  física de AnimeAV1. Hacer regresión Android antes de declarar ese flujo validado.
- El orden visual/selección puede pasar por la prioridad ya existente del player;
  no se modificó su tabla para imponer un orden nuevo de JKAnime.
- Las preferencias existentes identifican URLs sin query y luego por nombre;
  recordar la variante exacta entre dos Desu/Magi que comparten ruta sigue siendo
  ambiguo. Ahora esas variantes se conservan en la lista. Resolver esa identidad
  de forma exclusiva de JKAnime al revisar compatibilidad/selección, con sus
  pruebas, antes de prometer restauración exacta; no cambiar el almacenamiento
  global de AV1 como arreglo rápido.
- La caché en memoria conserva su TTL previo de cinco minutos; no se añadieron
  persistencia de enlaces firmados, limpieza de datos ni cambios de formato.
- Arranque simultáneo WebView/Exo, clics sintéticos, bitrate y buffer permanecen
  pendientes en sus fases separadas del plan.
