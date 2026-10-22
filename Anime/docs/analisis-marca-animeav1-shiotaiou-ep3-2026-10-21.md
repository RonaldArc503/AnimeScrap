# Marca AnimeAV1 en Shiotaiou, episodio 3

Fecha: 21 de octubre de 2026. Investigación del caso aportado por el usuario, sin cambios en la app.

## Resultado

En el servidor HLS/Zilla de este episodio, la evidencia apunta con alta confianza a una marca incorporada en la imagen del video. No se encontró una capa HTML/CSS que pueda ocultarse para quitarla. Falta la comprobación definitiva mediante un fotograma decodificado independientemente del reproductor.

Por tanto, no recomiendo añadir selectores CSS para este caso ni prometer que cambiar a ExoPlayer eliminará la marca. Este resultado no clasifica las copias de UPNShare, Voe o Byse: su reproducción no se verificó individualmente en esta investigación.

## Qué significa el fragmento aportado

El bloque `kit.start(app, element, ...)` inicia la página Svelte e incluye sus datos: serie, episodio, servidores y descargas. No contiene una configuración de marca de agua.

El nombre de servidor `HLS` apunta a una **página de reproductor**, no directamente al manifiesto. En el navegador se confirmó esta cadena:

```text
Página AnimeAV1 del episodio 3
  -> iframe: player.zilla-networks.com/play/f8149a8049f5e5264017de37a1a4233e
  -> JW Player 8.30.0
  -> player.zilla-networks.com/m3u8/f8149a8049f5e5264017de37a1a4233e
  -> segmentos de video
```

No hace falta modificar la inicialización de Svelte para estudiar una marca del medio.

## Evidencia observada

1. La [página exacta del episodio](https://animeav1.com/media/shiotaiou-no-satou-san-ga-ore-ni-dake-amai/3) cargó en el navegador. Se inició HLS/Zilla y se vio `AnimeAV1.com` en la esquina superior derecha mientras avanzaba el video.
2. Se inspeccionó el DOM **dentro del iframe**, no solo la página exterior. Había un elemento `<video class="jw-video jw-reset">`, sin imágenes `<img>`, elementos con clases/IDs `logo` o `watermark`, ni canvas en el documento reproducido. Tampoco se encontró el texto `AnimeAV1` en su HTML.
3. Se revisaron fondos calculados y pseudoelementos del reproductor. No se encontró una imagen o texto de marca en ellos; el fondo relevante era el degradado normal de controles.
4. El video estaba reproduciéndose con dimensiones intrínsecas **1920 x 1080** y duración aproximada **23:40**. Su `currentSrc` era una URL `blob:` creada por la reproducción HLS; esa URL local de sesión no es un enlace reutilizable al episodio.
5. Se descargó para inspección estática el [script público de Zilla](https://player.zilla-networks.com/assets/index-b0y5A--O.js). La configuración específica del reproductor establece `file`, `width` y `height`, y publicidad condicional. No contiene las cadenas `watermark` ni `logo:`. La copia consultada está en `scratch/zilla-watermark-player.js:1`.

La combinación de marca visible, ausencia de capa en el DOM y configuración sin logo es evidencia fuerte de que la imagen llega marcada desde el medio. La ausencia de una cadena aislada en JavaScript, por sí sola, no bastaría para afirmarlo.

## Intento de comprobar el fotograma

El botón `Captura` de Zilla crea un canvas y usa `drawImage(video, 0, 0)` para exportar un PNG, sin añadir una marca en esa función. Se intentó usarlo, pero no se obtuvo una descarga verificable; ese intento no cuenta como prueba del fotograma.

Se obtuvo el manifiesto HLS en `scratch/zilla-watermark-manifest.m3u8`. Es una lista VOD con cabecera de inicialización y segmentos; el primer segmento declara diez segundos. Se intentó leer solo la cabecera y ese segmento para decodificar una imagen, pero ambos accesos devolvieron un bloqueo de Cloudflare. No se descargó el episodio completo ni se completó una decodificación independiente.

Posteriormente, una acción adicional del navegador fue rechazada porque no se concedió acceso al origen. La inspección del sitio se detuvo en ese punto; no se intentó eludir esa restricción.

## Implicaciones para la app actual

- `app/src/main/java/com/example/anime/player/WebPlayerScriptProvider.java:151-159` ya incluye `.jw-logo` en la limpieza. En el DOM observado de Zilla no existía ese elemento, por lo que añadir otra regla idéntica no aborda la marca visible.
- `app/src/main/java/com/example/anime/player/EpisodeServerPriorityManager.java:165-171` rechaza como video directo cualquier URL que contenga `player.zilla` o `zilla-networks`. El manifiesto identificado usa ese mismo dominio: obtenerlo no basta para que la app lo acepte como reproducción nativa.
- `app/src/main/java/com/example/anime/network/DirectVideoStreamExtractor.java:235-237` sí reconoce `/m3u8/` como forma reproducible. Existe una diferencia entre la normalización del extractor y la aceptación final del orquestador.
- `EpisodePlaybackOrchestrator.java:195-234` arranca WebView para páginas de reproductor e intenta extracción en paralelo. Esa arquitectura y las restricciones anteriores deben evaluarse aparte si se quiere mejorar Zilla; no equivalen a una solución para una marca incorporada.

No se recomienda ampliar ahora el cambio de motores, tocar publicidad ni modificar el filtrado de dominios como parte de la petición de análisis de marcas.

## Decisión propuesta

| Alternativa | Valor para este caso |
| --- | --- |
| Ocultar `.jw-logo` o controles | No se identificó una capa de marca que ocultar |
| Cambiar a ExoPlayer | Puede cambiar la integración; no elimina una marca que venga en los píxeles |
| Buscar otra copia del episodio sin marca | Ruta adecuada para conservar íntegra la imagen; pendiente comparar servidores |
| Recorte, máscara o desenfoque | Oculta o altera una zona; no recupera la imagen original y puede afectar encuadre o subtítulos |

Conclusión acotada: para **HLS/Zilla del episodio indicado**, no se encontró una eliminación limpia desde la interfaz. La hipótesis mejor respaldada es marca incorporada en el video. Para convertirla en certeza falta un fotograma independiente, y para encontrar una alternativa limpia falta comparar las otras copias del mismo episodio.
