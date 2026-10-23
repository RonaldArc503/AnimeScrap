# Prueba individual de servidores JKAnime

Fecha: 2026-10-23. Equipo: Redmi Note 9 Pro, ADB inalámbrico.
Muestra: Yowaki Max Reijou nanoni, Ratsuwan Konyakusha-sama no Kake ni Notte
Shimatta, episodio 1. Cinco entradas AV1 más diez adicionales JKAnime.

## Resultado y límites

Se intentaron las diez entradas JKAnime. Hay avances comprobados y fallos
pendientes; esta prueba no demuestra estabilidad de un episodio completo.
Tras recuperar ADB se instaló y probó el ajuste de Filemoon: abrir su iframe
como documento principal dejó el reproductor vacío. Ese enfoque se retiró de
la entrega final; Filemoon continúa pendiente. El código conserva solamente
el orden solicitado y las reglas de redirección de proveedores.

| Servidor | Evidencia de esta sesión | Estado |
|---|---|---|
| Desu | Imagen real tras upgrade a ExoPlayer; conserva selección JKAnime. | Reproduce en la muestra. |
| Magi | Revisión final tras reconectar: imágenes de vídeo distintas y controles nativos 13:29 → 13:44. | Reproduce en la muestra. |
| VOE | DOM del vídeo: tiempo 516,97 → 531,58 s antes del ajuste; después 635,76 s, readyState=4 y 1920 px. | Reproduce en la muestra. |
| Streamwish | Antes bloqueaba hanerix.com y vibuxer.com. Después llega a vibuxer.com y vídeo 631,22 → 639,20 s, readyState=4, paused=false, 1280 px. | Corregido y reproducido en la muestra. |
| Vidhide | Antes bloqueaba callistanise.com. Después vídeo 652,12 s, readyState=4, paused=false, 1280 px; el toque manual de pausa lo detuvo a 654,04 s. | Corregido y reproducido en la muestra. |
| Filemoon | bysekoze.com incrusta n1mwq.org con ruta variable; diálogo HTML `jw8-resume` mantiene vídeo pausado en 0 s. Abrir el iframe como página principal no produjo vídeo. | Prueba negativa; ajuste descartado y retirado. |
| Mixdrop | Antes bloqueaba mxdrop.click; después permite ese destino, pero la página no produjo vídeo durante la observación y bloqueó otra navegación no autorizada. | No se considera corregido. |
| Mp4upload | Extracción directa y upgrade nativo, seguidos de timeout. | No reprodujo de forma comprobable. |
| Streamtape | Intento manual y ruta directa con error de fuente; el fallback regresó a Desu. | No reprodujo; confirmar respuesta HTTP y cadena de extracción antes de cambiarla. |
| Doodstream | WebView muestra `net::ERR_NAME_NOT_RESOLVED` en dsvplay.com. | Fallo DNS observado; no se sustituyeron dominios por conjetura. |

La etiqueta verde «Reproduciendo» no se tomó como evidencia suficiente cuando
la captura mostraba spinner, vídeo pausado o ausencia de un elemento de vídeo.
Los errores observados corresponden a este episodio, dispositivo y red; no
establecen que un proveedor falle en todos sus archivos.

## Orden solicitado

- Solo el grupo JKAnime se ordena como **Desu → Magi → VOE → resto**.
- El orden es estable entre variantes del mismo proveedor y entre los restantes.
- La carga adicional mantiene los servidores AV1 al principio y la selección activa.
- También se aplica a un catálogo principal/respaldo identificado como JKAnime.
- La reconstrucción por idioma conserva el grupo adicional y su orden.

Responsabilidad: `EpisodeServerPriorityManager`; integración pequeña en el
orquestador existente. Las pruebas comprueban que la lista original no se
modifica y que una carga adicional no cambia el vídeo AV1 activo.

## Compatibilidad web acotada

`JkExternalPlayerPolicy` contiene reglas puras para los pares observados:

- hgcloud.to → hanerix.com o vibuxer.com, únicamente ruta `/e/id`.
- vidhidevip.com → callistanise.com, únicamente ruta `/embed/id`.
- mixdrop.top / mdbekjwqa.pw → mxdrop.click, únicamente ruta `/e/id`.

Se exige HTTPS, ausencia de credenciales, puerto estándar y límites reales de
dominio. No se desactiva el bloqueo publicitario ni se permiten redirecciones
arbitrarias. Una rotación futura a otro alias requerirá nueva comprobación.

Filemoon requiere resolver el diálogo HTML dentro de un iframe de otro origen
y coordinar los controles/progreso de la app con ese contexto. El intento de
abrir el iframe como página principal no funcionó en el teléfono y fue retirado,
junto con sus callbacks, temporizadores y reglas sin uso. No se amplió la
inyección global ni se dejaron cambios experimentales en el configurador WebView.

## Protección de AnimeAV1 y arquitectura

AnimeAV1 volvió a reproducir tras actualizar: vídeo real y tiempo 577,47 →
594,13 s mientras se añadían/revisaban servidores. Su orden y consulta no cambian.
No se modificaron `EpisodeDetailActivity`, `AnimeAV1Scraper`, el motor híbrido,
buffer, bitrate ni los scripts globales de autoplay. No hay lógica nueva en la
Activity; las reglas del proveedor viven en un módulo independiente y se
conectan desde la política de navegación existente. `EpisodeWebViewSetupHelper`
también queda sin cambios respecto al punto de partida.

## Validación y entrega

- Gradle: `:app:testDebugUnitTest` con filtros `com.example.anime.player.*` y
  `com.example.anime.network.JKAnimeEpisodeServerParserTest`, más `:app:assembleDebug`.
- 283 pruebas en la entrega final, cero fallos, errores u omitidos; cinco casos
  nuevos de orden y reglas. Se retiró el test exclusivo del enfoque Filemoon descartado.
- La primera APK de esta sesión se instaló mediante `adb install -r -t`: Success.
  No se desinstaló ni se borraron datos.
- Esa APK permitió comprobar las correcciones de Streamwish/Vidhide y el orden.
- La revisión inicial de Filemoon quedó interrumpida por pérdida de ADB.
  Tras reconectar, se instalaron y comprobaron las revisiones: no reprodujeron
  y se retiraron de la entrega final.
- Evidencias locales bajo `build/jkanime-device-qa/`: capturas `desu-after`,
  `magi-after`, `voe-before`, `streamwish-before`, `streamwish-later`,
  `vidhide-after`, `filemoon-before`, `mixdrop-before`, `mp4upload-before`,
  `streamtape-before`, `doodstream-before` y `av1-new`.
- No se hicieron commits ni push. No se modificaron proyectos vecinos.

## Siguiente comprobación necesaria

Filemoon sigue necesitando una solución para su iframe y diálogo de reanudación.
Después investigar por separado Mixdrop, Mp4upload, Streamtape y DNS de Doodstream.
No ocultarlos ni cambiar sus enlaces automáticamente para aparentar una
reproducción exitosa.

## Cierre tras reconectar ADB

- Se probó la promoción del iframe de Filemoon en el teléfono y se descartó:
  el documento principal n1mwq.org quedó sin vídeo. Se eliminó todo ese ajuste,
  incluyendo las reglas auxiliares y el test que solo comprobaba ese enfoque.
- La APK final se compiló e instaló con `Success`, conservando los datos.
  SHA-256 local: `EE2D4EC9E7D6AB1FE6DC045C32799A7A9D1A6558EC87597CFE6078086A1EA159`.
- Gradle final: `BUILD SUCCESSFUL`, 283 tests, cero fallos/errores/omitidos.
- AnimeAV1 inicial avanzó a 796,32 s, después de agregar los diez servidores JK.
- Magi reprodujo imagen y tiempo real 13:29 → 13:44 con la APK final.
- Al volver manualmente al HLS de AnimeAV1, el vídeo avanzó 821,99 → 829,67 s,
  readyState=4, paused=false y resolución de vídeo 1920 px. La lista conservó
  las 15 entradas y seleccionó el chip original de AnimeAV1.
- Capturas: `magi-final-controls.png`, `magi-final-later.png`,
  `final-return-av1.png` y `final-paused-reconnected.png`, bajo
  `build/jkanime-device-qa/`.
- Permanecen intactos Activity, scraper AV1, configurador WebView, motor híbrido,
  scripts globales, buffer y bitrate. Las únicas conexiones nuevas de reproducción
  son las reglas de redirección en la política web existente.
